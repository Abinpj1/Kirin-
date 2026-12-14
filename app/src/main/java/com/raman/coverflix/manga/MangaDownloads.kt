package com.raman.coverflix.manga

import android.content.Context
import android.net.ConnectivityManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.raman.coverflix.data.CrashGuard
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.File

/** Downloads one page image into [target] (atomically), resolving its image URL first when the source needs that. */
suspend fun fetchPageImage(source: Source, page: Page, target: File) = withContext(Dispatchers.IO) {
    if (target.length() > 0) return@withContext
    target.parentFile?.mkdirs()
    val response = if (source is HttpSource) {
        if (page.imageUrl.isNullOrBlank()) page.imageUrl = source.getImageUrl(page)
        source.getImage(page)
    } else {
        Injekt.get<NetworkHelper>().client.newCall(GET(page.imageUrl!!)).awaitSuccess()
    }
    val tmp = File(target.path + ".part")
    try {
        response.use { r -> tmp.outputStream().use { out -> r.body.byteStream().copyTo(out) } }
        if (tmp.length() == 0L || !tmp.renameTo(target)) error("Empty page")
    } finally {
        tmp.delete()
    }
}

data class DownloadItem(val mangaKey: String, val chapterUrl: String, val title: String, val chapter: String)

/** Chapter download queue. Runs while the app process is alive. */
object MangaDownloads {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main + CrashGuard.handler)
    private var root: File? = null
    private var worker: Job? = null

    val queue = mutableStateListOf<DownloadItem>()
    /** "mangaKey\nchapterUrl" of every finished chapter. */
    private val done = mutableStateMapOf<String, Boolean>()
    var progress by mutableStateOf(0f)
        private set
    var paused by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    private fun dirOf(c: Context): File = root ?: File(c.applicationContext.filesDir, "manga_downloads").also { root = it }
    fun chapterDir(c: Context, key: String, url: String) = File(dirOf(c), "${md5(key)}/${md5(url)}")
    private fun id(key: String, url: String) = "$key\n$url"

    fun isDownloaded(key: String, url: String) = done[id(key, url)] == true
    fun count(key: String) = done.keys.count { it.startsWith("$key\n") }

    /** Restores the finished set from disk (each finished folder records what it holds). */
    suspend fun load(c: Context) {
        val found = withContext(Dispatchers.IO) {
            dirOf(c).listFiles().orEmpty().flatMap { it.listFiles().orEmpty().toList() }
                .mapNotNull { File(it, ".done").takeIf { f -> f.exists() }?.readText() }
        }
        found.forEach { done[it] = true }
    }

    fun files(c: Context, key: String, url: String): List<File> =
        chapterDir(c, key, url).listFiles { f -> f.name.endsWith(".img") }.orEmpty().sortedBy { it.name }

    fun enqueue(c: Context, key: String, chapters: List<MChapter>) {
        val m = MangaStore.manga[key] ?: return
        chapters.filter { ch -> !isDownloaded(key, ch.url) && queue.none { it.mangaKey == key && it.chapterUrl == ch.url } }
            .forEach { queue.add(DownloadItem(key, it.url, m.title, it.name)) }
        paused = false
        start(c.applicationContext)
    }

    fun pause() { paused = true; worker?.cancel(); worker = null }
    fun resume(c: Context) { paused = false; error = null; start(c.applicationContext) }
    fun cancelAll() { pause(); queue.clear(); paused = false }
    fun cancel(c: Context, item: DownloadItem) {
        val running = queue.firstOrNull() == item
        if (running) worker?.cancel()
        queue.remove(item)
        if (running) { worker = null; start(c.applicationContext) }
    }

    fun delete(c: Context, key: String, url: String) {
        done.remove(id(key, url))
        chapterDir(c, key, url).deleteRecursively()
    }

    private fun metered(c: Context) = c.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered == true

    private fun start(c: Context) {
        if (worker?.isActive == true || paused) return
        worker = scope.launch {
            while (queue.isNotEmpty()) {
                if (MangaPrefs.downloadWifiOnly && metered(c)) {
                    error = "Waiting for Wi-Fi. Turn off “Download over Wi-Fi only” to use mobile data."
                    paused = true
                    break
                }
                val item = queue.first()
                try {
                    download(c, item)
                    done[id(item.mangaKey, item.chapterUrl)] = true
                    error = null
                    queue.remove(item)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    error = "${item.chapter}: ${e.message}"
                    queue.remove(item)
                }
            }
            progress = 0f
        }
    }

    private suspend fun download(c: Context, item: DownloadItem) {
        val m = MangaStore.manga[item.mangaKey] ?: return
        val chapter = m.chapters.firstOrNull { it.url == item.chapterUrl } ?: return
        val source = MangaHost.get(c).source(m.sourceId) ?: error("Source not installed")
        val pages = withContext(Dispatchers.IO) { source.getPageList(chapter.toSChapter()) }
        require(pages.isNotEmpty()) { "No pages" }
        val dir = chapterDir(c, m.key, chapter.url)
        val gate = Semaphore(MangaPrefs.parallelPages.coerceIn(1, 8))
        var finished = 0
        progress = 0f
        coroutineScope {
            pages.mapIndexed { i, page ->
                async {
                    gate.withPermit { fetchPageImage(source, page, File(dir, "%05d.img".format(i))) }
                    progress = ++finished / pages.size.toFloat()
                }
            }.awaitAll()
        }
        withContext(Dispatchers.IO) { File(dir, ".done").writeText(id(m.key, chapter.url)) }
        com.raman.coverflix.ui.DownloadExport.chapter(c, m.title, chapter.name, dir)
    }
}
