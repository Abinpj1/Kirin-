package com.raman.coverflix.ani

import android.os.SystemClock
import com.raman.coverflix.cs.CfClearance
import com.raman.coverflix.cs.CsQuery
import com.raman.coverflix.data.Addons
import com.raman.coverflix.data.SourceHealth
import com.raman.coverflix.data.Stream
import com.raman.coverflix.data.SubtitleTrack
import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import eu.kanade.tachiyomi.animesource.model.AnimeFilterList
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode
import eu.kanade.tachiyomi.animesource.model.Video
import eu.kanade.tachiyomi.animesource.online.AnimeHttpSource
import eu.kanade.tachiyomi.network.NetworkHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Finds a title on every installed Aniyomi source (search -> best match -> episode list -> video list) and turns the
 * videos the extensions produce into [Stream]s. Results are emitted source by source as each one answers.
 */
object AniResolver {
    private const val SEARCH_MS = 9_000L
    private const val EPISODES_MS = 15_000L
    private const val VIDEOS_MS = 22_000L

    /** The health-tracking name for a source; it is also the `addon` of every stream the source produces. */
    private fun keyOf(ref: AniSourceRef) = "Aniyomi · ${ref.source.name}"

    fun streams(host: AniHost, q: CsQuery): Flow<List<Stream>> = channelFlow {
        host.ensureLoaded()
        val gate = Semaphore(6)
        val all = host.sources()
        all.sortedWith(
            compareByDescending<AniSourceRef> { minOf(SourceHealth.record(keyOf(it)).plays, 5) }
                .thenBy { SourceHealth.record(keyOf(it)).avgMs.takeIf { ms -> ms > 0 } ?: Long.MAX_VALUE }
        ).forEach { ref ->
            launch {
                gate.withPermit {
                    val t0 = SystemClock.elapsedRealtime()
                    var failed = false
                    val found = try {
                        fromSource(ref, q)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Throwable) {
                        failed = true
                        emptyList()
                    }
                    val ms = SystemClock.elapsedRealtime() - t0
                    SourceHealth.recordFetch(
                        keyOf(ref),
                        when {
                            failed -> SourceHealth.Fetch.ERROR
                            found.isNotEmpty() -> SourceHealth.Fetch.OK
                            ms > 15_000 -> SourceHealth.Fetch.SLOW
                            else -> SourceHealth.Fetch.EMPTY
                        },
                        ms
                    )
                    if (found.isNotEmpty()) send(found)
                }
            }
        }
    }

    private suspend fun fromSource(ref: AniSourceRef, q: CsQuery): List<Stream> {
        val hit = search(ref.source, q) ?: return emptyList()
        val episodes = withTimeoutOrNull(EPISODES_MS) { episodesOf(ref.source, hit) }.orEmpty()
        val ep = pick(episodes, q) ?: return emptyList()
        val videos = withTimeoutOrNull(VIDEOS_MS) { videosOf(ref, ep) }.orEmpty()
        return toStreams(ref, videos)
    }

    // ───── search ─────

    private suspend fun search(src: AnimeCatalogueSource, q: CsQuery): SAnime? {
        val queries = buildList {
            if (q.kind != "movie" && q.season > 1) add("${q.name} Season ${q.season}")
            add(q.name)
        }
        var answered = false
        var threw = false
        for (query in queries) {
            val page = withTimeoutOrNull(SEARCH_MS) {
                try {
                    val filters = try { src.getFilterList() } catch (_: Throwable) { AnimeFilterList() }
                    src.getSearchAnime(1, query, filters).also { answered = true }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    threw = true
                    null
                }
            } ?: continue
            val best = page.animes.map { it to score(it.title, q) }.filter { it.second >= 0.8 }.maxByOrNull { it.second }?.first
            if (best != null) return best
        }
        // Never got an answer: the source is down or the extension is broken, not just missing this title.
        if (!answered && threw) throw IllegalStateException("${src.name} could not search")
        return null
    }

    private fun norm(s: String) = s.lowercase().replace(Regex("\\(.*?\\)|\\[.*?]"), " ").replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

    private fun score(title: String, q: CsQuery): Double {
        val a = norm(title)
        val b = norm(q.name)
        if (a.isEmpty() || b.isEmpty()) return 0.0
        var s = when {
            a == b -> 1.0
            a.startsWith(b) || b.startsWith(a) -> 0.85
            else -> {
                val ta = a.split(' ').toSet()
                val tb = b.split(' ').toSet()
                ta.intersect(tb).size.toDouble() / ta.union(tb).size
            }
        }
        if (q.kind != "movie" && q.season > 1) {
            val n = q.season
            val marker = Regex("(season|s)\\s*$n\\b|\\b$n(st|nd|rd|th)\\s+season|\\b$n$")
            if (marker.containsMatchIn(a)) s += 0.1
        }
        return s
    }

    // ───── episodes ─────

    @Suppress("DEPRECATION")
    private suspend fun episodesOf(src: AnimeCatalogueSource, anime: SAnime): List<SEpisode> {
        try {
            return src.getAnimeEpisodeUpdate(anime, emptyList(), false, true).episodes
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
        }
        return try {
            src.getEpisodeList(anime)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun pick(eps: List<SEpisode>, q: CsQuery): SEpisode? {
        if (eps.isEmpty()) return null
        if (q.kind == "movie") return eps.first()
        // Sources usually list the newest episode first; with no episode numbers at all, count from the bottom.
        val unnumbered = eps.all { it.episode_number < 0f }
        fun numberOf(i: Int, e: SEpisode): Int = if (unnumbered) eps.size - i else e.episode_number.toInt()
        return eps.withIndex().firstOrNull { (i, e) -> numberOf(i, e) == q.episode }?.value
    }

    // ───── videos ─────

    @Suppress("DEPRECATION")
    private suspend fun videosOf(ref: AniSourceRef, ep: SEpisode): List<Video> {
        val src = ref.source
        suspend fun viaEpisode(): List<Video> = src.getVideoList(ep)
        suspend fun viaHosters(): List<Video> {
            val hosters = src.getHosterList(ep)
            return coroutineScope {
                hosters.map { h ->
                    async {
                        h.videoList ?: try {
                            src.getVideoList(h)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Throwable) {
                            emptyList()
                        }
                    }
                }.awaitAll().flatten()
            }
        }
        // Extension-lib 16 sources expose hosters; older ones answer the episode directly. Try the likelier one first.
        val hosters: suspend () -> List<Video> = { viaHosters() }
        val episode: suspend () -> List<Video> = { viaEpisode() }
        val order = if (ref.libVersion >= 16.0) listOf(hosters, episode) else listOf(episode, hosters)
        for (attempt in order) {
            try {
                val r = attempt()
                if (r.isNotEmpty()) return r
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
            }
        }
        return emptyList()
    }

    private suspend fun toStreams(ref: AniSourceRef, videos: List<Video>): List<Stream> {
        val src = ref.source
        return coroutineScope {
            videos.map { v -> async { toStream(ref, src, v) } }.awaitAll()
        }.filterNotNull().distinctBy { it.url }
    }

    @Suppress("DEPRECATION")
    private suspend fun toStream(ref: AniSourceRef, src: AnimeCatalogueSource, video: Video): Stream? {
        var v = video
        if (v.videoUrl.isBlank() || v.videoUrl == "null") {
            // Lazily resolved links: ask the source for the real one.
            val http = src as? AnimeHttpSource ?: return null
            v = try {
                http.resolveVideo(v) ?: v
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                v
            }
            if (v.videoUrl.isBlank() || v.videoUrl == "null") {
                val url = try {
                    http.getVideoUrl(v)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    return null
                }
                v = v.copy(videoUrl = url)
            }
        }
        val url = v.videoUrl.trim()
        val label = v.videoTitle.ifBlank { src.name }
        val quality = v.resolution?.takeIf { it in 144..4320 } ?: Addons.resolutionOf(label)
        val tracks = v.subtitleTracks.filter { it.url.startsWith("http", true) }
            .map { SubtitleTrack(it.url, it.lang, it.lang) }.distinctBy { it.url }
        val title = listOfNotNull(
            quality.takeIf { it > 0 }?.let { "${it}p" },
            if (url.contains(".m3u8", true)) "HLS" else null
        ).joinToString(" • ")
        val name = label
        return when {
            url.startsWith("magnet:", true) -> Stream(keyOf(ref), name, title, url, subtitles = tracks, quality = quality, torrent = true)
            url.startsWith("http", true) -> Stream(keyOf(ref), name, title, url, headersOf(v), subtitles = tracks, quality = quality)
            else -> null
        }
    }

    /** The headers the extension asked for, plus a browser User-Agent when it sent none. */
    private fun headersOf(v: Video): Map<String, String> {
        val h = LinkedHashMap<String, String>()
        v.headers?.let { hs -> for (i in 0 until hs.size) h[hs.name(i)] = hs.value(i) }
        if (h.keys.none { it.equals("User-Agent", true) }) h["User-Agent"] = CfClearance.userAgent ?: NetworkHelper.DEFAULT_USER_AGENT
        return h
    }

}
