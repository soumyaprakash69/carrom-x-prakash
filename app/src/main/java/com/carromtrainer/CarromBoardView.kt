package com.carromtrainer

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View

class CarromBoardView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyle: Int = 0
) : View(context, attrs, defStyle) {

    interface OnPositionSetListener {
        fun onStrikerSet(x: Float, y: Float)
        fun onTargetSet(x: Float, y: Float)
        fun onShotsCalculated(shots: List<ShotCalculator.ShotResult>)
    }

    var listener: OnPositionSetListener? = null

    private val calculator = ShotCalculator()
    private var strikerPos: PointF? = null
    private var targetPos: PointF? = null
    private var shotResults: List<ShotCalculator.ShotResult> = emptyList()
    private var selectedShotIdx = 0
    private var placingStriker = true

    private val boardPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3f }
    private val pocketPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val coinPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strikerPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pathPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2.5f; pathEffect = DashPathEffect(floatArrayOf(12f, 6f), 0f) }
    private val ghostPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 28f; typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 22f; textAlign = Paint.Align.CENTER }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 0.5f }
    private val innerCirclePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.5f }

    private var boardRect = RectF()
    private var scale = 1f
    private var offsetX = 0f
    private var offsetY = 0f

    fun applyTheme() {
        val t = ThemeManager.getTheme()
        boardPaint.color = t.boardColor
        borderPaint.color = t.accent
        pocketPaint.color = t.pocketColor
        coinPaint.color = t.coinColor
        strikerPaint.color = t.strikerColor
        pathPaint.color = t.pathColor
        ghostPaint.color = (t.pathColor and 0x00FFFFFF) or 0x66000000
        textPaint.color = t.textPrimary
        labelPaint.color = t.textSecondary
        gridPaint.color = (t.textSecondary and 0x00FFFFFF) or 0x22000000
        innerCirclePaint.color = (t.accent and 0x00FFFFFF) or 0x44000000
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val padding = 24f
        val available = minOf(w.toFloat(), h.toFloat()) - padding * 2
        scale = available / ShotCalculator.BOARD_SIZE
        offsetX = (w - available) / 2f
        offsetY = (h - available) / 2f
        boardRect = RectF(offsetX, offsetY, offsetX + available, offsetY + available)
    }

    private fun boardToScreen(bx: Float, by: Float): PointF =
        PointF(offsetX + bx * scale, offsetY + by * scale)

    private fun screenToBoard(sx: Float, sy: Float): PointF =
        PointF((sx - offsetX) / scale, (sy - offsetY) / scale)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(ThemeManager.getTheme().bgSurface)
        drawBoard(canvas)
        drawTrajectory(canvas)
        drawCoins(canvas)
        drawLabels(canvas)
    }

    private fun drawBoard(canvas: Canvas) {
        canvas.drawRoundRect(boardRect, 8f, 8f, boardPaint)
        canvas.drawRoundRect(boardRect, 8f, 8f, borderPaint)

        val cx = boardRect.centerX()
        val cy = boardRect.centerY()
        val innerR = ShotCalculator.BOARD_SIZE * 0.085f * scale
        canvas.drawCircle(cx, cy, innerR, innerCirclePaint)
        canvas.drawCircle(cx, cy, innerR * 2.2f, innerCirclePaint)

        for (i in 1..3) {
            val y = offsetY + (ShotCalculator.BOARD_SIZE * i / 4f) * scale
            canvas.drawLine(boardRect.left, y, boardRect.right, y, gridPaint)
            val x = offsetX + (ShotCalculator.BOARD_SIZE * i / 4f) * scale
            canvas.drawLine(x, boardRect.top, x, boardRect.bottom, gridPaint)
        }

        for (pocket in ShotCalculator.POCKETS) {
            val sp = boardToScreen(pocket.x, pocket.y)
            canvas.drawCircle(sp.x, sp.y, ShotCalculator.POCKET_RADIUS * scale, pocketPaint)
        }
    }

    private fun drawCoins(canvas: Canvas) {
        targetPos?.let {
            val sp = boardToScreen(it.x, it.y)
            coinPaint.color = ThemeManager.getTheme().coinColor
            canvas.drawCircle(sp.x, sp.y, ShotCalculator.COIN_RADIUS * scale, coinPaint)
            textPaint.textSize = ShotCalculator.COIN_RADIUS * scale * 0.9f
            textPaint.color = 0xFF000000.toInt()
            canvas.drawText("T", sp.x, sp.y + textPaint.textSize * 0.35f, textPaint)
        }

        strikerPos?.let {
            val sp = boardToScreen(it.x, it.y)
            strikerPaint.color = ThemeManager.getTheme().strikerColor
            canvas.drawCircle(sp.x, sp.y, ShotCalculator.STRIKER_RADIUS * scale, strikerPaint)
            textPaint.textSize = ShotCalculator.STRIKER_RADIUS * scale * 0.8f
            textPaint.color = 0xFF000000.toInt()
            canvas.drawText("S", sp.x, sp.y + textPaint.textSize * 0.35f, textPaint)
        }
    }

    private fun drawTrajectory(canvas: Canvas) {
        if (shotResults.isEmpty() || selectedShotIdx >= shotResults.size) return
        val shot = shotResults[selectedShotIdx]
        pathPaint.color = shot.difficulty.color

        val path = shot.path
        if (path.size < 2) return

        for (i in 0 until path.size - 1) {
            val a = boardToScreen(path[i].x, path[i].y)
            val b = boardToScreen(path[i + 1].x, path[i + 1].y)
            canvas.drawLine(a.x, a.y, b.x, b.y, pathPaint)
        }

        if (path.size >= 2) {
            val ghost = boardToScreen(path[1].x, path[1].y)
            ghostPaint.color = (shot.difficulty.color and 0x00FFFFFF) or 0x44000000
            canvas.drawCircle(ghost.x, ghost.y, ShotCalculator.STRIKER_RADIUS * scale, ghostPaint)
        }
    }

    private fun drawLabels(canvas: Canvas) {
        labelPaint.color = ThemeManager.getTheme().textSecondary
        labelPaint.textSize = 20f
        val msg = if (placingStriker) "Tap to place STRIKER" else "Tap to place TARGET"
        canvas.drawText(msg, boardRect.centerX(), boardRect.bottom + 30f, labelPaint)

        if (shotResults.isNotEmpty() && selectedShotIdx < shotResults.size) {
            val shot = shotResults[selectedShotIdx]
            labelPaint.color = shot.difficulty.color
            labelPaint.textSize = 22f
            val info = "${shot.pocketName} | ${shot.difficulty.label} | Force: ${shot.force.toInt()}% | Angle: ${shot.angleDeg.toInt()}°"
            canvas.drawText(info, boardRect.centerX(), boardRect.top - 12f, labelPaint)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_DOWN) {
            val bp = screenToBoard(event.x, event.y)
            if (bp.x < 0 || bp.x > ShotCalculator.BOARD_SIZE || bp.y < 0 || bp.y > ShotCalculator.BOARD_SIZE) return true

            if (placingStriker) {
                strikerPos = bp
                listener?.onStrikerSet(bp.x, bp.y)
                placingStriker = false
            } else {
                targetPos = bp
                listener?.onTargetSet(bp.x, bp.y)
                recalculate()
                placingStriker = true
            }
            invalidate()
            return true
        }
        return super.onTouchEvent(event)
    }

    private fun recalculate() {
        val s = strikerPos ?: return
        val t = targetPos ?: return
        shotResults = calculator.analyzeAllShots(s, t)
        selectedShotIdx = 0
        listener?.onShotsCalculated(shotResults)
    }

    fun selectNextShot() {
        if (shotResults.isEmpty()) return
        selectedShotIdx = (selectedShotIdx + 1) % shotResults.size
        invalidate()
    }

    fun selectPrevShot() {
        if (shotResults.isEmpty()) return
        selectedShotIdx = if (selectedShotIdx <= 0) shotResults.size - 1 else selectedShotIdx - 1
        invalidate()
    }

    fun getSelectedShot(): ShotCalculator.ShotResult? =
        if (shotResults.isNotEmpty() && selectedShotIdx < shotResults.size) shotResults[selectedShotIdx] else null

    fun clearBoard() {
        strikerPos = null
        targetPos = null
        shotResults = emptyList()
        selectedShotIdx = 0
        placingStriker = true
        invalidate()
    }

    fun getShotCount(): Int = shotResults.size
    fun getSelectedIndex(): Int = selectedShotIdx
}
