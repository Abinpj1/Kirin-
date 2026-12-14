package com.raman.coverflix.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.raman.coverflix.data.AppData
import com.raman.coverflix.data.Kind
import com.raman.coverflix.data.ListStatus
import com.raman.coverflix.data.Progress
import com.raman.coverflix.data.Title
import com.raman.coverflix.data.kindLabel

/** Which kind of title a "Continue watching" row holds: each type gets its own row on its own screen. */
enum class ContinueScope(val label: String) {
    MOVIES("Continue watching · Movies"), SERIES("Continue watching · Series"), ANIME("Continue watching");
    fun accepts(k: Kind) = when (this) {
        MOVIES -> k == Kind.MOVIE || k == Kind.FREE
        SERIES -> k == Kind.SERIES
        ANIME -> k == Kind.ANIME
    }
}

/** One card of the shared list. [local] is set when this device holds the exact playback position. */
class ContinueItem(
    val title: Title, val caption: String, val fraction: Float, val updated: Long, val local: Progress?
)

private fun nameKey(t: Title) = t.name.lowercase().filter { it.isLetterOrDigit() }

/** Ids and name under which one show is recognised across this device, AniList and MyAnimeList. */
private fun identities(t: Title): List<String> = buildList {
    add(t.key)
    if (t.kind == Kind.ANIME) {
        if (t.malId.isNotBlank()) add("mal:${t.malId}")
        add("anime:${nameKey(t)}")
    }
}

/**
 * The "Continue watching" list for one [scope]. Anime: playback saved on this device plus everything marked
 * watching / rewatching on AniList and MyAnimeList, newest first, one card per show. The device's copy wins,
 * because it knows the exact second.
 */
fun continueItems(data: AppData, scope: ContinueScope): List<ContinueItem> {
    val seen = HashSet<String>()
    val out = ArrayList<ContinueItem>()
    data.progress.filter { scope.accepts(it.title.kind) }.sortedByDescending { it.updated }.forEach { p ->
        val ids = identities(p.title) + listOfNotNull(data.trackFor(p.title)?.title?.let { identities(it) }).flatten()
        val fresh = ids.none { it in seen }
        seen.addAll(ids)
        if (fresh) {
            val left = ((p.dur - p.pos) / 60_000).toInt().coerceAtLeast(1)
            out += ContinueItem(p.title, "${p.label.ifBlank { kindLabel(p.title.kind) }} • ${left}m left", p.fraction, p.updated, p)
        }
    }
    // AniList / MyAnimeList entries are anime only, so they never show up in the Movies or Series rows.
    if (scope == ContinueScope.ANIME) data.library.filter { it.status == ListStatus.WATCHING || it.status == ListStatus.REWATCHING }
        .sortedByDescending { it.updated }
        .forEach { e ->
            val ids = identities(e.title)
            val fresh = ids.none { it in seen }
            seen.addAll(ids)
            if (fresh) {
                val episode = if (e.total > 0) "Episode ${e.progress} of ${e.total}" else "Episode ${e.progress}"
                val service = listOfNotNull("AniList".takeIf { e.fromAni }, "MAL".takeIf { e.fromMal }).joinToString(" + ")
                out += ContinueItem(e.title, listOf(episode, service).filter { it.isNotBlank() }.joinToString(" • "), e.fraction, e.updated, null)
            }
        }
    return out.sortedByDescending { it.updated }.take(30)
}

@Composable
fun ContinueRow(items: List<ContinueItem>, data: AppData, scope: ContinueScope, onOpen: (Title) -> Unit) {
    Column(Modifier.padding(top = FlixDims.sectionGap)) {
        SectionHeaderRow(scope.label)
        LazyRow(
            contentPadding = PaddingValues(horizontal = FlixDims.screenPad),
            horizontalArrangement = Arrangement.spacedBy(FlixDims.cardGap)
        ) {
            items(items, key = { it.title.key }) { c ->
                LandscapeCard(
                    c.title, { onOpen(c.title) }, progress = c.fraction, caption = c.caption,
                    onLongClick = c.local?.let { p -> { data.removeProgress(p) } }
                )
            }
        }
    }
}
