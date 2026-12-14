package com.raman.coverflix.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.raman.coverflix.data.ArtFallback
import com.raman.coverflix.data.Title

/**
 * Card artwork that never stays blank: the title's own images first, then the public IMDb-keyed image host, then a
 * catalogue lookup by name. The title's name sits underneath, so something readable shows even with no picture.
 */
@Composable
fun TitleArt(t: Title, landscape: Boolean, modifier: Modifier = Modifier) {
    val own = remember(t.key, t.poster, t.backdrop, landscape) { ArtFallback.direct(t, landscape) }
    var found by remember(t.key, landscape) { mutableStateOf<String?>(null) }
    var index by remember(own) { mutableIntStateOf(0) }
    val url = own.getOrNull(index) ?: found
    var loaded by remember(url) { mutableStateOf(false) }
    var failed by remember(url) { mutableStateOf(false) }
    val exhausted = index >= own.size

    LaunchedEffect(t.key, landscape, exhausted) {
        if (exhausted && found == null) found = ArtFallback.search(t, landscape)
    }

    Box(modifier, Alignment.Center) {
        if (!loaded && (url == null || failed)) Text(
            t.name, Modifier.padding(12.dp), textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (url != null) AsyncImage(
            model = url, contentDescription = t.name, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize(),
            onSuccess = { loaded = true },
            onError = { failed = true; if (index < own.size) index++ }
        )
    }
}
