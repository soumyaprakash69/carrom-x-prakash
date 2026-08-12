package com.carromtrainer

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var txtOverlayStatus: TextView
    private lateinit var txtNotifStatus: TextView
    private lateinit var txtLifetimeStats: TextView
    private lateinit var btnLaunch: Button
    private lateinit var btnOverlayPerm: Button
    private lateinit var btnNotifPerm: Button
    private lateinit var btnTheme: Button

    private lateinit var tracker: SessionTracker

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager.init(this)
        tracker = SessionTracker(this)
        buildUI()
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionStatus()
        refreshStats()
    }

    private fun buildUI() {
        val theme = ThemeManager.getTheme()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(theme.bgPrimary)
            setPadding(48, 64, 48, 48)
        }

        val title = TextView(this).apply {
            text = "CARROM TRAINER"
            textSize = 28f
            setTextColor(theme.accent)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setPadding(0, 0, 0, 8)
        }
        root.addView(title)

        val subtitle = TextView(this).apply {
            text = "Shot Calculator & Practice Tracker"
            textSize = 14f
            setTextColor(theme.textSecondary)
            setPadding(0, 0, 0, 40)
        }
        root.addView(subtitle)

        val permLabel = TextView(this).apply {
            text = "PERMISSIONS"
            textSize = 12f
            setTextColor(theme.textSecondary)
            setPadding(0, 0, 0, 12)
        }
        root.addView(permLabel)

        val overlayCard = makeCard(theme)
        txtOverlayStatus = TextView(this).apply {
            text = "Overlay: Checking..."
            textSize = 15f
            setTextColor(theme.textPrimary)
        }
        btnOverlayPerm = Button(this).apply {
            text = "GRANT"
            setTextColor(theme.bgPrimary)
            setBackgroundColor(theme.accent)
            setPadding(32, 8, 32, 8)
            setOnClickListener {
                val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
                startActivity(intent)
            }
        }
        val overlayRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(txtOverlayStatus, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(btnOverlayPerm)
        }
        overlayCard.addView(overlayRow)
        root.addView(overlayCard, marginParams(0, 0, 0, 12))

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val notifCard = makeCard(theme)
            txtNotifStatus = TextView(this).apply {
                text = "Notifications: Checking..."
                textSize = 15f
                setTextColor(theme.textPrimary)
            }
            btnNotifPerm = Button(this).apply {
                text = "GRANT"
                setTextColor(theme.bgPrimary)
                setBackgroundColor(theme.accent)
                setPadding(32, 8, 32, 8)
                setOnClickListener {
                    ActivityCompat.requestPermissions(this@MainActivity, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 200)
                }
            }
            val notifRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(txtNotifStatus, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(btnNotifPerm)
            }
            notifCard.addView(notifRow)
            root.addView(notifCard, marginParams(0, 0, 0, 12))
        } else {
            txtNotifStatus = TextView(this)
            btnNotifPerm = Button(this)
        }

        val divider = View(this).apply { setBackgroundColor(theme.bgCard) }
        root.addView(divider, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 2).apply { topMargin = 24; bottomMargin = 24 })

        val statsLabel = TextView(this).apply {
            text = "LIFETIME STATS"
            textSize = 12f
            setTextColor(theme.textSecondary)
            setPadding(0, 0, 0, 12)
        }
        root.addView(statsLabel)

        val statsCard = makeCard(theme)
        txtLifetimeStats = TextView(this).apply {
            text = "Loading..."
            textSize = 14f
            setTextColor(theme.textPrimary)
            setLineSpacing(8f, 1f)
        }
        statsCard.addView(txtLifetimeStats)
        root.addView(statsCard, marginParams(0, 0, 0, 32))

        btnLaunch = Button(this).apply {
            text = "▶  LAUNCH OVERLAY"
            textSize = 18f
            setTextColor(theme.bgPrimary)
            setBackgroundColor(theme.accent)
            setPadding(0, 28, 0, 28)
            setOnClickListener { launchOverlay() }
        }
        root.addView(btnLaunch, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = 16 })

        btnTheme = Button(this).apply {
            text = "◐  SWITCH THEME"
            textSize = 14f
            setTextColor(theme.textPrimary)
            setBackgroundColor(theme.bgCard)
            setPadding(0, 20, 0, 20)
            setOnClickListener {
                ThemeManager.cycleTheme()
                recreate()
            }
        }
        root.addView(btnTheme)

        val scroll = android.widget.ScrollView(this).apply { addView(root) }
        setContentView(scroll)

        window.statusBarColor = theme.bgPrimary
        window.navigationBarColor = theme.bgPrimary
    }

    private fun makeCard(theme: ThemeManager.Theme): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(theme.bgCard)
            setPadding(24, 20, 24, 20)
        }
    }

    private fun marginParams(l: Int, t: Int, r: Int, b: Int): LinearLayout.LayoutParams {
        return LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            setMargins(l, t, r, b)
        }
    }

    private fun refreshPermissionStatus() {
        val hasOverlay = Settings.canDrawOverlays(this)
        txtOverlayStatus.text = if (hasOverlay) "Overlay: ✓ Granted" else "Overlay: ✗ Required"
        txtOverlayStatus.setTextColor(if (hasOverlay) 0xFF00E676.toInt() else 0xFFFF5252.toInt())
        btnOverlayPerm.visibility = if (hasOverlay) android.view.View.GONE else android.view.View.VISIBLE

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val hasNotif = ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            txtNotifStatus.text = if (hasNotif) "Notifications: ✓ Granted" else "Notifications: ✗ Required"
            txtNotifStatus.setTextColor(if (hasNotif) 0xFF00E676.toInt() else 0xFFFF5252.toInt())
            btnNotifPerm.visibility = if (hasNotif) android.view.View.GONE else android.view.View.VISIBLE
        }

        btnLaunch.isEnabled = hasOverlay
        btnLaunch.alpha = if (hasOverlay) 1f else 0.4f
    }

    private fun refreshStats() {
        val stats = tracker.getLifetimeStats()
        val hours = stats.totalPlayTimeMs / 3_600_000
        val mins = (stats.totalPlayTimeMs % 3_600_000) / 60_000
        txtLifetimeStats.text = buildString {
            append("Sessions:  ${stats.totalSessions}\n")
            append("Total Shots:  ${stats.totalShots}\n")
            append("Total Pots:  ${stats.totalPots}\n")
            append("Accuracy:  ${"%.1f".format(stats.accuracy)}%\n")
            append("Best Streak:  ${stats.bestStreak}\n")
            append("Play Time:  ${hours}h ${mins}m")
        }
    }

    private fun launchOverlay() {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Grant overlay permission first", Toast.LENGTH_SHORT).show()
            return
        }
        val intent = Intent(this, OverlayService::class.java)
        startForegroundService(intent)
        Toast.makeText(this, "Overlay launched — open Carrom Pool", Toast.LENGTH_SHORT).show()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 200) refreshPermissionStatus()
    }
}
