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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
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

private fun keyOf(ch: M3uChannel) = ch.name + "|" + ch.group

private const val FAV = "\u0001fav"
private const val ALL = "\u0001all"
private const val RECENT = "\u0001recent"

/**
 * Settings -> Live TV: your channels. It opens on your favourites, then All, Recents and the playlist's own categories.
 * Tap a channel to watch it in the normal player; tap the star to keep it in Favorites.
 */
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
    // The playlist box only takes room while there is no link yet, or while you are changing it.
    var editing by remember { mutableStateOf(Extras.m3uUrl.isBlank()) }
    var view by remember { mutableStateOf(if (Extras.liveFavorites.isNotEmpty()) FAV else ALL) }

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

    val favSet = Extras.liveFavorites
    val recentKeys = Extras.liveRecents
    val groups = remember(channels) { channels.map { it.group }.filter { it.isNotBlank() }.distinct() }
    val byKey = remember(channels) { channels.associateBy { keyOf(it) } }
    val favCount = remember(channels, favSet) { channels.count { keyOf(it) in favSet } }
    val recentList = remember(byKey, recentKeys) { recentKeys.mapNotNull { byKey[it] } }
    val shown = remember(channels, query, view, favSet, recentList) {
        when {
            // Searching looks through every channel, whichever tab is open.
            query.isNotBlank() -> channels.filter { it.name.contains(query, true) }
            view == FAV -> channels.filter { keyOf(it) in favSet }
            view == RECENT -> recentList
            view == ALL -> channels
            else -> channels.filter { it.group == view }
        }
    }

    PageScaffold("Live TV", "Favorites first, then everything else", onBack) {
        item {
            if (editing) {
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
                                query = ""
                                view = if (Extras.liveFavorites.isNotEmpty()) FAV else ALL
                                editing = false
                                load()
                            }
                        }, Modifier.weight(1f))
                        if (Extras.m3uUrl.isNotBlank()) {
                            FlixChip("Close", false, { editing = false })
                            FlixChip("Remove", false, {
                                Extras.m3uUrl = ""; input = ""; channels = emptyList(); error = null
                                M3u.cacheUrl = ""; M3u.cache = emptyList()
                            })
                        }
                    }
                }
            } else {
                Row(
                    Modifier.fillMaxWidth().flixCard().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        if (channels.isEmpty()) "Your playlist" else "Your playlist · ${channels.size} channels",
                        Modifier.weight(1f), color = cs.mutedText, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    FlixChip("Refresh", false, { channels = emptyList(); load() })
                    FlixChip("Edit", false, { editing = true })
                }
            }
        }
        error?.let { e -> item { InfoCard(e) } }
        if (loading) item { Loading() }
        if (channels.isNotEmpty()) {
            item {
                Column {
                    DialogSearchField(query, { query = it }, "Search all ${channels.size} channels")
                    LazyRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item { FlixChip("Favorites $favCount", view == FAV, { view = FAV; query = "" }) }
                        item { FlixChip("All ${channels.size}", view == ALL, { view = ALL; query = "" }) }
                        item { FlixChip("Recents ${recentList.size}", view == RECENT, { view = RECENT; query = "" }) }
                        rowItems(groups) { g -> FlixChip(g, view == g, { view = g; query = "" }) }
                    }
                }
            }
            if (shown.isEmpty()) item {
                Note(
                    when {
                        query.isNotBlank() -> "No channel matches that."
                        view == FAV -> "No favorites yet. Tap the star on any channel to keep it here."
                        view == RECENT -> "Channels you watch will show up here."
                        else -> "Nothing here."
                    }
                )
            }
            rowItems(shown) { ch ->
                val fav = keyOf(ch) in favSet
                Row(
                    Modifier.fillMaxWidth().bounceClick {
                        Extras.addLiveRecent(keyOf(ch))
                        LivePlay.pending = LivePlay.Request(ch.url, ch.name, ch.headers)
                    }.flixCard().padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 8.dp),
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
                    // The star: tap to add to or remove from Favorites.
                    Box(
                        Modifier.size(40.dp).clip(CircleShape)
                            .background(if (fav) cs.primary.copy(alpha = 0.18f) else androidx.compose.ui.graphics.Color.Transparent)
                            .bounceClick { Extras.toggleLiveFavorite(keyOf(ch)) },
                        Alignment.Center
                    ) {
                        Icon(Ti.Star, if (fav) "Remove from favorites" else "Add to favorites", Modifier.size(22.dp), tint = if (fav) cs.primary else cs.mutedText)
                    }
                }
            }
        }
    }
}
