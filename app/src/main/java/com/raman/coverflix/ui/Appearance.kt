package com.raman.coverflix.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt

private val AccentOptions: List<Color> = ThemePresets.map { it.seed }

/** Full-screen Appearance page: accent colour, cards & content and typography. (Theme mode, Material You and motion settings were removed.) */
@Composable
fun AppearanceScreen(onBack: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val context = LocalContext.current
    val ui = FlixUiPrefs

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 48.dp)
    ) {
        item {
            Row(Modifier.padding(start = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.clip(CircleShape).background(cs.surfaceContainerHigh).bounceClick(onBack).padding(12.dp)
                ) { Icon(Ti.ArrowLeft, "Back", Modifier.size(22.dp), tint = cs.onSurface) }
                Column(Modifier.padding(start = 14.dp)) {
                    Text("Appearance", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
                    Text(
                        "Layout, accent color, cards and fonts", color = cs.onSurfaceVariant,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }

        item {
            SettingsCard("Layout") {
                Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
                    RowHeader(
                        if (FlixLayout.isTv) Ti.DeviceTv else Ti.DeviceMobile, "Interface",
                        "Mobile: touch and bottom bar. TV: remote, side menu and full-screen playback." +
                            (FlixLayout.detected?.let { " This device looks like a TV (${it.label})." } ?: "")
                    )
                    LayoutModeChips(Modifier.padding(horizontal = 16.dp))
                }
            }
        }

        item {
            SettingsCard("Theme") {
                Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
                    RowHeader(Ti.Moon, "Dark mode", "Dark: soft graphite. AMOLED: pure black, saves power on OLED screens.")
                    Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(ThemeChoice.DARK, ThemeChoice.AMOLED).forEach { c ->
                            FlixChip(if (c == ThemeChoice.DARK) "Dark" else "AMOLED Dark", ui.themeChoice == c, { ui.updateThemeChoice(c) }, Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        item {
            SettingsCard("Accent color") {
                Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
                    RowHeader(Ti.Palette, "Accent color", "Buttons, highlights and the navigation bar")
                    AccentGrid(
                        selected = ui.seed,
                        onPick = { ui.setAccent(it) },
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                    Spacer(Modifier.height(14.dp))
                    CustomHueSlider(Modifier.padding(horizontal = 16.dp))
                }
            }
        }

        item {
            SettingsCard("Cards & content") {
                ToggleRow(Ti.Bolt, "NEW / SOON tags", "Highlight fresh and upcoming titles", ui.showTags) { ui.updateShowTags(it) }
                ToggleRow(Ti.Star, "Ratings on cards", "IMDb score on movies and series, score on anime", ui.showRatingBadge) { ui.updateShowRatingBadge(it) }
                ToggleRow(Ti.LayoutGrid, "Compact posters", "See more titles at once", ui.compactPosters) { ui.updateCompactPosters(it) }
                ToggleRow(Ti.Presentation, "Auto-advance hero", "Slowly rotate the featured titles", ui.heroAutoPlay) { ui.updateHeroAutoPlay(it) }
            }
        }

        item {
            SettingsCard("Haptics") {
                Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
                    RowHeader(Ti.Bolt, "Haptic feedback", "Crisp taps on buttons, tabs, toggles and the player")
                    var strength by remember { mutableIntStateOf(FlixHaptics.strength(context)) }
                    Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Off" to 0, "Light" to 25, "Medium" to 55, "Strong" to 90).forEach { (label, v) ->
                            FlixChip(label, FlixHaptics.label(strength) == label, {
                                strength = v
                                FlixHaptics.setStrength(context, v)
                            }, Modifier.weight(1f))
                        }
                    }
                    val view = androidx.compose.ui.platform.LocalView.current
                    LaunchedEffect(strength) { if (strength > 0) FlixHaptics.perform(view, Haptic.CLICK, force = true) }
                }
            }
        }

        item {
            SettingsCard("Typography") {
                Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
                    RowHeader(Ti.Typography, "Font", "Applies to every screen in the app")
                    Column(
                        Modifier.padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AppFont.entries.forEach { f -> FontOption(f, f == ui.appFont) { ui.updateAppFont(f) } }
                    }
                }
                TextScaleRow()
            }
        }
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.padding(top = 24.dp)) {
        Text(
            title.uppercase(), Modifier.padding(start = 8.dp, bottom = 10.dp), color = cs.mutedText,
            style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp
        )
        Column(Modifier.fillMaxWidth().flixCard(), content = content)
    }
}

@Composable
private fun IconTile(icon: ImageVector) {
    val cs = MaterialTheme.colorScheme
    Box(
        Modifier.size(44.dp).clip(RoundedCornerShape(16.dp)).background(cs.primary.copy(alpha = 0.12f)),
        contentAlignment = Alignment.Center
    ) { Icon(icon, null, Modifier.size(22.dp), tint = cs.primary) }
}

@Composable
private fun RowHeader(icon: ImageVector, title: String, subtitle: String) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        IconTile(icon)
        Column(Modifier.padding(start = 16.dp).weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(subtitle, color = cs.mutedText, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun ToggleRow(icon: ImageVector, title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val haptic = LocalHapticFeedback.current
    Row(
        Modifier.fillMaxWidth()
            .clickable { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onChange(!checked) }
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconTile(icon)
        Column(Modifier.padding(horizontal = 16.dp).weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(subtitle, color = MaterialTheme.colorScheme.mutedText, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked, onCheckedChange = { onChange(it) })
    }
}

@Composable
private fun AccentGrid(selected: Color, onPick: (Color) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        AccentOptions.chunked(6).forEach { rowColors ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                rowColors.forEach { c -> Swatch(c, c.toArgb() == selected.toArgb()) { onPick(c) } }
                repeat(6 - rowColors.size) { Spacer(Modifier.size(40.dp)) }
            }
        }
    }
}

@Composable
private fun Swatch(color: Color, selected: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val scale by animateFloatAsState(if (selected) 1f else 0.88f, FlixMotion.tweenFor(180), label = "swatch")
    Box(
        Modifier.size(40.dp).graphicsLayer { scaleX = scale; scaleY = scale }.clip(CircleShape).background(color)
            .then(if (selected) Modifier.border(3.dp, cs.onSurface, CircleShape) else Modifier)
            .clickable { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() },
        contentAlignment = Alignment.Center
    ) {
        if (selected) Icon(
            Ti.Check, null, Modifier.size(20.dp),
            tint = if (color.luminance() > 0.5f) Color.Black else Color.White
        )
    }
}

@Composable
private fun CustomHueSlider(modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    var hue by remember { mutableFloatStateOf(FlixUiPrefs.seed.hueDegrees()) }
    Column(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Custom hue", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant
            )
            Box(Modifier.size(22.dp).clip(CircleShape).background(accentFromHue(hue)))
        }
        Slider(
            value = hue,
            onValueChange = { hue = it; FlixUiPrefs.setAccent(accentFromHue(it)) },
            valueRange = 0f..360f
        )
    }
}

@Composable
private fun FontOption(font: AppFont, selected: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val bg by animateColorAsState(if (selected) cs.primary.copy(alpha = 0.12f) else cs.surfaceContainerHigh.copy(alpha = 0.6f), FlixMotion.tweenFor(200), label = "fontBg")
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(bg)
            .border(0.75.dp, if (selected) cs.primary.copy(alpha = 0.5f) else Color.White.copy(alpha = 0.08f), RoundedCornerShape(20.dp))
            .clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "Aa", Modifier.width(52.dp), fontFamily = font.family, fontSize = 26.sp,
            fontWeight = FontWeight.SemiBold, color = cs.onSurface
        )
        Column(Modifier.weight(1f)) {
            Text(font.label, fontFamily = font.family, fontWeight = FontWeight.SemiBold, color = cs.onSurface)
            Text(font.tagline, fontFamily = font.family, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        }
        if (selected) Icon(Ti.Check, null, Modifier.size(22.dp), tint = cs.primary)
    }
}

@Composable
private fun TextScaleRow() {
    val cs = MaterialTheme.colorScheme
    var scale by remember { mutableFloatStateOf(FlixUiPrefs.fontScale) }
    val isDefault = abs(scale - 1f) < 0.004f
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(Ti.TextSize)
            Text(
                "Text scaling", Modifier.padding(start = 16.dp).weight(1f),
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold
            )
            if (!isDefault) {
                Row(
                    Modifier.padding(end = 8.dp).clip(CircleShape).background(cs.primary.copy(alpha = 0.14f))
                        .clickable { scale = 1f; FlixUiPrefs.updateFontScale(1f) }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Ti.Refresh, null, Modifier.size(14.dp), tint = cs.primary)
                    Spacer(Modifier.width(4.dp))
                    Text("Reset", style = MaterialTheme.typography.labelMedium, color = cs.primary, fontWeight = FontWeight.SemiBold)
                }
            }
            Text(
                "${(scale * 100).roundToInt()}%",
                Modifier.clip(CircleShape).background(cs.primary.copy(alpha = 0.16f)).padding(horizontal = 12.dp, vertical = 4.dp),
                style = MaterialTheme.typography.labelMedium, color = cs.primary, fontWeight = FontWeight.SemiBold
            )
        }
        Slider(
            value = scale, onValueChange = { scale = it },
            onValueChangeFinished = { FlixUiPrefs.updateFontScale(scale) },
            valueRange = 0.8f..1.3f
        )
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Smaller", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
            Text("Default", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
            Text("Larger", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
        }
    }
}