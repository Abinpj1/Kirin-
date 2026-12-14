@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalFoundationApi::class)

package com.raman.coverflix.ui

import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.ui.zIndex
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.raman.coverflix.data.Imdb
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.raman.coverflix.data.RowStyle
import com.raman.coverflix.data.Title
import com.raman.coverflix.data.kindLabel

/**
 * Subtle entrance for cards: they rise a few dp from below while fading in the first time they appear
 * (also when a lazy list scrolls them into view). Short and cheap: one float animation per card.
 */
fun Modifier.slideInOnAppear(): Modifier = composed {
    val p = remember { Animatable(0f) }
    LaunchedEffect(Unit) { p.animateTo(1f, tween(FlixMotion.ms(520), easing = FlixMotion.Standard)) }
    graphicsLayer {
        val v = p.value
        translationY = (1f - v) * 22.dp.toPx()
        scaleX = 0.94f + 0.06f * v; scaleY = scaleX
        alpha = v
        compositingStrategy = CompositingStrategy.ModulateAlpha
    }
}

/** Press = springy squash. Used for every tappable thing so the whole app feels bouncy. */
fun Modifier.bounceClick(onClick: () -> Unit): Modifier = bounceClick(Haptic.TICK, onClick)

/**
 * [bounceClick] with a chosen press haptic: [Haptic.CLICK] for play / primary actions, [Haptic.TICK] for everything
 * else, null for none (when the caller plays its own).
 */
fun Modifier.bounceClick(press: Haptic?, onClick: () -> Unit): Modifier = composed {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    // TV: the focused item lifts a little (with the FocusRing drawn by the indication).
    val focused by src.collectIsFocusedAsState()
    val s by animateFloatAsState(if (pressed) 0.95f else if (focused && FlixLayout.isTv) 1.06f else 1f, flixSpring(0.55f, 500f), label = "press")
    // Felt the moment the finger lands: the press is physical before the click even registers.
    PressHaptic(src, press)
    val spot = remember { floatArrayOf(0.5f, 0.5f) }
    val root = androidx.compose.ui.platform.LocalView.current
    this
        .onGloballyPositioned {
            val c = it.boundsInWindow().center
            if (root.width > 0 && root.height > 0) { spot[0] = c.x / root.width; spot[1] = c.y / root.height }
        }
        .zIndex(if (focused) 1f else 0f)
        .graphicsLayer { scaleX = s; scaleY = s }
        .clickable(interactionSource = src, indication = FocusRing, onClick = { TapOrigin.set(spot); onClick() })
}

/** Same springy press, plus an optional long-press (used for quick "add to watchlist"). */
fun Modifier.bounceClick(onClick: () -> Unit, onLongClick: (() -> Unit)?): Modifier = composed {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val focused by src.collectIsFocusedAsState()
    val s by animateFloatAsState(if (pressed) 0.95f else if (focused && FlixLayout.isTv) 1.06f else 1f, flixSpring(0.55f, 500f), label = "press")
    val view = androidx.compose.ui.platform.LocalView.current
    PressHaptic(src, Haptic.TICK)
    val spot = remember { floatArrayOf(0.5f, 0.5f) }
    val root = androidx.compose.ui.platform.LocalView.current
    this
        .onGloballyPositioned {
            val c = it.boundsInWindow().center
            if (root.width > 0 && root.height > 0) { spot[0] = c.x / root.width; spot[1] = c.y / root.height }
        }
        .zIndex(if (focused) 1f else 0f)
        .graphicsLayer { scaleX = s; scaleY = s }
        .combinedClickable(
            interactionSource = src, indication = FocusRing, onClick = { TapOrigin.set(spot); onClick() },
            onLongClick = onLongClick?.let { lc -> { FlixHaptics.perform(view, Haptic.HEAVY); lc() } }
        )
}

/** Small rounded label: year, runtime, status, rating. */
@Composable
fun InfoPill(
    text: String,
    container: androidx.compose.ui.graphics.Color,
    content: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    dot: Boolean = false,
    dotColor: androidx.compose.ui.graphics.Color? = null
) {
    Row(
        modifier.clip(RoundedCornerShape(50)).background(container).padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) { Icon(icon, null, Modifier.size(14.dp), tint = content); Spacer(Modifier.width(4.dp)) }
        if (dot) {
            Box(Modifier.size(6.dp).clip(RoundedCornerShape(50)).background(dotColor ?: content))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, color = content, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun StatusPill(status: String, modifier: Modifier = Modifier) {
    if (status.isBlank()) return
    val cs = MaterialTheme.colorScheme
    val dot = when (status) {
        "Ongoing" -> cs.primary
        "Completed", "Released" -> cs.secondary
        "Upcoming" -> cs.tertiary
        else -> cs.error
    }
    InfoPill(status, cs.onSurface.copy(alpha = 0.08f), cs.onSurface.copy(alpha = 0.85f), modifier, dot = true, dotColor = dot)
}

@Composable
fun RatingPill(rating: Double, modifier: Modifier = Modifier) {
    if (rating <= 0) return
    val cs = MaterialTheme.colorScheme
    InfoPill("%.1f".format(rating), cs.onSurface.copy(alpha = 0.08f), cs.onSurface.copy(alpha = 0.85f), modifier, icon = Ti.Star)
}

/** The rating to show for a title and whether it is an IMDb one. Movies / series: IMDb only (fetched on demand); anime: its own score. */
class ShownRating(val value: Double, val imdb: Boolean)

@Composable
fun rememberShownRating(t: Title): ShownRating? {
    if (!Imdb.applies(t)) return if (t.rating > 0) ShownRating(t.rating, false) else null
    var r by remember(t.key) { mutableStateOf(Imdb.cached(t)) }
    LaunchedEffect(t.key) { if (r == null && !Imdb.known(t)) r = Imdb.rating(t) }
    return r?.let { ShownRating(it, true) }
}

/** IMDb rating: the IMDb logo (30 × 16 dp) followed by the score in IMDb yellow. */
@Composable
fun ImdbBadge(rating: Double, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.foundation.Image(
            androidx.compose.ui.res.painterResource(com.raman.coverflix.R.drawable.rating_imdb), "IMDb",
            Modifier.size(width = 30.dp, height = 16.dp)
        )
        Text(
            "%.1f".format(rating), Modifier.padding(start = 4.dp), color = Color(0xFFF5C518),
            style = MaterialTheme.typography.titleSmall.copy(letterSpacing = 0.sp), fontWeight = FontWeight.Bold
        )
    }
}

/**
 * Small rating chip for the corner of a card: IMDb logo + score for movies and series (fetched on demand, cached),
 * a star + score for anime. Nothing at all until there is a number, so cards never show an empty chip.
 */
@Composable
fun CardRatingChip(t: Title, modifier: Modifier = Modifier) {
    if (!FlixUiPrefs.showRatingBadge) return
    val r = rememberShownRating(t) ?: return
    val shape = RoundedCornerShape(50)
    Row(
        modifier.clip(shape).background(Color.Black.copy(alpha = 0.62f)).border(0.5.dp, Color.White.copy(alpha = 0.12f), shape)
            .padding(start = if (r.imdb) 4.dp else 6.dp, end = 6.dp, top = 3.dp, bottom = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (r.imdb) {
            androidx.compose.foundation.Image(
                androidx.compose.ui.res.painterResource(com.raman.coverflix.R.drawable.rating_imdb), "IMDb",
                Modifier.size(width = 22.dp, height = 11.dp)
            )
        } else {
            Icon(Ti.Star, null, Modifier.size(11.dp), tint = Color(0xFFF5C518))
        }
        Text(
            "%.1f".format(r.value), Modifier.padding(start = 4.dp),
            color = if (r.imdb) Color(0xFFF5C518) else Color.White,
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.sp), fontWeight = FontWeight.Bold
        )
    }
}

/** Portrait card: 2:3 poster, subtle NEW tag, small rating chip, up to two title lines, muted year • type. */
@Composable
fun PosterCard(
    t: Title, onClick: () -> Unit, modifier: Modifier = Modifier,
    width: Dp = if (FlixUiPrefs.compactPosters) FlixDims.posterWidthCompact else FlixDims.posterWidth,
    saved: Boolean = false, onLongClick: (() -> Unit)? = null
) {
    val cs = MaterialTheme.colorScheme
    val colModifier = if (width != Dp.Unspecified) modifier.width(width) else modifier.fillMaxWidth()
    Column(colModifier.slideInOnAppear().bounceClick(onClick, onLongClick)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(FlixDims.posterRadius))
                .background(cs.surfaceContainerHigh)
        ) {
            TitleArt(t, landscape = false, Modifier.fillMaxSize())
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(56.dp)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f))))
            )
            Box(Modifier.fillMaxSize().border(FlixDims.cardBorder, CardBorderColor, RoundedCornerShape(FlixDims.posterRadius)))
            val tag = when {
                !FlixUiPrefs.showTags -> null
                t.isUpcoming -> "SOON"
                t.isNew -> "NEW"
                else -> null
            }
            if (tag != null) SubtleTag(tag, Modifier.align(Alignment.TopStart).padding(FlixDims.small))
            CardRatingChip(t, Modifier.align(Alignment.TopEnd).padding(6.dp))
            if (saved) {
                Icon(
                    Ti.BookmarkFilled, "Saved",
                    Modifier.align(Alignment.BottomEnd).padding(FlixDims.small).size(20.dp), tint = cs.primary
                )
            }
        }
        Text(
            t.name, Modifier.padding(top = FlixDims.small, start = 2.dp), maxLines = 2, minLines = 2,
            overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold,
            color = cs.onSurface.copy(alpha = 0.96f)
        )
        val sub = listOf(t.year, kindLabel(t.kind)).filter { it.isNotBlank() }.joinToString(" • ")
        Text(
            sub, Modifier.padding(start = 2.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = cs.mutedText, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Light
        )
    }
}

/** 16:9 backdrop card with title + metadata over a soft bottom gradient; optional progress bar (Continue watching). */
@Composable
fun LandscapeCard(
    t: Title, onClick: () -> Unit, modifier: Modifier = Modifier, width: Dp = FlixDims.landscapeWidth,
    progress: Float? = null, caption: String? = null, onLongClick: (() -> Unit)? = null
) {
    val cs = MaterialTheme.colorScheme
    Box(
        modifier.width(width).slideInOnAppear().aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(FlixDims.posterRadius)).background(cs.surfaceContainerHigh)
            .bounceClick(onClick, onLongClick)
    ) {
        TitleArt(t, landscape = true, Modifier.fillMaxSize())
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.8f))
            )
        )
        Box(Modifier.fillMaxSize().border(FlixDims.cardBorder, CardBorderColor, RoundedCornerShape(FlixDims.posterRadius)))
        val tag = when {
            !FlixUiPrefs.showTags -> null
            t.isUpcoming -> "SOON"
            t.isNew -> "NEW"
            else -> null
        }
        if (tag != null) SubtleTag(tag, Modifier.align(Alignment.TopStart).padding(10.dp))
        if (progress == null) CardRatingChip(t, Modifier.align(Alignment.TopEnd).padding(8.dp))
        if (progress != null) {
            Box(
                Modifier.align(Alignment.Center).size(40.dp).clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.55f)),
                Alignment.Center
            ) { Icon(Ti.Play, "Resume", Modifier.size(24.dp), tint = Color.White) }
        }
        Column(Modifier.align(Alignment.BottomStart).padding(start = 14.dp, end = 14.dp, bottom = if (progress != null) 14.dp else 10.dp)) {
            Text(
                t.name, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold
            )
            val sub = caption ?: listOf(
                if (t.isUpcoming && t.released.isNotBlank()) t.released else t.year,
                kindLabel(t.kind)
            ).filter { it.isNotBlank() }.joinToString("  •  ")
            Text(sub, color = Color.White.copy(alpha = 0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
        }
        if (progress != null) {
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = 0.28f))) {
                Box(Modifier.fillMaxWidth(progress.coerceIn(0.02f, 1f)).height(3.dp).background(cs.primary))
            }
        }
    }
}

/** "Top 10": an oversized, softly fading numeral behind the poster so it never competes with the artwork. */
@Composable
fun RankCard(rank: Int, t: Title, onClick: () -> Unit, saved: Boolean = false, onLongClick: (() -> Unit)? = null) {
    val cs = MaterialTheme.colorScheme
    val two = rank >= 10
    Box(Modifier.width(if (two) 212.dp else 168.dp)) {
        Text(
            "$rank", Modifier.align(Alignment.BottomStart).padding(bottom = 40.dp),
            maxLines = 1, softWrap = false,
            style = TextStyle(
                fontSize = 108.sp, lineHeight = 108.sp, fontWeight = FontWeight.Black,
                letterSpacing = (-5).sp,
                brush = Brush.verticalGradient(listOf(cs.primary.copy(alpha = 0.75f), cs.primary.copy(alpha = 0.08f)))
            )
        )
        PosterCard(t, onClick, Modifier.align(Alignment.CenterEnd), width = FlixDims.rankPosterWidth, saved = saved, onLongClick = onLongClick)
    }
}

/** Quiet label for NEW / SOON: tiny, translucent, no loud colour. */
@Composable
fun SubtleTag(text: String, modifier: Modifier = Modifier) {
    Text(
        text, modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.38f)).padding(horizontal = 7.dp, vertical = 2.dp),
        color = Color.White.copy(alpha = 0.9f),
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, letterSpacing = 0.8.sp), fontWeight = FontWeight.SemiBold
    )
}

/** Reusable section header line: accent bar + title on the left, a quiet "See all" on the right. */
@Composable
fun SectionHeaderRow(title: String, modifier: Modifier = Modifier, onSeeAll: (() -> Unit)? = null) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier.fillMaxWidth().padding(start = FlixDims.screenPad, end = FlixDims.screenPad, bottom = FlixDims.small),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SectionHeader(title, Modifier.weight(1f))
        if (onSeeAll != null) {
            Row(
                Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(50)).bounceClick(onSeeAll).padding(start = FlixDims.small),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("See all", color = cs.onSurfaceVariant, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium)
                Icon(Ti.ChevronRight, null, Modifier.size(16.dp), tint = cs.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun SectionRow(
    title: String, titles: List<Title>, onOpen: (Title) -> Unit,
    style: RowStyle = RowStyle.POSTER,
    isSaved: (Title) -> Boolean = { false },
    onToggle: ((Title) -> Unit)? = null,
    onSeeAll: (() -> Unit)? = null
) {
    Column(Modifier.padding(top = FlixDims.sectionGap)) {
        SectionHeaderRow(title, onSeeAll = onSeeAll)
        LazyRow(
            contentPadding = PaddingValues(horizontal = FlixDims.screenPad),
            horizontalArrangement = Arrangement.spacedBy(if (style == RowStyle.TOP10) FlixDims.small else FlixDims.cardGap)
        ) {
            when (style) {
                RowStyle.LANDSCAPE -> items(titles.distinctBy { it.key }, key = { it.key }) { t ->
                    LandscapeCard(t, { onOpen(t) }, onLongClick = onToggle?.let { f -> { f(t) } })
                }
                RowStyle.TOP10 -> itemsIndexed(titles.distinctBy { it.key }, key = { _, t -> t.key }) { i, t ->
                    RankCard(i + 1, t, { onOpen(t) }, isSaved(t), onToggle?.let { f -> { f(t) } })
                }
                else -> items(titles.distinctBy { it.key }, key = { it.key }) { t ->
                    PosterCard(t, { onOpen(t) }, saved = isSaved(t), onLongClick = onToggle?.let { f -> { f(t) } })
                }
            }
        }
    }
}

/** Poster / backdrop shaped placeholders shown while the first request is in flight. */
@Composable
fun SkeletonRow(landscape: Boolean = false) {
    Column(Modifier.padding(top = FlixDims.sectionGap)) {
        Box(
            Modifier.padding(horizontal = FlixDims.screenPad).padding(bottom = FlixDims.cardGap)
                .width(140.dp).height(18.dp).clip(RoundedCornerShape(50)).shimmer()
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = FlixDims.screenPad),
            horizontalArrangement = Arrangement.spacedBy(FlixDims.cardGap),
            userScrollEnabled = false
        ) {
            items(5) {
                if (landscape) Box(Modifier.width(FlixDims.landscapeWidth).aspectRatio(16f / 9f).clip(RoundedCornerShape(FlixDims.posterRadius)).shimmer())
                else Box(Modifier.width(FlixDims.posterWidth).aspectRatio(2f / 3f).clip(RoundedCornerShape(FlixDims.posterRadius)).shimmer())
            }
        }
    }
}

/** Animated shimmer used as the image placeholder: the poster paints over it once loaded. */
fun Modifier.shimmer(): Modifier = composed {
    val cs = MaterialTheme.colorScheme
    val t = rememberInfiniteTransition(label = "shimmer")
    val x = t.animateFloat(0f, 1f, infiniteRepeatable(tween(1300, easing = LinearEasing)), label = "x")
    val base = cs.surfaceContainerHigh
    val peak = cs.surfaceContainerHighest
    drawBehind {
        val v = x.value
        drawRect(
            Brush.linearGradient(
                listOf(base, peak, base),
                start = Offset(v * 1400f - 500f, 0f), end = Offset(v * 1400f, 200f)
            )
        )
    }
}

/** Pill button: springs on press and squares its corners while held (M3E shape morph). */
@Composable
fun BouncyButton(
    text: String,
    icon: ImageVector?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    filled: Boolean = true,
    vPad: Dp = 14.dp
) {
    val cs = MaterialTheme.colorScheme
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.92f else 1f, flixSpring(0.42f, 600f), label = "btnScale")
    PressHaptic(src, if (filled) Haptic.CLICK else Haptic.TICK)
    val corner by animateFloatAsState(if (pressed) 14f else FlixDims.buttonRadius.value, flixSpring(0.5f, 500f), label = "btnCorner")
    val content = if (filled) cs.onPrimary else cs.onSurface
    Row(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(corner.dp))
            .then(if (filled) Modifier.background(cs.primary) else Modifier.glass(RoundedCornerShape(corner.dp)))
            .clickable(interactionSource = src, indication = FocusRing, onClick = onClick)
            .padding(horizontal = 22.dp, vertical = vPad),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(20.dp), tint = content)
            Spacer(Modifier.width(8.dp))
        }
        Text(text, color = content, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun FlixChip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.94f else 1f, flixSpring(0.5f, 600f), label = "chipScale")
    PressHaptic(src, Haptic.TICK)
    val bg by animateColorAsState(if (selected) cs.primary else cs.surfaceContainerHigh.copy(alpha = 0.55f), FlixMotion.tweenFor(200), label = "chipBg")
    val fg by animateColorAsState(if (selected) cs.onPrimary else cs.onSurfaceVariant, FlixMotion.tweenFor(200), label = "chipFg")
    val rim by animateColorAsState(if (selected) Color.Transparent else Color.White.copy(alpha = 0.08f), FlixMotion.tweenFor(200), label = "chipRim")
    val shape = RoundedCornerShape(50)
    Box(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .heightIn(min = FlixDims.chipHeight)
            .clip(shape)
            .background(bg)
            .border(0.75.dp, rim, shape)
            .clickable(interactionSource = src, indication = FocusRing, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium, color = fg, maxLines = 1)
    }
}

@Composable
fun Loading(modifier: Modifier = Modifier.fillMaxWidth().padding(36.dp)) {
    val cs = MaterialTheme.colorScheme
    Box(modifier, Alignment.Center) {
        FlixSpinner(Modifier.size(36.dp), color = cs.primary)
    }
}

@Composable
fun Note(text: String, modifier: Modifier = Modifier) {
    Text(
        text, modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium
    )
}

/** Section title with a small accent bar: the same header for feed rows and detail sections. */
@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(FlixDims.accentBarWidth).height(FlixDims.accentBarHeight).clip(RoundedCornerShape(50)).background(cs.primary.copy(alpha = 0.75f)))
        Spacer(Modifier.width(10.dp))
        Text(
            title, color = cs.onSurface.copy(alpha = 0.97f), style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Round button that floats over artwork. [solid] (0..1) cross-fades it from dark glass + white icon to a
 * normal tonal surface, so it stays readable once the page scrolls under a solid top bar.
 */
/** Size of [GlassIconButton]s. The compact top bar provides a smaller one; everywhere else the default 44dp applies. */
val LocalGlassButtonSize = androidx.compose.runtime.compositionLocalOf { 44.dp }

@Composable
fun GlassIconButton(
    icon: ImageVector, description: String, onClick: () -> Unit,
    modifier: Modifier = Modifier, solid: Float = 0f, size: Dp = LocalGlassButtonSize.current
) {
    val cs = MaterialTheme.colorScheme
    val container = lerp(Color.Black.copy(alpha = 0.38f), cs.surfaceContainerHighest, solid)
    val tint = lerp(Color.White, cs.onSurface, solid)
    Box(
        modifier.size(size).bounceClick(onClick).clip(RoundedCornerShape(50)).background(container).border(0.5.dp, Color.White.copy(alpha = 0.14f * (1f - solid)), RoundedCornerShape(50)),
        Alignment.Center
    ) { Icon(icon, description, Modifier.size(if (size < 40.dp) 19.dp else 22.dp), tint = tint) }
}

/** Expressive icon button: springs on press and squares its corners while held. */
@Composable
fun FlixIconButton(
    icon: ImageVector, description: String, onClick: () -> Unit,
    modifier: Modifier = Modifier, filled: Boolean = false, selected: Boolean = false, size: Dp = 56.dp
) {
    val cs = MaterialTheme.colorScheme
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.9f else 1f, flixSpring(0.42f, 600f), label = "ibScale")
    PressHaptic(src, if (filled) Haptic.CLICK else Haptic.TICK)
    val corner by animateFloatAsState(if (pressed) 22f else 50f, flixSpring(0.5f, 500f), label = "ibCorner")
    val (bg, fg) = when {
        filled -> cs.primary to cs.onPrimary
        selected -> cs.primaryContainer to cs.onPrimaryContainer
        else -> cs.surfaceContainerHighest.copy(alpha = 0.62f) to cs.onSurface
    }
    Box(
        modifier.size(size)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(corner.toInt().coerceIn(0, 50)))
            .background(bg)
            .clickable(interactionSource = src, indication = FocusRing, onClick = onClick),
        Alignment.Center
    ) { Icon(icon, description, Modifier.size(24.dp), tint = fg) }
}

/** Header used by every tab: tinted icon badge, big title, accent subtitle and an optional action on the right. */
@Composable
fun TabHeader(
    title: String, subtitle: String, icon: ImageVector, modifier: Modifier = Modifier,
    action: @Composable () -> Unit = {}
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(46.dp).clip(RoundedCornerShape(16.dp)).background(cs.primaryContainer), Alignment.Center) {
            Icon(icon, null, Modifier.size(26.dp), tint = cs.onPrimaryContainer)
        }
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
            Text(subtitle, color = cs.primary, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        }
        action()
    }
}

/** Last tapped element, as a fraction of the screen. */
internal object TapOrigin {
    var x = 0.5f
    var y = 0.5f
    fun set(p: FloatArray) { x = p[0].coerceIn(0f, 1f); y = p[1].coerceIn(0f, 1f) }
}
