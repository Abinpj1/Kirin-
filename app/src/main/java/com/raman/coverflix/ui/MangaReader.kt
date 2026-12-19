package com.raman.coverflix.ui

import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Matrix
import android.graphics.Rect
import android.os.Build
import android.provider.MediaStore
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.raman.coverflix.manga.*
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.Page
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Hardware keys (volume, TV remote) are routed here by MainActivity while the reader is open. */
object ReaderKeys {
    @Volatile var handler: ((Int) -> Boolean)? = null
}

private enum class Tap { PREV, NEXT, MENU }

/** Mihon's tap-zone layouts; x / y are fractions of the screen. */
private fun tapAt(x: Float, y: Float, mode: ReadingMode): Tap {
    val paged = mode.paged
    var zones = if (paged) MangaPrefs.tapZonesPaged else MangaPrefs.tapZonesStrip
    if (zones == TapZones.DEFAULT) zones = if (mode == ReadingMode.RIGHT_TO_LEFT || mode == ReadingMode.LEFT_TO_RIGHT) TapZones.RIGHT_LEFT else TapZones.L_SHAPED
    val invert = if (paged) MangaPrefs.tapInvertPaged else MangaPrefs.tapInvertStrip
    val fx = if (invert == TapInvert.HORIZONTAL || invert == TapInvert.BOTH) 1f - x else x
    val fy = if (invert == TapInvert.VERTICAL || invert == TapInvert.BOTH) 1f - y else y
    val third = 1f / 3f
    val rtl = mode == ReadingMode.RIGHT_TO_LEFT
    return when (zones) {
        TapZones.L_SHAPED, TapZones.DEFAULT ->
            if (fy < third || (fx < third && fy < 2 * third)) Tap.PREV else if (fy >= 2 * third || fx >= 2 * third) Tap.NEXT else Tap.MENU
        TapZones.KINDLISH -> if (fy < third) Tap.MENU else if (fx < third) Tap.PREV else Tap.NEXT
        TapZones.EDGE -> if (fx < third || fx >= 2 * third) Tap.NEXT else if (fy >= 2 * third) Tap.PREV else Tap.MENU
        TapZones.RIGHT_LEFT -> if (fx < third) (if (rtl) Tap.NEXT else Tap.PREV) else if (fx >= 2 * third) (if (rtl) Tap.PREV else Tap.NEXT) else Tap.MENU
        TapZones.DISABLED -> Tap.MENU
    }
}

// ── Page decoding ──

/** Bounds of the page without its plain white / black margins, measured on a small copy. */
private fun contentRect(path: String, w: Int, h: Int): Rect {
    val full = Rect(0, 0, w, h)
    val sample = (w / 240).coerceAtLeast(1)
    val small = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = Integer.highestOneBit(sample) }) ?: return full
    val sw = small.width
    val sh = small.height
    val px = IntArray(sw * sh)
    small.getPixels(px, 0, sw, 0, 0, sw, sh)
    fun blank(c: Int): Boolean {
        val l = (android.graphics.Color.red(c) * 3 + android.graphics.Color.green(c) * 6 + android.graphics.Color.blue(c)) / 10
        return l > 235 || l < 20
    }
    fun rowBlank(y: Int) = (0 until sw).count { !blank(px[y * sw + it]) } <= sw / 100
    fun colBlank(x: Int) = (0 until sh).count { !blank(px[it * sw + x]) } <= sh / 100
    var top = 0; while (top < sh - 1 && rowBlank(top)) top++
    var bottom = sh - 1; while (bottom > top && rowBlank(bottom)) bottom--
    var left = 0; while (left < sw - 1 && colBlank(left)) left++
    var right = sw - 1; while (right > left && colBlank(right)) right--
    small.recycle()
    if (right - left < sw / 4 || bottom - top < sh / 4) return full
    val fx = w / sw.toFloat()
    val fy = h / sh.toFloat()
    return Rect((left * fx).toInt(), (top * fy).toInt(), ((right + 1) * fx).toInt().coerceAtMost(w), ((bottom + 1) * fy).toInt().coerceAtMost(h))
}

/** Decodes a page into strips of at most 2048 rows, so very tall webtoon pages never exceed bitmap / texture limits. */
@Suppress("DEPRECATION")
private fun decodePage(file: File, screenWidth: Int, crop: Boolean, rotateWide: Boolean): List<ImageBitmap> {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    val w = bounds.outWidth
    val h = bounds.outHeight
    require(w > 0 && h > 0) { "Unsupported image" }
    var sample = 1
    while (w / sample > maxOf(screenWidth * 2, 2048)) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    val rect = if (crop) contentRect(file.path, w, h) else Rect(0, 0, w, h)
    val rotate = rotateWide && rect.width() > rect.height()
    val decoder = runCatching { BitmapRegionDecoder.newInstance(file.path, false) }.getOrNull()
    val pieces = if (decoder == null) listOf(BitmapFactory.decodeFile(file.path, opts) ?: error("Unsupported image"))
    else try {
        val step = 2048 * sample
        (rect.top until rect.bottom step step).mapNotNull { y ->
            decoder.decodeRegion(Rect(rect.left, y, rect.right, minOf(y + step, rect.bottom)), opts)
        }
    } finally {
        decoder.recycle()
    }
    return pieces.map { b ->
        if (!rotate) b.asImageBitmap()
        else Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(90f) }, true).asImageBitmap()
    }
}

private fun readerColorFilter(): ColorFilter? {
    if (!MangaPrefs.grayscale && !MangaPrefs.invertColors) return null
    val matrix = ColorMatrix()
    if (MangaPrefs.grayscale) matrix.setToSaturation(0f)
    if (MangaPrefs.invertColors) matrix.timesAssign(
        ColorMatrix(floatArrayOf(-1f, 0f, 0f, 0f, 255f, 0f, -1f, 0f, 0f, 255f, 0f, 0f, -1f, 0f, 255f, 0f, 0f, 0f, 1f, 0f))
    )
    return ColorFilter.colorMatrix(matrix)
}

@Composable
private fun PageImage(
    source: Source?, page: Page, file: File, paged: Boolean, onText: Color, modifier: Modifier
) {
    val ctx = LocalContext.current
    val screenW = with(LocalDensity.current) { LocalConfiguration.current.screenWidthDp.dp.roundToPx() }
    val crop = if (paged) MangaPrefs.cropPaged else MangaPrefs.cropStrip
    val rotate = paged && MangaPrefs.rotateWide
    var attempt by remember { mutableIntStateOf(0) }
    var strips by remember(file, crop, rotate) { mutableStateOf<List<ImageBitmap>?>(null) }
    var error by remember(file) { mutableStateOf<String?>(null) }
    LaunchedEffect(file, crop, rotate, attempt) {
        error = null
        try {
            if (file.length() == 0L) fetchPageImage(source ?: error("Source not installed"), page, file)
            strips = withContext(Dispatchers.IO) { decodePage(file, screenW, crop, rotate) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            if (!file.path.startsWith(File(ctx.filesDir, "manga_downloads").path)) file.delete()
            error = e.message ?: "Couldn’t load this page"
        }
    }
    val filter = readerColorFilter()
    val loaded = strips
    when {
        error != null -> Box(modifier.heightIn(min = 320.dp), Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(error!!, Modifier.padding(24.dp), color = onText, textAlign = TextAlign.Center)
                FlixChip("Retry", true, { attempt++ })
            }
        }
        loaded == null -> Box(modifier.heightIn(min = 420.dp), Alignment.Center) { Loading() }
        !paged -> Column(modifier) {
            loaded.forEach { Image(it, null, Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth, colorFilter = filter) }
        }
        loaded.size == 1 -> {
            val image = loaded[0]
            BoxWithConstraints(modifier.clipToBounds(), Alignment.Center) {
                val wide = image.width > image.height
                var scale = MangaPrefs.scaleType
                if (scale == ScaleType.SMART) scale = if (wide) ScaleType.FIT_HEIGHT else ScaleType.FIT_SCREEN
                if (MangaPrefs.zoomWideLandscape && wide && maxWidth < maxHeight && scale == ScaleType.FIT_SCREEN) scale = ScaleType.FIT_HEIGHT
                val contentScale = when (scale) {
                    ScaleType.STRETCH -> ContentScale.FillBounds
                    ScaleType.FIT_WIDTH -> ContentScale.FillWidth
                    ScaleType.FIT_HEIGHT -> ContentScale.FillHeight
                    ScaleType.ORIGINAL -> ContentScale.None
                    else -> ContentScale.Fit
                }
                Image(image, null, Modifier.fillMaxSize(), contentScale = contentScale, colorFilter = filter)
            }
        }
        // A very tall page in paged mode: shown whole, strips sharing the height.
        else -> Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
            val total = loaded.sumOf { it.height }.toFloat()
            loaded.forEach { Image(it, null, Modifier.weight(it.height / total).fillMaxWidth(), contentScale = ContentScale.Fit, colorFilter = filter) }
        }
    }
}

private class ZoomState {
    var scale by mutableFloatStateOf(1f)
    var offset by mutableStateOf(Offset.Zero)
    var size = IntSize.Zero

    fun clamp(o: Offset, s: Float, vertical: Boolean): Offset {
        val mx = (size.width * (s - 1f) / 2f).coerceAtLeast(0f)
        val my = if (vertical) (size.height * (s - 1f) / 2f).coerceAtLeast(0f) else 0f
        return Offset(o.x.coerceIn(-mx, mx), o.y.coerceIn(-my, my))
    }

    fun set(s: Float, vertical: Boolean) {
        scale = s
        offset = clamp(offset, s, vertical)
    }
}

/** Taps, long press, pinch and pan. Drags are only consumed while zoomed, so the pager / list still scrolls. */
private fun Modifier.readerGestures(
    zoom: ZoomState, panVertical: Boolean, minScale: Float, doubleTap: Boolean,
    onTap: (Float, Float) -> Unit, onLongPress: () -> Unit
): Modifier = this
    .pointerInput(panVertical, minScale) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                zoom.size = size
                val fingers = event.changes.count { it.pressed }
                if (fingers > 1) {
                    zoom.set((zoom.scale * event.calculateZoom()).coerceIn(minScale, 5f), panVertical)
                    zoom.offset = zoom.clamp(zoom.offset + event.calculatePan(), zoom.scale, panVertical)
                    event.changes.forEach { it.consume() }
                } else if (zoom.scale > 1f) {
                    val pan = event.calculatePan()
                    val next = zoom.clamp(zoom.offset + pan, zoom.scale, panVertical)
                    val moved = next != zoom.offset
                    zoom.offset = next
                    // At the image edge (or for the list's own axis) let the pager / list take over.
                    if (moved && panVertical) event.changes.filter { it.positionChanged() }.forEach { it.consume() }
                }
            } while (event.changes.any { it.pressed })
        }
    }
    .pointerInput(doubleTap, panVertical) {
        detectTapGestures(
            onTap = { onTap(it.x / size.width, it.y / size.height) },
            onDoubleTap = if (doubleTap) ({ zoom.size = size; zoom.set(if (zoom.scale > 1f) 1f else 2.5f, panVertical) }) else null,
            onLongPress = { onLongPress() }
        )
    }

/** Keeps the window in reading mode (immersive, awake, orientation, brightness) and restores it on the way out. */
@Composable
private fun ReaderWindow(orientation: Orientation, menu: Boolean) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val activity = ctx as? Activity ?: return
    val window = activity.window
    val controller = remember { WindowCompat.getInsetsController(window, view) }
    DisposableEffect(Unit) {
        val before = activity.requestedOrientation
        onDispose {
            activity.requestedOrientation = before
            view.keepScreenOn = false
            controller.show(WindowInsetsCompat.Type.systemBars())
            window.attributes = window.attributes.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }
        }
    }
    LaunchedEffect(orientation) {
        activity.requestedOrientation = when (orientation) {
            Orientation.FREE -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            Orientation.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            Orientation.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            Orientation.LOCKED_PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            Orientation.LOCKED_LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            Orientation.REVERSE_PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT
        }
    }
    SideEffect {
        view.keepScreenOn = MangaPrefs.keepScreenOn
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (MangaPrefs.fullscreen && !menu) controller.hide(WindowInsetsCompat.Type.systemBars())
        else controller.show(WindowInsetsCompat.Type.systemBars())
        if (Build.VERSION.SDK_INT >= 28) window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = if (MangaPrefs.drawUnderCutout) WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_NEVER
        }
        val b = if (MangaPrefs.customBrightness && MangaPrefs.brightness > 0) MangaPrefs.brightness / 100f
        else if (MangaPrefs.customBrightness && MangaPrefs.brightness < 0) 0.01f
        else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        window.attributes = window.attributes.apply { screenBrightness = b }
    }
}

private fun savePage(c: Context, file: File, name: String, share: Boolean) {
    runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        val mime = bounds.outMimeType ?: "image/jpeg"
        val fileName = name.replace(Regex("[^\\w .-]"), "_") + "." + mime.substringAfter('/').replace("jpeg", "jpg")
        if (share) {
            val out = File(c.cacheDir, "manga_share/$fileName").also { it.parentFile?.mkdirs() }
            file.copyTo(out, overwrite = true)
            val uri = FileProvider.getUriForFile(c, "${c.packageName}.fileprovider", out)
            val send = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            c.startActivity(Intent.createChooser(send, "Share page"))
        } else if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, mime)
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/KIRIN")
            }
            val uri = c.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: error("No storage")
            c.contentResolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
            Toast.makeText(c, "Saved to Pictures/KIRIN", Toast.LENGTH_SHORT).show()
        } else {
            file.copyTo(File(c.getExternalFilesDir(android.os.Environment.DIRECTORY_PICTURES), fileName), overwrite = true)
            Toast.makeText(c, "Saved to the app’s pictures folder", Toast.LENGTH_SHORT).show()
        }
    }.onFailure { Toast.makeText(c, "Couldn’t save the page: ${it.message}", Toast.LENGTH_SHORT).show() }
}

/** The chapter after (delta = 1) or before (delta = -1) [current] in reading order, honouring the skip settings. */
private fun adjacent(m: Manga, current: MChapter, delta: Int): MChapter? {
    val order = m.chapters.reversed()
    var i = order.indexOfFirst { it.url == current.url }
    if (i < 0) return null
    while (true) {
        i += delta
        val c = order.getOrNull(i) ?: return null
        val filtered = c.scanlator in m.excludedScanlators ||
            (m.filterBookmark == 1 && !c.bookmark) ||
            (m.filterDownload == 1 && !MangaDownloads.isDownloaded(m.key, c.url))
        val skip = (MangaPrefs.skipRead && delta > 0 && c.read) || (MangaPrefs.skipFiltered && filtered) ||
            (MangaPrefs.skipDuplicates && c.number >= 0 && c.number == current.number)
        if (!skip) return c
    }
}

@Composable
fun MangaReaderScreen(key: String, startUrl: String, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var url by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(startUrl) }
    var startAtEnd by remember { mutableStateOf(false) }
    val m = MangaStore.manga[key]
    val chapter = m?.chapters?.firstOrNull { it.url == url }
    if (m == null || chapter == null) {
        Column(Modifier.fillMaxSize()) { MangaHeader("Reader", null, onBack); Note("This chapter is no longer available.") }
        return
    }
    androidx.compose.runtime.key(url) {
        ChapterReader(m, chapter, startAtEnd, onBack) { target, atEnd ->
            // Leaving a finished chapter: clean up and fetch ahead, as configured.
            val now = MangaStore.manga[key]?.chapters?.firstOrNull { it.url == chapter.url }
            if (now?.read == true && MangaDownloads.isDownloaded(key, chapter.url)) {
                if (MangaPrefs.downloadAhead > 0) {
                    var c: MChapter? = target
                    val ahead = ArrayList<MChapter>()
                    repeat(MangaPrefs.downloadAhead) { c?.let { ahead.add(it); c = adjacent(m, it, 1) } }
                    MangaDownloads.enqueue(ctx, key, ahead)
                }
                if (MangaPrefs.deleteAfterRead && !(MangaPrefs.keepBookmarked && now.bookmark)) MangaDownloads.delete(ctx, key, chapter.url)
            }
            startAtEnd = atEnd
            url = target.url
        }
    }
}

@Composable
private fun ChapterReader(m: Manga, chapter: MChapter, startAtEnd: Boolean, onBack: () -> Unit, goTo: (MChapter, Boolean) -> Unit) {
    val ctx = LocalContext.current
    val key = m.key
    val scope = rememberCoroutineScope()
    var pages by remember { mutableStateOf<List<Page>?>(null) }
    var files by remember { mutableStateOf<List<File>>(emptyList()) }
    var source by remember { mutableStateOf<Source?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }

    LaunchedEffect(attempt) {
        error = null
        try {
            source = MangaHost.get(ctx).source(m.sourceId)
            val local = if (MangaDownloads.isDownloaded(key, chapter.url)) MangaDownloads.files(ctx, key, chapter.url) else emptyList()
            if (local.isNotEmpty()) {
                files = local
                pages = local.map { Page() }
            } else {
                val s = source ?: error("Source not installed. Install its extension from Browse.")
                val list = withContext(Dispatchers.IO) { s.getPageList(chapter.toSChapter()) }
                require(list.isNotEmpty()) { "This chapter has no pages" }
                val dir = File(ctx.cacheDir, "manga_pages/${md5(key + chapter.url)}")
                files = list.indices.map { File(dir, "%05d.img".format(it)) }
                pages = list
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            error = e.message ?: e.javaClass.simpleName
        }
    }

    val bg = when (MangaPrefs.background) {
        ReaderBackground.BLACK -> Color.Black
        ReaderBackground.GRAY -> Color(0xFF202125)
        ReaderBackground.WHITE -> Color.White
        ReaderBackground.AUTO -> if (isSystemInDarkTheme()) Color.Black else Color.White
    }
    val onBg = if (bg == Color.White) Color.Black else Color.White
    val mode = ReadingMode.entries.firstOrNull { it.name == m.readingMode } ?: MangaPrefs.readingMode
    val orientation = Orientation.entries.firstOrNull { it.name == m.orientation } ?: MangaPrefs.orientation
    var menu by remember { mutableStateOf(false) }
    ReaderWindow(orientation, menu)

    val list = pages
    if (list == null) {
        Box(Modifier.fillMaxSize().background(bg), Alignment.Center) {
            if (error == null) Loading()
            else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(error!!, Modifier.padding(24.dp), color = onBg, textAlign = TextAlign.Center)
                BouncyButton("Retry", Ti.Refresh, { attempt++ })
                DialogLink("Back", onBack)
            }
        }
        return
    }

    val previous = adjacent(m, chapter, -1)
    val next = adjacent(m, chapter, 1)
    val start = remember { if (startAtEnd) list.lastIndex else if (chapter.read) 0 else chapter.lastPage.coerceIn(0, list.lastIndex) }
    var current by remember { mutableIntStateOf(start) }
    // Paged: index 0 = previous-chapter card, then the pages, then the next-chapter card.
    val pager = rememberPagerState(initialPage = start + 1, pageCount = { list.size + 2 })
    // Long strip: item 0 = previous-chapter card.
    val strip = rememberLazyListState(initialFirstVisibleItemIndex = start + 1)
    val zoom = remember { ZoomState() }
    var flash by remember { mutableStateOf(false) }
    var overlay by remember { mutableStateOf(MangaPrefs.showTapOverlay) }
    var settings by remember { mutableStateOf(false) }
    var actions by remember { mutableStateOf(false) }
    var modeToast by remember { mutableStateOf(MangaPrefs.showReadingMode) }

    LaunchedEffect(mode) {
        zoom.set(1f, true)
        if (mode.paged) pager.scrollToPage(current + 1) else strip.scrollToItem(current + 1)
    }
    LaunchedEffect(mode, pager) {
        if (mode.paged) snapshotFlow { pager.settledPage }.collect { p ->
            zoom.set(1f, true)
            when {
                p in 1..list.size -> current = p - 1
                !MangaPrefs.alwaysShowTransition && p > list.size && next != null -> goTo(next, false)
                !MangaPrefs.alwaysShowTransition && p == 0 && previous != null -> goTo(previous, true)
            }
        }
    }
    LaunchedEffect(mode, strip) {
        if (!mode.paged) snapshotFlow {
            val info = strip.layoutInfo
            val middle = info.viewportStartOffset + (info.viewportEndOffset - info.viewportStartOffset) * 0.6f
            info.visibleItemsInfo.lastOrNull { it.offset <= middle }?.index
        }.collect { i -> if (i != null) current = (i - 1).coerceIn(0, list.lastIndex) }
    }
    // Progress, history, preload, page flash.
    LaunchedEffect(current) {
        MangaStore.progress(key, chapter.url, current, current >= list.lastIndex)
        if (MangaPrefs.flashOnPageChange && current != start) { flash = true; delay(100); flash = false }
        val s = source ?: return@LaunchedEffect
        for (i in current + 1..minOf(current + MangaPrefs.preloadPages, list.lastIndex)) {
            runCatching { fetchPageImage(s, list[i], files[i]) }.onFailure { if (it is CancellationException) throw it }
        }
    }
    LaunchedEffect(mode) { modeToast = MangaPrefs.showReadingMode; delay(1600); modeToast = false }
    LaunchedEffect(overlay) { if (overlay) { delay(2200); overlay = false; MangaPrefs.showTapOverlay = false } }

    fun move(delta: Int) {
        zoom.set(1f, true)
        scope.launch {
            if (mode.paged) {
                val target = pager.currentPage + delta
                when {
                    target > list.size + 1 -> next?.let { goTo(it, false) }
                    target < 0 -> previous?.let { goTo(it, true) }
                    MangaPrefs.pageTransitions -> pager.animateScrollToPage(target)
                    else -> pager.scrollToPage(target)
                }
            } else {
                if (delta > 0 && !strip.canScrollForward) next?.let { goTo(it, false) }
                else if (delta < 0 && !strip.canScrollBackward) previous?.let { goTo(it, true) }
                else strip.animateScrollBy(delta * strip.layoutInfo.viewportSize.height * 0.75f)
            }
        }
    }
    fun tap(x: Float, y: Float) {
        if (menu) { menu = false; return }
        when (tapAt(x, y, mode)) {
            Tap.PREV -> move(-1)
            Tap.NEXT -> move(1)
            Tap.MENU -> menu = true
        }
    }
    fun jump(page: Int) {
        current = page
        scope.launch { if (mode.paged) pager.scrollToPage(page + 1) else strip.scrollToItem(page + 1) }
    }

    // Auto scroll (long strip) / auto page turn (paged); paused while the menu is open.
    LaunchedEffect(MangaPrefs.autoScroll, MangaPrefs.autoScrollSeconds, mode, menu) {
        if (MangaPrefs.autoScroll && !menu && !settings) while (true) {
            delay(MangaPrefs.autoScrollSeconds.coerceAtLeast(1) * 1000L)
            move(1)
        }
    }

    val latestMove by rememberUpdatedState(::move)
    DisposableEffect(mode, menu) {
        ReaderKeys.handler = handler@{ code ->
            if (menu) return@handler false
            val volume = code == KeyEvent.KEYCODE_VOLUME_DOWN || code == KeyEvent.KEYCODE_VOLUME_UP
            if (volume) {
                if (!MangaPrefs.volumeKeys) return@handler false
                val forward = (code == KeyEvent.KEYCODE_VOLUME_DOWN) != MangaPrefs.volumeKeysInverted
                latestMove(if (forward) 1 else -1)
                return@handler true
            }
            val rtl = mode == ReadingMode.RIGHT_TO_LEFT
            when (code) {
                KeyEvent.KEYCODE_DPAD_RIGHT -> latestMove(if (rtl) -1 else 1)
                KeyEvent.KEYCODE_DPAD_LEFT -> latestMove(if (rtl) 1 else -1)
                KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_PAGE_DOWN -> latestMove(1)
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_PAGE_UP -> latestMove(-1)
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_MENU -> menu = true
                else -> return@handler false
            }
            true
        }
        onDispose { ReaderKeys.handler = null }
    }
    BackHandler(enabled = menu) { menu = false }

    @Composable
    fun transition(forward: Boolean, modifier: Modifier) {
        val target = if (forward) next else previous
        Column(modifier.padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
            Text(if (forward) "Finished" else "Current", color = onBg.copy(alpha = 0.6f))
            Text(chapter.name, color = onBg, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(24.dp))
            if (target == null) Text(if (forward) "There’s no next chapter" else "There’s no previous chapter", color = onBg)
            else {
                Text(if (forward) "Next" else "Previous", color = onBg.copy(alpha = 0.6f))
                Text(target.name, color = onBg, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                val gap = if (chapter.number >= 0 && target.number >= 0) kotlin.math.abs(target.number - chapter.number).toInt() - 1 else 0
                if (gap > 0) Text("$gap chapters may be missing", color = MaterialTheme.colorScheme.error)
                Spacer(Modifier.height(16.dp))
                BouncyButton(if (forward) "Read next chapter" else "Read previous chapter", Ti.Play, { goTo(target, !forward) })
            }
        }
    }

    Box(Modifier.fillMaxSize().background(bg)) {
        val doubleTap = mode.paged || MangaPrefs.doubleTapZoom
        val gestures = Modifier.readerGestures(
            zoom, panVertical = mode.paged, minScale = if (mode.paged || MangaPrefs.disableZoomOut) 1f else 0.6f,
            doubleTap = doubleTap, onTap = ::tap, onLongPress = { if (MangaPrefs.longTapMenu) actions = true }
        )
        val zoomLayer = Modifier.graphicsLayer {
            scaleX = zoom.scale; scaleY = zoom.scale
            translationX = zoom.offset.x; translationY = zoom.offset.y
        }
        Box(Modifier.fillMaxSize().then(gestures)) {
            if (mode.paged) {
                @Composable
                fun content(i: Int) = when (i) {
                    0 -> transition(false, Modifier.fillMaxSize())
                    list.size + 1 -> transition(true, Modifier.fillMaxSize())
                    else -> PageImage(source, list[i - 1], files[i - 1], true, onBg,
                        Modifier.fillMaxSize().then(if (i == pager.currentPage) zoomLayer else Modifier))
                }
                if (mode == ReadingMode.VERTICAL) VerticalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1) { content(it) }
                else HorizontalPager(
                    pager, Modifier.fillMaxSize(), reverseLayout = mode == ReadingMode.RIGHT_TO_LEFT, beyondViewportPageCount = 1
                ) { content(it) }
            } else {
                val side = (LocalConfiguration.current.screenWidthDp * MangaPrefs.sidePadding / 100).dp
                LazyColumn(
                    Modifier.fillMaxSize().then(zoomLayer), state = strip,
                    verticalArrangement = Arrangement.spacedBy(if (mode == ReadingMode.CONTINUOUS) 12.dp else 0.dp)
                ) {
                    item { transition(false, Modifier.fillMaxWidth()) }
                    items(list.size) { i -> PageImage(source, list[i], files[i], false, onBg, Modifier.fillMaxWidth().padding(horizontal = side)) }
                    item { transition(true, Modifier.fillMaxWidth().heightIn(min = 420.dp)) }
                }
            }
        }

        // Colour filter and extra dimming sit above the pages and never take touches.
        if (MangaPrefs.colorFilter || (MangaPrefs.customBrightness && MangaPrefs.brightness < 0)) {
            androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                if (MangaPrefs.colorFilter) drawRect(
                    Color(MangaPrefs.colorFilterArgb), blendMode = when (MangaPrefs.colorFilterBlend) {
                        FilterBlend.DEFAULT -> BlendMode.SrcOver
                        FilterBlend.MULTIPLY -> BlendMode.Modulate
                        FilterBlend.SCREEN -> BlendMode.Screen
                        FilterBlend.OVERLAY -> BlendMode.Overlay
                        FilterBlend.LIGHTEN -> BlendMode.Lighten
                        FilterBlend.DARKEN -> BlendMode.Darken
                    }
                )
                if (MangaPrefs.customBrightness && MangaPrefs.brightness < 0) drawRect(Color.Black.copy(alpha = (-MangaPrefs.brightness / 100f).coerceIn(0f, 0.75f)))
            }
        }
        if (flash) Box(Modifier.fillMaxSize().background(if (MangaPrefs.flashWhite) Color.White else Color.Black))
        if (overlay) Column(Modifier.fillMaxSize()) {
            repeat(3) { row ->
                Row(Modifier.weight(1f)) {
                    repeat(3) { col ->
                        val t = tapAt((col + 0.5f) / 3f, (row + 0.5f) / 3f, mode)
                        Box(
                            Modifier.weight(1f).fillMaxHeight().background(
                                when (t) { Tap.PREV -> Color(0x66FF9800); Tap.NEXT -> Color(0x664CAF50); Tap.MENU -> Color(0x33000000) }
                            ), Alignment.Center
                        ) { Text(when (t) { Tap.PREV -> "Previous"; Tap.NEXT -> "Next"; Tap.MENU -> "Menu" }, color = Color.White) }
                    }
                }
            }
        }
        if (MangaPrefs.showPageNumber && !menu) Text(
            "${current + 1} / ${list.size}",
            Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp).background(Color.Black.copy(alpha = 0.55f), FlixCardShape).padding(horizontal = 10.dp, vertical = 2.dp),
            color = Color.White, style = MaterialTheme.typography.labelSmall
        )
        if (modeToast && !menu) Text(
            mode.label, Modifier.align(Alignment.Center).background(Color.Black.copy(alpha = 0.7f), FlixCardShape).padding(horizontal = 16.dp, vertical = 8.dp),
            color = Color.White
        )

        if (menu) {
            Column(Modifier.align(Alignment.TopCenter).background(MaterialTheme.colorScheme.background.copy(alpha = 0.94f))) {
                MangaHeader(m.title, chapter.name, onBack) {
                    GlassIconButton(if (chapter.bookmark) Ti.BookmarkFilled else Ti.Bookmark, "Bookmark chapter", {
                        MangaStore.updateChapters(key, setOf(chapter.url)) { it.copy(bookmark = !it.bookmark) }
                    }, solid = 1f)
                    val web = remember(source) { runCatching { (source as? eu.kanade.tachiyomi.source.online.HttpSource)?.getChapterUrl(chapter.toSChapter()) }.getOrNull() }
                    if (web != null) GlassIconButton(Ti.ExternalLink, "Open website", { openWeb(ctx, web) }, solid = 1f)
                }
            }
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(MaterialTheme.colorScheme.background.copy(alpha = 0.94f))
                    .navigationBarsPadding().padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                CompositionLocalProvider(LocalLayoutDirection provides if (mode == ReadingMode.RIGHT_TO_LEFT) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val rtl = mode == ReadingMode.RIGHT_TO_LEFT
                        GlassIconButton(if (rtl) Ti.SkipNext else Ti.SkipPrevious, "Previous chapter", { previous?.let { goTo(it, false) } }, solid = 1f)
                        if (list.size > 1) Slider(
                            current.toFloat(), { jump(it.toInt()) }, Modifier.weight(1f), valueRange = 0f..list.lastIndex.toFloat()
                        ) else Spacer(Modifier.weight(1f))
                        GlassIconButton(if (rtl) Ti.SkipPrevious else Ti.SkipNext, "Next chapter", { next?.let { goTo(it, false) } }, solid = 1f)
                    }
                }
                Text("Page ${current + 1} of ${list.size}", Modifier.align(Alignment.CenterHorizontally), style = MaterialTheme.typography.labelMedium)
                ChipScroller {
                    FlixChip(mode.label, false, {
                        val n = ReadingMode.entries[(mode.ordinal + 1) % ReadingMode.entries.size]
                        MangaStore.update(key) { it.copy(readingMode = n.name) }
                    })
                    FlixChip("Rotation: ${orientation.label}", false, {
                        val n = Orientation.entries[(orientation.ordinal + 1) % Orientation.entries.size]
                        MangaStore.update(key) { it.copy(orientation = n.name) }
                    })
                    FlixChip("Crop borders", if (mode.paged) MangaPrefs.cropPaged else MangaPrefs.cropStrip, {
                        if (mode.paged) MangaPrefs.cropPaged = !MangaPrefs.cropPaged else MangaPrefs.cropStrip = !MangaPrefs.cropStrip
                    })
                    FlixChip("Auto scroll", MangaPrefs.autoScroll, { MangaPrefs.autoScroll = !MangaPrefs.autoScroll })
                    FlixChip("Settings", false, { settings = true })
                }
            }
        }
    }

    if (settings) FlixDialog({ settings = false }, title = "Reader settings", actions = { DialogButton("Done", { settings = false }, primary = true) }) {
        DialogSection("This title", first = true)
        DialogOption("Use default reading mode", m.readingMode == null, { MangaStore.update(key) { it.copy(readingMode = null, orientation = null) } })
        ReadingMode.entries.forEach { r -> DialogOption(r.label, m.readingMode == r.name, { MangaStore.update(key) { it.copy(readingMode = r.name) } }) }
        ReaderSettingsContent()
    }
    if (actions) FlixDialog({ actions = false }, title = "Page ${current + 1}", actions = { DialogButton("Close", { actions = false }) }) {
        DialogLink("Save page", { actions = false; savePage(ctx, files[current], "${m.title} ${chapter.name} ${current + 1}", false) })
        DialogLink("Share page", { actions = false; savePage(ctx, files[current], "${m.title} ${chapter.name} ${current + 1}", true) })
    }
}
