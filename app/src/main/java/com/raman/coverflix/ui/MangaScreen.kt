package com.raman.coverflix.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import com.raman.coverflix.data.Extras
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.raman.coverflix.data.AppData
import com.raman.coverflix.manga.*
import kotlinx.coroutines.launch

/** What the Manga tab shows: the feed of the current source, or one of the pages from the three-dot menu. */
private const val FEED = 0
private const val LIBRARY = 1
private const val UPDATES = 2
private const val HISTORY = 3
private const val DOWNLOADS = 4

/** The Manga tab: opens straight into the last used source. Library, Updates, History, Downloads and Browse sources live in the three-dot menu. */
@Composable
fun MangaScreen(data: AppData, gridState: LazyGridState, open: (MangaRoute) -> Unit, onSources: () -> Unit) {
    val ctx = LocalContext.current
    MangaPrefs.init(ctx)
    MangaRepos.init(ctx)
    Extras.init(ctx)
    val cs = MaterialTheme.colorScheme
    val profile = data.activeProfileId
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(profile) {
        MangaStore.load(ctx, profile)
        MangaDownloads.load(ctx)
        MangaHost.get(ctx).ensureLoaded()
        ready = true
    }
    var view by rememberSaveable { mutableIntStateOf(FEED) }
    var menu by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    val sources = visibleSources(ctx, data)
    val current = sources.firstOrNull { it.source.id == Extras.lastMangaSource } ?: sources.firstOrNull()
    val active = LocalRouteActive.current
    // Back closes the menu first, then returns from a page to the source feed.
    BackHandler(enabled = active && (menu || view != FEED)) { if (menu) menu = false else view = FEED }

    fun go(v: Int) { view = v; menu = false }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            FlixTopBar("Manga", 1f) {
                GlassIconButton(Ti.Search, "Search manga", { open(MangaRoute.Search()) }, solid = 1f)
                GlassIconButton(Ti.DotsHorizontal, "More", { menu = !menu }, solid = 1f)
            }
            when {
                !ready || MangaStore.loadedProfile != profile -> Loading()
                view == FEED && current != null -> key(current.source.id) {
                    MangaSourceScreen(
                        data, MangaRoute.Source(current.source.id), open, onBack = {},
                        header = { SourceBar(current, sources.size > 1) { picking = true } },
                        bottomPad = 150.dp
                    )
                }
                view == FEED -> LibraryGrid(gridState, open, onSources)
                else -> {
                    SectionBar(
                        when (view) { LIBRARY -> "Library"; UPDATES -> "Updates"; HISTORY -> "History"; else -> "Downloads" }
                    ) { view = FEED }
                    when (view) {
                        LIBRARY -> LibraryGrid(gridState, open, onSources)
                        UPDATES -> UpdatesList(open)
                        HISTORY -> HistoryList(open)
                        else -> DownloadsList()
                    }
                }
            }
        }

        // Dim the page behind the menu; tapping it closes the menu.
        AnimatedVisibility(menu, enter = fadeIn(tween(160)), exit = fadeOut(tween(120))) {
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { menu = false }
            )
        }
        AnimatedVisibility(
            menu,
            modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = 58.dp, end = 14.dp),
            enter = fadeIn(tween(160)) + scaleIn(
                initialScale = 0.82f, transformOrigin = TransformOrigin(1f, 0f),
                animationSpec = spring(dampingRatio = 0.72f, stiffness = 520f)
            ) + expandVertically(expandFrom = Alignment.Top, animationSpec = tween(220)),
            exit = fadeOut(tween(110)) + scaleOut(targetScale = 0.9f, transformOrigin = TransformOrigin(1f, 0f), animationSpec = tween(130))
        ) {
            val shape = RoundedCornerShape(22.dp)
            Column(
                Modifier.width(236.dp).clip(shape).background(cs.surfaceContainerHighest).border(1.dp, cs.outlineVariant.copy(alpha = 0.5f), shape).padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (current != null) MenuRow(Ti.LayoutGrid, current.source.name, view == FEED) { go(FEED) }
                MenuRow(Ti.Book, "Library", view == LIBRARY) { go(LIBRARY) }
                MenuRow(Ti.Bell, "Updates", view == UPDATES) { go(UPDATES) }
                MenuRow(Ti.History, "History", view == HISTORY) { go(HISTORY) }
                MenuRow(Ti.Download, "Downloads", view == DOWNLOADS) { go(DOWNLOADS) }
                Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp).height(1.dp).background(cs.outlineVariant.copy(alpha = 0.5f)))
                MenuRow(Ti.Puzzle, "Browse sources", false) { menu = false; onSources() }
            }
        }
    }

    if (picking) FlixDialog({ picking = false }, title = "Choose source", actions = { DialogButton("Close", { picking = false }, primary = true) }) {
        sources.forEach { r ->
            DialogOption(
                r.source.name, r.source.id == current?.source?.id,
                { Extras.lastMangaSource = r.source.id; view = FEED; picking = false },
                subtitle = r.source.language.uppercase() + if (r.nsfw) " · 18+" else ""
            )
        }
    }
}

/** The selected source's name, tap to switch, plus the grid / list switch. */
@Composable
private fun SourceBar(ref: MangaSourceRef, canSwitch: Boolean, onPick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(horizontal = FlixDims.screenPad, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            Modifier.weight(1f).bounceClick { if (canSwitch) onPick() }.flixCard().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(Modifier.weight(1f)) {
                Text(ref.source.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    ref.source.language.uppercase() + if (ref.nsfw) " · 18+" else "",
                    color = cs.mutedText, style = MaterialTheme.typography.labelSmall
                )
            }
            if (canSwitch) Icon(Ti.ChevronDown, "Switch source", tint = cs.mutedText)
        }
        GlassIconButton(Ti.LayoutGrid, "Grid or list", { MangaPrefs.browseList = !MangaPrefs.browseList }, solid = 1f)
    }
}

/** Title row of a page opened from the menu, with a way back to the feed. */
@Composable
private fun SectionBar(title: String, onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = FlixDims.screenPad, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        GlassIconButton(Ti.ArrowLeft, "Back to source", onBack, solid = 1f)
        Text(title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun MenuRow(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val tint = if (selected) cs.primary else cs.onSurface
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(if (selected) cs.primary.copy(alpha = 0.16f) else Color.Transparent)
            .bounceClick(onClick).padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = tint)
        Text(label, color = tint, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun filtered(list: List<Manga>): List<Manga> {
    fun pass(f: TriFilter, v: Boolean) = f == TriFilter.OFF || (f == TriFilter.YES) == v
    val out = list.filter { m ->
        pass(MangaPrefs.filterDownloaded, MangaDownloads.count(m.key) > 0) &&
            pass(MangaPrefs.filterUnread, m.unread > 0) &&
            pass(MangaPrefs.filterStarted, m.started) &&
            pass(MangaPrefs.filterBookmarked, m.chapters.any { it.bookmark }) &&
            pass(MangaPrefs.filterCompleted, m.status == eu.kanade.tachiyomi.source.model.SManga.COMPLETED)
    }
    val sorted = when (MangaPrefs.sort) {
        LibrarySort.TITLE -> out.sortedBy { it.title.lowercase() }
        LibrarySort.LAST_READ -> out.sortedBy { it.lastRead }
        LibrarySort.LAST_UPDATE -> out.sortedBy { it.updatedAt }
        LibrarySort.UNREAD -> out.sortedBy { it.unread }
        LibrarySort.TOTAL -> out.sortedBy { it.chapters.size }
        LibrarySort.ADDED -> out.sortedBy { it.addedAt }
    }
    return if (MangaPrefs.sortAscending) sorted else sorted.reversed()
}

@Composable
private fun LibraryGrid(state: LazyGridState, open: (MangaRoute) -> Unit, onBrowse: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var category by rememberSaveable { mutableIntStateOf(-1) }
    var query by rememberSaveable { mutableStateOf("") }
    var options by remember { mutableStateOf(false) }
    val all = MangaStore.library
    val shown = filtered(all)
        .filter { category == -1 || (category == 0 && it.categories.isEmpty()) || category in it.categories }
        .filter { m -> query.isBlank() || m.title.contains(query, true) || m.author.orEmpty().contains(query, true) || m.genres.any { it.equals(query, true) } }
    val resume = all.filter { it.lastRead > 0 && it.nextUnread() != null }.maxByOrNull { it.lastRead }
    val list = MangaPrefs.display == LibraryDisplay.LIST

    LazyVerticalGrid(
        if (list) androidx.compose.foundation.lazy.grid.GridCells.Fixed(1) else mangaGrid(),
        Modifier.fillMaxSize(), state = state,
        contentPadding = PaddingValues(start = FlixDims.screenPad, end = FlixDims.screenPad, bottom = 150.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DialogSearchField(query, { query = it }, "Search your library", Modifier.weight(1f))
                    GlassIconButton(Ti.Category, "Sort and filter", { options = true }, solid = 1f)
                    GlassIconButton(Ti.Refresh, "Update library", {
                        scope.launch { MangaStore.updateLibrary(ctx, category.takeIf { it > 0 }) }
                    }, solid = 1f)
                }
                MangaStore.updating?.let { Text("Updating $it", color = MaterialTheme.colorScheme.primary, maxLines = 1, style = MaterialTheme.typography.labelMedium) }
                if (MangaStore.updating == null && MangaStore.updateErrors > 0)
                    Text("${MangaStore.updateErrors} titles couldn’t be updated", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
                if (MangaStore.categories.isNotEmpty()) Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FlixChip("All (${all.size})", category == -1, { category = -1 })
                    if (all.any { it.categories.isEmpty() }) FlixChip("Default", category == 0, { category = 0 })
                    MangaStore.categories.forEach { c -> FlixChip("${c.name} (${all.count { c.id in it.categories }})", category == c.id, { category = c.id }) }
                }
                if (MangaPrefs.showContinue && resume != null && query.isBlank()) {
                    val next = resume.nextUnread()!!
                    Row(
                        Modifier.fillMaxWidth().bounceClick { open(MangaRoute.Reader(resume.key, next.url)) }.flixCard().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MangaCover(resume.thumbnail, resume.sourceId, resume.title, Modifier.size(52.dp, 76.dp))
                        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                            Text("Continue reading", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            Text(resume.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold)
                            Text(next.name, maxLines = 1, color = MaterialTheme.colorScheme.mutedText, style = MaterialTheme.typography.bodySmall)
                        }
                        androidx.compose.material3.Icon(Ti.Play, "Resume", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
        if (all.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Note("Your library is empty. Add an extension repository, install a source, then save titles here.")
                BouncyButton("Browse sources", Ti.Search, onBrowse)
            }
        }
        items(shown, key = { it.key }) { m ->
            val badges = listOfNotNull(
                m.unread.takeIf { MangaPrefs.unreadBadge && it > 0 }?.toString(),
                MangaDownloads.count(m.key).takeIf { MangaPrefs.downloadBadge && it > 0 }?.let { "↓$it" }
            ).joinToString("  ").ifBlank { null }
            if (list) MangaRow(m, m.title, if (badges == null) m.statusLabel else "${m.statusLabel} · $badges") { open(MangaRoute.Details(m.key)) }
            else MangaTile(m.title, m.thumbnail, m.sourceId, badges, MangaPrefs.display == LibraryDisplay.COMPACT, { open(MangaRoute.Details(m.key)) })
        }
    }
    if (options) LibraryOptionsDialog { options = false }
}

@Composable
fun MangaRow(m: Manga, title: String, subtitle: String, trailing: @Composable () -> Unit = {}, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().bounceClick(onClick).flixCard().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
        MangaCover(m.thumbnail, m.sourceId, m.title, Modifier.size(44.dp, 64.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold)
            Text(subtitle, maxLines = 2, color = MaterialTheme.colorScheme.mutedText, style = MaterialTheme.typography.bodySmall)
        }
        trailing()
    }
}

@Composable
private fun PaddedList(content: LazyListScope.() -> Unit) = LazyColumn(
    Modifier.fillMaxSize(),
    contentPadding = PaddingValues(start = FlixDims.screenPad, end = FlixDims.screenPad, top = 6.dp, bottom = 150.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp), content = content
)

private fun day(t: Long): String = android.text.format.DateUtils.getRelativeTimeSpanString(
    t, System.currentTimeMillis(), android.text.format.DateUtils.DAY_IN_MILLIS
).toString()

@Composable
private fun UpdatesList(open: (MangaRoute) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val updates = MangaStore.library.flatMap { m -> m.chapters.filter { it.fetchedAt > 0 }.map { m to it } }
        .sortedByDescending { it.second.fetchedAt }.take(200)
    PaddedList {
        item { BouncyButton(MangaStore.updating?.let { "Updating $it" } ?: "Check for new chapters", Ti.Refresh, { scope.launch { MangaStore.updateLibrary(ctx) } }, Modifier.fillMaxWidth()) }
        if (updates.isEmpty()) item { Note("No new chapters yet.") }
        items(updates, key = { it.first.key + it.second.url }) { (m, c) ->
            MangaRow(m, m.title, "${c.name} · ${day(c.fetchedAt)}${if (c.read) " · Read" else ""}", trailing = {
                if (!MangaDownloads.isDownloaded(m.key, c.url)) GlassIconButton(Ti.Download, "Download", { MangaDownloads.enqueue(ctx, m.key, listOf(c)) }, solid = 1f)
            }) { open(MangaRoute.Reader(m.key, c.url)) }
        }
    }
}

@Composable
private fun HistoryList(open: (MangaRoute) -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    val history = MangaStore.manga.values.filter { it.lastRead > 0 }.sortedByDescending { it.lastRead }
    PaddedList {
        if (MangaPrefs.incognito) item { InfoCard("Incognito mode is on: reading is not recorded.") }
        if (history.isEmpty()) item { Note("Nothing read yet.") }
        else item { FlixChip("Clear history", false, { confirm = true }) }
        items(history, key = { it.key }) { m ->
            val c = m.chapters.maxBy { it.readAt }
            MangaRow(m, m.title, "${c.name} · page ${c.lastPage + 1} · ${day(c.readAt)}", trailing = {
                GlassIconButton(Ti.Trash, "Remove from history", { MangaStore.removeHistory(m.key) }, solid = 1f)
            }) { open(MangaRoute.Reader(m.key, c.url)) }
        }
    }
    if (confirm) FlixDialog({ confirm = false }, title = "Clear reading history?", actions = {
        DialogButton("Cancel", { confirm = false })
        DialogButton("Clear", { MangaStore.clearHistory(); confirm = false }, primary = true, danger = true)
    })
}

@Composable
private fun DownloadsList() {
    val ctx = LocalContext.current
    PaddedList {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (MangaDownloads.paused) FlixChip("Resume", true, { MangaDownloads.resume(ctx) })
                else if (MangaDownloads.queue.isNotEmpty()) FlixChip("Pause", false, { MangaDownloads.pause() })
                if (MangaDownloads.queue.isNotEmpty()) FlixChip("Cancel all", false, { MangaDownloads.cancelAll() })
            }
        }
        MangaDownloads.error?.let { e -> item { InfoCard(e) } }
        if (MangaDownloads.queue.isEmpty()) item { Note("The download queue is empty. Downloaded chapters open offline from each title.") }
        items(MangaDownloads.queue.toList(), key = { it.mangaKey + it.chapterUrl }) { item ->
            val m = MangaStore.manga[item.mangaKey] ?: return@items
            val active = MangaDownloads.queue.firstOrNull() == item && !MangaDownloads.paused
            MangaRow(m, item.title, item.chapter + if (active) " · ${(MangaDownloads.progress * 100).toInt()}%" else " · Queued", trailing = {
                GlassIconButton(Ti.Trash, "Cancel", { MangaDownloads.cancel(ctx, item) }, solid = 1f)
            }) {}
        }
    }
}

@Composable
private fun LibraryOptionsDialog(onDismiss: () -> Unit) {
    FlixDialog(onDismiss, title = "Sort & filter", actions = { DialogButton("Done", onDismiss, primary = true) }) {
        DialogSection("Sort by", first = true)
        LibrarySort.entries.forEach { s ->
            val selected = MangaPrefs.sort == s
            DialogOption(s.label, selected, {
                if (selected) MangaPrefs.sortAscending = !MangaPrefs.sortAscending else MangaPrefs.sort = s
            }, subtitle = if (selected) (if (MangaPrefs.sortAscending) "Ascending · tap to reverse" else "Descending · tap to reverse") else null)
        }
        DialogSection("Filters")
        TriRow("Downloaded", MangaPrefs.filterDownloaded) { MangaPrefs.filterDownloaded = it }
        TriRow("Unread", MangaPrefs.filterUnread) { MangaPrefs.filterUnread = it }
        TriRow("Started", MangaPrefs.filterStarted) { MangaPrefs.filterStarted = it }
        TriRow("Bookmarked", MangaPrefs.filterBookmarked) { MangaPrefs.filterBookmarked = it }
        TriRow("Completed", MangaPrefs.filterCompleted) { MangaPrefs.filterCompleted = it }
    }
}

@Composable
fun TriRow(label: String, value: TriFilter, onChange: (TriFilter) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        FlixChip(value.label, value != TriFilter.OFF, { onChange(TriFilter.entries[(value.ordinal + 1) % 3]) })
    }
}
