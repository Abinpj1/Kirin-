package com.raman.coverflix.ui

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

/** Bottom navigation customization . */
enum class NavLabelMode(val label: String) { SELECTED("Selected"), ALWAYS("Always"), HIDDEN("Hidden") }
enum class NavIndicatorShape(val label: String) { PILL("Pill"), SQUIRCLE("Rounded") }
enum class NavSize(val label: String, val tabDp: Int) { COMPACT("Compact", 42), REGULAR("Regular", 48), LARGE("Large", 56) }

/**
 * Every user-controlled look-and-feel setting, backed by SharedPreferences and exposed as Compose state,
 * so any composable that reads a value recomposes the moment the setting changes.
 */
object FlixUiPrefs {
    private const val PREFS = "coverflix_ui_prefs_v1"
    private var sp: SharedPreferences? = null

    var themeChoice by mutableStateOf(ThemeChoice.AMOLED)
        private set
    var systemAmoled by mutableStateOf(false)
        private set
    var dynamicColor by mutableStateOf(false)
        private set
    var seedArgb by mutableStateOf(DefaultSeedColor.toArgb())
        private set
    val seed: Color get() = Color(seedArgb)

    var appFont by mutableStateOf(AppFont.COVERFLIX_SANS)
        private set
    var fontScale by mutableFloatStateOf(1f)
        private set

    var showRatingBadge by mutableStateOf(true)
        private set
    var showTags by mutableStateOf(true)
        private set
    var compactPosters by mutableStateOf(false)
        private set
    var heroAutoPlay by mutableStateOf(true)
        private set

    var floatingNav by mutableStateOf(true)
        private set
    var navHideOnScroll by mutableStateOf(true)
        private set
    var navLabelMode by mutableStateOf(NavLabelMode.SELECTED)
        private set
    var navIndicatorShape by mutableStateOf(NavIndicatorShape.PILL)
        private set
    var navSize by mutableStateOf(NavSize.REGULAR)
        private set

    fun init(context: Context) {
        if (sp != null) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        sp = p
        themeChoice = ThemeChoice.fromName(p.getString("theme_mode", null)) // AMOLED until the viewer picks Dark
        systemAmoled = p.getBoolean("system_amoled", false)
        dynamicColor = false // Material You was removed: the accent colour is the only colour setting
        seedArgb = p.getInt("seed", DefaultSeedColor.toArgb()).let { if (intArrayOf(0xFFFF5C57.toInt(), 0xFFFF555B.toInt(), 0xFF0B6BCB.toInt(), 0xFF00897B.toInt(), 0xFF2E7D32.toInt(), 0xFFF2A900.toInt(), 0xFFE8590C.toInt(), 0xFFC2185B.toInt(), 0xFF5C6F7B.toInt(), 0xFFFF6B5E.toInt(), 0xFFA3E635.toInt(), 0xFFFF8C3B.toInt()).contains(it)) DefaultSeedColor.toArgb() else it }
        appFont = if (p.getBoolean("font_cfs_migrated", false)) AppFont.fromName(p.getString("app_font", null))
        else AppFont.COVERFLIX_SANS.also { p.edit().putBoolean("font_cfs_migrated", true).putString("app_font", it.name).apply() }
        fontScale = p.getFloat("font_scale", 1f).coerceIn(0.8f, 1.3f)
        showRatingBadge = p.getBoolean("rating_badge", true)
        showTags = p.getBoolean("tags", true)
        compactPosters = p.getBoolean("compact_posters", false)
        heroAutoPlay = p.getBoolean("hero_autoplay", true)
        floatingNav = p.getBoolean("floating_nav", true)
        navHideOnScroll = p.getBoolean("nav_hide_scroll", true)
        navLabelMode = NavLabelMode.entries.firstOrNull { it.name == p.getString("nav_labels", null) } ?: NavLabelMode.SELECTED
        navIndicatorShape = NavIndicatorShape.entries.firstOrNull { it.name == p.getString("nav_shape", null) } ?: NavIndicatorShape.PILL
        navSize = NavSize.entries.firstOrNull { it.name == p.getString("nav_size", null) } ?: NavSize.REGULAR
    }

    private fun edit(block: SharedPreferences.Editor.() -> Unit) { sp?.edit()?.apply(block)?.apply() }

    fun updateSystemAmoled(v: Boolean) { systemAmoled = v; edit { putBoolean("system_amoled", v) } }
    fun updateThemeChoice(v: ThemeChoice) { themeChoice = v; edit { putString("theme_mode", v.name) } }
    fun setAccent(c: Color) {
        seedArgb = c.toArgb()
        edit { putInt("seed", c.toArgb()) }
    }
    fun updateAppFont(v: AppFont) { appFont = v; edit { putString("app_font", v.name) } }
    fun updateFontScale(v: Float) { fontScale = v.coerceIn(0.8f, 1.3f); edit { putFloat("font_scale", fontScale) } }
    fun updateShowRatingBadge(v: Boolean) { showRatingBadge = v; edit { putBoolean("rating_badge", v) } }
    fun updateShowTags(v: Boolean) { showTags = v; edit { putBoolean("tags", v) } }
    fun updateCompactPosters(v: Boolean) { compactPosters = v; edit { putBoolean("compact_posters", v) } }
    fun updateHeroAutoPlay(v: Boolean) { heroAutoPlay = v; edit { putBoolean("hero_autoplay", v) } }
    fun updateFloatingNav(v: Boolean) { floatingNav = v; edit { putBoolean("floating_nav", v) } }
    fun updateNavHideOnScroll(v: Boolean) { navHideOnScroll = v; edit { putBoolean("nav_hide_scroll", v) } }
    fun updateNavLabelMode(v: NavLabelMode) { navLabelMode = v; edit { putString("nav_labels", v.name) } }
    fun updateNavIndicatorShape(v: NavIndicatorShape) { navIndicatorShape = v; edit { putString("nav_shape", v.name) } }
    fun updateNavSize(v: NavSize) { navSize = v; edit { putString("nav_size", v.name) } }

    fun resetNav() {
        updateFloatingNav(true); updateNavHideOnScroll(true); updateNavLabelMode(NavLabelMode.SELECTED)
        updateNavIndicatorShape(NavIndicatorShape.PILL); updateNavSize(NavSize.REGULAR)
    }
}

/**
 * Motion tokens. Reikai always uses the smooth, springy premium motion; there is no setting for it.
 */
object FlixMotion {
    const val isSmooth: Boolean = true
    val Standard = CubicBezierEasing(0.2f, 0f, 0f, 1f)
    /** Page open: quick start, long soft landing. */
    val Enter = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    /** Page close. */
    val Exit = CubicBezierEasing(0.3f, 0f, 0.2f, 1f)
    fun ms(smooth: Int): Int = smooth
    fun <T> tweenFor(smoothMs: Int = 300): TweenSpec<T> = tween(ms(smoothMs), easing = Standard)
}

/** Drop-in replacement for `spring(damping, stiffness)`: the app's bouncy premium spring. */
fun <T> flixSpring(damping: Float, stiffness: Float): SpringSpec<T> = spring(damping, stiffness)