package com.raman.coverflix.ui

import android.content.Context
import androidx.media3.common.C
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.drm.DefaultDrmSessionManager
import androidx.media3.exoplayer.drm.FrameworkMediaDrm
import androidx.media3.exoplayer.drm.LocalMediaDrmCallback
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.upstream.DefaultAllocator
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import com.raman.coverflix.data.PlayCtx
import com.raman.coverflix.data.PlaybackNet
import java.io.File

/**
 * Builds the ExoPlayer used for movies, episodes and anime, tuned for "starts fast, never stutters":
 *
 *  - OkHttp data source on [PlaybackNet]: HTTP/2, pooled warm connections, no call timeout.
 *  - A disk cache under it (progressive and HLS): rewinding, seeking back and recovering from a stall read from disk
 *    instead of the network again.
 *  - A load control that starts playing after ~1.5 s of media, keeps 30-90 s ahead and 30 s behind, and refills to
 *    5 s after a stall so it does not stall again right away. Its byte budget follows the app's heap, so a 4K remux
 *    cannot out-of-memory the app.
 *  - Six load retries per segment instead of three, so a flaky CDN edge does not end the session.
 *  - Decoder fallback (a broken hardware HEVC decoder falls back to another one) and a viewport cap so HLS never picks
 *    a rendition bigger than the screen.
 */
object PlayerEngine {
    private const val MB = 1024L * 1024L

    @Volatile private var cache: SimpleCache? = null

    @Synchronized
    private fun diskCache(context: Context): SimpleCache? {
        cache?.let { return it }
        return runCatching {
            val app = context.applicationContext
            val dir = File(app.cacheDir, "stream_cache")
            val limit = minOf(768 * MB, app.cacheDir.usableSpace / 8)
            if (limit < 64 * MB) null
            else SimpleCache(dir, LeastRecentlyUsedCacheEvictor(limit), DownloadStore.database(app))
        }.getOrNull().also { cache = it }
    }

    /** Size of the stream cache on disk, for Settings. */
    fun cacheBytes(): Long = cache?.cacheSpace ?: 0L

    /** Empties the stream cache (it refills as you watch). Safe while nothing is playing. */
    @Synchronized
    fun clearCache() {
        val c = cache ?: return
        runCatching { c.keys.toList().forEach { c.removeResource(it) } }
    }

    private fun isLoopback(url: String) = url.startsWith("http://127.0.0.1") || url.startsWith("http://localhost")

    private fun dataSourceFactory(context: Context, url: String, ctx: PlayCtx?): DataSource.Factory {
        // The ClearKey licence rides along in the headers map but must never be sent to a server.
        val headers = ctx?.headers.orEmpty().filterKeys { !it.equals(com.raman.coverflix.data.M3u.CLEARKEY_HEADER, true) }
        // Live TV from the M3U page carries a context only so its headers travel along. It must never be cached:
        // a cached live playlist goes stale and the picture freezes or stays black.
        val live = ctx?.title?.id?.startsWith("live:") == true
        val http = OkHttpDataSource.Factory(PlaybackNet.client)
            .apply { if (headers.none { it.key.equals("User-Agent", true) }) setUserAgent(PlaybackNet.UA) }
            .setDefaultRequestProperties(headers)
        val upstream = DefaultDataSource.Factory(context, http)
        // Cache only on-demand video. The local torrent server is already on disk, and live streams have no ctx.
        val disk = if (ctx != null && !live && !isLoopback(url)) diskCache(context) else null
        val streamed: DataSource.Factory = if (disk == null) upstream
        else CacheDataSource.Factory().setCache(disk).setUpstreamDataSourceFactory(upstream)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        if (ctx == null || live || isLoopback(url)) return streamed
        // Downloaded media is read first (read-only), so it plays offline.
        return CacheDataSource.Factory().setCache(DownloadStore.cache(context)).setUpstreamDataSourceFactory(streamed)
            .setCacheWriteDataSinkFactory(null).setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }

    private fun loadControl(): DefaultLoadControl {
        // Roughly a third of the heap, never more than 200 MB: ~90 s of 1080p, and a hard stop for huge remuxes.
        val target = minOf(Runtime.getRuntime().maxMemory() / 3, 200 * MB).toInt()
        return DefaultLoadControl.Builder()
            .setAllocator(DefaultAllocator(true, C.DEFAULT_BUFFER_SEGMENT_SIZE))
            .setBufferDurationsMs(30_000, 90_000, 1_500, 5_000)
            .setTargetBufferBytes(target)
            .setPrioritizeTimeOverSizeThresholds(false)
            .setBackBuffer(30_000, true)
            .build()
    }

    fun build(context: Context, url: String, ctx: PlayCtx?): ExoPlayer {
        val renderers = DefaultRenderersFactory(context)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF)
            .setEnableDecoderFallback(true)
            // Software-decode what hardware refuses, prefer the platform's decoders for AC3 / E-AC3 where present.
            .setEnableAudioTrackPlaybackParams(true)
        val selector = DefaultTrackSelector(context).also {
            it.setParameters(
                it.buildUponParameters()
                    .setAllowVideoMixedMimeTypeAdaptiveness(true)
                    // Audio: only ever pick a track this phone can decode (a lone AC3 / DTS / TrueHD track used to
                    // be chosen and played as silence), mix formats freely, and downmix to what the speakers take.
                    .setAllowAudioMixedMimeTypeAdaptiveness(true)
                    .setConstrainAudioChannelCountToDeviceCapabilities(true)
                    .setExceedAudioConstraintsIfNecessary(true)
                    .setExceedRendererCapabilitiesIfNecessary(false)
                    .setViewportSizeToPhysicalDisplaySize(context, true)
                    .build()
            )
        }
        val sources = DefaultMediaSourceFactory(context)
            .setDataSourceFactory(dataSourceFactory(context, url, ctx))
            .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(6))
        // Encrypted live channels (ClearKey keys listed in the M3U playlist): decrypt locally with those keys.
        ctx?.headers?.entries?.firstOrNull { it.key.equals(com.raman.coverflix.data.M3u.CLEARKEY_HEADER, true) }?.value?.let { license ->
            val drm = DefaultDrmSessionManager.Builder()
                .setUuidAndExoMediaDrmProvider(C.CLEARKEY_UUID, FrameworkMediaDrm.DEFAULT_PROVIDER)
                .setMultiSession(true)
                .build(LocalMediaDrmCallback(license.toByteArray()))
            sources.setDrmSessionManagerProvider { drm }
        }
        return ExoPlayer.Builder(context, renderers)
            .setMediaSourceFactory(sources)
            .setTrackSelector(selector)
            .setLoadControl(loadControl())
            // Proper audio session: movie usage, audio focus (other apps duck / pause), pause when headphones unplug.
            .setAudioAttributes(
                androidx.media3.common.AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
    }
}
