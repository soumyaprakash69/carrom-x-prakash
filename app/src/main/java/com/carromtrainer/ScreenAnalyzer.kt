package com.carromtrainer

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.HandlerThread
import android.util.DisplayMetrics
import android.view.WindowManager

class ScreenAnalyzer(private val context: Context) {

    companion object {
        private const val VIRTUAL_DISPLAY_NAME = "CarromCapture"
        var projectionIntent: Intent? = null
        var resultCode: Int = Activity.RESULT_CANCELED

        fun hasPermission(): Boolean = projectionIntent != null && resultCode == Activity.RESULT_OK
    }

    data class BoardState(
        val boardBounds: Rect,
        val strikerPos: android.graphics.PointF?,
        val coins: List<CoinDetection>,
        val pockets: List<android.graphics.PointF>,
        val confidence: Float
    )

    data class Rect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val width get() = right - left
        val height get() = bottom - top
        val centerX get() = (left + right) / 2
        val centerY get() = (top + bottom) / 2
    }

    data class CoinDetection(
        val position: android.graphics.PointF,
        val type: CoinType,
        val confidence: Float
    )

    enum class CoinType(val hueRange: IntRange, val label: String) {
        BLACK(0..30, "Black"),
        WHITE(0..360, "White"),
        QUEEN(15..45, "Queen"),
        STRIKER(0..360, "Striker")
    }

    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var captureThread: HandlerThread? = null
    private var captureHandler: Handler? = null
    private var screenWidth = 0
    private var screenHeight = 0
    private var screenDensity = 0

    fun initialize(): Boolean {
        if (!hasPermission()) return false

        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getMetrics(metrics)
        screenWidth = metrics.widthPixels
        screenHeight = metrics.heightPixels
        screenDensity = metrics.densityDpi

        captureThread = HandlerThread("ScreenCapture").also { it.start() }
        captureHandler = Handler(captureThread!!.looper)

        val projectionManager = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projection = projectionManager.getMediaProjection(resultCode, projectionIntent!!)

        imageReader = ImageReader.newInstance(screenWidth, screenHeight, PixelFormat.RGBA_8888, 2)

        virtualDisplay = projection?.createVirtualDisplay(
            VIRTUAL_DISPLAY_NAME,
            screenWidth, screenHeight, screenDensity,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader!!.surface, null, captureHandler
        )

        return virtualDisplay != null
    }

    fun captureFrame(): Bitmap? {
        val image = imageReader?.acquireLatestImage() ?: return null
        return try {
            val plane = image.planes[0]
            val buffer = plane.buffer
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            val rowPadding = rowStride - pixelStride * screenWidth

            val bitmap = Bitmap.createBitmap(
                screenWidth + rowPadding / pixelStride,
                screenHeight,
                Bitmap.Config.ARGB_8888
            )
            bitmap.copyPixelsFromBuffer(buffer)

            Bitmap.createBitmap(bitmap, 0, 0, screenWidth, screenHeight)
        } finally {
            image.close()
        }
    }

    fun analyzeBoardState(bitmap: Bitmap): BoardState {
        val boardBounds = detectBoardBounds(bitmap)
        val coins = detectCoins(bitmap, boardBounds)
        val striker = detectStriker(bitmap, boardBounds)
        val pockets = detectPockets(boardBounds)

        val confidence = when {
            coins.isEmpty() && striker == null -> 0.1f
            coins.isEmpty() -> 0.3f
            striker == null -> 0.5f
            else -> 0.85f
        }

        return BoardState(
            boardBounds = boardBounds,
            strikerPos = striker,
            coins = coins,
            pockets = pockets,
            confidence = confidence
        )
    }

    private fun detectBoardBounds(bitmap: Bitmap): Rect {
        val w = bitmap.width
        val h = bitmap.height

        // Carrom board is typically in the center-upper portion of screen
        // Board is square — find the largest square region with board-color pixels
        // Board color: brownish/greenish wood tone (HSV: H=20-50, S=30-80, V=40-80)
        val samplePoints = mutableListOf<Int>()
        val centerX = w / 2
        val centerY = h / 2

        // Scan vertically from center to find board edges
        var topEdge = centerY
        var bottomEdge = centerY
        var leftEdge = centerX
        var rightEdge = centerX

        // Scan up from center
        for (y in centerY downTo 0 step 4) {
            val pixel = bitmap.getPixel(centerX, y)
            if (!isBoardColor(pixel)) { topEdge = y + 4; break }
        }

        // Scan down from center
        for (y in centerY until h step 4) {
            val pixel = bitmap.getPixel(centerX, y)
            if (!isBoardColor(pixel)) { bottomEdge = y - 4; break }
        }

        // Scan left from center
        for (x in centerX downTo 0 step 4) {
            val pixel = bitmap.getPixel(x, centerY)
            if (!isBoardColor(pixel)) { leftEdge = x + 4; break }
        }

        // Scan right from center
        for (x in centerX until w step 4) {
            val pixel = bitmap.getPixel(x, centerY)
            if (!isBoardColor(pixel)) { rightEdge = x - 4; break }
        }

        // Make it square (use smaller dimension)
        val detectedWidth = rightEdge - leftEdge
        val detectedHeight = bottomEdge - topEdge
        val size = minOf(detectedWidth, detectedHeight)

        val cx = (leftEdge + rightEdge) / 2
        val cy = (topEdge + bottomEdge) / 2

        return Rect(cx - size / 2, cy - size / 2, cx + size / 2, cy + size / 2)
    }

    private fun detectCoins(bitmap: Bitmap, bounds: Rect): List<CoinDetection> {
        val coins = mutableListOf<CoinDetection>()
        val stepSize = maxOf(bounds.width / 40, 4)

        for (y in bounds.top until bounds.bottom step stepSize) {
            for (x in bounds.left until bounds.right step stepSize) {
                if (x < 0 || x >= bitmap.width || y < 0 || y >= bitmap.height) continue
                val pixel = bitmap.getPixel(x, y)
                val coinType = classifyCoinPixel(pixel)
                if (coinType != null) {
                    // Check cluster — a real coin has consistent color in a small radius
                    val clusterScore = checkCluster(bitmap, x, y, coinType, 8)
                    if (clusterScore > 0.6f) {
                        val normX = (x - bounds.left).toFloat() / bounds.width * ShotCalculator.BOARD_SIZE
                        val normY = (y - bounds.top).toFloat() / bounds.height * ShotCalculator.BOARD_SIZE
                        // Avoid duplicates within radius
                        val isDuplicate = coins.any { existing ->
                            val dx = existing.position.x - normX
                            val dy = existing.position.y - normY
                            dx * dx + dy * dy < 900f // ~30 unit radius
                        }
                        if (!isDuplicate) {
                            coins.add(CoinDetection(
                                position = android.graphics.PointF(normX, normY),
                                type = coinType,
                                confidence = clusterScore
                            ))
                        }
                    }
                }
            }
        }
        return coins
    }

    private fun detectStriker(bitmap: Bitmap, bounds: Rect): android.graphics.PointF? {
        // Striker is usually in the bottom 25% of the board, larger and lighter colored
        val searchTop = bounds.top + (bounds.height * 0.7).toInt()
        val stepSize = maxOf(bounds.width / 50, 3)

        var bestX = 0
        var bestY = 0
        var bestScore = 0f

        for (y in searchTop until bounds.bottom step stepSize) {
            for (x in bounds.left until bounds.right step stepSize) {
                if (x < 0 || x >= bitmap.width || y < 0 || y >= bitmap.height) continue
                val pixel = bitmap.getPixel(x, y)
                if (isStrikerColor(pixel)) {
                    val score = checkCluster(bitmap, x, y, CoinType.STRIKER, 12)
                    if (score > bestScore) {
                        bestScore = score
                        bestX = x
                        bestY = y
                    }
                }
            }
        }

        if (bestScore > 0.5f) {
            val normX = (bestX - bounds.left).toFloat() / bounds.width * ShotCalculator.BOARD_SIZE
            val normY = (bestY - bounds.top).toFloat() / bounds.height * ShotCalculator.BOARD_SIZE
            return android.graphics.PointF(normX, normY)
        }
        return null
    }

    private fun detectPockets(bounds: Rect): List<android.graphics.PointF> {
        return ShotCalculator.POCKETS.toList()
    }

    private fun isBoardColor(pixel: Int): Boolean {
        val r = (pixel shr 16) and 0xFF
        val g = (pixel shr 8) and 0xFF
        val b = pixel and 0xFF
        val hsv = FloatArray(3)
        android.graphics.Color.RGBToHSV(r, g, b, hsv)
        // Board: brownish wood (H=15-55, S=20-80, V=25-75)
        return hsv[0] in 15f..55f && hsv[1] in 0.15f..0.85f && hsv[2] in 0.2f..0.75f
    }

    private fun classifyCoinPixel(pixel: Int): CoinType? {
        val r = (pixel shr 16) and 0xFF
        val g = (pixel shr 8) and 0xFF
        val b = pixel and 0xFF
        val hsv = FloatArray(3)
        android.graphics.Color.RGBToHSV(r, g, b, hsv)

        return when {
            // Black coins: very dark (V < 0.2)
            hsv[2] < 0.15f && hsv[1] < 0.3f -> CoinType.BLACK
            // White coins: very bright, low saturation
            hsv[2] > 0.85f && hsv[1] < 0.15f -> CoinType.WHITE
            // Queen: reddish/pinkish (H=340-20, high S)
            ((hsv[0] > 340f || hsv[0] < 20f) && hsv[1] > 0.5f && hsv[2] > 0.4f) -> CoinType.QUEEN
            else -> null
        }
    }

    private fun isStrikerColor(pixel: Int): Boolean {
        val r = (pixel shr 16) and 0xFF
        val g = (pixel shr 8) and 0xFF
        val b = pixel and 0xFF
        val hsv = FloatArray(3)
        android.graphics.Color.RGBToHSV(r, g, b, hsv)
        // Striker: bright, slightly warm (like a light wood or white disc)
        return hsv[2] > 0.7f && hsv[1] < 0.25f
    }

    private fun checkCluster(bitmap: Bitmap, cx: Int, cy: Int, type: CoinType, radius: Int): Float {
        var matches = 0
        var total = 0
        for (dy in -radius..radius step 3) {
            for (dx in -radius..radius step 3) {
                val x = cx + dx
                val y = cy + dy
                if (x < 0 || x >= bitmap.width || y < 0 || y >= bitmap.height) continue
                total++
                val p = bitmap.getPixel(x, y)
                val detected = classifyCoinPixel(p)
                if (detected == type || (type == CoinType.STRIKER && isStrikerColor(p))) {
                    matches++
                }
            }
        }
        return if (total > 0) matches.toFloat() / total else 0f
    }

    fun release() {
        virtualDisplay?.release()
        imageReader?.close()
        projection?.stop()
        captureThread?.quitSafely()
        virtualDisplay = null
        imageReader = null
        projection = null
    }
}
