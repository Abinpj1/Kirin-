package com.raman.coverflix.ui

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.media3.exoplayer.offline.Download
import coil.compose.AsyncImage
import com.raman.coverflix.data.PlayCtx
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** Downloads page, opened from the download button in the Movies / Anime top bars. */
@Composable
fun DownloadsScreen(onBack: () -> Unit, onPlay: (String, String, PlayCtx?) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().background(cs.background).statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 20.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlassIconButton(Ti.ArrowLeft, "Back", onBack, solid = 1f)
            Text(
                "Downloads", Modifier.padding(start = 14.dp), color = cs.primary,
                style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold
            )
        }
        val ctx = androidx.compose.ui.platform.LocalContext.current
        val pickFolder = rememberFolderPicker()
        Box(Modifier.padding(horizontal = 20.dp, vertical = 8.dp).flixCard()) {
            DialogOption(
                DownloadFolder.label()?.let { "Saving to $it" } ?: "Choose download folder", DownloadFolder.uri != null, pickFolder,
                subtitle = if (DownloadFolder.uri == null) "Downloads are only kept inside the app" else "Tap to change", icon = Ti.Download
            )
        }
        var items by remember { mutableStateOf<List<DownloadStore.Item>?>(null, androidx.compose.runtime.neverEqualPolicy()) }
        // Progress changes inside the same Download objects, so every poll must redraw (neverEqualPolicy).
        var tick by remember { mutableStateOf(0) }
        LaunchedEffect(Unit) { while (true) { items = DownloadStore.list(ctx); tick++; delay(1000) } }
        val list = items
        if (list == null) Box(Modifier.fillMaxSize())
        else if (list.isNotEmpty()) LazyColumn(
            Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(list, key = { it.id }) { d -> DownloadCard(d, onPlay, tick) }
        } else Column(
            Modifier.fillMaxSize().padding(horizontal = 40.dp).padding(bottom = 120.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
        ) {
            Box(Modifier.size(84.dp).clip(CircleShape).background(cs.primary.copy(alpha = 0.12f)), Alignment.Center) {
                Icon(Ti.Download, null, Modifier.size(36.dp), tint = cs.primary)
            }
            Text(
                "No downloads yet", Modifier.padding(top = 20.dp), color = cs.onSurface,
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold
            )
            Text(
                "Titles you download will appear here.", Modifier.padding(top = 6.dp), color = cs.mutedText,
                style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun DownloadCard(item: DownloadStore.Item, onPlay: (String, String, PlayCtx?) -> Unit, @Suppress("UNUSED_PARAMETER") poll: Int) {
    val cs = MaterialTheme.colorScheme
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val d = item.download
    val done = d.state == Download.STATE_COMPLETED
    val paused = d.state == Download.STATE_STOPPED
    val failed = d.state == Download.STATE_FAILED
    val percent = d.percentDownloaded.coerceIn(0f, 100f)
    val size = "%.0f MB".format(d.bytesDownloaded / 1_048_576.0)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cs.surfaceContainer)
            .clickable(enabled = done) { onPlay(item.url, item.meta.label, item.meta.playCtx()) }.padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            item.meta.title.poster ?: item.meta.title.backdrop, null,
            Modifier.width(62.dp).height(90.dp).clip(RoundedCornerShape(12.dp)).background(cs.surfaceContainerHighest),
            contentScale = ContentScale.Crop
        )
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(item.meta.label, color = cs.onSurface, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                when {
                    done -> "Ready offline · $size"
                    failed -> "Failed · the link may have expired"
                    paused -> "Paused · $size"
                    d.state == Download.STATE_QUEUED -> "Queued"
                    d.state == Download.STATE_REMOVING -> "Removing…"
                    else -> "${percent.toInt()}% · $size"
                },
                Modifier.padding(top = 4.dp), color = if (failed) cs.error else cs.mutedText, style = MaterialTheme.typography.bodySmall
            )
            if (!done) Box(
                Modifier.padding(top = 8.dp).fillMaxWidth().height(4.dp).clip(CircleShape).background(cs.onSurface.copy(alpha = 0.12f))
            ) { Box(Modifier.fillMaxWidth(percent / 100f).height(4.dp).background(cs.primary)) }
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (done) FlixChip("Play", true, { onPlay(item.url, item.meta.label, item.meta.playCtx()) })
                else if (paused || failed) FlixChip(if (failed) "Retry" else "Resume", true, { DownloadStore.resume(ctx, item) })
                else FlixChip("Pause", false, { DownloadStore.pause(ctx, item.id) })
                FlixChip("Delete", false, { DownloadStore.remove(ctx, item.id) })
            }
        }
    }
}
