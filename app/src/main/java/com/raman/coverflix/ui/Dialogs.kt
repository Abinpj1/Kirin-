package com.raman.coverflix.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/*
 * Reikai dialog kit. Every dialog in the app uses these pieces so they look and behave the same:
 *
 *  - one card: 24dp corners, hairline rim, max 400dp wide, a short fade + settle in (no bounce);
 *  - left-aligned header: heavy title with a thin red ink stroke under it (the same brush as the tab titles),
 *    optional plain subtitle, optional leading art (e.g. a poster);
 *  - scrolling body;
 *  - footer actions pinned to the bottom right: quiet text buttons, one filled pill for the main action.
 */

/** Gap between body sections. */
val DialogGap = 18.dp

@Composable
fun FlixDialog(
    onDismiss: () -> Unit,
    title: String? = null,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
    scroll: Boolean = true,
    dismissOnOutside: Boolean = true,
    content: @Composable ColumnScope.() -> Unit = {}
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        var shown by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { shown = true }
        val p by animateFloatAsState(
            if (shown) 1f else 0f, flixSpring(0.72f, 420f), label = "dialogIn"
        )
        val shape = RoundedCornerShape(28.dp)
        val blurred = dialogBackdropBlur()
        Box(
            Modifier.fillMaxSize().imePadding().scrimClickable { if (dismissOnOutside) onDismiss() },
            contentAlignment = Alignment.Center
        ) {
            Column(
                Modifier
                    .padding(horizontal = 20.dp, vertical = 28.dp)
                    .widthIn(max = 400.dp).fillMaxWidth()
                    .graphicsLayer {
                        alpha = p.coerceIn(0f, 1f)
                        val s = 0.9f + 0.1f * p
                        scaleX = s; scaleY = s
                        translationY = (1f - p) * 10.dp.toPx()
                    }
                    .clip(shape)
                    .glass(shape, if (blurred) 0.78f else 1f)
                    .scrimClickable { }
            ) {
                Column(
                    Modifier.weight(1f, fill = false)
                        .then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                        .then(
                            if (title != null) Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = if (actions != null) 4.dp else 24.dp)
                            else Modifier
                        )
                ) {
                    if (title != null) DialogHeader(title, subtitle, leading)
                    content()
                }
                if (actions != null) Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    content = actions
                )
            }
        }
    }
}

@Composable
private fun DialogHeader(title: String, subtitle: String?, leading: (@Composable () -> Unit)?) {
    Row(Modifier.fillMaxWidth().padding(bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        if (leading != null) { leading(); Spacer(Modifier.width(16.dp)) }
        Column(Modifier.weight(1f)) {
            DialogTitle(title)
            if (subtitle != null) Text(
                subtitle, Modifier.padding(top = 10.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

/** Heavy title with a thin red ink stroke under its last line. */
@Composable
fun DialogTitle(text: String, modifier: Modifier = Modifier) {
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        text,
        modifier.padding(bottom = 6.dp).drawBehind {
            val l = layout ?: return@drawBehind
            if (l.lineCount == 0) return@drawBehind
            val last = l.lineCount - 1
            val y = l.getLineBaseline(last) + 5.dp.toPx()
            val end = l.getLineRight(last).coerceAtMost(size.width)
            val seed = text.hashCode()
            drawPath(
                brushBlade(
                    Offset(l.getLineLeft(last), y + 0.5f.dp.toPx()), Offset(end, y - 1.dp.toPx()),
                    bow = -1.5f.dp.toPx(), thick = 2.4f.dp.toPx(), peak = 0.3f, upTo = 1f,
                    rough = 0.3f.dp.toPx(), j = { (((seed * 31 + it * 17) and 0xFF) / 255f) - 0.5f }
                ),
                ReikaiRed.copy(alpha = 0.95f)
            )
        },
        maxLines = 2, overflow = TextOverflow.Ellipsis, onTextLayout = { layout = it },
        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black
    )
}

/** Footer button. One [primary] per dialog; [danger] tints it (or the text) for destructive actions. */
@Composable
fun DialogButton(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    primary: Boolean = false, danger: Boolean = false, enabled: Boolean = true
) {
    val cs = MaterialTheme.colorScheme
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.96f else 1f, tween(90), label = "dlgBtn")
    PressHaptic(src, if (primary) Haptic.CLICK else Haptic.TICK)
    val bg = when { !primary -> cs.onSurface.copy(alpha = 0.07f); danger -> cs.error; else -> cs.primary }
    val fg = when { primary && danger -> cs.onError; primary -> cs.onPrimary; danger -> cs.error; else -> cs.onSurface }
    Box(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (enabled) 1f else 0.45f }
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(50))
            .background(bg)
            .clickable(interactionSource = src, indication = FocusRing, enabled = enabled, onClick = onClick)
            .padding(horizontal = if (primary) 22.dp else 14.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = fg, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** Small label above a group of controls in a dialog body. */
@Composable
fun DialogSection(text: String, modifier: Modifier = Modifier, first: Boolean = false) {
    Text(
        text, modifier.padding(top = if (first) 0.dp else DialogGap, bottom = 8.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold
    )
}

/** Inline text action inside a dialog body (e.g. "Open release page"). */
@Composable
fun DialogLink(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, danger: Boolean = false) {
    val cs = MaterialTheme.colorScheme
    Text(
        text,
        modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(vertical = 8.dp, horizontal = 2.dp),
        color = if (danger) cs.error else cs.primary,
        style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold
    )
}

/**
 * One choice in a list: optional leading icon (or [leadingText], e.g. a flag), title, optional subtitle,
 * and a radio on the right. Selected rows get a faint red wash.
 */
@Composable
fun DialogOption(
    title: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier,
    subtitle: String? = null, icon: ImageVector? = null, leadingText: String? = null
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(if (selected) cs.primary.copy(alpha = 0.12f) else Color.Transparent)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = FocusRing, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(22.dp), tint = if (selected) cs.primary else cs.onSurfaceVariant)
        else if (leadingText != null) Text(leadingText, style = MaterialTheme.typography.titleMedium)
        Column(Modifier.weight(1f).padding(start = if (icon != null || leadingText != null) 14.dp else 2.dp, end = 12.dp)) {
            Text(
                title, color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleSmall, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            )
            if (subtitle != null) Text(subtitle, color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        DialogRadio(selected)
    }
}

@Composable
private fun DialogRadio(selected: Boolean) {
    val cs = MaterialTheme.colorScheme
    Box(
        Modifier.size(20.dp).clip(CircleShape)
            .border(2.dp, if (selected) cs.primary else cs.outline, CircleShape),
        Alignment.Center
    ) { if (selected) Box(Modifier.size(10.dp).clip(CircleShape).background(cs.primary)) }
}

/** Search field sized for dialogs. */
@Composable
fun DialogSearchField(value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(50))
            .background(cs.surfaceContainerHighest).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Ti.Search, null, Modifier.size(18.dp), tint = cs.onSurfaceVariant)
        Box(Modifier.weight(1f).padding(start = 10.dp), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) Text(placeholder, color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
            BasicTextField(
                value, onChange, Modifier.fillMaxWidth(), singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = cs.onSurface),
                cursorBrush = SolidColor(cs.primary)
            )
        }
    }
}

/** Poster thumbnail for a dialog header. */
@Composable
fun DialogPoster(url: String?, description: String?) {
    Box(
        Modifier.width(52.dp).height(74.dp).clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
    ) {
        coil.compose.AsyncImage(
            url, description, Modifier.fillMaxSize(),
            contentScale = androidx.compose.ui.layout.ContentScale.Crop
        )
    }
}
