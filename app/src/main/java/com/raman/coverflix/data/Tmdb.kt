package com.raman.coverflix.data

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import org.json.JSONObject
import java.time.LocalDate
import java.util.Locale

/** Metadata only (posters, cast, trailers, "where to watch"). Needs a free key from themoviedb.org. */
object Tmdb {
    private const val BASE = "https://api.themoviedb.org/3"
    private const val IMG = "https://image.tmdb.org/t/p/"

    private fun img(path: String?, size: String) = path?.let { "$IMG$size$it" }

    suspend fun list(key: String, path: String, query: String = "", forced: Kind? = null): List<Title> {
        val sep = if (path.contains("?")) "&" else "?"
        val json = JSONObject(Http.get("$BASE$path${sep}api_key=$key&language=en-US$query"))
        val arr = json.optJSONArray("results") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { parse(arr.getJSONObject(it), forced) }
    }

    suspend fun search(key: String, q: String): List<Title> =
        list(key, "/search/multi", "&query=${Http.enc(q)}&include_adult=${AdultGate.tmdbFlag}")

    private fun parse(o: JSONObject, forced: Kind?): Title? {
        val kind = forced ?: when (o.optString("media_type")) {
            "movie" -> Kind.MOVIE
            "tv" -> Kind.SERIES
            else -> return null
        }
        val name = o.str("title") ?: o.str("name") ?: return null
        val date = o.str("release_date") ?: o.str("first_air_date") ?: ""
        return Title(
            id = o.getInt("id").toString(),
            kind = kind,
            name = name,
            overview = o.optString("overview"),
            poster = img(o.str("poster_path"), "w342"),
            backdrop = img(o.str("backdrop_path"), "w1280"),
            year = date.take(4),
            rating = o.optDouble("vote_average", 0.0),
            released = date.take(10),
            status = if (date.length >= 10 && date.take(10) > LocalDate.now().toString()) "Upcoming" else "",
            origLang = o.optString("original_language")
        )
    }

    suspend fun detail(key: String, t: Title): Detail {
        val type = if (t.kind == Kind.SERIES) "tv" else "movie"
        val o = JSONObject(
            Http.get("$BASE/$type/${t.id}?api_key=$key&language=en-US&append_to_response=videos,watch/providers,credits,external_ids,recommendations")
        )
        val genres = o.optJSONArray("genres")?.let { a ->
            (0 until a.length()).mapNotNull { a.getJSONObject(it).str("name") }
        } ?: emptyList()

        val order = listOf("Trailer", "Teaser", "Clip", "Featurette", "Behind the Scenes", "Bloopers")
        val videos = o.optJSONObject("videos")?.optJSONArray("results")?.let { a ->
            (0 until a.length()).map { a.getJSONObject(it) }
                .filter { it.optString("site") == "YouTube" && it.str("key") != null }
                .sortedBy { order.indexOf(it.optString("type")).let { i -> if (i < 0) order.size else i } }
                .map { Video(it.str("name") ?: it.optString("type"), it.getString("key"), it.optString("type").ifBlank { "Video" }) }
                .distinctBy { it.ytId }.take(12)
        } ?: emptyList()
        val trailer = videos.firstOrNull { it.type == "Trailer" }?.url ?: videos.firstOrNull()?.url

        val region = Locale.getDefault().country.ifBlank { "US" }
        val regionObj = o.optJSONObject("watch/providers")?.optJSONObject("results")?.optJSONObject(region)
        val link = regionObj?.str("link")
        val providers = regionObj?.optJSONArray("flatrate")?.let { a ->
            (0 until a.length()).mapNotNull { a.getJSONObject(it).str("provider_name") }
        }?.map { Provider(it, link) } ?: emptyList()

        val cast = o.optJSONObject("credits")?.optJSONArray("cast")?.let { a ->
            (0 until minOf(a.length(), 15)).mapNotNull { i ->
                val c = a.getJSONObject(i)
                c.str("name")?.let { n ->
                    CastMember(n, c.str("profile_path")?.let { "https://image.tmdb.org/t/p/w185$it" }, c.optString("character"), c.optInt("id").toString())
                }
            }
        } ?: emptyList()

        // Movies: the crew's Director(s). Series rarely list one, so they show their creators instead.
        fun crewPerson(c: JSONObject) = c.str("name")?.let { n ->
            CastMember(n, c.str("profile_path")?.let { "https://image.tmdb.org/t/p/w185$it" }, id = c.optInt("id").toString())
        }
        val directors = if (type == "movie") {
            o.optJSONObject("credits")?.optJSONArray("crew")?.let { a ->
                (0 until a.length()).map { a.getJSONObject(it) }.filter { it.optString("job") == "Director" }.mapNotNull(::crewPerson)
            }.orEmpty().distinctBy { it.id }.take(3)
        } else {
            o.optJSONArray("created_by")?.let { a -> (0 until a.length()).mapNotNull { crewPerson(a.getJSONObject(it)) } }.orEmpty().take(3)
        }

        val runtime = if (type == "movie") {
            o.optInt("runtime").takeIf { it > 0 }?.let { "${it / 60}h ${it % 60}m" } ?: ""
        } else {
            o.optInt("number_of_seasons").takeIf { it > 0 }?.let { "$it season${if (it > 1) "s" else ""}" } ?: ""
        }
        val similar = o.optJSONObject("recommendations")?.optJSONArray("results")?.let { a ->
            (0 until a.length()).mapNotNull { parse(a.getJSONObject(it), t.kind) }.take(14)
        } ?: emptyList()
        val imdb = o.optJSONObject("external_ids")?.str("imdb_id") ?: o.str("imdb_id")
        fun names(key: String) = o.optJSONArray(key)?.let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it)?.str("name") } }.orEmpty()
        fun money(v: Long) = if (v <= 0) null else "$" + "%,d".format(v)
        val lang = o.str("original_language")?.let { code -> Locale(code).getDisplayLanguage(Locale.ENGLISH).ifBlank { code } }
        val info = listOfNotNull(
            o.str("original_title")?.takeIf { it != t.name }?.let { "Original title" to it }
                ?: o.str("original_name")?.takeIf { it != t.name }?.let { "Original title" to it },
            o.str("status")?.let { "Status" to it },
            (o.str("release_date") ?: o.str("first_air_date"))?.let { (if (type == "movie") "Release date" else "First aired") to it },
            o.str("last_air_date")?.takeIf { type == "tv" }?.let { "Last aired" to it },
            runtime.takeIf { it.isNotBlank() }?.let { (if (type == "movie") "Runtime" else "Seasons") to it },
            o.optInt("number_of_episodes").takeIf { it > 0 }?.let { "Episodes" to "$it" },
            lang?.let { "Original language" to it },
            names("production_countries").takeIf { it.isNotEmpty() }?.let { "Country" to it.joinToString(", ") },
            names("networks").takeIf { it.isNotEmpty() }?.let { "Network" to it.joinToString(", ") },
            names("production_companies").takeIf { it.isNotEmpty() }?.let { "Studios" to it.take(4).joinToString(", ") },
            money(o.optLong("budget"))?.let { "Budget" to it },
            money(o.optLong("revenue"))?.let { "Box office" to it },
            imdb?.let { "IMDb" to it }
        ).filter { it.first.isNotBlank() }
        return Detail(
            genres, o.optString("tagline"), trailer, providers, cast, directors,
            if (type == "movie") "Directed by" else "Created by", runtime,
            imdbId = imdb, seasonCount = if (type == "tv") o.optInt("number_of_seasons") else 0,
            status = statusLabel(o.str("status")), similar = similar, videos = videos, info = info
        )
    }

    suspend fun season(key: String, tvId: String, season: Int, imdb: String?): List<Episode> {
        val o = JSONObject(Http.get("$BASE/tv/$tvId/season/$season?api_key=$key&language=en-US"))
        val a = o.optJSONArray("episodes") ?: return emptyList()
        return (0 until a.length()).map { a.getJSONObject(it) }.map { e ->
            val n = e.optInt("episode_number")
            Episode(
                if (imdb != null) "$imdb:$season:$n" else "", season, n, e.str("name") ?: "Episode $n",
                still = img(e.str("still_path"), "w300"),
                overview = e.str("overview"),
                airDate = e.str("air_date")?.take(10),
                runtime = e.optInt("runtime", 0)
            )
        }
    }

    /** TMDB tv id for an IMDb id (null if TMDB doesn't know it). */
    suspend fun tvIdForImdb(key: String, imdb: String): String? {
        val o = JSONObject(Http.get("$BASE/find/$imdb?api_key=$key&external_source=imdb_id"))
        return o.optJSONArray("tv_results")?.optJSONObject(0)?.optInt("id")?.takeIf { it > 0 }?.toString()
    }

    /**
     * Fills in stills, synopses and air dates TMDB has for [eps] (an addon's episode list of the series [imdb]).
     * Names are only replaced where the addon gave a placeholder ("Episode 3"). Returns [eps] unchanged on any failure.
     */
    suspend fun fillEpisodes(key: String, imdb: String, eps: List<Episode>): List<Episode> {
        if (key.isBlank() || eps.isEmpty() || eps.all { it.still != null }) return eps
        val tv = softCall { tvIdForImdb(key, imdb) } ?: return eps
        val seasons = eps.map { it.season }.filter { it >= 0 }.distinct()
        val known = kotlinx.coroutines.coroutineScope {
            seasons.map { s -> async { softLoad { season(key, tv, s, null) } } }.awaitAll().flatten()
        }.associateBy { it.season to it.number }
        if (known.isEmpty()) return eps
        val placeholder = Regex("""^(Episode|Ep\.?|E)\s*\d+$""", RegexOption.IGNORE_CASE)
        return eps.map { e ->
            val k = known[e.season to e.number] ?: return@map e
            e.copy(
                title = if (e.title.isBlank() || placeholder.matches(e.title.trim())) k.title else e.title,
                still = e.still ?: k.still, overview = e.overview ?: k.overview,
                airDate = e.airDate ?: k.airDate, runtime = if (e.runtime > 0) e.runtime else k.runtime
            )
        }
    }

    /** TMDB person id for [name] (first search hit), for cast that came from an addon without ids. */
    suspend fun personIdByName(key: String, name: String): String? {
        val o = JSONObject(Http.get("$BASE/search/person?api_key=$key&language=en-US&query=${Http.enc(name)}&include_adult=${AdultGate.tmdbFlag}"))
        return o.optJSONArray("results")?.optJSONObject(0)?.optInt("id")?.takeIf { it > 0 }?.toString()
    }

    /** An actor / director / crew member with everything they appear in. */
    suspend fun person(key: String, id: String): PersonPage? {
        val o = JSONObject(Http.get("$BASE/person/$id?api_key=$key&language=en-US&append_to_response=combined_credits"))
        val name = o.str("name") ?: return null
        val credits = o.optJSONObject("combined_credits")
        fun entries(arr: org.json.JSONArray?) = (0 until (arr?.length() ?: 0)).map { arr!!.getJSONObject(it) }
            .filter { (it.optString("media_type") == "movie" || it.optString("media_type") == "tv") && it.str("poster_path") != null }
            .filter { AdultGate.allowed || !it.optBoolean("adult") }
        fun section(items: List<JSONObject>, note: (JSONObject) -> String): List<PersonCredit> {
            // The same title can appear once per role: keep the most popular entry of each.
            val seen = HashSet<String>()
            return items.sortedByDescending { it.optDouble("popularity", 0.0) }.mapNotNull { e ->
                if (!seen.add(e.optString("media_type") + e.optInt("id"))) return@mapNotNull null
                parse(e, null)?.let { PersonCredit(it, note(e)) }
            }.take(80)
        }
        val acting = section(entries(credits?.optJSONArray("cast")).filterNot { e ->
            // Talk-show / news appearances as themselves are noise on an actor's page.
            e.optString("media_type") == "tv" && (e.optString("character").contains("Self", true) ||
                e.optJSONArray("genre_ids")?.let { g -> (0 until g.length()).any { g.optInt(it) == 10767 || g.optInt(it) == 10763 } } == true)
        }) { it.optString("character") }
        val directing = section(entries(credits?.optJSONArray("crew")).filter { it.optString("job") == "Director" }) { "Director" }
        val dept = o.str("known_for_department").orEmpty()
        val sections = (if (dept == "Directing") listOf("Directing" to directing, "Acting" to acting) else listOf("Acting" to acting, "Directing" to directing))
            .filter { it.second.isNotEmpty() }
        val facts = listOfNotNull(
            o.str("birthday")?.let { "Born" to it },
            o.str("deathday")?.let { "Died" to it },
            o.str("place_of_birth")?.let { "Birthplace" to it },
            o.optJSONArray("also_known_as")?.let { a -> (0 until a.length()).mapNotNull { a.optString(it).takeIf { s -> s.isNotBlank() } }.take(3) }
                ?.takeIf { it.isNotEmpty() }?.let { "Also known as" to it.joinToString(", ") }
        )
        return PersonPage(
            name, img(o.str("profile_path"), "w500"), dept, o.optString("biography").trim(), facts, sections
        )
    }

    private val logoCache = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** Cached title-art URL for [t] ("" = none exists), or null if not looked up yet. */
    fun cachedLogo(t: Title): String? = logoCache[t.key]?.ifEmpty { null }
    fun logoKnown(t: Title): Boolean = logoCache.containsKey(t.key)

    /** Transparent title logo (title art) for a movie / series / anime, or null. Needs a TMDB key. */
    suspend fun logo(key: String, t: Title): String? {
        if (logoCache.containsKey(t.key)) return logoCache[t.key]?.ifEmpty { null }
        val found = try { fetchLogo(key, t) ?: "" } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { return null }
        logoCache[t.key] = found
        return found.ifEmpty { null }
    }

    private suspend fun fetchLogo(key: String, t: Title): String? {
        var type: String? = null
        var id: String? = null
        if (t.src.isEmpty() && (t.kind == Kind.MOVIE || t.kind == Kind.SERIES)) {
            type = if (t.kind == Kind.SERIES) "tv" else "movie"; id = t.id
        } else if (t.id.startsWith("tt")) {
            val o = JSONObject(Http.get("$BASE/find/${t.id}?api_key=$key&external_source=imdb_id"))
            o.optJSONArray("movie_results")?.optJSONObject(0)?.let { type = "movie"; id = it.optInt("id").toString() }
            if (id == null) o.optJSONArray("tv_results")?.optJSONObject(0)?.let { type = "tv"; id = it.optInt("id").toString() }
        }
        if (id == null) {
            val order = if (t.kind == Kind.MOVIE) listOf("movie", "tv") else listOf("tv", "movie")
            for (ty in order) {
                val r = JSONObject(Http.get("$BASE/search/$ty?api_key=$key&query=${Http.enc(t.name)}&include_adult=${AdultGate.tmdbFlag}"))
                val hit = r.optJSONArray("results")?.optJSONObject(0)
                if (hit != null) { type = ty; id = hit.optInt("id").toString(); break }
            }
        }
        val ty = type ?: return null
        val tid = id ?: return null
        val imgs = JSONObject(Http.get("$BASE/$ty/$tid/images?api_key=$key&include_image_language=en,null"))
        val logos = imgs.optJSONArray("logos") ?: return null
        val list = (0 until logos.length()).map { logos.getJSONObject(it) }
            .filter { !it.optString("file_path").endsWith(".svg") }
        val best = list.firstOrNull { it.optString("iso_639_1") == "en" } ?: list.firstOrNull() ?: return null
        return img(best.str("file_path"), "w500")
    }
}
