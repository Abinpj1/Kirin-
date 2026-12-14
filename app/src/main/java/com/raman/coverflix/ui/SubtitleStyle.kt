package com.raman.coverflix.ui

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.res.ResourcesCompat
import com.raman.coverflix.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The whole subtitle look as one comparable value. The renderer ([SubtitleOverlayView]) redraws only when it changes.
 * Sizes are relative (to the video height / the font size) so the same look works on a phone, a TV and in the mini player.
 */
data class SubStyle(
    /** Font size as a fraction of the video height. */
    val size: Float = 0.0533f,
    val color: Int = 0xFFFFFFFF.toInt(),
    val textAlpha: Float = 1f,
    /** "builtin:<n>" or "file:<name>", see [SubtitleFonts.typeface]. */
    val fontKey: String = "builtin:0",
    val weight: Int = 400,
    val italic: Boolean = false,
    /** In em. */
    val letterSpacing: Float = 0f,
    /** Multiplier of the normal line height. */
    val lineSpacing: Float = 1f,
    /** 0 left, 1 centre, 2 right. */
    val align: Int = 1,
    /** Widest a subtitle gets, as a fraction of the width. */
    val maxWidth: Float = 0.9f,
    val outlineWidth: Float = 0.4f,
    val outlineColor: Int = 0xFF000000.toInt(),
    val outlineAlpha: Float = 1f,
    val shadowColor: Int = 0xFF000000.toInt(),
    val shadowAlpha: Float = 0f,
    val shadowX: Float = 0.4f,
    val shadowY: Float = 0.4f,
    val shadowBlur: Float = 0.3f,
    val bgColor: Int = 0xFF000000.toInt(),
    val bgAlpha: Float = 0f,
    /** 0 = a box per line, 1 = one box. */
    val bgMode: Int = 0,
    val bgRadius: Float = 0.25f,
    /** Height of the subtitle's bottom edge above the bottom of the screen, fraction of the height. */
    val bottom: Float = DEFAULT_BOTTOM,
    /** Shift from the centre, fraction of the width. */
    val hPos: Float = 0f,
    /** Positioned / typeset lines of the subtitle file keep the file's placement. */
    val filePos: Boolean = false,
    /** Keep the colours and text styles from the subtitle file. */
    val fileStyle: Boolean = false
) {
    companion object { const val DEFAULT_BOTTOM = 0.08f }
}

/** Reads every subtitle preference. Call it where Compose can observe the reads (a composable or an AndroidView update). */
internal fun PlayerPrefs.subStyle(): SubStyle = SubStyle(
    size = subtitleSize, color = subColor, textAlpha = subTextAlpha,
    fontKey = if (subFontFile.isNotBlank()) "file:$subFontFile" else "builtin:$subFont",
    weight = subWeight, italic = subItalic, letterSpacing = subLetterSpacing, lineSpacing = subLineSpacing,
    align = subAlign, maxWidth = subMaxWidth,
    outlineWidth = subOutlineWidth, outlineColor = subEdgeColor, outlineAlpha = subOutlineAlpha,
    shadowColor = subShadowColor, shadowAlpha = subShadowAlpha, shadowX = subShadowX, shadowY = subShadowY, shadowBlur = subShadowBlur,
    bgColor = subBgColor, bgAlpha = subBgAlpha, bgMode = subBgMode, bgRadius = subBgRadius,
    bottom = subPos, hPos = subHPos, filePos = subFilePos, fileStyle = subFileStyle
)

/**
 * Fonts for the subtitles: a few built in, plus any .ttf / .otf / .ttc the viewer imports.
 * Imported files are copied into the app's private storage, so they keep working if the original is moved or deleted.
 */
object SubtitleFonts {
    private const val MAX_BYTES = 40L * 1024 * 1024
    private val cache = HashMap<String, Typeface>()

    /** File names of the imported fonts, A to Z. */
    var files by mutableStateOf(emptyList<String>())
        private set

    private fun dir(c: Context) = File(c.applicationContext.filesDir, "subtitle_fonts")

    fun refresh(c: Context) {
        files = dir(c).listFiles()?.filter { it.isFile && !it.name.endsWith(".part") }?.map { it.name }
            ?.sortedBy { it.lowercase() }.orEmpty()
    }

    /** "Noto_Sans-Bold.ttf" → "Noto Sans Bold". */
    fun label(file: String): String =
        file.substringBeforeLast('.').replace('_', ' ').replace('-', ' ').trim().ifBlank { file }

    /**
     * Copies a font the viewer picked into the app and checks Android can actually load it.
     * Returns the stored file name; throws with a message fit for a toast when it can't be used.
     */
    suspend fun import(c: Context, uri: Uri): String = withContext(Dispatchers.IO) {
        val app = c.applicationContext
        val shown = runCatching {
            app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment ?: "font.ttf"
        var name = shown.substringAfterLast('/').replace(Regex("[^A-Za-z0-9._ -]"), "_").trim().ifBlank { "font.ttf" }
        val ext = name.substringAfterLast('.', "").lowercase()
        if (ext == "woff" || ext == "woff2") error("Web fonts (WOFF) don’t work on Android. Use a TTF or OTF file")
        if (ext !in setOf("ttf", "otf", "ttc", "otc")) name = name.substringBeforeLast('.') + ".ttf"

        val folder = dir(app).apply { mkdirs() }
        val part = File(folder, "$name.part")
        try {
            val input = app.contentResolver.openInputStream(uri) ?: error("Couldn’t open that file")
            input.use { src ->
                part.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val n = src.read(buf)
                        if (n < 0) break
                        total += n
                        if (total > MAX_BYTES) error("That font file is too large")
                        out.write(buf, 0, n)
                    }
                }
            }
            val loads = runCatching { Typeface.Builder(part).build() }.getOrNull() != null
            if (!loads) error("That file isn’t a font Android can read. Use a TTF or OTF file")
            val dest = File(folder, name)
            if (dest.exists()) dest.delete()
            if (!part.renameTo(dest)) error("Couldn’t save the font")
            synchronized(cache) { cache.keys.removeAll { it.startsWith("file:$name|") } }
            name
        } finally {
            if (part.exists()) part.delete()
        }
    }

    fun remove(c: Context, file: String) {
        File(dir(c), file).delete()
        synchronized(cache) { cache.keys.removeAll { it.startsWith("file:$file|") } }
        refresh(c)
    }

    /** The typeface for a font choice at a weight (100..900). Results are cached. */
    fun typeface(c: Context, key: String, weight: Int, italic: Boolean): Typeface = synchronized(cache) {
        cache.getOrPut("$key|$weight|$italic") { build(c.applicationContext, key, weight.coerceIn(100, 900), italic) }
    }

    private fun build(c: Context, key: String, weight: Int, italic: Boolean): Typeface {
        if (key.startsWith("file:")) {
            val f = File(dir(c), key.removePrefix("file:"))
            val base = if (f.isFile) runCatching { Typeface.Builder(f).build() }.getOrNull() else null
            return styled(base ?: Typeface.DEFAULT, weight, italic)
        }
        fun res(id: Int): Typeface? = runCatching { ResourcesCompat.getFont(c, id) }.getOrNull()
        // The bundled families ship real weights, so the slider picks the closest one rather than faking bold.
        fun face(vararg fonts: Pair<Int, Int>): Typeface? {
            val best = fonts.minByOrNull { kotlin.math.abs(it.first - weight) } ?: return null
            val tf = res(best.second) ?: return null
            return if (italic) Typeface.create(tf, Typeface.ITALIC) else tf
        }
        return when (key.removePrefix("builtin:").toIntOrNull() ?: 0) {
            1 -> styled(Typeface.SERIF, weight, italic)
            2 -> styled(Typeface.MONOSPACE, weight, italic)
            3 -> styled(Typeface.create("casual", Typeface.NORMAL), weight, italic)
            4 -> styled(Typeface.create("sans-serif-condensed", Typeface.NORMAL), weight, italic)
            5 -> face(
                400 to R.font.plus_jakarta_sans_regular, 500 to R.font.plus_jakarta_sans_medium,
                600 to R.font.plus_jakarta_sans_semibold, 700 to R.font.plus_jakarta_sans_bold,
                800 to R.font.plus_jakarta_sans_extrabold
            )
            6 -> face(
                400 to R.font.google_sans_flex_rounded_regular, 500 to R.font.google_sans_flex_rounded_medium,
                600 to R.font.google_sans_flex_rounded_semibold, 700 to R.font.google_sans_flex_rounded_bold,
                800 to R.font.google_sans_flex_rounded_extrabold
            )
            7 -> face(
                400 to R.font.jetbrains_sans_regular, 600 to R.font.jetbrains_sans_semibold, 700 to R.font.jetbrains_sans_bold
            )
            else -> null
        } ?: styled(Typeface.DEFAULT, weight, italic)
    }

    /** Android 9+ can ask for any weight; older phones only have regular and bold. */
    private fun styled(base: Typeface, weight: Int, italic: Boolean): Typeface =
        if (Build.VERSION.SDK_INT >= 28) Typeface.create(base, weight, italic)
        else Typeface.create(
            base,
            when {
                weight >= 600 && italic -> Typeface.BOLD_ITALIC
                weight >= 600 -> Typeface.BOLD
                italic -> Typeface.ITALIC
                else -> Typeface.NORMAL
            }
        )
}
