package com.raman.coverflix.nuvio

import android.content.Context
import android.os.SystemClock
import com.raman.coverflix.cs.CsQuery
import com.raman.coverflix.data.Addons
import com.raman.coverflix.data.Http
import com.raman.coverflix.data.SourceHealth
import com.raman.coverflix.data.Stream
import com.raman.coverflix.data.SubtitleTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/** Runs every installed Nuvio scraper for a title and turns what they return into [Stream]s, scraper by scraper. */
object NuvioResolver {
    private const val SCRAPER_MS = 45_000L

    private fun keyOf(i: NuvioInstalled) = "Nuvio · ${i.name}"

    /** Nuvio scrapers take a TMDB id; Reikai ids are IMDb ("tt…"), TMDB (numbers) or anime ids (found by title). */
    private suspend fun tmdbId(key: String, videoId: String, q: CsQuery): String? {
        val base = videoId.substringBefore(':')
        val tv = q.kind != "movie"
        if (base.isNotEmpty() && base.all { it.isDigit() }) return base
        // No TMDB key needed for IMDb ids: Cinemeta's metadata carries the TMDB id.
        if (base.startsWith("tt")) {
            val type = if (tv) "series" else "movie"
            try {
                JSONObject(Http.get("${Addons.CINEMETA}/meta/$type/$base.json"))
                    .optJSONObject("meta")?.optInt("moviedb_id")?.takeIf { it > 0 }?.let { return it.toString() }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
        if (key.isBlank()) return null
        try {
            if (base.startsWith("tt")) {
                val o = JSONObject(Http.get("https://api.themoviedb.org/3/find/$base?api_key=$key&external_source=imdb_id"))
                val list = o.optJSONArray(if (tv) "tv_results" else "movie_results")
                list?.optJSONObject(0)?.optInt("id")?.takeIf { it > 0 }?.let { return it.toString() }
            }
            val type = if (tv) "tv" else "movie"
            val yearParam = q.year?.let { if (tv) "&first_air_date_year=$it" else "&year=$it" }.orEmpty()
            val o = JSONObject(Http.get("https://api.themoviedb.org/3/search/$type?api_key=$key&query=${Http.enc(q.name)}$yearParam"))
            return o.optJSONArray("results")?.optJSONObject(0)?.optInt("id")?.takeIf { it > 0 }?.toString()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return null
        }
    }

    fun streams(ctx: Context, host: NuvioHost, tmdbKey: String, videoId: String, q: CsQuery): Flow<List<Stream>> = channelFlow {
        val mediaType = if (q.kind == "movie") "movie" else "tv"
        val wanted = host.installed().filter { it.types.isEmpty() || mediaType in it.types || (mediaType == "tv" && "series" in it.types) }
        if (wanted.isEmpty()) return@channelFlow
        val id = tmdbId(tmdbKey, videoId, q) ?: return@channelFlow
        val gate = Semaphore(8)
        wanted.forEach { inst ->
            launch {
                gate.withPermit {
                    val t0 = SystemClock.elapsedRealtime()
                    var failed = false
                    var note: String? = null
                    val found = try {
                        val raw0 = withTimeoutOrNull(SCRAPER_MS) {
                            NuvioRuntime.getStreams(
                                ctx, inst.name, host.code(inst), id, mediaType,
                                if (mediaType == "tv") q.season else null, if (mediaType == "tv") q.episode else null,
                                tmdbKey
                            )
                        }
                        if (raw0 == null) note = "Gave no answer within ${SCRAPER_MS / 1000} s"
                        val raw = raw0.orEmpty()
                        raw.mapNotNull { toStream(inst, it) }.distinctBy { it.url }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        failed = true
                        note = (e.message ?: e.javaClass.simpleName).take(160)
                        emptyList()
                    }
                    SourceHealth.setNote(keyOf(inst), if (found.isNotEmpty()) null else note)
                    val ms = SystemClock.elapsedRealtime() - t0
                    SourceHealth.recordFetch(
                        keyOf(inst),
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

    private fun qualityOf(o: JSONObject): Int {
        val text = o.optString("quality") + " " + o.optString("title") + " " + o.optString("name")
        return Addons.resolutionOf(text).takeIf { it > 0 } ?: Regex("^\\s*(\\d{3,4})\\s*$").find(o.optString("quality"))?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 144..4320 } ?: 0
    }

    private val SizeInText = Regex("""(\d+(?:\.\d+)?)\s?(GB|MB|GiB|MiB)""", RegexOption.IGNORE_CASE)

    private fun bytesText(b: Long) = if (b >= 1_073_741_824L) "%.1f GB".format(b / 1_073_741_824.0) else "${b / 1_048_576} MB"

    private fun sizeText(o: JSONObject): String? = when (val v = o.opt("size")) {
        is Number -> v.toLong().takeIf { it > 1_000_000L }?.let { bytesText(it) }
        is String -> SizeInText.find(v)?.let { "${it.groupValues[1]} ${it.groupValues[2].uppercase().replace("IB", "B")}" }
            ?: v.trim().toLongOrNull()?.takeIf { it > 1_000_000L }?.let { bytesText(it) }
        else -> null
    }

    private fun toStream(inst: NuvioInstalled, o: JSONObject): Stream? {
        val url = o.optString("url").trim().takeIf { it.isNotBlank() && it != "null" } ?: return null
        val headers = o.optJSONObject("headers")?.let { h -> h.keys().asSequence().associateWith { k -> h.optString(k) } }.orEmpty()
        val subs = o.optJSONArray("subtitles")?.let { a ->
            (0 until a.length()).mapNotNull { i ->
                val s = a.optJSONObject(i) ?: return@mapNotNull null
                val u = s.optString("url").takeIf { it.startsWith("http", true) } ?: return@mapNotNull null
                val lang = s.optString("language").ifBlank { s.optString("lang") }.ifBlank { "und" }
                SubtitleTrack(u, lang, s.optString("name").ifBlank { lang })
            }
        }.orEmpty().distinctBy { it.url }
        val quality = qualityOf(o)
        val name = o.optString("name").takeIf { it.isNotBlank() && it != "null" } ?: inst.name
        val ownTitle = o.optString("title")
        // A plugin may give the size as bytes, as text like "2.7 GB", or only inside its title. Show it once.
        val size = sizeText(o)?.takeIf { !SizeInText.containsMatchIn(ownTitle) }
        val title = listOfNotNull(
            o.optString("title").takeIf { it.isNotBlank() && it != "null" },
            quality.takeIf { it > 0 }?.let { "${it}p" }.takeIf { o.optString("title").contains("${quality}p").not() }, size
        ).joinToString(" • ")
        return when {
            url.startsWith("magnet:", true) -> Stream(keyOf(inst), name, title, url, subtitles = subs, quality = quality, torrent = true)
            url.startsWith("http", true) -> Stream(keyOf(inst), name, title, url, headers, subtitles = subs, quality = quality)
            else -> null
        }
    }
}
