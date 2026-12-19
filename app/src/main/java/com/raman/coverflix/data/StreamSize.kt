package com.raman.coverflix.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellableContinuation

/**
 * The file size of a stream that does not say it. Asks the server for one byte of the file: the answer says how big the
 * whole file is. Playlists (HLS / DASH) and torrents have no single size and are skipped. Results are remembered.
 */
object StreamSize {
    private val cache = ConcurrentHashMap<String, String>() // url -> "2.1 GB", or "" when unknown
    private val gate = Semaphore(3)

    fun cached(url: String): String? = cache[url]?.takeIf { it.isNotEmpty() }

    suspend fun of(s: Stream): String? {
        if (s.torrent || s.external) return null
        cache[s.url]?.let { return it.ifEmpty { null } }
        val path = s.url.substringBefore('?').lowercase()
        if (path.contains(".m3u8") || path.contains(".mpd")) { cache[s.url] = ""; return null }
        val text = gate.withPermit { withTimeoutOrNull(7_000L) { fetch(s) } } ?: return null // timed out: try again later
        cache[s.url] = text
        return text.ifEmpty { null }
    }

    fun format(bytes: Long): String =
        if (bytes >= 1_073_741_824L) "%.1f GB".format(bytes / 1_073_741_824.0) else "${(bytes / 1_048_576L).coerceAtLeast(1)} MB"

    private suspend fun fetch(s: Stream): String = withContext(Dispatchers.IO) {
        try {
            val b = Request.Builder().url(s.url).get().header("Range", "bytes=0-0").header("Accept", "*/*")
            var hasUa = false
            s.headers.forEach { (k, v) -> if (k.equals("User-Agent", true)) hasUa = true; b.header(k, v) }
            if (!hasUa) b.header("User-Agent", PlaybackNet.UA)
            PlaybackNet.client.newCall(b.build()).await().use { r ->
                val ct = r.header("Content-Type").orEmpty().lowercase()
                if (r.code !in 200..299 && r.code != 416) return@use ""
                if (ct.contains("mpegurl") || ct.contains("html") || ct.contains("json")) return@use ""
                val total = r.header("Content-Range")?.substringAfter('/')?.trim()?.toLongOrNull()
                    ?: r.header("Content-Length")?.toLongOrNull()?.takeIf { r.code == 200 }
                if (total != null && total > 1_000_000L) format(total) else ""
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            ""
        }
    }

    private suspend fun Call.await(): Response = suspendCancellableCoroutine { cont: CancellableContinuation<Response> ->
        cont.invokeOnCancellation { runCatching { cancel() } }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { if (cont.isActive) cont.resumeWith(Result.failure(e)) }
            override fun onResponse(call: Call, response: Response) { cont.resume(response) }
        })
    }
}
