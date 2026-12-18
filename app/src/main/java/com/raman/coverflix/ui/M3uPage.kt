package com.raman.coverflix.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items as rowItems
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.raman.coverflix.data.Extras
import com.raman.coverflix.data.LivePlay
import com.raman.coverflix.data.M3u
import com.raman.coverflix.data.M3uChannel
import kotlinx.coroutines.launch

/** Settings → Live TV (M3U): paste a playlist link, then tap a channel to watch it in the normal player. */
@Composable
internal fun M3uPage(onBack: () -> Unit) {
    val ctx = LocalContext.current
    Extras.init(ctx)
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var input by remember { mutableStateOf(Extras.m3uUrl) }
    var channels by remember { mutableStateOf<List<M3uChannel>>(if (M3u.cacheUrl == Extras.m3uUrl) M3u.cache else emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var group by remember { mutableStateOf<String?>(null) }

    fun load() {
        val u = Extras.m3uUrl
        if (u.isBlank() || loading) return
        loading = true
        error = null
        scope.launch {
            runCatching { M3u.load(u) }
                .onSuccess { channels = it }
                .onFailure { error = it.message ?: "Couldn’t load that playlist" }
            loading = false
        }
    }

    LaunchedEffect(Unit) { if (Extras.m3uUrl.isNotBlank() && channels.isEmpty()) load() }

    val groups = remember(channels) { channels.map { it.group }.filter { it.isNotBlank() }.distinct() }
    val shown = remember(channels, query, group) {
        channels.filter { (group == null || it.group == group) && (query.isBlank() || it.name.contains(query, true)) }
    }

    PageScaffold("Live TV", "Your M3U playlist", onBack) {
        item {
            Column(Modifier.fillMaxWidth().flixCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Playlist link", fontWeight = FontWeight.Bold)
                Text(
                    "Paste the link to your M3U or M3U8 playlist. It is saved only on this phone.",
                    color = cs.mutedText, style = MaterialTheme.typography.bodySmall
                )
                ProfileField(input, { input = it }, "https://…/playlist.m3u")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    BouncyButton(if (loading) "Loading…" else "Save and load", Ti.Plus, {
                        if (input.isNotBlank() && !loading) {
                            Extras.m3uUrl = input.trim()
                            channels = emptyList()
                            query = ""; group = null
                            load()
                        }
                    }, Modifier.weight(1f))
                    if (Extras.m3uUrl.isNotBlank()) {
                        FlixChip("Refresh", false, { channels = emptyList(); load() })
                        FlixChip("Remove", false, {
                            Extras.m3uUrl = ""; input = ""; channels = emptyList(); error = null
                            M3u.cacheUrl = ""; M3u.cache = emptyList()
                        })
                    }
                }
            }
        }
        error?.let { e -> item { InfoCard(e) } }
        if (loading) item { Loading() }
        if (channels.isNotEmpty()) {
            item {
                Column {
                    DialogSearchField(query, { query = it }, "Search ${channels.size} channels")
                    if (groups.size > 1) LazyRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item { FlixChip("All", group == null, { group = null }) }
                        rowItems(groups) { g -> FlixChip(g, group == g, { group = if (group == g) null else g }) }
                    }
                }
            }
            if (shown.isEmpty()) item { Note("No channel matches that.") }
            rowItems(shown) { ch ->
                Row(
                    Modifier.fillMaxWidth().bounceClick { LivePlay.pending = LivePlay.Request(ch.url, ch.name, ch.headers) }.flixCard().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (ch.logo.isNotBlank()) AsyncImage(ch.logo, null, Modifier.size(40.dp), contentScale = ContentScale.Fit)
                    else Box(Modifier.size(40.dp), Alignment.Center) { Icon(Ti.DeviceTv, null, Modifier.size(24.dp), tint = cs.mutedText) }
                    Column(Modifier.weight(1f)) {
                        Text(ch.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (ch.group.isNotBlank()) Text(
                            ch.group, color = cs.mutedText, style = MaterialTheme.typography.labelSmall,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
