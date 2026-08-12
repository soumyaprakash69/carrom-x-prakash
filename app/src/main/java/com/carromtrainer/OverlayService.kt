package com.carromtrainer

import android.app.*
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.PointF
import android.os.*
import android.view.*
import android.widget.*
import androidx.core.app.NotificationCompat
import java.util.concurrent.*

class OverlayService : Service() {

    companion object {
        private const val CHAN_ID = "carrom_overlay"
        private const val NOTIF_ID = 1001
    }

    private lateinit var wm: WindowManager
    private lateinit var overlayView: View
    private lateinit var params: WindowManager.LayoutParams

    // Core views
    private lateinit var boardView: CarromBoardView
    private lateinit var txtShotInfo: TextView
    private lateinit var txtSessionStats: TextView
    private lateinit var txtAiRecommendation: TextView
    private lateinit var btnPrev: ImageButton
    private lateinit var btnNext: ImageButton
    private lateinit var btnPot: Button
    private lateinit var btnMiss: Button
    private lateinit var btnClear: Button
    private lateinit var btnTheme: Button
    private lateinit var btnClose: ImageButton
    private lateinit var btnCollapse: ImageButton
    private lateinit var btnScan: Button
    private lateinit var btnVoice: Button
    private lateinit var btnDrill: Button
    private lateinit var panelBody: LinearLayout
    private lateinit var headerBar: LinearLayout

    // Feature modules
    private lateinit var tracker: SessionTracker
    private lateinit var matchHistory: MatchHistory
    private lateinit var recommender: ShotRecommender
    private lateinit var voiceCallout: VoiceCallout
    private lateinit var screenAnalyzer: ScreenAnalyzer

    private var sessionId: Long = -1
    private var matchId: Long = -1
    private var currentStreak = 0
    private var expanded = true
    private var scanActive = false

    private val scanExecutor = Executors.newSingleThreadScheduledExecutor()
    private var scanFuture: ScheduledFuture<*>? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ThemeManager.init(this)

        // Initialize all modules
        tracker = SessionTracker(this)
        matchHistory = MatchHistory(this)
        recommender = ShotRecommender()
        voiceCallout = VoiceCallout(this)
        screenAnalyzer = ScreenAnalyzer(this)

        sessionId = tracker.startSession()
        matchId = matchHistory.startMatch()

        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        overlayView = LayoutInflater.from(this).inflate(R.layout.overlay_panel, null)
        bindViews()
        wireListeners()

        params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 20; y = 120
        }

        wm.addView(overlayView, params)
        makeDraggable()
        createNotificationChannel()
        startForeground(NOTIF_ID, buildNotification())
        boardView.applyTheme()
        updateSessionDisplay()
    }

    private fun bindViews() {
        boardView = overlayView.findViewById(R.id.board_view)
        txtShotInfo = overlayView.findViewById(R.id.txt_shot_info)
        txtSessionStats = overlayView.findViewById(R.id.txt_session_stats)
        txtAiRecommendation = overlayView.findViewById(R.id.txt_ai_recommendation)
        btnPrev = overlayView.findViewById(R.id.btn_prev_shot)
        btnNext = overlayView.findViewById(R.id.btn_next_shot)
        btnPot = overlayView.findViewById(R.id.btn_pot)
        btnMiss = overlayView.findViewById(R.id.btn_miss)
        btnClear = overlayView.findViewById(R.id.btn_clear)
        btnTheme = overlayView.findViewById(R.id.btn_theme)
        btnClose = overlayView.findViewById(R.id.btn_close)
        btnCollapse = overlayView.findViewById(R.id.btn_collapse)
        btnScan = overlayView.findViewById(R.id.btn_scan)
        btnVoice = overlayView.findViewById(R.id.btn_voice)
        btnDrill = overlayView.findViewById(R.id.btn_drill)
        panelBody = overlayView.findViewById(R.id.panel_body)
        headerBar = overlayView.findViewById(R.id.header_bar)
    }

    private fun wireListeners() {
        boardView.listener = object : CarromBoardView.OnPositionSetListener {
            override fun onStrikerSet(x: Float, y: Float) { haptic() }
            override fun onTargetSet(x: Float, y: Float) { haptic() }
            override fun onShotsCalculated(shots: List<ShotCalculator.ShotResult>) {
                updateShotInfo()
            }
        }

        btnPrev.setOnClickListener { boardView.selectPrevShot(); updateShotInfo(); haptic() }
        btnNext.setOnClickListener { boardView.selectNextShot(); updateShotInfo(); haptic() }

        btnPot.setOnClickListener {
            tracker.recordShot(sessionId, true)
            currentStreak++
            tracker.updateStreak(sessionId, currentStreak)
            val shot = boardView.getSelectedShot()
            matchHistory.logShot(
                matchId, true,
                pocketIndex = shot?.pocketIndex ?: -1,
                difficulty = shot?.difficulty?.label ?: "",
                angleDeg = shot?.angleDeg ?: 0f,
                force = shot?.force ?: 0f,
                bankShot = (shot?.bankCount ?: 0) > 0
            )
            updateSessionDisplay()
            haptic()
        }

        btnMiss.setOnClickListener {
            tracker.recordShot(sessionId, false)
            currentStreak = 0
            val shot = boardView.getSelectedShot()
            matchHistory.logShot(
                matchId, false,
                pocketIndex = shot?.pocketIndex ?: -1,
                difficulty = shot?.difficulty?.label ?: "",
                angleDeg = shot?.angleDeg ?: 0f,
                force = shot?.force ?: 0f,
                bankShot = (shot?.bankCount ?: 0) > 0
            )
            updateSessionDisplay()
            haptic()
        }

        btnClear.setOnClickListener {
            boardView.clearBoard()
            txtShotInfo.text = "Place striker, then target"
            txtAiRecommendation.text = ""
            haptic()
        }

        btnTheme.setOnClickListener {
            val t = ThemeManager.cycleTheme()
            boardView.applyTheme()
            applyOverlayTheme()
            Toast.makeText(this, "Theme: ${t.label}", Toast.LENGTH_SHORT).show()
            haptic()
        }

        btnScan.setOnClickListener {
            if (!ScreenAnalyzer.hasPermission()) {
                Toast.makeText(this, "Grant screen capture in main app first", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            if (scanActive) stopScreenScan() else startScreenScan()
            haptic()
        }

        btnVoice.setOnClickListener {
            voiceCallout.enabled = !voiceCallout.enabled
            btnVoice.text = if (voiceCallout.enabled) "🔊 ON" else "🔇 OFF"
            if (voiceCallout.enabled) {
                voiceCallout.speak("Voice callout enabled")
            }
            haptic()
        }

        btnDrill.setOnClickListener {
            loadRandomDrill()
            haptic()
        }

        btnClose.setOnClickListener {
            tracker.endSession(sessionId)
            matchHistory.endMatch(matchId, currentStreak)
            stopScreenScan()
            voiceCallout.release()
            screenAnalyzer.release()
            stopSelf()
        }

        btnCollapse.setOnClickListener {
            expanded = !expanded
            panelBody.visibility = if (expanded) View.VISIBLE else View.GONE
            btnCollapse.rotation = if (expanded) 0f else 180f
            haptic()
        }
    }

    // --- Screen Scan ---
    private fun startScreenScan() {
        if (!screenAnalyzer.initialize()) {
            Toast.makeText(this, "Screen capture failed", Toast.LENGTH_SHORT).show()
            return
        }
        scanActive = true
        btnScan.text = "■ STOP"
        btnScan.setBackgroundColor(0xFFFF5252.toInt())

        scanFuture = scanExecutor.scheduleWithFixedDelay({
            val frame = screenAnalyzer.captureFrame() ?: return@scheduleWithFixedDelay
            val state = screenAnalyzer.analyzeBoardState(frame)
            frame.recycle()

            if (state.confidence > 0.4f && state.strikerPos != null && state.coins.isNotEmpty()) {
                val recommendations = recommender.recommend(state.strikerPos, state.coins)

                mainHandler.post {
                    if (recommendations.isNotEmpty()) {
                        val best = recommendations.first()
                        txtAiRecommendation.text = "🤖 AI: ${best.reason}\nScore: ${best.score.toInt()}/100"
                        txtAiRecommendation.setTextColor(best.shot.difficulty.color)

                        voiceCallout.announceShot(best)
                    }
                }
            }
        }, 500, 2000, TimeUnit.MILLISECONDS)
    }

    private fun stopScreenScan() {
        scanFuture?.cancel(false)
        scanActive = false
        mainHandler.post {
            btnScan.text = "📷 SCAN"
            btnScan.setBackgroundColor(ThemeManager.getTheme().bgCard)
        }
    }

    // --- Drills ---
    private fun loadRandomDrill() {
        val drill = TrainingDrills.getRandomDrill()
        boardView.clearBoard()

        // Set the drill on the board via manual placement
        Toast.makeText(this, "Drill: ${drill.name}\n${drill.description}", Toast.LENGTH_LONG).show()

        txtAiRecommendation.text = "🎯 Drill: ${drill.name}\n${drill.description}\n${drill.difficulty.label} | ${drill.category.label}"
        txtAiRecommendation.setTextColor(when (drill.difficulty) {
            ShotCalculator.Difficulty.EASY -> 0xFF00E676.toInt()
            ShotCalculator.Difficulty.MEDIUM -> 0xFFFFAB00.toInt()
            ShotCalculator.Difficulty.HARD -> 0xFFFF5252.toInt()
            ShotCalculator.Difficulty.EXPERT -> 0xFFE040FB.toInt()
        })

        if (voiceCallout.enabled) {
            voiceCallout.speak("Training drill: ${drill.name}. ${drill.difficulty.label} difficulty.")
        }
    }

    // --- UI Updates ---
    private fun updateShotInfo() {
        val shot = boardView.getSelectedShot()
        if (shot == null) {
            txtShotInfo.text = "Place striker, then target"
            return
        }
        val idx = boardView.getSelectedIndex() + 1
        val total = boardView.getShotCount()
        txtShotInfo.text = "[$idx/$total] ${shot.pocketName}\n${shot.difficulty.label} | Force ${shot.force.toInt()}% | ${shot.angleDeg.toInt()}°${if (shot.bankCount > 0) " | Bank" else ""}"
        txtShotInfo.setTextColor(shot.difficulty.color)

        if (voiceCallout.enabled) {
            val rec = ShotRecommender.Recommendation(
                shot, 80f, "", ShotRecommender.RiskLevel.MEDIUM
            )
            voiceCallout.announceShot(rec)
        }
    }

    private fun updateSessionDisplay() {
        val (shots, pots) = tracker.getCurrentSessionStats(sessionId)
        val acc = if (shots > 0) (pots.toFloat() / shots * 100).toInt() else 0
        txtSessionStats.text = "Shots: $shots | Pots: $pots | Acc: $acc% | Streak: $currentStreak"
    }

    private fun applyOverlayTheme() {
        val t = ThemeManager.getTheme()
        overlayView.findViewById<LinearLayout>(R.id.overlay_root)?.setBackgroundColor(t.overlayBg)
        txtShotInfo.setTextColor(t.textPrimary)
        txtSessionStats.setTextColor(t.textSecondary)
    }

    private fun makeDraggable() {
        var initX = 0; var initY = 0; var touchX = 0f; var touchY = 0f
        headerBar.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initX = params.x; initY = params.y
                    touchX = event.rawX; touchY = event.rawY; true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = initX + (event.rawX - touchX).toInt()
                    params.y = initY + (event.rawY - touchY).toInt()
                    wm.updateViewLayout(overlayView, params); true
                }
                else -> false
            }
        }
    }

    private fun haptic() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            overlayView.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        } else {
            overlayView.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        }
    }

    private fun createNotificationChannel() {
        val chan = NotificationChannel(CHAN_ID, "Carrom Trainer Overlay", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Active overlay notification"
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(chan)
    }

    private fun buildNotification(): Notification {
        val pendingIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHAN_ID)
            .setContentTitle("Carrom Trainer Active")
            .setContentText("Overlay running — AI + Voice + Tracking")
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        try { wm.removeView(overlayView) } catch (_: Exception) {}
        scanExecutor.shutdown()
        voiceCallout.release()
        screenAnalyzer.release()
        super.onDestroy()
    }
}
