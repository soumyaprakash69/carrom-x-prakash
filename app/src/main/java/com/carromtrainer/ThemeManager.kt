package com.carromtrainer

import android.content.Context
import android.content.SharedPreferences

object ThemeManager {

    private const val PREFS = "carrom_theme"
    private const val KEY_THEME = "active_theme"

    enum class Theme(
        val label: String,
        val bgPrimary: Int,
        val bgSurface: Int,
        val bgCard: Int,
        val accent: Int,
        val accentSecondary: Int,
        val textPrimary: Int,
        val textSecondary: Int,
        val overlayBg: Int,
        val boardColor: Int,
        val pocketColor: Int,
        val coinColor: Int,
        val strikerColor: Int,
        val pathColor: Int
    ) {
        DARK(
            label = "Dark",
            bgPrimary = 0xFF0A0A0F.toInt(),
            bgSurface = 0xFF14141F.toInt(),
            bgCard = 0xFF1C1C2E.toInt(),
            accent = 0xFF00E5FF.toInt(),
            accentSecondary = 0xFFE040FB.toInt(),
            textPrimary = 0xFFF0F0F5.toInt(),
            textSecondary = 0xFF8888AA.toInt(),
            overlayBg = 0xDD0A0A0F.toInt(),
            boardColor = 0xFF1A2B1A.toInt(),
            pocketColor = 0xFF2A2A2A.toInt(),
            coinColor = 0xFFFFD740.toInt(),
            strikerColor = 0xFF00E5FF.toInt(),
            pathColor = 0xFF00E676.toInt()
        ),
        NEON(
            label = "Neon",
            bgPrimary = 0xFF050510.toInt(),
            bgSurface = 0xFF0D0D20.toInt(),
            bgCard = 0xFF151530.toInt(),
            accent = 0xFF00FFAA.toInt(),
            accentSecondary = 0xFFFF0080.toInt(),
            textPrimary = 0xFFEEFFEE.toInt(),
            textSecondary = 0xFF66FFAA.toInt(),
            overlayBg = 0xDD050510.toInt(),
            boardColor = 0xFF0A1A0A.toInt(),
            pocketColor = 0xFF00FFAA.toInt(),
            coinColor = 0xFFFF0080.toInt(),
            strikerColor = 0xFF00FFAA.toInt(),
            pathColor = 0xFFFFFF00.toInt()
        ),
        MINIMAL(
            label = "Minimal",
            bgPrimary = 0xFF1A1A1A.toInt(),
            bgSurface = 0xFF222222.toInt(),
            bgCard = 0xFF2C2C2C.toInt(),
            accent = 0xFFFFFFFF.toInt(),
            accentSecondary = 0xFFAAAAAA.toInt(),
            textPrimary = 0xFFFFFFFF.toInt(),
            textSecondary = 0xFF999999.toInt(),
            overlayBg = 0xDD1A1A1A.toInt(),
            boardColor = 0xFF2A2A2A.toInt(),
            pocketColor = 0xFF444444.toInt(),
            coinColor = 0xFFCCCCCC.toInt(),
            strikerColor = 0xFFFFFFFF.toInt(),
            pathColor = 0xFF666666.toInt()
        )
    }

    private var prefs: SharedPreferences? = null
    private var currentTheme: Theme = Theme.DARK

    fun init(context: Context) {
        prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val saved = prefs?.getString(KEY_THEME, Theme.DARK.name) ?: Theme.DARK.name
        currentTheme = try { Theme.valueOf(saved) } catch (_: Exception) { Theme.DARK }
    }

    fun getTheme(): Theme = currentTheme

    fun setTheme(theme: Theme) {
        currentTheme = theme
        prefs?.edit()?.putString(KEY_THEME, theme.name)?.apply()
    }

    fun cycleTheme(): Theme {
        val values = Theme.values()
        val next = values[(currentTheme.ordinal + 1) % values.size]
        setTheme(next)
        return next
    }
}
