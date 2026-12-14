package com.raman.coverflix.data

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.json.JSONArray
import org.json.JSONObject

data class AddonCatalog(val type: String, val id: String, val name: String)

/** A Stremio-protocol addon (the format Nuvio and Stremio use). You choose and install them yourself. */
data class Addon(val base: String, val name: String, val manifest: String) {
    private val json: JSONObject by lazy { JSONObject(manifest) }

    /** Catalogs that can be listed without a search term. */
    val catalogs: List<AddonCatalog> by lazy {
        val a = json.optJSONArray("catalogs") ?: return@lazy emptyList()
        (0 until a.length()).map { a.getJSONObject(it) }.mapNotNull { c ->
            val extra = c.optJSONArray("extra")
            val needsInput = extra != null && (0 until extra.length()).any { extra.getJSONObject(it).optBoolean("isRequired") }
            val type = c.str("type") ?: return@mapNotNull null
            if (needsInput || type !in setOf("movie", "series", "anime")) null
            else AddonCatalog(type, c.str("id") ?: return@mapNotNull null, c.str("name") ?: type)
        }
    }

    /** Catalogs that accept a free-text search (Stremio "search" extra). */
    val searchCatalogs: List<AddonCatalog> by lazy {
        val a = json.optJSONArray("catalogs") ?: return@lazy emptyList()
        (0 until a.length()).map { a.getJSONObject(it) }.mapNotNull { c ->
            val extra = c.optJSONArray("extra") ?: return@mapNotNull null
            val hasSearch = (0 until extra.length()).any { extra.getJSONObject(it).optString("name") == "search" }
            val type = c.str("type") ?: return@mapNotNull null
            if (!hasSearch || type !in setOf("movie", "series", "anime")) null
            else AddonCatalog(type, c.str("id") ?: return@mapNotNull null, c.str("name") ?: type)
        }
    }

    val description: String get() = json.optString("description").takeIf { it != "null" } ?: ""
    val version: String get() = json.optString("version").takeIf { it != "null" } ?: ""
    /** Addons like Torrentio / debrid wrappers publish a /configure page the user must visit. */
    val configurable: Boolean
        get() = json.optJSONObject("behaviorHints")?.let { it.optBoolean("configurable") || it.optBoolean("configurationRequired") } == true
    val resourceLabels: List<String> get() = resourceNames().toList()

    fun supportsStream(type: String, id: String): Boolean = supports("stream", type, id)
    fun supportsMeta(type: String, id: String): Boolean = supports("meta", type, id)
    fun supportsSubtitles(type: String, id: String): Boolean = supports("subtitles", type, id)
    val hasStreams: Boolean get() = resourceNames().contains("stream")

    private fun resourceNames(): Set<String> {
        val r = json.optJSONArray("resources") ?: return emptySet()
        return (0 until r.length()).mapNotNull {
            when (val x = r.get(it)) {
                is String -> x
                is JSONObject -> x.str("name")
                else -> null
            }
        }.toSet()
    }

    private fun supports(resource: String, type: String, id: String): Boolean {
        val r = json.optJSONArray("resources") ?: return false
        val topTypes = json.optJSONArray("types")?.strings() ?: emptyList()
        val topPrefixes = json.optJSONArray("idPrefixes")?.strings() ?: emptyList()
        for (i in 0 until r.length()) {
            when (val x = r.get(i)) {
                is String -> if (x == resource && (topTypes.isEmpty() || type in topTypes) &&
                    (topPrefixes.isEmpty() || topPrefixes.any { id.startsWith(it) })) return true
                is JSONObject -> if (x.optString("name") == resource) {
                    val types = x.optJSONArray("types")?.strings() ?: topTypes
                    val prefixes = x.optJSONArray("idPrefixes")?.strings() ?: topPrefixes
                    if ((types.isEmpty() || type in types) && (prefixes.isEmpty() || prefixes.any { id.startsWith(it) })) return true
                }
            }
        }
        return false
    }

    private fun JSONArray.strings(): List<String> = (0 until length()).mapNotNull { optString(it).takeIf { s -> s.isNotBlank() } }
}

object Addons {
    const val CINEMETA = "https://v3-cinemeta.strem.io"

    /** Stremio's official metadata addon: no key, no sign-up. Used for catalogs, search and details. */
    val cinemeta: Addon by lazy {
        Addon(
            CINEMETA, "Cinemeta",
            """{"id":"org.stremio.cinemeta","name":"Cinemeta","resources":["catalog","meta"],"types":["movie","series"],""" +
                """"catalogs":[{"type":"movie","id":"top","name":"Popular","extra":[{"name":"search"},{"name":"genre"},{"name":"skip"}]},""" +
                """{"type":"series","id":"top","name":"Popular","extra":[{"name":"search"},{"name":"genre"},{"name":"skip"}]}]}"""
        )
    }

    fun normalize(input: String): String {
        var u = input.trim()
        if (u.startsWith("stremio://", true)) u = "https://" + u.substring(10)
        return u.removeSuffix("/manifest.json").trimEnd('/')
    }

    suspend fun install(input: String): Addon {
        val base = normalize(input)
        require(base.startsWith("http", true)) { "Enter a link that starts with http(s):// or stremio://" }
        val text = Http.get("$base/manifest.json")
        val o = JSONObject(text)
        require(o.has("id") && o.has("name")) { "That link isn’t an addon manifest" }
        return Addon(base, o.getString("name"), text)
    }

    suspend fun catalog(a: Addon, c: AddonCatalog, extras: Map<String, String> = emptyMap()): List<Title> =
        catalogRaw(a.base, c.type, c.id, extras)

    /** GET {base}/catalog/{type}/{id}[/k=v&k2=v2].json and parse the metas. */
    suspend fun catalogRaw(base: String, type: String, id: String, extras: Map<String, String> = emptyMap()): List<Title> {
        val extra = if (extras.isEmpty()) "" else "/" + extras.entries.joinToString("&") { "${it.key}=${Http.encPath(it.value)}" }
        val arr = JSONObject(Http.get("$base/catalog/$type/${Http.encPath(id)}$extra.json", 12_000)).optJSONArray("metas")
            ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val m = arr.getJSONObject(i)
            val tid = m.str("id") ?: return@mapNotNull null
            val name = m.str("name") ?: return@mapNotNull null
            val t = m.str("type") ?: type
            Title(
                id = tid,
                kind = when (t) { "movie" -> Kind.MOVIE; "anime" -> Kind.ANIME; else -> Kind.SERIES },
                name = name,
                overview = m.str("description") ?: "",
                poster = m.str("poster"),
                backdrop = m.str("background") ?: m.str("poster"),
                year = (m.str("releaseInfo") ?: m.str("year") ?: "").take(4),
                rating = m.str("imdbRating")?.toDoubleOrNull() ?: 0.0,
                src = base,
                type = t,
                released = (m.str("released") ?: "").take(10)
            )
        }.distinctBy { it.id }
    }

    /** Search every search-capable catalog of [a] in parallel. */
    suspend fun search(a: Addon, q: String): List<Title> = coroutineScope {
        a.searchCatalogs.map { c -> async { softLoad { catalog(a, c, mapOf("search" to q)) } } }
            .awaitAll().flatten().distinctBy { it.id }
    }

    suspend fun metaDetail(a: Addon, type: String, id: String): Pair<Detail, List<Episode>> {
        val m = JSONObject(Http.get("${a.base}/meta/$type/${Http.enc(id)}.json")).optJSONObject("meta")
            ?: return Detail() to emptyList()
        val genres = m.optJSONArray("genres")?.let { g -> (0 until g.length()).map { g.optString(it) } } ?: emptyList()
        val extras = m.optJSONObject("app_extras")?.optJSONArray("cast")?.let { g ->
            (0 until minOf(g.length(), 15)).mapNotNull { i ->
                g.optJSONObject(i)?.let { c -> c.str("name")?.let { CastMember(it, c.str("photo"), c.optString("character")) } }
            }
        }
        val cast = extras?.takeIf { it.isNotEmpty() }
            ?: m.optJSONArray("cast")?.let { g -> (0 until minOf(g.length(), 15)).map { CastMember(g.optString(it)) }.filter { it.name.isNotBlank() } }
            ?: emptyList()
        val vids = m.optJSONArray("videos")?.let { v ->
            (0 until v.length()).map { v.getJSONObject(it) }.mapNotNull { e ->
                val vid = e.str("id") ?: return@mapNotNull null
                val s = e.optInt("season", e.optInt("seriesSeason", 0))
                val n = e.optInt("episode", e.optInt("number", 0))
                if (s <= 0 && n <= 0) null else Episode(
                    vid, s, n, e.str("title") ?: e.str("name") ?: "Episode $n",
                    still = e.str("thumbnail")?.takeIf { it.startsWith("http") },
                    overview = e.str("overview") ?: e.str("description"),
                    airDate = (e.str("released") ?: e.str("firstAired"))?.take(10)
                )
            }
        } ?: emptyList()
        val imdb = (m.str("imdb_id") ?: id).takeIf { it.startsWith("tt") }
        val ids = LinkedHashSet<String>()
        m.optJSONArray("trailers")?.let { a -> (0 until a.length()).forEach { a.optJSONObject(it)?.str("source")?.let { s -> ids.add(s) } } }
        m.optJSONArray("trailerStreams")?.let { a -> (0 until a.length()).forEach { a.optJSONObject(it)?.str("ytId")?.let { s -> ids.add(s) } } }
        val videos = ids.mapIndexed { i, y -> Video(if (ids.size > 1) "Trailer ${i + 1}" else "Official trailer", y) }
        fun list(key: String) = m.optJSONArray(key)?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() } }.orEmpty()
        val info = listOfNotNull(
            m.str("released")?.take(10)?.let { "Released" to it },
            m.str("runtime")?.let { "Runtime" to it },
            list("director").takeIf { it.isNotEmpty() }?.let { "Director" to it.joinToString(", ") },
            list("writer").takeIf { it.isNotEmpty() }?.let { "Writers" to it.joinToString(", ") },
            m.str("country")?.let { "Country" to it },
            m.str("language")?.let { "Language" to it },
            m.str("awards")?.let { "Awards" to it },
            imdb?.let { "IMDb" to it }
        )
        return Detail(
            genres = genres, runtime = m.str("runtime") ?: "", cast = cast, directors = list("director").take(3).map { CastMember(it) }, imdbId = imdb, status = statusLabel(m.str("status")),
            trailerUrl = videos.firstOrNull()?.url, videos = videos, info = info
        ) to
            vids.sortedWith(compareBy({ it.season }, { it.number }))
    }

    /**
     * Streams from a Stremio-protocol addon. Direct http(s) links play in the app (with the addon's requested headers);
     * infoHash / magnet results play through the built-in torrent streamer; externalUrl / ytId results open outside the app.
     */
    suspend fun streams(a: Addon, type: String, id: String): List<Stream> {
        val arr = JSONObject(Http.get("${a.base}/stream/$type/${Http.encPath(id)}.json", 25_000)).optJSONArray("streams")
            ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val s = arr.optJSONObject(i) ?: return@mapNotNull null
            val name = (s.str("name") ?: "").replace("\n", " ")
            val title = (s.str("title") ?: s.str("description") ?: "").replace("\n", " • ")
            val hints = s.optJSONObject("behaviorHints")
            val headers = hints?.optJSONObject("proxyHeaders")?.optJSONObject("request")?.let { h ->
                h.keys().asSequence().associateWith { k -> h.optString(k) }
            } ?: emptyMap()
            val subs = parseSubtitles(s.optJSONArray("subtitles"))
            val quality = resolutionOf("$name $title ${hints?.optString("filename").orEmpty()}")
            val url = s.str("url")
            val hash = s.str("infoHash")
            when {
                url != null && url.startsWith("http", true) -> Stream(a.name, name, title, url, headers, subtitles = subs, quality = quality)
                hash != null && hash.length >= 32 -> {
                    val trackers = s.optJSONArray("sources")?.let { x ->
                        (0 until x.length()).map { x.optString(it) }.filter { it.startsWith("tracker:") }.map { it.removePrefix("tracker:") }
                    }.orEmpty()
                    val fileIdx = if (s.has("fileIdx") && !s.isNull("fileIdx")) s.optInt("fileIdx", -1).takeIf { it >= 0 } else null
                    Stream(
                        a.name, name, title, magnet(hash, trackers, hints?.optString("filename")?.takeIf { it.isNotBlank() && it != "null" } ?: title),
                        subtitles = subs, quality = quality, torrent = true, fileIdx = fileIdx
                    )
                }
                url != null && url.startsWith("magnet:", true) -> Stream(a.name, name, title, url, subtitles = subs, quality = quality, torrent = true, fileIdx = s.optInt("fileIdx", -1).takeIf { it >= 0 })
                s.str("externalUrl")?.startsWith("http", true) == true -> Stream(a.name, name, title, s.getString("externalUrl"), external = true)
                s.str("ytId") != null -> Stream(a.name, name.ifBlank { "YouTube" }, title, "https://www.youtube.com/watch?v=${s.getString("ytId")}", external = true)
                else -> null
            }
        }
    }

    /** Subtitles from every addon that publishes the Stremio "subtitles" resource. GET {base}/subtitles/{type}/{id}.json */
    suspend fun subtitles(a: Addon, type: String, id: String): List<SubtitleTrack> =
        parseSubtitles(JSONObject(Http.get("${a.base}/subtitles/$type/${Http.encPath(id)}.json", 8_000)).optJSONArray("subtitles"), a.name)

    private fun parseSubtitles(arr: JSONArray?, prefix: String = ""): List<SubtitleTrack> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val url = o.str("url")?.takeIf { it.startsWith("http", true) } ?: return@mapNotNull null
            val lang = o.str("lang") ?: "und"
            SubtitleTrack(url, lang, if (prefix.isBlank()) lang else "$lang · $prefix")
        }.distinctBy { it.url }
    }

    private fun magnet(hash: String, trackers: List<String>, name: String): String {
        val b = StringBuilder("magnet:?xt=urn:btih:").append(hash.lowercase())
        if (name.isNotBlank()) b.append("&dn=").append(Http.enc(name.take(120)))
        trackers.distinct().take(25).forEach { b.append("&tr=").append(Http.enc(it)) }
        return b.toString()
    }

    private val resolutionRegex = Regex("(2160|1440|1080|720|576|480|360)p|\\b(4k|uhd)\\b", RegexOption.IGNORE_CASE)

    /** Vertical resolution mentioned in a stream's name / description (0 when none). */
    fun resolutionOf(text: String): Int {
        val m = resolutionRegex.find(text) ?: return 0
        return m.groupValues[1].toIntOrNull() ?: 2160
    }
}
