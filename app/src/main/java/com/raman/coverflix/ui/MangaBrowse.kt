package com.raman.coverflix.ui

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.preference.EditTextPreference
import androidx.preference.ListPreference
import androidx.preference.MultiSelectListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceManager
import androidx.preference.TwoStatePreference
import coil.compose.AsyncImage
import com.raman.coverflix.data.AppData
import com.raman.coverflix.data.Extras
import com.raman.coverflix.manga.*
import eu.kanade.tachiyomi.source.ConfigurableSource
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.Filter
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** NSFW sources need both the manga switch and the profile's 18+ unlock. */
private fun nsfwAllowed(data: AppData) = MangaPrefs.showNsfw && data.adultUnlocked

internal fun visibleSources(c: Context, data: AppData): List<MangaSourceRef> {
    val host = MangaHost.get(c)
    host.version // subscribe
    val langs = MangaPrefs.languages
    return host.sources().filter { r ->
        (nsfwAllowed(data) || !r.nsfw) && (langs.isEmpty() || r.source.language in langs || r.source.language == "mul") &&
            r.source.id.toString() !in MangaPrefs.disabledSources
    }.sortedWith(compareBy({ it.source.id.toString() !in MangaPrefs.pinnedSources }, { it.source.language }, { it.source.name.lowercase() }))
}

/** Settings → Manga → Sources. */
@Composable
fun MangaSourcesPage(data: AppData, open: (MangaRoute) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    MangaPrefs.init(ctx)
    MangaRepos.init(ctx)
    val profile = data.activeProfileId
    LaunchedEffect(profile) {
        MangaStore.load(ctx, profile)
        MangaDownloads.load(ctx)
        MangaHost.get(ctx).ensureLoaded()
    }
    Column(Modifier.fillMaxSize()) {
        MangaHeader("Sources", "Browse and configure manga sources", onBack)
        if (MangaStore.loadedProfile != profile) Loading() else SourcesList(data, open)
    }
}

/** The installed sources. */
@Composable
fun SourcesList(data: AppData, open: (MangaRoute) -> Unit) {
    val ctx = LocalContext.current
    val sources = visibleSources(ctx, data)
    var settingsFor by remember { mutableStateOf<Source?>(null) }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = FlixDims.screenPad, end = FlixDims.screenPad, top = 6.dp, bottom = 150.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BouncyButton("Global search", Ti.Search, { open(MangaRoute.Search()) }, Modifier.weight(1f))
                BouncyButton("Extensions", Ti.Puzzle, { open(MangaRoute.Extensions) }, Modifier.weight(1f), filled = false)
            }
        }
        if (sources.isEmpty()) item { NoSourcesInfo(data) }
        items(sources, key = { "${it.pkg}:${it.source.id}" }) { ref ->
            val id = ref.source.id.toString()
            val pinned = id in MangaPrefs.pinnedSources
            Row(
                Modifier.fillMaxWidth().bounceClick { open(MangaRoute.Source(ref.source.id)) }.flixCard().padding(12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(Modifier.weight(1f)) {
                    Text(ref.source.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(ref.source.language.uppercase() + if (ref.nsfw) " · 18+" else "", color = MaterialTheme.colorScheme.mutedText, style = MaterialTheme.typography.labelSmall)
                }
                if (ref.source.supportsLatest) FlixChip("Latest", false, { open(MangaRoute.Source(ref.source.id, latest = true)) })
                GlassIconButton(if (pinned) Ti.BookmarkFilled else Ti.Bookmark, "Pin source", {
                    MangaPrefs.pinnedSources = if (pinned) MangaPrefs.pinnedSources - id else MangaPrefs.pinnedSources + id
                }, solid = 1f)
                if (ref.source is ConfigurableSource) GlassIconButton(Ti.Adjustments, "Source settings", { settingsFor = ref.source }, solid = 1f)
            }
        }
    }
    settingsFor?.let { s -> SourcePreferencesDialog(s) { settingsFor = null } }
}

private fun openManga(source: Long, s: SManga): String {
    val key = Manga.keyOf(source, s.url)
    if (MangaStore.manga[key] == null) MangaStore.put(Manga.from(source, s))
    return key
}

/** One source: popular / latest / search with the source's own filters. */
@Composable
fun MangaSourceScreen(
    data: AppData, route: MangaRoute.Source, open: (MangaRoute) -> Unit, onBack: () -> Unit,
    /** Set when the feed sits inside the Manga tab: replaces the page header, which has a back button. */
    header: (@Composable () -> Unit)? = null,
    bottomPad: androidx.compose.ui.unit.Dp = 40.dp
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val host = MangaHost.get(ctx)
    host.version // recompose once extensions finish loading
    LaunchedEffect(Unit) { host.ensureLoaded() }
    val source = host.ref(route.id)?.source
    if (source == null) {
        Column { MangaHeader("Source", null, onBack); Note("This source isn’t installed.") }
        return
    }
    Extras.init(ctx)
    LaunchedEffect(source.id) { Extras.lastMangaSource = source.id }
    var latest by remember { mutableStateOf(route.latest) }
    var query by remember { mutableStateOf("") }
    var submitted by remember { mutableStateOf("") }
    var filters by remember { mutableStateOf(runCatching { source.getFilterList() }.getOrDefault(FilterList())) }
    var filtering by remember { mutableStateOf(false) }
    var useFilters by remember { mutableStateOf(false) }
    var generation by remember { mutableIntStateOf(0) }
    val items = remember { mutableStateListOf<SManga>() }
    var page by remember { mutableIntStateOf(1) }
    var hasNext by remember { mutableStateOf(true) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var categoryFor by remember { mutableStateOf<String?>(null) }

    suspend fun load(reset: Boolean, mine: Int) {
        if (!reset && loading) return
        if (reset) { items.clear(); page = 1; hasNext = true }
        loading = true; error = null
        try {
            val result = withContext(Dispatchers.IO) {
                when {
                    submitted.isNotBlank() || useFilters -> source.getSearchManga(page, submitted, filters)
                    latest -> source.getLatestUpdates(page)
                    else -> source.getPopularManga(page)
                }
            }
            if (mine != generation) return
            val known = items.map { it.url }.toHashSet()
            items.addAll(result.mangas.filter { known.add(it.url) })
            hasNext = result.hasNextPage
            page++
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            if (mine == generation) error = e.message ?: e.javaClass.simpleName
        }
        if (mine == generation) loading = false
    }
    LaunchedEffect(latest, submitted, generation) { load(true, generation) }
    val grid = rememberLazyGridState()
    val nearEnd by remember { derivedStateOf { (grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= items.size - 6 } }
    // The next page is started from the screen's own scope. Starting it inside this effect cancelled it at once,
    // because load() flips `loading`, which is one of the effect's keys: the spinner stayed on and nothing loaded.
    LaunchedEffect(nearEnd, loading) {
        if (nearEnd && !loading && hasNext && error == null && items.isNotEmpty()) scope.launch { load(false, generation) }
    }

    Column(Modifier.fillMaxSize()) {
        if (header != null) header() else MangaHeader(source.name, source.language.uppercase(), onBack) {
            GlassIconButton(Ti.LayoutGrid, "Grid or list", { MangaPrefs.browseList = !MangaPrefs.browseList }, solid = 1f)
        }
        Row(Modifier.padding(horizontal = FlixDims.screenPad), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            DialogSearchField(query, { query = it }, "Search ${source.name}", Modifier.weight(1f))
            GlassIconButton(Ti.Search, "Search", { useFilters = false; submitted = query.trim(); generation++ }, solid = 1f)
        }
        ChipScroller {
            val plain = submitted.isBlank() && !useFilters
            FlixChip("Popular", plain && !latest, { latest = false; submitted = ""; query = ""; useFilters = false; generation++ })
            if (source.supportsLatest) FlixChip("Latest", plain && latest, { latest = true; submitted = ""; query = ""; useFilters = false; generation++ })
            if (filters.isNotEmpty()) FlixChip("Filters", useFilters, { filtering = true })
        }
        LazyVerticalGrid(
            if (MangaPrefs.browseList) androidx.compose.foundation.lazy.grid.GridCells.Fixed(1) else mangaGrid(),
            Modifier.fillMaxSize(), state = grid,
            contentPadding = PaddingValues(start = FlixDims.screenPad, end = FlixDims.screenPad, bottom = bottomPad),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val shown = if (MangaPrefs.hideInLibrary) items.filter { MangaStore.manga[Manga.keyOf(source.id, it.url)]?.inLibrary != true } else items.toList()
            itemsIndexed(shown, key = { _, m -> m.url }) { _, m ->
                val saved = MangaStore.manga[Manga.keyOf(source.id, m.url)]
                val inLib = saved?.inLibrary == true
                val click = { open(MangaRoute.Details(openManga(source.id, m))) }
                if (MangaPrefs.browseList) MangaRow(Manga.from(source.id, m), m.title, if (inLib) "In library" else "", onClick = click)
                else MangaTile(m.title, m.thumbnail_url, source.id, if (inLib) "Saved" else null, true, click, { categoryFor = openManga(source.id, m) }, dim = inLib)
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                when {
                    loading -> Loading()
                    error != null -> Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                        Note(error!!)
                        BouncyButton("Retry", Ti.Refresh, { scope.launch { load(items.isEmpty(), generation) } })
                        (source as? eu.kanade.tachiyomi.source.online.HttpSource)?.let { s ->
                            DialogLink("Open in WebView", { MangaWebViewActivity.open(ctx, s.getHomeUrl(), s.headers["User-Agent"]) })
                        }
                    }
                    items.isEmpty() -> Note("Nothing found.")
                }
            }
        }
    }
    if (filtering) FilterDialog(filters, onReset = { filters = source.getFilterList() }, onApply = {
        filtering = false; useFilters = true; submitted = query.trim(); generation++
    }) { filtering = false }
    categoryFor?.let { key -> CategoryDialog(key) { categoryFor = null } }
}

fun openWeb(ctx: Context, url: String) {
    runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { Toast.makeText(ctx, "No app can open this link", Toast.LENGTH_SHORT).show() }
}

/** Search every enabled source at once; in migration mode a tap moves the library entry there. */
@Composable
fun MangaSearchScreen(data: AppData, route: MangaRoute.Search, open: (MangaRoute) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf(route.query) }
    var submitted by remember { mutableStateOf(route.query) }
    var migrating by remember { mutableStateOf(false) }
    val results = remember { mutableStateMapOf<Long, List<SManga>>() }
    val failed = remember { mutableStateMapOf<Long, String>() }
    val sources = visibleSources(ctx, data)
    LaunchedEffect(submitted, sources.size) {
        results.clear(); failed.clear()
        if (submitted.isBlank()) return@LaunchedEffect
        val gate = Semaphore(5)
        coroutineScope {
            sources.map { ref ->
                async(Dispatchers.IO) {
                    gate.withPermit {
                        val id = ref.source.id
                        val r = runCatching { withTimeoutOrNull(30_000) { ref.source.getSearchManga(1, submitted, ref.source.getFilterList()) } }
                        withContext(Dispatchers.Main) {
                            r.getOrNull()?.let { results[id] = it.mangas } ?: run { failed[id] = r.exceptionOrNull()?.message ?: "Timed out" }
                        }
                    }
                }
            }.awaitAll()
        }
    }
    Column(Modifier.fillMaxSize()) {
        MangaHeader(if (route.migrateFrom != null) "Migrate" else "Global search", "${sources.size} sources", onBack)
        Row(Modifier.padding(horizontal = FlixDims.screenPad, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DialogSearchField(query, { query = it }, "Search all sources", Modifier.weight(1f))
            GlassIconButton(Ti.Search, "Search", { submitted = query.trim() }, solid = 1f)
        }
        if (migrating) Loading()
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp)) {
            if (submitted.isNotBlank()) items(sources, key = { it.source.id }) { ref ->
                val id = ref.source.id
                val list = results[id]
                if (list != null && list.isEmpty()) return@items
                Column(Modifier.padding(top = 18.dp)) {
                    SectionHeaderRow("${ref.source.name} · ${ref.source.language.uppercase()}")
                    when {
                        failed[id] != null -> Text(failed[id]!!, Modifier.padding(horizontal = FlixDims.screenPad), maxLines = 2, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        list == null -> Loading(Modifier.fillMaxWidth().padding(16.dp))
                        else -> LazyRow(contentPadding = PaddingValues(horizontal = FlixDims.screenPad), horizontalArrangement = Arrangement.spacedBy(FlixDims.cardGap)) {
                            items(list.distinctBy { it.url }, key = { it.url }) { m ->
                                Box(Modifier.width(FlixDims.posterWidthCompact)) {
                                    MangaTile(m.title, m.thumbnail_url, id, null, true, {
                                        val key = openManga(id, m)
                                        val from = route.migrateFrom
                                        if (from == null) open(MangaRoute.Details(key))
                                        else if (!migrating) {
                                            migrating = true
                                            scope.launch {
                                                runCatching { MangaStore.migrate(ctx, from, key) }
                                                    .onSuccess { open(MangaRoute.Details(key)) }
                                                    .onFailure { Toast.makeText(ctx, "Migration failed: ${it.message}", Toast.LENGTH_LONG).show() }
                                                migrating = false
                                            }
                                        }
                                    })
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Extension repositories and the extensions they publish. */
@Composable
fun MangaExtensionsScreen(data: AppData, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val host = MangaHost.get(ctx)
    MangaPrefs.init(ctx)
    MangaRepos.init(ctx)
    var url by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf<String?>(null) }
    val available = remember { mutableStateListOf<MangaExtension>() }
    LaunchedEffect(Unit) { host.ensureLoaded() }
    LaunchedEffect(MangaRepos.stores.size) {
        loading = true
        val all = ArrayList<MangaExtension>()
        MangaRepos.stores.toList().forEach { s ->
            try {
                all.addAll(MangaRepos.fetch(ctx, s.url).second)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                message = "${s.name}: ${e.message}"
            }
        }
        available.clear()
        available.addAll(all.sortedByDescending { it.code }.distinctBy { it.pkg }.sortedBy { it.name.lowercase() })
        loading = false
    }
    host.version
    val installed = host.installed().associateBy { it.pkg }
    val langs = available.map { it.lang }.distinct().sorted()
    val shown = available.filter { e ->
        (nsfwAllowed(data) || !e.nsfw || e.pkg in installed) && (query.isBlank() || e.name.contains(query, true)) &&
            (MangaPrefs.languages.isEmpty() || e.lang in MangaPrefs.languages || e.lang == "all" || e.pkg in installed)
    }.sortedWith(compareBy({ e -> installed[e.pkg]?.let { if (e.code > it.code) 0 else 1 } ?: 2 }, { it.name.lowercase() }))

    fun install(e: MangaExtension) {
        busy = e.pkg
        scope.launch {
            message = runCatching { host.install(e, e.store) }.fold({ null }, { "${e.name}: ${it.message}" })
            busy = null
        }
    }

    Column(Modifier.fillMaxSize()) {
        MangaHeader("Extensions", "${installed.size} installed", onBack)
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = FlixDims.screenPad, end = FlixDims.screenPad, bottom = 150.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Column(Modifier.fillMaxWidth().flixCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Extension repository", fontWeight = FontWeight.Bold)
                    Text("Extensions are third-party code that runs inside Reikai. Only add repositories you trust.", color = MaterialTheme.colorScheme.mutedText, style = MaterialTheme.typography.bodySmall)
                    ProfileField(url, { url = it }, "https://…/index.pb or index.min.json")
                    BouncyButton(if (busy == "repo") "Adding…" else "Add repository", Ti.Plus, {
                        if (url.isNotBlank() && busy == null) {
                            busy = "repo"
                            scope.launch {
                                runCatching { MangaRepos.fetch(ctx, url) }
                                    .onSuccess { MangaRepos.put(it.first); url = ""; message = null }
                                    .onFailure { message = it.message ?: "Couldn’t read that repository" }
                                busy = null
                            }
                        }
                    }, Modifier.fillMaxWidth())
                }
            }
            items(MangaRepos.stores.toList(), key = { it.url }) { s ->
                Row(Modifier.fillMaxWidth().flixCard().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(s.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                    FlixChip("Remove", false, { MangaRepos.remove(s) })
                }
            }
            message?.let { m -> item { InfoCard(m) } }
            item {
                Column {
                    DialogSearchField(query, { query = it }, "Search extensions")
                    if (langs.size > 1) androidx.compose.foundation.lazy.LazyRow(
                        Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        item { FlixChip("All languages", MangaPrefs.languages.isEmpty(), { MangaPrefs.languages = emptySet() }) }
                        items(langs) { l ->
                            FlixChip(l.uppercase(), l in MangaPrefs.languages, {
                                MangaPrefs.languages = if (l in MangaPrefs.languages) MangaPrefs.languages - l else MangaPrefs.languages + l
                            })
                        }
                    }
                }
            }
            if (loading) item { Loading() }
            // Installed extensions whose repository is gone can still be removed.
            items(installed.values.filter { i -> available.none { it.pkg == i.pkg } }.toList(), key = { "local:" + it.pkg }) { i ->
                Row(Modifier.fillMaxWidth().flixCard().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(i.pkg.substringAfter("extension."), Modifier.weight(1f), maxLines = 1)
                    FlixChip("Uninstall", false, { host.uninstall(i.pkg) })
                }
            }
            items(shown, key = { it.pkg }) { e ->
                val have = installed[e.pkg]
                Row(Modifier.fillMaxWidth().flixCard().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(e.iconUrl, null, Modifier.size(40.dp))
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(e.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold)
                        Text("${e.lang.uppercase()} · ${e.version}${if (e.nsfw) " · 18+" else ""}", color = MaterialTheme.colorScheme.mutedText, style = MaterialTheme.typography.labelSmall)
                    }
                    when {
                        busy == e.pkg -> Text("Installing…", style = MaterialTheme.typography.labelMedium)
                        have == null -> FlixChip("Install", true, { if (busy == null) install(e) })
                        else -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (e.code > have.code) FlixChip("Update", true, { if (busy == null) install(e) })
                            FlixChip("Uninstall", false, { host.uninstall(e.pkg) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterDialog(filters: FilterList, onReset: () -> Unit, onApply: () -> Unit, onDismiss: () -> Unit) {
    var tick by remember(filters) { mutableIntStateOf(0) }
    FlixDialog(onDismiss, title = "Filters", actions = {
        DialogButton("Reset", onReset)
        DialogButton("Apply", onApply, primary = true)
    }) {
        key(tick, filters) { filters.forEach { FilterRow(it) { tick++ } } }
    }
}

@Composable
private fun FilterRow(filter: Filter<*>, changed: () -> Unit) {
    when (filter) {
        is Filter.Header -> DialogSection(filter.name)
        is Filter.Separator -> Spacer(Modifier.height(12.dp))
        is Filter.CheckBox -> SwitchRow(filter.name, "", filter.state) { filter.state = it; changed() }
        is Filter.TriState -> Row(Modifier.fillMaxWidth().clickable { filter.state = (filter.state + 1) % 3; changed() }.padding(vertical = 10.dp)) {
            Text(filter.name, Modifier.weight(1f))
            Text(listOf("Any", "Include", "Exclude")[filter.state.coerceIn(0, 2)], color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        }
        is Filter.Text -> Column(Modifier.padding(vertical = 4.dp)) { ProfileField(filter.state, { filter.state = it; changed() }, filter.name) }
        is Filter.Select<*> -> {
            DialogSection(filter.name)
            androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(filter.values.size) { i -> FlixChip(filter.values[i].toString(), filter.state == i, { filter.state = i; changed() }) }
            }
        }
        is Filter.Sort -> {
            DialogSection(filter.name)
            filter.values.forEachIndexed { i, v ->
                val sel = filter.state?.index == i
                val asc = filter.state?.ascending == true
                DialogOption(v, sel, { filter.state = Filter.Sort.Selection(i, if (sel) !asc else false); changed() },
                    subtitle = if (sel) (if (asc) "Ascending" else "Descending") else null)
            }
        }
        is Filter.Group<*> -> {
            DialogSection(filter.name)
            filter.state.forEach { child -> if (child is Filter<*>) FilterRow(child, changed) }
        }
    }
}

/** Renders a source's own AndroidX preference screen in Reikai's dialog style. */
@Composable
private fun SourcePreferencesDialog(source: Source, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val screen = remember(source.id) {
        runCatching {
            @Suppress("RestrictedApi")
            val manager = PreferenceManager(ctx).apply { sharedPreferencesName = "source_${source.id}" }
            @Suppress("RestrictedApi")
            manager.createPreferenceScreen(ctx).also { (source as ConfigurableSource).setupPreferenceScreen(it) }
        }.getOrNull()
    }
    var tick by remember { mutableIntStateOf(0) }
    FlixDialog(onDismiss, title = source.name, actions = { DialogButton("Done", onDismiss, primary = true) }) {
        if (screen == null) Note("This source’s settings couldn’t be opened.")
        else key(tick) {
            (0 until screen.preferenceCount).forEach { PreferenceRow(screen.getPreference(it)) { tick++ } }
        }
    }
}

@Composable
private fun PreferenceRow(p: Preference, changed: () -> Unit) {
    val title = p.title?.toString().orEmpty()
    fun accept(v: Any, apply: () -> Unit) {
        if (p.onPreferenceChangeListener?.onPreferenceChange(p, v) != false) apply()
        changed()
    }
    when (p) {
        is TwoStatePreference -> SwitchRow(title, p.summary?.toString().orEmpty(), p.isChecked) { v -> accept(v) { p.isChecked = v } }
        is ListPreference -> {
            DialogSection(title)
            p.entries?.forEachIndexed { i, label ->
                val value = p.entryValues?.getOrNull(i)?.toString() ?: return@forEachIndexed
                DialogOption(label.toString(), p.value == value, { accept(value) { p.value = value } })
            }
        }
        is MultiSelectListPreference -> {
            DialogSection(title)
            p.entries?.forEachIndexed { i, label ->
                val value = p.entryValues?.getOrNull(i)?.toString() ?: return@forEachIndexed
                val on = value in p.values
                SwitchRow(label.toString(), "", on) { v ->
                    val next = if (v) p.values + value else p.values - value
                    accept(next) { p.values = next }
                }
            }
        }
        is EditTextPreference -> {
            var text by remember { mutableStateOf(p.text.orEmpty()) }
            DialogSection(title)
            ProfileField(text, { text = it }, title)
            FlixChip("Save", text != p.text.orEmpty(), { accept(text) { p.text = text } })
        }
        else -> DialogSection(title)
    }
}


/** "No sources yet", but with the real reason: nothing installed, an extension that failed to start, or a filter hiding them. */
@Composable
private fun NoSourcesInfo(data: AppData) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val host = MangaHost.get(ctx)
    host.version // re-read after a reload
    val all = host.sources()
    val installed = host.installed().size
    val problems = host.problems()
    val hiddenAdult = all.count { it.nsfw && !nsfwAllowed(data) }
    val langs = MangaPrefs.languages
    val hiddenLang = all.count { r -> !(langs.isEmpty() || r.source.language in langs || r.source.language == "mul") }
    val hiddenOff = all.count { it.source.id.toString() in MangaPrefs.disabledSources }
    val lines = ArrayList<String>()
    if (installed == 0) lines.add("No extension is installed yet. Open Extensions, add a repository and install one.")
    else if (all.isEmpty()) lines.add("$installed extension(s) installed, but none of them started.")
    else lines.add("${all.size} source(s) are loaded, but all of them are hidden:")
    if (hiddenAdult > 0) {
        val todo = ArrayList<String>()
        if (!MangaPrefs.showNsfw) todo.add("turn on \u201CShow 18+ sources\u201D in Settings \u2192 Manga settings \u2192 Browse")
        if (!data.adultUnlocked) todo.add("turn on 18+ content in Settings \u2192 Security")
        lines.add("• $hiddenAdult hidden because they are 18+. To show them: " + todo.joinToString(" and "))
    }
    if (hiddenLang > 0) lines.add("• $hiddenLang hidden by the language filter. Tap \u201CReset language filter\u201D below.")
    if (hiddenOff > 0) lines.add("• $hiddenOff turned off in Manga settings \u2192 Enabled sources.")
    problems.forEach { lines.add("• $it") }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Note(lines.joinToString("\n"))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (installed > 0) FlixChip("Reload extensions", true, { scope.launch { host.reloadAll() } })
            if (langs.isNotEmpty()) FlixChip("Reset language filter", false, { MangaPrefs.languages = emptySet() })
        }
    }
}
