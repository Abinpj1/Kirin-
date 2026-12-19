package com.raman.coverflix.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.raman.coverflix.data.AppData
import com.raman.coverflix.manga.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Choice(title: String, options: List<T>, selected: T, label: (T) -> String, onPick: (T) -> Unit) {
    Text(title, Modifier.padding(top = 12.dp, bottom = 8.dp), fontWeight = FontWeight.Bold)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o -> FlixChip(label(o), o == selected, { onPick(o) }) }
    }
}

@Composable
private fun SliderRow(title: String, value: Int, range: IntRange, suffix: String = "", onChange: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Row {
            Text(title, Modifier.weight(1f), fontWeight = FontWeight.Bold)
            Text("$value$suffix", color = MaterialTheme.colorScheme.primary)
        }
        Slider(value.toFloat(), { onChange(it.toInt()) }, valueRange = range.first.toFloat()..range.last.toFloat())
    }
}

@Composable
private fun Toggle(title: String, value: Boolean, subtitle: String = "", onChange: (Boolean) -> Unit) =
    SwitchRow(title, subtitle, value, onChange)

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().flixCard().padding(16.dp)) {
        SectionHeader(title, Modifier.padding(bottom = 8.dp))
        content()
    }
}

/** Every reader option; shown in Settings and inside the reader. */
@Composable
fun ReaderSettingsContent() {
    val p = MangaPrefs
    Column {
        Choice("Default reading mode", ReadingMode.entries, p.readingMode, { it.label }) { p.readingMode = it }
        Choice("Default rotation", Orientation.entries, p.orientation, { it.label }) { p.orientation = it }
        Choice("Background", ReaderBackground.entries, p.background, { it.label }) { p.background = it }
        Toggle("Fullscreen", p.fullscreen) { p.fullscreen = it }
        Toggle("Draw into the camera cutout", p.drawUnderCutout) { p.drawUnderCutout = it }
        Toggle("Keep screen on", p.keepScreenOn) { p.keepScreenOn = it }
        Toggle("Show page number", p.showPageNumber) { p.showPageNumber = it }
        Toggle("Show reading mode on open", p.showReadingMode) { p.showReadingMode = it }
        Toggle("Animate page turns", p.pageTransitions) { p.pageTransitions = it }
        Toggle("Flash on page change", p.flashOnPageChange, "Helps e-ink screens") { p.flashOnPageChange = it }
        if (p.flashOnPageChange) Toggle("White flash", p.flashWhite) { p.flashWhite = it }
        Toggle("Always show chapter transition", p.alwaysShowTransition) { p.alwaysShowTransition = it }
        Toggle("Skip read chapters", p.skipRead) { p.skipRead = it }
        Toggle("Skip filtered chapters", p.skipFiltered) { p.skipFiltered = it }
        Toggle("Skip duplicate chapters", p.skipDuplicates) { p.skipDuplicates = it }
        SliderRow("Pages to preload", p.preloadPages, 1..12) { p.preloadPages = it }

        DialogSection("Paged")
        Choice("Scale type", ScaleType.entries, p.scaleType, { it.label }) { p.scaleType = it }
        Choice("Tap zones", TapZones.entries, p.tapZonesPaged, { it.label }) { p.tapZonesPaged = it }
        Choice("Invert taps", TapInvert.entries, p.tapInvertPaged, { it.label }) { p.tapInvertPaged = it }
        Toggle("Crop borders", p.cropPaged) { p.cropPaged = it }
        Toggle("Rotate wide pages to fit", p.rotateWide) { p.rotateWide = it }
        Toggle("Zoom wide pages in portrait", p.zoomWideLandscape) { p.zoomWideLandscape = it }

        DialogSection("Long strip")
        Choice("Tap zones", TapZones.entries, p.tapZonesStrip, { it.label }) { p.tapZonesStrip = it }
        Choice("Invert taps", TapInvert.entries, p.tapInvertStrip, { it.label }) { p.tapInvertStrip = it }
        SliderRow("Side padding", p.sidePadding, 0..25, "%") { p.sidePadding = it }
        Toggle("Crop borders", p.cropStrip) { p.cropStrip = it }
        Toggle("Double tap to zoom", p.doubleTapZoom) { p.doubleTapZoom = it }
        Toggle("Disable zoom out", p.disableZoomOut) { p.disableZoomOut = it }

        DialogSection("Controls")
        Toggle("Long press for page actions", p.longTapMenu) { p.longTapMenu = it }
        Toggle("Turn pages with volume keys", p.volumeKeys) { p.volumeKeys = it }
        Toggle("Invert volume keys", p.volumeKeysInverted) { p.volumeKeysInverted = it }
        Toggle("Show tap zones next time", p.showTapOverlay) { p.showTapOverlay = it }
        Toggle("Auto scroll / page turn", p.autoScroll) { p.autoScroll = it }
        SliderRow("Auto scroll interval", p.autoScrollSeconds, 1..30, " s") { p.autoScrollSeconds = it }

        DialogSection("Colour filter")
        Toggle("Custom brightness", p.customBrightness) { p.customBrightness = it }
        if (p.customBrightness) SliderRow("Brightness", p.brightness, -75..100) { p.brightness = it }
        Toggle("Colour overlay", p.colorFilter) { p.colorFilter = it }
        if (p.colorFilter) {
            val c = p.colorFilterArgb
            fun channel(shift: Int) = (c ushr shift) and 0xFF
            listOf("Red" to 16, "Green" to 8, "Blue" to 0, "Opacity" to 24).forEach { (name, shift) ->
                SliderRow(name, channel(shift), 0..255) { v -> p.colorFilterArgb = (c and (0xFF shl shift).inv()) or (v shl shift) }
            }
            Choice("Blend mode", FilterBlend.entries, p.colorFilterBlend, { it.label }) { p.colorFilterBlend = it }
        }
        Toggle("Grayscale", p.grayscale) { p.grayscale = it }
        Toggle("Invert colours", p.invertColors) { p.invertColors = it }
    }
}

/** Settings → Manga. */
@Composable
fun MangaSettingsPage(data: AppData, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    MangaPrefs.init(ctx)
    MangaRepos.init(ctx)
    val p = MangaPrefs
    LaunchedEffect(data.activeProfileId) { MangaStore.load(ctx, data.activeProfileId) }
    var reader by remember { mutableStateOf(false) }
    var newCategory by remember { mutableStateOf("") }

    fun toast(text: String) = Toast.makeText(ctx, text, Toast.LENGTH_LONG).show()
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            val text = MangaBackup.export()
            runCatching { withContext(Dispatchers.IO) { ctx.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) } } }
                .onSuccess { toast("Backup saved") }.onFailure { toast("Backup failed: ${it.message}") }
        }
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            runCatching {
                MangaStore.load(ctx, data.activeProfileId)
                val bytes = withContext(Dispatchers.IO) { ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() } }
                MangaBackup.restore(bytes)
            }.onSuccess { toast("Restored $it titles") }.onFailure { toast("Restore failed: ${it.message}") }
        }
    }

    PageScaffold("Manga settings", "Reader, library, downloads and backup", onBack) {
        item {
            Section("Reader") {
                BouncyButton("Reader settings", Ti.Adjustments, { reader = true }, Modifier.fillMaxWidth())
                Toggle("Incognito mode", p.incognito, "Don’t record history or reading progress") { p.incognito = it }
            }
        }
        item {
            Section("Library") {
                Choice("Display", LibraryDisplay.entries, p.display, { it.label }) { p.display = it }
                SliderRow("Grid columns", p.columns, 2..6) { p.columns = it }
                Toggle("Unread badges", p.unreadBadge) { p.unreadBadge = it }
                Toggle("Download badges", p.downloadBadge) { p.downloadBadge = it }
                Toggle("Continue reading card", p.showContinue) { p.showContinue = it }
                Toggle("Mark duplicate chapters read", p.markDuplicateRead) { p.markDuplicateRead = it }
            }
        }
        item {
            Section("Categories") {
                MangaStore.categories.forEachIndexed { i, c ->
                    var name by remember(c.id, c.name) { mutableStateOf(c.name) }
                    Column(Modifier.padding(bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        ProfileField(name, { name = it }, "Category name")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (name != c.name) FlixChip("Rename", true, { MangaStore.renameCategory(c.id, name) })
                            if (i > 0) FlixChip("Move up", false, { MangaStore.moveCategory(c.id, -1) })
                            if (i < MangaStore.categories.lastIndex) FlixChip("Move down", false, { MangaStore.moveCategory(c.id, 1) })
                            FlixChip("Delete", false, { MangaStore.removeCategory(c.id) })
                        }
                    }
                }
                ProfileField(newCategory, { newCategory = it }, "New category")
                FlixChip("Add", newCategory.isNotBlank(), { if (newCategory.isNotBlank()) { MangaStore.addCategory(newCategory); newCategory = "" } })
                Choice("Default category", listOf(-1, 0) + MangaStore.categories.map { it.id }, p.defaultCategory, { id ->
                    when (id) { -1 -> "Always ask"; 0 -> "None"; else -> MangaStore.categories.firstOrNull { it.id == id }?.name ?: "" }
                }) { p.defaultCategory = it }
            }
        }
        item {
            Section("Library updates") {
                fun reschedule() = MangaUpdateWorker.schedule(ctx)
                Choice("Automatic updates", listOf(0, 6, 12, 24, 48, 168), p.updateHours, {
                    when (it) { 0 -> "Off"; 24 -> "Daily"; 48 -> "Every 2 days"; 168 -> "Weekly"; else -> "Every $it h" }
                }) { p.updateHours = it; reschedule() }
                Toggle("Only on Wi-Fi", p.updateWifiOnly) { p.updateWifiOnly = it; reschedule() }
                Toggle("Notify about new chapters", p.updateNotify) { p.updateNotify = it }
                Toggle("Skip completed titles", p.skipCompletedUpdates) { p.skipCompletedUpdates = it }
                Toggle("Skip titles with unread chapters", p.skipUnreadUpdates) { p.skipUnreadUpdates = it }
                Toggle("Skip titles not started", p.skipUnstartedUpdates) { p.skipUnstartedUpdates = it }
            }
        }
        item {
            Section("Downloads") {
                Toggle("Download over Wi-Fi only", p.downloadWifiOnly) { p.downloadWifiOnly = it }
                SliderRow("Parallel pages", p.parallelPages, 1..8) { p.parallelPages = it }
                Toggle("Download new chapters", p.downloadNewChapters) { p.downloadNewChapters = it }
                SliderRow("Download ahead while reading", p.downloadAhead, 0..10, " chapters") { p.downloadAhead = it }
                Toggle("Delete after reading", p.deleteAfterRead) { p.deleteAfterRead = it }
                Toggle("Keep bookmarked chapters", p.keepBookmarked) { p.keepBookmarked = it }
            }
        }
        item {
            Section("Browse") {
                Toggle("Show 18+ sources", p.showNsfw, if (data.adultUnlocked) "" else "Also needs 18+ content turned on in Security") { p.showNsfw = it }
                Toggle("Hide titles already in library", p.hideInLibrary) { p.hideInLibrary = it }
                val host = MangaHost.get(ctx)
                host.version
                val sources = host.sources()
                if (sources.isNotEmpty()) {
                    Text("Enabled sources", Modifier.padding(top = 10.dp), fontWeight = FontWeight.Bold)
                    sources.sortedBy { it.source.name }.filter { !it.nsfw || data.adultUnlocked }.forEach { r ->
                        val id = r.source.id.toString()
                        Toggle("${r.source.name} (${r.source.language})", id !in p.disabledSources) { on ->
                            p.disabledSources = if (on) p.disabledSources - id else p.disabledSources + id
                        }
                    }
                }
            }
        }
        item {
            Section("Backup") {
                Text("Restore accepts a KIRIN manga backup or a Mihon .tachibk file.", color = MaterialTheme.colorScheme.mutedText, style = MaterialTheme.typography.bodySmall)
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlixChip("Create backup", true, { export.launch("kirin-manga-backup.json") })
                    FlixChip("Restore", false, { restore.launch(arrayOf("*/*")) })
                }
            }
        }
    }
    if (reader) FlixDialog({ reader = false }, title = "Reader settings", actions = { DialogButton("Done", { reader = false }, primary = true) }) {
        ReaderSettingsContent()
    }
}
