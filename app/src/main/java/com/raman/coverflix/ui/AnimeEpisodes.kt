package com.raman.coverflix.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.raman.coverflix.data.AniList
import com.raman.coverflix.data.AnimeEntry
import com.raman.coverflix.data.AnimeEp
import com.raman.coverflix.data.AnimeEpisodes
import com.raman.coverflix.data.AnimeSeries
import com.raman.coverflix.data.AppData
import com.raman.coverflix.data.EpisodeInfo
import com.raman.coverflix.data.SeasonNaming
import com.raman.coverflix.data.Title
import com.raman.coverflix.data.AIRING_ORDER
import com.raman.coverflix.data.seasonChain
import com.raman.coverflix.data.seasonExtras
import com.raman.coverflix.data.softCall
import com.raman.coverflix.data.softLoad
import com.raman.coverflix.data.toTitle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private const val BLOCK = 100

/**
 * Everything the anime page knows about one franchise: its seasons (AniList entries joined by prequel / sequel),
 * their picker names, and the episode rows of every season looked at so far.
 *
 * Loading is progressive. The page's own entry is on screen as soon as AniList answers, with its direct neighbours as
 * season chips; the full chain replaces that when the walk finishes; and each season's rows are first AniList's plain
 * episode numbers, then fill in names, stills, dates and filler flags as the other catalogues answer.
 */
@Stable
class AnimeSeasonsState(private val data: AppData, private val scope: CoroutineScope) {
    enum class Phase { LOADING, READY, FAILED }

    var phase by mutableStateOf(Phase.LOADING)
    var root by mutableStateOf<AnimeEntry?>(null)
    var chain by mutableStateOf<List<AnimeEntry>>(emptyList())
    var extras by mutableStateOf<List<AnimeEntry>>(emptyList())
    var labels by mutableStateOf<Map<Int, String>>(emptyMap())
    var selectedId by mutableIntStateOf(0)
    var walking by mutableStateOf(true)

    private val rows = mutableStateMapOf<Int, List<AnimeEp>>()
    private val layers = HashMap<Int, HashMap<String, List<EpisodeInfo>>>()
    private val enriching = HashSet<Int>()
    private val loadingIds = mutableStateMapOf<Int, Boolean>()

    val selected: AnimeEntry? get() = chain.firstOrNull { it.id == selectedId } ?: root
    fun episodesOf(id: Int): List<AnimeEp> = rows[id].orEmpty()
    fun labelOf(id: Int): String? = labels[id]?.takeIf { chain.size > 1 }

    suspend fun load(t: Title) {
        phase = Phase.LOADING
        val first = softCall {
            if (t.src == AniList.SRC) t.id.toIntOrNull()?.let { AnimeSeries.entry(it) }
            else t.malId.toIntOrNull()?.let { AnimeSeries.byMal(it) }
        }
        if (first == null) { phase = Phase.FAILED; return }
        root = first
        selectedId = first.id
        apply(first, (listOf(first) + first.seasonNeighbours).distinctBy { it.id }.sortedWith(AIRING_ORDER))
        phase = Phase.READY
        enrich(first)
        softCall { AnimeSeries.series(first) }?.let { apply(first, it) }
        walking = false
    }

    private fun apply(root: AnimeEntry, series: List<AnimeEntry>) {
        val c = seasonChain(root, series)
        chain = c
        extras = seasonExtras(c, series)
        labels = SeasonNaming.labels(c)
        if (c.none { it.id == selectedId }) selectedId = root.id
        c.forEach { if (rows[it.id] == null) rows[it.id] = AnimeEpisodes.compose(it, emptyList()) }
        recompose(selected ?: root)
    }

    fun select(id: Int) {
        val e = chain.firstOrNull { it.id == id } ?: return
        if (e.isUpcoming && e.id != root?.id) return // nothing behind an announced season to open
        selectedId = id
        enrich(e)
    }

    private fun enrich(e: AnimeEntry) {
        if (!enriching.add(e.id)) return
        put(e, "streaming", AnimeEpisodes.fromStreaming(e))
        loadingIds[e.id] = true
        val jobs = mutableListOf(
            scope.launch { put(e, "anizip", softLoad { AnimeSeries.aniZipEpisodes(e.id) }) },
            scope.launch {
                val rows = softLoad { data.animeAddonEpisodes(e.malId, e.id) }
                put(e, "addon", rows.map { EpisodeInfo(it.number, videoId = it.videoId) }) // stream ids first
                put(e, "addonInfo", rows) // its names / stills are only the last resort
            }
        )
        e.malId?.let { m ->
            jobs += scope.launch { put(e, "kitsu", softLoad { AnimeSeries.kitsuEpisodes(m) }) }
            jobs += scope.launch { put(e, "jikan", softLoad { AnimeSeries.jikanEpisodes(m) }) }
        }
        scope.launch {
            // One spinner until every source answers; a slow one stops holding the list back after 2.5 s.
            withTimeoutOrNull(2_500) { jobs.joinAll() }
            loadingIds[e.id] = false
        }
    }

    /** Spinner only while rows still lack a name or thumbnail: one fast, complete source ends the wait. */
    fun isLoading(id: Int) = loadingIds[id] == true &&
        episodesOf(id).let { r -> r.isEmpty() || r.any { it.title == null || it.still == null } }

    private fun put(e: AnimeEntry, source: String, list: List<EpisodeInfo>) {
        layers.getOrPut(e.id) { HashMap() }[source] = list
        recompose(e)
    }

    /** Stream ids from the addon; details from AniList, then ani.zip, Kitsu, MyAnimeList (Jikan) and the addon. */
    private fun recompose(e: AnimeEntry) {
        val l = layers[e.id].orEmpty()
        val latest = chain.firstOrNull { it.id == e.id } ?: e
        rows[e.id] = AnimeEpisodes.compose(latest, listOf("addon", "streaming", "anizip", "kitsu", "jikan", "addonInfo").map { l[it].orEmpty() })
    }
}

@Composable
fun rememberAnimeSeasons(t: Title, data: AppData, enabled: Boolean): AnimeSeasonsState {
    val scope = rememberCoroutineScope()
    val s = remember(t.key) { AnimeSeasonsState(data, scope) }
    LaunchedEffect(t.key, enabled) {
        if (enabled) s.load(t) else s.phase = AnimeSeasonsState.Phase.FAILED
    }
    return s
}

private val AIR_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM, HH:mm")
private val DAY_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM yyyy")

private fun nextLine(e: AnimeEntry): String? {
    val ep = e.nextEpisode ?: return null
    val at = e.nextAiringAt ?: return "Episode $ep is next"
    return "Episode $ep airs " + Instant.ofEpochSecond(at).atZone(ZoneId.systemDefault()).format(AIR_FMT)
}

private fun dayLabel(iso: String?): String? =
    iso?.let { runCatching { java.time.LocalDate.parse(it).format(DAY_FMT) }.getOrNull() }

@Composable
fun AnimeSeasonsSection(
    s: AnimeSeasonsState,
    data: AppData,
    onEpisode: (AnimeEntry, AnimeEp) -> Unit,
    onOpen: (Title) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    val entry = s.selected ?: return
    val all = s.episodesOf(entry.id)
    var newestFirst by remember(entry.id) { mutableStateOf(false) }
    var block by remember(entry.id) { mutableIntStateOf(0) }
    val ordered = if (newestFirst) all.asReversed() else all
    val blocks = ordered.chunked(BLOCK)
    val safeBlock = block.coerceIn(0, (blocks.size - 1).coerceAtLeast(0))
    val shown = blocks.getOrNull(safeBlock).orEmpty()

    SectionHeader("Episodes", Modifier.padding(top = 30.dp, bottom = 12.dp))

    if (s.chain.size > 1) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(s.chain.distinctBy { it.id }, key = { it.id }) { season ->
                SeasonChip(
                    label = s.labelOf(season.id) ?: season.displayName,
                    sub = season.year?.let { if (season.isUpcoming) "$it · Upcoming" else "$it" },
                    selected = season.id == s.selectedId,
                    enabled = !season.isUpcoming || season.id == s.selectedId,
                    onClick = { s.select(season.id) }
                )
            }
        }
    }

    val summary = listOfNotNull(
        if (all.isNotEmpty()) "${all.size} episode${if (all.size == 1) "" else "s"}" else null,
        nextLine(entry)
    ).joinToString(" · ")
    if (summary.isNotEmpty()) {
        Text(summary, Modifier.padding(top = 12.dp), color = cs.mutedText, style = MaterialTheme.typography.labelLarge)
    }

    var compact by remember { mutableStateOf(compactEpisodes(ctx)) }
    if (all.isNotEmpty()) {
        LazyRow(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item { FlixChip(if (compact) "List view" else "Compact view", compact, { compact = !compact; saveCompactEpisodes(ctx, compact) }) }
            item { FlixChip(if (newestFirst) "Newest first" else "Oldest first", false, { newestFirst = !newestFirst; block = 0 }) }
            if (blocks.size > 1) items(blocks.size) { i ->
                val b = blocks[i]
                FlixChip("${b.first().number} – ${b.last().number}", i == safeBlock, { block = i })
            }
        }
    }

    when {
        compact && shown.isNotEmpty() -> EpisodeGrid(shown.map { it.number }, dimmed = shown.filter { it.unaired }.map { it.number }.toSet()) { n ->
            val ep = shown.firstOrNull { it.number == n } ?: return@EpisodeGrid
            if (ep.unaired) Toast.makeText(ctx, "Episode $n hasn't aired yet", Toast.LENGTH_SHORT).show() else onEpisode(entry, ep)
        }
        s.isLoading(entry.id) -> Loading()
        shown.isNotEmpty() -> Column(Modifier.padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            shown.forEach { ep ->
                EpisodeRow(ep) {
                    if (ep.unaired) Toast.makeText(ctx, "Episode ${ep.number} hasn't aired yet", Toast.LENGTH_SHORT).show()
                    else onEpisode(entry, ep)
                }
            }
        }
        s.walking || s.phase == AnimeSeasonsState.Phase.LOADING -> Loading()
        entry.isUpcoming -> Note("This season hasn't started airing yet.")
        else -> Note("No episodes are listed for this season yet.")
    }

    if (s.extras.isNotEmpty()) {
        val titles = remember(s.extras) { s.extras.map { it.toTitle() } }
        Column(Modifier.layout { m, c ->
            // let the row bleed to the screen edges despite the 20dp page padding
            val pad = 20.dp.roundToPx()
            val p = m.measure(c.copy(maxWidth = c.maxWidth + pad * 2))
            layout(c.maxWidth, p.height) { p.place(-pad, 0) }
        }) {
            SectionRow(
                "Movies, OVAs & more", titles, onOpen,
                isSaved = { data.isWatched(it) }, onToggle = { data.toggleWatch(it) }
            )
        }
    }
}

@Composable
private fun SeasonChip(label: String, sub: String?, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(18.dp)
    Column(
        Modifier.alpha(if (enabled) 1f else 0.38f).clip(shape)
            .background(if (selected) cs.primary else cs.surfaceContainerHigh.copy(alpha = 0.55f))
            .border(0.75.dp, if (selected) androidx.compose.ui.graphics.Color.Transparent else CardBorderColor.copy(alpha = 0.08f), shape)
            .then(if (enabled) Modifier.bounceClick(onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            label, maxLines = 1, style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) cs.onPrimary else cs.onSurface
        )
        if (sub != null) Text(
            sub, maxLines = 1, style = MaterialTheme.typography.labelSmall,
            color = if (selected) cs.onPrimary.copy(alpha = 0.8f) else cs.onSurfaceVariant
        )
    }
}

@Composable
private fun EpisodeRow(ep: AnimeEp, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(20.dp)
    Row(
        Modifier.fillMaxWidth().alpha(if (ep.unaired) 0.45f else 1f).clip(shape)
            .background(cs.surfaceContainerHigh.copy(alpha = 0.48f))
            .border(0.75.dp, CardBorderColor.copy(alpha = 0.08f), shape)
            .bounceClick(Haptic.CLICK, onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (ep.still != null) {
            Box(Modifier.width(112.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)).background(cs.onSurface.copy(alpha = 0.08f))) {
                AsyncImage(ep.still, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
                Text(
                    "${ep.number}", Modifier.align(Alignment.BottomStart).padding(6.dp)
                        .clip(RoundedCornerShape(50)).background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.55f))
                        .padding(horizontal = 7.dp, vertical = 2.dp),
                    color = androidx.compose.ui.graphics.Color.White, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold
                )
            }
        } else {
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(cs.onSurface.copy(alpha = 0.08f)), Alignment.Center) {
                Text("${ep.number}", color = cs.onSurface, fontWeight = FontWeight.SemiBold)
            }
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(ep.title ?: "Episode ${ep.number}", maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
            val sub = listOfNotNull(
                "Episode ${ep.number}".takeIf { ep.title != null },
                dayLabel(ep.airDate),
                "Filler".takeIf { ep.filler },
                "Recap".takeIf { ep.recap },
                "Not aired yet".takeIf { ep.unaired }
            ).joinToString(" • ")
            if (sub.isNotEmpty()) Text(sub, color = cs.onSurfaceVariant, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.size(38.dp).clip(RoundedCornerShape(50)).background(cs.onSurface.copy(alpha = 0.1f)), Alignment.Center) {
            Icon(if (ep.unaired) Ti.Clock else Ti.Play, null, Modifier.size(20.dp), tint = cs.onSurface)
        }
    }
}
