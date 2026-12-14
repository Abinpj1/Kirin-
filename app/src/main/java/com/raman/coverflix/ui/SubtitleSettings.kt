package com.raman.coverflix.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.text.Cue
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private val SubColors = listOf(
    0xFFFFFFFF.toInt(), 0xFFFFE066.toInt(), 0xFF7FE9FF.toInt(), 0xFF9BF59B.toInt(), 0xFFFF9AD5.toInt(), 0xFFFFB454.toInt(),
    0xFFD0D0D8.toInt(), 0xFFFF6B6B.toInt()
)
private val SubDarkColors = listOf(
    0xFF000000.toInt(), 0xFF3A3A42.toInt(), 0xFF0B1F4D.toInt(), 0xFF3B0D2E.toInt(), 0xFF06351F.toInt(), 0xFFFFFFFF.toInt()
)
private val SubFonts = listOf("Default", "Serif", "Mono", "Casual", "Condensed", "Jakarta", "Rounded", "JetBrains")

internal fun withAlpha(color: Int, alpha: Float): Int =
    (color and 0x00FFFFFF) or ((alpha.coerceIn(0f, 1f) * 255).roundToInt() shl 24)

/**
 * The system file picker for fonts. Marked "no user action" so that opening it from the player doesn't count as
 * leaving the app and shrink the video into picture-in-picture.
 */
private class FontPickerContract : ActivityResultContracts.OpenMultipleDocuments() {
    override fun createIntent(context: Context, input: Array<String>): Intent =
        super.createIntent(context, input).addFlags(Intent.FLAG_ACTIVITY_NO_USER_ACTION)
}

private fun pct(v: Float) = "${(v * 100).roundToInt()}%"
private fun signedPct(v: Float): String { val n = (v * 100).roundToInt(); return if (n > 0) "+$n%" else "$n%" }
private fun em(v: Float) = String.format(java.util.Locale.US, "%.2f em", v)

private fun weightName(w: Int): String = "$w · " + when {
    w <= 150 -> "Thin"
    w <= 250 -> "Extra light"
    w <= 350 -> "Light"
    w <= 450 -> "Regular"
    w <= 550 -> "Medium"
    w <= 650 -> "Semibold"
    w <= 750 -> "Bold"
    w <= 850 -> "Extra bold"
    else -> "Black"
}

/** The sample, drawn by the very same renderer the player uses, so what you see here is what you get on screen. */
@Composable
private fun SubtitlePreview() {
    Box(
        Modifier.fillMaxWidth().height(190.dp).clip(RoundedCornerShape(24.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF8FA3C7), Color(0xFF5A6B8C), Color(0xFF11131A))))
    ) {
        AndroidView(
            factory = { c ->
                SubtitleOverlayView(c).apply {
                    setCues(listOf(Cue.Builder().setText("Subtitles will look like this\nand this is the second line").build()))
                }
            },
            update = { it.style = PlayerPrefs.subStyle() },
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().flixCard().padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, fontWeight = FontWeight.Bold)
        content()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Chips(choices: List<Pair<T, String>>, selected: T, onPick: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        choices.forEach { (v, label) -> FlixChip(label, v == selected, { onPick(v) }) }
    }
}

/** A slider with its name and current value on one line. */
@Composable
private fun Slide(
    label: String, shown: String, value: Float, range: ClosedFloatingPointRange<Float>,
    steps: Int = 0, onChange: (Float) -> Unit
) {
    Column {
        Row(Modifier.fillMaxWidth()) {
            Text(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(shown, fontWeight = FontWeight.Bold)
        }
        Slider(value.coerceIn(range.start, range.endInclusive), onChange, valueRange = range, steps = steps)
    }
}

/** Ready-made colours, plus a rainbow swatch that opens red / green / blue sliders for any colour at all. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorPick(colors: List<Int>, selected: Int, onPick: (Int) -> Unit) {
    var mixer by remember { mutableStateOf(false) }
    val custom = selected !in colors
    val primary = MaterialTheme.colorScheme.primary
    val rim = MaterialTheme.colorScheme.outlineVariant
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            colors.forEach { c ->
                val on = c == selected
                Box(
                    Modifier.size(40.dp).bounceClick { onPick(c) }.clip(CircleShape).background(Color(c))
                        .border(if (on) 3.dp else 1.dp, if (on) primary else rim, CircleShape)
                )
            }
            val on = custom || mixer
            Box(
                Modifier.size(40.dp).bounceClick { mixer = !mixer }.clip(CircleShape)
                    .background(
                        Brush.sweepGradient(
                            listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red)
                        )
                    )
                    .border(if (on) 3.dp else 1.dp, if (on) primary else rim, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (custom) Box(Modifier.size(18.dp).clip(CircleShape).background(Color(selected)).border(1.5.dp, Color.White, CircleShape))
            }
        }
        if (mixer) {
            val r = (selected shr 16) and 0xFF
            val g = (selected shr 8) and 0xFF
            val b = selected and 0xFF
            fun pick(nr: Int, ng: Int, nb: Int) = onPick((0xFF shl 24) or (nr shl 16) or (ng shl 8) or nb)
            Slide("Red", "$r", r.toFloat(), 0f..255f) { pick(it.roundToInt(), g, b) }
            Slide("Green", "$g", g.toFloat(), 0f..255f) { pick(r, it.roundToInt(), b) }
            Slide("Blue", "$b", b.toFloat(), 0f..255f) { pick(r, g, it.roundToInt()) }
        }
    }
}

/** Built-in fonts and the viewer's own: import a TTF / OTF and it joins the list. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FontPicker() {
    val p = PlayerPrefs
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(FontPickerContract()) { uris ->
        if (uris.isNotEmpty()) scope.launch {
            var added: String? = null
            var failure: String? = null
            for (u in uris) {
                try {
                    added = SubtitleFonts.import(context, u)
                } catch (e: Exception) {
                    failure = e.message ?: "Couldn’t add that font"
                }
            }
            SubtitleFonts.refresh(context)
            added?.let { p.updateSubFontFile(it) }
            val msg = failure ?: if (added != null) "Font added" else null
            if (msg != null) Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SubFonts.forEachIndexed { i, name ->
            FlixChip(name, p.subFontFile.isBlank() && p.subFont == i, { p.updateSubFont(i); p.updateSubFontFile("") })
        }
        SubtitleFonts.files.forEach { f ->
            FlixChip(SubtitleFonts.label(f), p.subFontFile == f, { p.updateSubFontFile(f) })
        }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FlixChip("Import font…", false, {
            try {
                picker.launch(arrayOf("*/*"))
            } catch (e: ActivityNotFoundException) {
                Toast.makeText(context, "This device has no file picker", Toast.LENGTH_LONG).show()
            }
        })
        if (p.subFontFile.isNotBlank()) {
            FlixChip("Remove “${SubtitleFonts.label(p.subFontFile)}”", false, {
                val f = p.subFontFile
                p.updateSubFontFile("")
                SubtitleFonts.remove(context, f)
            })
        }
    }
    Text(
        "Add your own TTF or OTF fonts. They are kept on this device.",
        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall
    )
}

/** The settings page is the same editor the player's panel shows. */
internal fun androidx.compose.foundation.lazy.LazyListScope.subtitleSettingsItems() {
    item { SubtitleStyleControls() }
}

/** Everything about the subtitle look, with a live preview. Changes are saved at once. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SubtitleStyleControls() {
    val p = PlayerPrefs
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SubtitlePreview()

        Group("Font") {
            FontPicker()
            Slide("Boldness", weightName(p.subWeight), p.subWeight.toFloat(), 100f..900f, steps = 15) {
                p.updateSubWeight((it / 50f).roundToInt() * 50)
            }
            Chips(listOf(false to "Upright", true to "Italic"), p.subItalic) { p.updateSubItalic(it) }
        }

        Group("Text") {
            Slide("Size", pct(p.subtitleSize / 0.0533f), p.subtitleSize, 0.02f..0.15f) { p.updateSubtitleSize(it) }
            ColorPick(SubColors, p.subColor) { p.updateSubColor(it) }
            Slide("Text opacity", pct(p.subTextAlpha), p.subTextAlpha, 0.2f..1f) { p.updateSubTextAlpha(it) }
            Slide("Letter spacing", em(p.subLetterSpacing), p.subLetterSpacing, -0.05f..0.3f) { p.updateSubLetterSpacing(it) }
            Slide("Line spacing", pct(p.subLineSpacing), p.subLineSpacing, 0.7f..2f) { p.updateSubLineSpacing(it) }
            Chips(listOf(0 to "Left", 1 to "Centre", 2 to "Right"), p.subAlign) { p.updateSubAlign(it) }
            Slide("Wrap width", pct(p.subMaxWidth), p.subMaxWidth, 0.3f..1f) { p.updateSubMaxWidth(it) }
        }

        Group("Edge style") {
            Chips(
                listOf(0 to "None", 1 to "Outline", 2 to "Shadow", 3 to "Raised", 4 to "Outline + shadow"), -1
            ) { p.applyEdgePreset(it) }
            Text(
                "A quick start. Fine-tune the outline and shadow below.",
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall
            )
        }

        Group("Outline") {
            Slide("Thickness", if (p.subOutlineWidth < 0.01f) "Off" else pct(p.subOutlineWidth), p.subOutlineWidth, 0f..1f) {
                p.updateSubOutlineWidth(it)
            }
            Slide("Opacity", pct(p.subOutlineAlpha), p.subOutlineAlpha, 0f..1f) { p.updateSubOutlineAlpha(it) }
            ColorPick(SubDarkColors, p.subEdgeColor) { p.updateSubEdgeColor(it) }
        }

        Group("Shadow") {
            Slide("Intensity", if (p.subShadowAlpha < 0.01f) "Off" else pct(p.subShadowAlpha), p.subShadowAlpha, 0f..1f) {
                p.updateSubShadowAlpha(it)
            }
            Slide("Offset sideways", signedPct(p.subShadowX), p.subShadowX, -1f..1f) { p.updateSubShadowX(it) }
            Slide("Offset down", signedPct(p.subShadowY), p.subShadowY, -1f..1f) { p.updateSubShadowY(it) }
            Slide("Softness", pct(p.subShadowBlur), p.subShadowBlur, 0f..1f) { p.updateSubShadowBlur(it) }
            ColorPick(SubDarkColors, p.subShadowColor) { p.updateSubShadowColor(it) }
        }

        Group("Background") {
            Chips(listOf(0 to "Each line", 1 to "One box"), p.subBgMode) { p.updateSubBgMode(it) }
            Slide("Opacity", pct(p.subBgAlpha), p.subBgAlpha, 0f..1f) { p.updateSubBgAlpha(it) }
            Slide("Corner rounding", pct(p.subBgRadius), p.subBgRadius, 0f..1f) { p.updateSubBgRadius(it) }
            ColorPick(SubDarkColors, p.subBgColor) { p.updateSubBgColor(it); if (p.subBgAlpha == 0f) p.updateSubBgAlpha(0.6f) }
        }

        Group("Position") {
            val spots = listOf(0.08f to "Bottom", 0.45f to "Middle", 0.88f to "Top")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                spots.forEach { (v, label) -> FlixChip(label, abs(p.subPos - v) < 0.01f, { p.updateSubPos(v) }) }
                FlixChip("Centre", abs(p.subHPos) < 0.005f, { p.updateSubHPos(0f) })
            }
            Slide("Height from bottom", pct(p.subPos), p.subPos, 0f..0.9f) { p.updateSubPos(it) }
            val side = (p.subHPos * 100).roundToInt()
            Slide(
                "Sideways shift", if (side == 0) "Centred" else if (side < 0) "Left ${-side}%" else "Right $side%",
                p.subHPos, -0.4f..0.4f
            ) { p.updateSubHPos(it) }
        }

        Group("Subtitle files (ASS, SSA, WebVTT)") {
            SwitchRow(
                "Keep the file’s own placement",
                "Signs, top-aligned and side lines stay where the file puts them. Normal dialogue still follows your position. Off: everything follows your position.",
                p.subFilePos
            ) { p.updateSubFilePos(it) }
            SwitchRow(
                "Keep the file’s colours and styles",
                "Colours, italics and underline from the file are shown. Your font, size, outline and shadow still apply.",
                p.subFileStyle
            ) { p.updateSubFileStyle(it) }
        }

        FlixChip("Reset to default", false, { p.resetSubtitleStyle() }, Modifier.fillMaxWidth())
    }
}
