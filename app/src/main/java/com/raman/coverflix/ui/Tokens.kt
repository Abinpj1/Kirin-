package com.raman.coverflix.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Central spacing / size tokens. Composables read these instead of hard-coding dimensions. */
object FlixDims {
    val posterRadius = 12.dp
    val buttonRadius = 20.dp
    val chipRadius = 12.dp
    // TV: wider side margins (overscan-safe, and rows line up with the hero text like Google TV).
    val screenPad get() = if (FlixLayout.isTv) 32.dp else 20.dp
    val cardGap = 12.dp
    val sectionGap = 32.dp
    val small = 8.dp

    val posterWidth = 138.dp
    val posterWidthCompact = 120.dp
    val rankPosterWidth = 124.dp
    val landscapeWidth = 280.dp

    val chipHeight = 38.dp
    val cardBorder = 0.75.dp
    val accentBarWidth = 3.dp
    val accentBarHeight = 18.dp

    val navHeight = 72.dp
    val navRadius = 44.dp
    val navSidePad = 18.dp

    // TV screens are short (~540 dp tall): keep the hero under the fold so the first row peeks in.
    val heroMin get() = if (FlixLayout.isTv) 300.dp else 480.dp
    val heroMax get() = if (FlixLayout.isTv) 420.dp else 680.dp
    const val HERO_SCREEN_FRACTION = 0.70f
    val heroButtonHeight = 52.dp
    val heroCircleButton = 48.dp
}

/** One card look for the whole app: 24dp corners, soft translucent surface, faint hairline (the Saved/Watching/Addons card). */
val FlixCardShape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp)

@androidx.compose.runtime.Composable
fun Modifier.flixCard(): Modifier {
    val cs = androidx.compose.material3.MaterialTheme.colorScheme
    return this
        .clip(FlixCardShape)
        .background(cs.surfaceContainer.copy(alpha = 0.7f))
        .border(0.75.dp, Color.White.copy(alpha = 0.08f), FlixCardShape)
}

/** Muted tier of the text ladder (≈ #73737A on the AMOLED surface): metadata such as year • type. */
val ColorScheme.mutedText: Color get() = onSurfaceVariant.copy(alpha = 0.68f)

/** Hairline rim for posters and cards: barely-there white on dark. */
val CardBorderColor = Color.White.copy(alpha = 0.12f)
