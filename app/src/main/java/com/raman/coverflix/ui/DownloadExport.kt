package com.raman.coverflix.ui

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.media3.common.C
import androidx.media3.common.util.UriUtil
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.exoplayer.hls.playlist.HlsMediaPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsMultivariantPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsPlaylistParser
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import com.raman.coverflix.data.CrashGuard
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.math.BigInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Copies finished downloads out of the app's private cache into the viewer's folder as ordinary files.
 * The app keeps its own copy for offline playback. DASH, DRM / SAMPLE-AES and HLS with a separate audio track
 * would need remuxing, so those stay inside the app.
 */
object DownloadExport {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + CrashGuard.handler)
    private val lock = Mutex()

    private fun done(c: Context) = c.getSharedPreferences("reikai_exports", Context.MODE_PRIVATE)
    private fun key(r: DownloadRequest) = "${r.id}\n${r.uri}"

    /** A removed download may be downloaded (and exported) again later. */
    fun forget(c: Context, id: String) {
        val p = done(c.applicationContext)
        val gone = p.all.keys.filter { it.startsWith("$id\n") }
        p.edit().apply { gone.forEach { remove(it) } }.apply()
    }

    /** Exports anything that finished while no folder was set, or while the app was closing. Main thread. */
    fun catchUp(c: Context) {
        val app = c.applicationContext
        DownloadFolder.init(app)
        if (!DownloadFolder.usable(app)) return
        val index = DownloadStore.manager(app).downloadIndex
        scope.launch {
            val finished = ArrayList<Download>()
            index.getDownloads(Download.STATE_COMPLETED).use { while (it.moveToNext()) finished.add(it.download) }
            finished.forEach { video(app, it) }
        }
    }

    fun video(c: Context, download: Download) {
        val app = c.applicationContext
        DownloadFolder.init(app)
        scope.launch {
            lock.withLock {
                val request = download.request
                if (!DownloadFolder.usable(app) || done(app).contains(key(request))) return@withLock
                val meta = DownloadStore.meta(request) ?: return@withLock
                val name = DownloadFolder.safeName(meta.label)
                var target: Uri? = null
                val message = try {
                    val plan = plan(app, request)
                    val result = if (plan == null) "${meta.label}: this stream type can only be kept inside the app"
                    else {
                        val dir = DownloadFolder.directory(app) ?: throw IOException("folder unavailable")
                        val file = DownloadFolder.create(app, dir, plan.mime, "$name.${plan.extension}")
                            ?: throw IOException("couldn't create the file")
                        target = file
                        app.contentResolver.openOutputStream(file)?.use { plan.write(it) } ?: throw IOException("couldn't open the file")
                        meta.subtitles.forEach { s ->
                            val source = Uri.parse(s.url).path?.let(::File)?.takeIf { it.exists() } ?: return@forEach
                            runCatching {
                                val sub = DownloadFolder.create(app, dir, "application/octet-stream", "$name.${s.lang}.${source.extension}")
                                    ?: return@forEach
                                app.contentResolver.openOutputStream(sub)?.use { out -> source.inputStream().use { it.copyTo(out) } }
                            }
                        }
                        "Saved ${meta.label} to ${DownloadFolder.label()}"
                    }
                    // Unsupported types are marked too, so the notice is shown once and not on every launch.
                    done(app).edit().putBoolean(key(request), true).apply()
                    result
                } catch (e: Exception) {
                    // Never leave half a video behind.
                    target?.let { runCatching { DocumentsContract.deleteDocument(app.contentResolver, it) } }
                    "Couldn't save ${meta.label} to your folder: ${e.message ?: "unknown error"}"
                }
                withContext(Dispatchers.Main) { Toast.makeText(app, message, Toast.LENGTH_LONG).show() }
            }
        }
    }

    /** A finished manga chapter becomes Manga/<title>/<chapter>.cbz. */
    fun chapter(c: Context, title: String, chapter: String, pages: File) {
        val app = c.applicationContext
        DownloadFolder.init(app)
        scope.launch {
            lock.withLock {
                if (!DownloadFolder.usable(app)) return@withLock
                var target: Uri? = null
                runCatching {
                    val dir = DownloadFolder.directory(app, "Manga", title) ?: return@withLock
                    val file = DownloadFolder.create(app, dir, "application/octet-stream", "${DownloadFolder.safeName(chapter)}.cbz")
                        ?: return@withLock
                    target = file
                    app.contentResolver.openOutputStream(file)!!.use { out ->
                        ZipOutputStream(out).use { zip ->
                            pages.listFiles { f -> f.name.endsWith(".img") }.orEmpty().sortedBy { it.name }.forEach { page ->
                                val head = page.inputStream().use { s -> ByteArray(4).also { s.read(it) } }
                                val ext = when (head[0].toInt() and 0xFF) { 0x89 -> "png"; 0x52 -> "webp"; 0x47 -> "gif"; else -> "jpg" }
                                zip.putNextEntry(ZipEntry("${page.nameWithoutExtension}.$ext"))
                                page.inputStream().use { it.copyTo(zip) }
                                zip.closeEntry()
                            }
                        }
                    }
                }.onFailure { target?.let { runCatching { DocumentsContract.deleteDocument(app.contentResolver, it) } } }
            }
        }
    }

    private class Plan(val extension: String, val mime: String, val write: (OutputStream) -> Unit)

    /** Reads only from the download cache: no upstream, so nothing is fetched again. */
    private fun copy(c: Context, uri: Uri, out: OutputStream, position: Long = 0, length: Long = C.LENGTH_UNSET.toLong()) {
        val source = CacheDataSource.Factory().setCache(DownloadStore.cache(c))
            .setUpstreamDataSourceFactory(null).setCacheWriteDataSinkFactory(null).createDataSource()
        try {
            source.open(DataSpec.Builder().setUri(uri).setPosition(position).setLength(length).build())
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = source.read(buffer, 0, buffer.size)
                if (n == C.RESULT_END_OF_INPUT) break
                out.write(buffer, 0, n)
            }
        } finally {
            source.close()
        }
    }

    private fun bytes(c: Context, uri: Uri, position: Long = 0, length: Long = C.LENGTH_UNSET.toLong()) =
        ByteArrayOutputStream().also { copy(c, uri, it, position, length) }.toByteArray()

    private fun plan(c: Context, request: DownloadRequest): Plan? {
        val mime = request.mimeType.orEmpty().lowercase()
        return when {
            "mpegurl" in mime -> hls(c, request)
            "dash" in mime -> null
            else -> {
                val head = bytes(c, request.uri, 0, 12)
                val (ext, type) = when {
                    head[0] == 0x1A.toByte() && head[1] == 0x45.toByte() -> "mkv" to "video/x-matroska"
                    head[0] == 0x47.toByte() -> "ts" to "video/mp2t"
                    else -> "mp4" to "video/mp4"
                }
                Plan(ext, type) { copy(c, request.uri, it) }
            }
        }
    }

    private fun hls(c: Context, request: DownloadRequest): Plan? {
        var playlist = HlsPlaylistParser().parse(request.uri, bytes(c, request.uri).inputStream())
        if (playlist is HlsMultivariantPlaylist) {
            val chosen = request.streamKeys.firstOrNull { it.groupIndex == 0 }?.streamIndex ?: 0
            val variant = playlist.variants[chosen]
            val separateAudio = request.streamKeys.any { it.groupIndex == 1 } &&
                playlist.audios.any { it.groupId == variant.audioGroupId && it.url != null }
            if (separateAudio) return null
            playlist = HlsPlaylistParser(playlist, null).parse(variant.url, bytes(c, variant.url).inputStream())
        }
        val media = playlist as? HlsMediaPlaylist ?: return null
        val segments = media.segments.filter { !it.hasGapTag }
        if (segments.isEmpty() || segments.any { it.drmInitData != null }) return null
        val fmp4 = segments.first().initializationSegment != null

        fun resolve(url: String) = UriUtil.resolveToUri(media.baseUri, url)
        val keys = HashMap<String, ByteArray>()
        fun write(s: HlsMediaPlaylist.Segment, out: OutputStream) {
            val data = resolve(s.url)
            val keyUrl = s.fullSegmentEncryptionKeyUri
            if (keyUrl == null) {
                copy(c, data, out, s.byteRangeOffset, s.byteRangeLength)
                return
            }
            val secret = keys.getOrPut(keyUrl) { bytes(c, resolve(keyUrl)) }
            val iv = BigInteger(s.encryptionIV!!.removePrefix("0x").removePrefix("0X"), 16).toByteArray()
            val padded = ByteArray(16)
            val n = minOf(iv.size, 16)
            System.arraycopy(iv, iv.size - n, padded, 16 - n, n)
            val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(secret, "AES"), IvParameterSpec(padded))
            out.write(cipher.doFinal(bytes(c, data, s.byteRangeOffset, s.byteRangeLength)))
        }
        return Plan(if (fmp4) "mp4" else "ts", if (fmp4) "video/mp4" else "video/mp2t") { out ->
            var header: HlsMediaPlaylist.Segment? = null
            segments.forEach { s ->
                val init = s.initializationSegment
                if (init != null && (header == null || init.url != header?.url || init.byteRangeOffset != header?.byteRangeOffset)) {
                    write(init, out)
                    header = init
                }
                write(s, out)
            }
        }
    }
}
