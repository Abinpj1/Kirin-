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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.ui.text.input.PasswordVisualTransformation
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
import com.raman.coverflix.data.Xtream
import kotlinx.coroutines.launch

private fun keyOf(ch: M3uChannel) = ch.name + "|" + ch.group

/** A text box that hides what you type, for the Xtream password. */
@Composable
private fun PasswordField(value: String, onChange: (String) -> Unit, hint: String) {
    val cs = MaterialTheme.colorScheme
    TextField(
        value, onChange, Modifier.fillMaxWidth(), singleLine = true,
        placeholder = { Text(hint) }, shape = RoundedCornerShape(24.dp),
        visualTransformation = PasswordVisualTransformation(),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = cs.surfaceContainerHighest, unfocusedContainerColor = cs.surfaceContainerHighest,
            focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent, unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent
        )
    )
}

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
    var xServer by remember { mutableStateOf(Extras.xtreamServer) }
    var xUser by remember { mutableStateOf(Extras.xtreamUser) }
    var xPass by remember { mutableStateOf(Extras.xtreamPass) }
    // Which kind of login the form shows; "Save and load" makes it the one in use.
    var provider by remember { mutableStateOf(Extras.liveSource) }
    val xtreamOn = Extras.liveSource == "xtream"
    var channels by remember {
        mutableStateOf<List<M3uChannel>>(
            if (xtreamOn) Xtream.memory(Extras.xtreamServer, Extras.xtreamUser, Extras.xtreamPass)
            else if (M3u.cacheUrl == Extras.m3uUrl) M3u.cache else emptyList()
        )
    }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    // The playlist box only takes room while there is no link yet, or while you are changing it.
    val configured = if (xtreamOn) Extras.xtreamServer.isNotBlank() && Extras.xtreamUser.isNotBlank() && Extras.xtreamPass.isNotBlank()
        else Extras.m3uUrl.isNotBlank()
    var editing by remember { mutableStateOf(!configured) }
    var view by remember { mutableStateOf(if (Extras.liveFavorites.isNotEmpty()) FAV else ALL) }

    /** Loads the channels of the source in use. [force] fetches them again instead of using the copy saved on the phone. */
    fun load(force: Boolean = false) {
        if (loading) return
        loading = true
        error = null
        scope.launch {
            runCatching {
                if (Extras.liveSource == "xtream") Xtream.channels(ctx, Extras.xtreamServer, Extras.xtreamUser, Extras.xtreamPass, force)
                else M3u.load(Extras.m3uUrl)
            }
                .onSuccess { channels = it; editing = false }
                .onFailure { error = it.message ?: "Couldn’t load your channels" }
            loading = false
        }
    }

    LaunchedEffect(Unit) { if (configured && channels.isEmpty()) load() }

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
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FlixChip("M3U link", provider != "xtream", { provider = "m3u" })
                        FlixChip("Xtream", provider == "xtream", { provider = "xtream" })
                    }
                    if (provider == "xtream") {
                        Text("Xtream login", fontWeight = FontWeight.Bold)
                        Text(
                            "Your provider gives you a server address, a username and a password. They are saved only on this phone.",
                            color = cs.mutedText, style = MaterialTheme.typography.bodySmall
                        )
                        ProfileField(xServer, { xServer = it }, "Server, e.g. http://example.com:8080")
                        ProfileField(xUser, { xUser = it.trim() }, "Username")
                        PasswordField(xPass, { xPass = it }, "Password")
                    } else {
                        Text("Playlist link", fontWeight = FontWeight.Bold)
                        Text(
                            "Paste the link to your M3U or M3U8 playlist. It is saved only on this phone.",
                            color = cs.mutedText, style = MaterialTheme.typography.bodySmall
                        )
                        ProfileField(input, { input = it }, "https://…/playlist.m3u")
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        BouncyButton(if (loading) "Loading…" else "Save and load", Ti.Plus, {
                            if (!loading) {
                                if (provider == "xtream") {
                                    if (xServer.isBlank() || xUser.isBlank() || xPass.isBlank()) {
                                        error = "Fill in the server, username and password."
                                    } else {
                                        Extras.xtreamServer = xServer.trim(); Extras.xtreamUser = xUser.trim(); Extras.xtreamPass = xPass
                                        Extras.liveSource = "xtream"
                                        channels = emptyList(); query = ""
                                        view = if (Extras.liveFavorites.isNotEmpty()) FAV else ALL
                                        load()
                                    }
                                } else if (input.isNotBlank()) {
                                    Extras.m3uUrl = input.trim()
                                    Extras.liveSource = "m3u"
                                    channels = emptyList(); query = ""
                                    view = if (Extras.liveFavorites.isNotEmpty()) FAV else ALL
                                    load()
                                }
                            }
                        }, Modifier.weight(1f))
                        if (configured) FlixChip("Close", false, { editing = false })
                        if (provider == "xtream" && Extras.xtreamServer.isNotBlank()) FlixChip("Remove", false, {
                            Extras.xtreamServer = ""; Extras.xtreamUser = ""; Extras.xtreamPass = ""
                            xServer = ""; xUser = ""; xPass = ""
                            Xtream.clear(ctx)
                            if (Extras.liveSource == "xtream") { channels = emptyList(); error = null }
                        })
                        if (provider != "xtream" && Extras.m3uUrl.isNotBlank()) FlixChip("Remove", false, {
                            Extras.m3uUrl = ""; input = ""
                            M3u.cacheUrl = ""; M3u.cache = emptyList()
                            if (Extras.liveSource != "xtream") { channels = emptyList(); error = null }
                        })
                    }
                }
            } else {
                Row(
                    Modifier.fillMaxWidth().flixCard().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        (if (xtreamOn) "Xtream" else "Your playlist") + if (channels.isEmpty()) "" else " · ${channels.size} channels",
                        Modifier.weight(1f), color = cs.mutedText, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    FlixChip("Refresh", false, { channels = emptyList(); load(true) })
                    FlixChip("Edit", false, { provider = Extras.liveSource; editing = true })
                }
            }
        }
        error?.let { e -> item { InfoCard(e) } }
        if (loading) {
            item { Loading() }
            if (xtreamOn || provider == "xtream") item { InfoCard("Loading your channels. The first time can take a minute for a big list; after that they open at once.") }
        }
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
