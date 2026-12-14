package com.raman.coverflix.ui

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Player buttons the viewer may hide (Customize panel, or Settings → Player). */
enum class PlayerButton(val label: String) {
    MINIMIZE("Exit full screen"), PIP("Picture in picture"), EXTERNAL("External player"), LOCK("Lock"),
    SEEK("Skip back / forward"), PREV_NEXT("Previous / next"),
    EPISODES("Episodes"), SOURCES("Sources"), AUDIO("Audio"), SUBTITLES("Subtitles"), SPEED("Speed"),
    ASPECT("Aspect"), SLEEP("Sleep timer"), DOWNLOAD("Download"), SKIP_INTRO("Intro skip")
}

/** The viewer's player choices (device-wide), edited in Settings → Player. */
object PlayerPrefs {
    private var sp: SharedPreferences? = null

    var speed by mutableStateOf(1f)
        private set
    /** 0 = fit, 1 = zoom, 2 = stretch. */
    var aspect by mutableStateOf(0)
        private set
    var subtitleSize by mutableStateOf(0.0533f)
        private set
    var seekSeconds by mutableStateOf(10)
        private set
    /** Length of the intro-skip button, 0 = hidden. */
    var skipSeconds by mutableStateOf(85)
        private set
    var hideAfterMs by mutableStateOf(3500)
        private set
    var pauseInfo by mutableStateOf(true)
        private set
    var autoNext by mutableStateOf(true)
        private set
    var swipeLevels by mutableStateOf(true)
        private set
    var swipeSeek by mutableStateOf(true)
        private set
    var doubleTapSeek by mutableStateOf(true)
        private set
    var holdSpeed by mutableStateOf(true)
        private set
    /** Episode browser as a panel on the right instead of a centred dialog. */
    var episodesSidePanel by mutableStateOf(false)
        private set

    /** Names of the hidden [PlayerButton]s. */
    var hidden by mutableStateOf(emptySet<String>())
        private set
    var buttonLabels by mutableStateOf(false)
        private set
    /** How dark the video gets behind the controls, 0..0.6. */
    var controlsDim by mutableStateOf(0.28f)
        private set

    /** Subtitle look. Colours are opaque ARGB; opacities and "amounts" are 0..1 unless noted. */
    var subColor by mutableStateOf(0xFFFFFFFF.toInt())
        private set
    var subTextAlpha by mutableStateOf(1f)
        private set
    var subBgColor by mutableStateOf(0xFF000000.toInt())
        private set
    var subBgAlpha by mutableStateOf(0f)
        private set
    /** Colour of the outline. */
    var subEdgeColor by mutableStateOf(0xFF000000.toInt())
        private set
    /** Built-in font (index into the list in SubtitleSettings); ignored while [subFontFile] is set. */
    var subFont by mutableStateOf(0)
        private set
    /** File name of an imported font (see [SubtitleFonts]); blank = use the built-in [subFont]. */
    var subFontFile by mutableStateOf("")
        private set
    /** Font weight, 100..900 (400 regular, 700 bold). */
    var subWeight by mutableStateOf(400)
        private set
    var subItalic by mutableStateOf(false)
        private set
    /** Extra space between letters, in em (-0.05..0.3). */
    var subLetterSpacing by mutableStateOf(0f)
        private set
    /** Line height as a multiple of the font's own (0.7..2). */
    var subLineSpacing by mutableStateOf(1f)
        private set
    /** 0 left, 1 centre, 2 right (alignment of the lines inside the subtitle). */
    var subAlign by mutableStateOf(1)
        private set
    /** Widest a subtitle may get before wrapping, as a fraction of the screen width. */
    var subMaxWidth by mutableStateOf(0.9f)
        private set
    /** Outline thickness 0..1 (0 = no outline) and its opacity. */
    var subOutlineWidth by mutableStateOf(0.4f)
        private set
    var subOutlineAlpha by mutableStateOf(1f)
        private set
    /** Shadow: colour, intensity (opacity, 0 = off), offsets -1..1 and blur 0..1. */
    var subShadowColor by mutableStateOf(0xFF000000.toInt())
        private set
    var subShadowAlpha by mutableStateOf(0f)
        private set
    var subShadowX by mutableStateOf(0.4f)
        private set
    var subShadowY by mutableStateOf(0.4f)
        private set
    var subShadowBlur by mutableStateOf(0.3f)
        private set
    /** 0 = a box behind each line, 1 = one box behind the whole subtitle. */
    var subBgMode by mutableStateOf(0)
        private set
    /** Corner rounding of the background, 0..1. */
    var subBgRadius by mutableStateOf(0.25f)
        private set
    /** Distance of the subtitles from the bottom edge, as a fraction of the video height (0..0.9). */
    var subPos by mutableStateOf(0.08f)
        private set
    /** Sideways shift from the centre, as a fraction of the width (-0.4..0.4). */
    var subHPos by mutableStateOf(0f)
        private set
    /** Let typeset / positioned lines of ASS, SSA and WebVTT files stay where the file puts them. */
    var subFilePos by mutableStateOf(false)
        private set
    /** Keep the colours and text styles (italic, underline…) a subtitle file carries. */
    var subFileStyle by mutableStateOf(false)
        private set
    /** Shrink into a floating window when the app is left while a video plays. */
    var autoPip by mutableStateOf(true)
        private set

    /** Package of the video app the external-player button opens straight away; blank = ask each time. */
    var externalPlayer by mutableStateOf("")
        private set

    fun init(c: Context) {
        val p = c.applicationContext.getSharedPreferences("coverflix_player", Context.MODE_PRIVATE)
        sp = p
        speed = p.getFloat("speed", 1f)
        aspect = p.getInt("aspect", 0)
        subtitleSize = p.getFloat("sub_size", 0.0533f)
        seekSeconds = p.getInt("seek", 10)
        skipSeconds = p.getInt("skip", 85)
        hideAfterMs = p.getInt("hide", 3500)
        pauseInfo = p.getBoolean("pause_info", true)
        autoNext = p.getBoolean("auto_next", true)
        swipeLevels = p.getBoolean("swipe_levels", true)
        swipeSeek = p.getBoolean("swipe_seek", true)
        doubleTapSeek = p.getBoolean("double_tap", true)
        holdSpeed = p.getBoolean("hold_speed", true)
        episodesSidePanel = p.getBoolean("episodes_side", false)
        externalPlayer = p.getString("external_player", "") ?: ""
        subColor = p.getInt("sub_color", 0xFFFFFFFF.toInt())
        subBgColor = p.getInt("sub_bg_color", 0xFF000000.toInt())
        // The old None / Soft / Solid choice carries over as an opacity.
        subBgAlpha = p.getFloat("sub_bg_alpha", when (p.getInt("sub_bg", 0)) { 1 -> 0.6f; 2 -> 1f; else -> 0f })
        subTextAlpha = p.getFloat("sub_text_alpha", 1f)
        subEdgeColor = p.getInt("sub_edge_color", 0xFF000000.toInt())
        subFont = p.getInt("sub_font", 0)
        subFontFile = p.getString("sub_font_file", "") ?: ""
        // A font file that was deleted (or lost with the app data) falls back to the built-in one.
        SubtitleFonts.refresh(c)
        if (subFontFile.isNotBlank() && subFontFile !in SubtitleFonts.files) subFontFile = ""
        hidden = p.getStringSet("hidden_buttons", null)?.toSet() ?: emptySet()
        buttonLabels = p.getBoolean("button_labels", false)
        controlsDim = p.getFloat("controls_dim", 0.28f)
        subPos = p.getFloat("sub_pos", 0.08f).coerceIn(0f, 0.9f)
        // Older versions had Regular / Bold and None / Outline / Shadow / Raised: carry those over.
        subWeight = p.getInt("sub_weight", if (p.getBoolean("sub_bold", false)) 700 else 400)
        subItalic = p.getBoolean("sub_italic", false)
        subLetterSpacing = p.getFloat("sub_letter", 0f)
        subLineSpacing = p.getFloat("sub_line", 1f)
        subAlign = p.getInt("sub_align", 1)
        subMaxWidth = p.getFloat("sub_max_w", 0.9f)
        val legacyEdge = p.getInt("sub_edge", 1)
        subOutlineWidth = p.getFloat("sub_outline_w", if (legacyEdge == 1) 0.4f else 0f)
        subOutlineAlpha = p.getFloat("sub_outline_a", 1f)
        subShadowColor = p.getInt("sub_shadow_color", 0xFF000000.toInt())
        subShadowAlpha = p.getFloat("sub_shadow_a", if (legacyEdge == 2 || legacyEdge == 3) 0.8f else 0f)
        subShadowX = p.getFloat("sub_shadow_x", if (legacyEdge == 3) -0.3f else 0.4f)
        subShadowY = p.getFloat("sub_shadow_y", if (legacyEdge == 3) -0.3f else 0.4f)
        subShadowBlur = p.getFloat("sub_shadow_blur", if (legacyEdge == 3) 0f else 0.3f)
        subBgMode = p.getInt("sub_bg_mode", 0)
        subBgRadius = p.getFloat("sub_bg_radius", 0.25f)
        subHPos = p.getFloat("sub_hpos", 0f)
        subFilePos = p.getBoolean("sub_file_pos", false)
        subFileStyle = p.getBoolean("sub_file_style", false)
        autoPip = p.getBoolean("auto_pip", true)
    }

    private fun save(block: SharedPreferences.Editor.() -> Unit) {
        sp?.edit()?.apply(block)?.apply()
    }

    fun updateSpeed(v: Float) { speed = v; save { putFloat("speed", v) } }
    fun updateAspect(v: Int) { aspect = v; save { putInt("aspect", v) } }
    fun updateSubtitleSize(v: Float) { subtitleSize = v; save { putFloat("sub_size", v) } }
    fun updateSeekSeconds(v: Int) { seekSeconds = v; save { putInt("seek", v) } }
    fun updateSkipSeconds(v: Int) { skipSeconds = v; save { putInt("skip", v) } }
    fun updateHideAfter(v: Int) { hideAfterMs = v; save { putInt("hide", v) } }
    fun updatePauseInfo(v: Boolean) { pauseInfo = v; save { putBoolean("pause_info", v) } }
    fun updateAutoNext(v: Boolean) { autoNext = v; save { putBoolean("auto_next", v) } }
    fun updateSwipeLevels(v: Boolean) { swipeLevels = v; save { putBoolean("swipe_levels", v) } }
    fun updateSwipeSeek(v: Boolean) { swipeSeek = v; save { putBoolean("swipe_seek", v) } }
    fun updateDoubleTapSeek(v: Boolean) { doubleTapSeek = v; save { putBoolean("double_tap", v) } }
    fun updateHoldSpeed(v: Boolean) { holdSpeed = v; save { putBoolean("hold_speed", v) } }
    fun updateExternalPlayer(v: String) { externalPlayer = v; save { putString("external_player", v) } }
    fun updateEpisodesSidePanel(v: Boolean) { episodesSidePanel = v; save { putBoolean("episodes_side", v) } }
    fun updateSubColor(v: Int) { subColor = v; save { putInt("sub_color", v) } }
    fun updateSubBgColor(v: Int) { subBgColor = v; save { putInt("sub_bg_color", v) } }
    fun updateSubBgAlpha(v: Float) { subBgAlpha = v; save { putFloat("sub_bg_alpha", v) } }
    fun updateSubTextAlpha(v: Float) { subTextAlpha = v; save { putFloat("sub_text_alpha", v) } }
    fun updateSubEdgeColor(v: Int) { subEdgeColor = v; save { putInt("sub_edge_color", v) } }
    fun updateSubFont(v: Int) { subFont = v; save { putInt("sub_font", v) } }
    fun shows(b: PlayerButton) = b.name !in hidden
    fun setShown(b: PlayerButton, shown: Boolean) {
        hidden = if (shown) hidden - b.name else hidden + b.name
        val copy = HashSet(hidden)
        save { putStringSet("hidden_buttons", copy) }
    }
    fun updateButtonLabels(v: Boolean) { buttonLabels = v; save { putBoolean("button_labels", v) } }
    fun updateControlsDim(v: Float) { controlsDim = v; save { putFloat("controls_dim", v) } }
    fun resetControls() {
        hidden.toList().forEach { setShown(PlayerButton.valueOf(it), true) }
        updateButtonLabels(false); updateControlsDim(0.28f)
    }
    fun updateSubFontFile(v: String) { subFontFile = v; save { putString("sub_font_file", v) } }
    fun updateSubWeight(v: Int) { subWeight = v; save { putInt("sub_weight", v) } }
    fun updateSubItalic(v: Boolean) { subItalic = v; save { putBoolean("sub_italic", v) } }
    fun updateSubLetterSpacing(v: Float) { subLetterSpacing = v; save { putFloat("sub_letter", v) } }
    fun updateSubLineSpacing(v: Float) { subLineSpacing = v; save { putFloat("sub_line", v) } }
    fun updateSubAlign(v: Int) { subAlign = v; save { putInt("sub_align", v) } }
    fun updateSubMaxWidth(v: Float) { subMaxWidth = v; save { putFloat("sub_max_w", v) } }
    fun updateSubOutlineWidth(v: Float) { subOutlineWidth = v; save { putFloat("sub_outline_w", v) } }
    fun updateSubOutlineAlpha(v: Float) { subOutlineAlpha = v; save { putFloat("sub_outline_a", v) } }
    fun updateSubShadowColor(v: Int) { subShadowColor = v; save { putInt("sub_shadow_color", v) } }
    fun updateSubShadowAlpha(v: Float) { subShadowAlpha = v; save { putFloat("sub_shadow_a", v) } }
    fun updateSubShadowX(v: Float) { subShadowX = v; save { putFloat("sub_shadow_x", v) } }
    fun updateSubShadowY(v: Float) { subShadowY = v; save { putFloat("sub_shadow_y", v) } }
    fun updateSubShadowBlur(v: Float) { subShadowBlur = v; save { putFloat("sub_shadow_blur", v) } }
    fun updateSubBgMode(v: Int) { subBgMode = v; save { putInt("sub_bg_mode", v) } }
    fun updateSubBgRadius(v: Float) { subBgRadius = v; save { putFloat("sub_bg_radius", v) } }
    fun updateSubPos(v: Float) { subPos = v; save { putFloat("sub_pos", v) } }
    fun updateSubHPos(v: Float) { subHPos = v; save { putFloat("sub_hpos", v) } }
    fun updateSubFilePos(v: Boolean) { subFilePos = v; save { putBoolean("sub_file_pos", v) } }
    fun updateSubFileStyle(v: Boolean) { subFileStyle = v; save { putBoolean("sub_file_style", v) } }

    /** One-tap looks for the edge: 0 none, 1 outline, 2 shadow, 3 raised, 4 outline + shadow. */
    fun applyEdgePreset(kind: Int) {
        fun shadow(alpha: Float, x: Float, y: Float, blur: Float) {
            updateSubShadowAlpha(alpha); updateSubShadowX(x); updateSubShadowY(y); updateSubShadowBlur(blur)
        }
        when (kind) {
            0 -> { updateSubOutlineWidth(0f); updateSubShadowAlpha(0f) }
            1 -> { updateSubOutlineWidth(0.4f); updateSubShadowAlpha(0f) }
            2 -> { updateSubOutlineWidth(0f); shadow(0.8f, 0.4f, 0.4f, 0.3f) }
            3 -> { updateSubOutlineWidth(0f); shadow(0.8f, -0.3f, -0.3f, 0f) }
            else -> { updateSubOutlineWidth(0.4f); shadow(0.7f, 0.5f, 0.5f, 0.4f) }
        }
        updateSubOutlineAlpha(1f)
    }
    fun updateAutoPip(v: Boolean) { autoPip = v; save { putBoolean("auto_pip", v) } }
    fun resetSubtitleStyle() {
        updateSubColor(0xFFFFFFFF.toInt()); updateSubTextAlpha(1f)
        updateSubFont(0); updateSubFontFile(""); updateSubWeight(400); updateSubItalic(false)
        updateSubtitleSize(0.0533f); updateSubLetterSpacing(0f); updateSubLineSpacing(1f)
        updateSubAlign(1); updateSubMaxWidth(0.9f)
        updateSubEdgeColor(0xFF000000.toInt()); updateSubOutlineWidth(0.4f); updateSubOutlineAlpha(1f)
        updateSubShadowColor(0xFF000000.toInt()); updateSubShadowAlpha(0f)
        updateSubShadowX(0.4f); updateSubShadowY(0.4f); updateSubShadowBlur(0.3f)
        updateSubBgColor(0xFF000000.toInt()); updateSubBgAlpha(0f); updateSubBgMode(0); updateSubBgRadius(0.25f)
        updateSubPos(0.08f); updateSubHPos(0f)
        updateSubFilePos(false); updateSubFileStyle(false)
    }
}