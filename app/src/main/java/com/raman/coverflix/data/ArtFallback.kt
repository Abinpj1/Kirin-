package com.raman.coverflix.data

import java.util.concurrent.ConcurrentHashMap

/** Replacement artwork for titles whose own poster is missing or does not load. */
object ArtFallback {
    private const val METAHUB = "https://images.metahub.space"
    private val cache = ConcurrentHashMap<String, String>()

    fun direct(t: Title, landscape: Boolean): List<String> {
        val imdb = t.id.substringBefore(':').takeIf { it.startsWith("tt") }
        val poster = imdb?.let { "$METAHUB/poster/medium/$it/img" }
        val wide = imdb?.let { "$METAHUB/background/medium/$it/img" }
        val order = if (landscape) listOf(t.backdrop, wide, t.poster, poster) else listOf(t.poster, poster, t.backdrop)
        return order.filterNotNull().filter { it.isNotBlank() }.distinct()
    }

    /** Looks the name up in Cinemeta (no key needed). Exact name matches only, so a wrong film's art is never shown. */
    suspend fun search(t: Title, landscape: Boolean): String? {
        if (t.kind != Kind.MOVIE && t.kind != Kind.SERIES) return null
        val cacheKey = "${t.key}|$landscape"
        cache[cacheKey]?.let { return it.ifEmpty { null } }
        val type = if (t.kind == Kind.MOVIE) "movie" else "series"
        val hits = softCall { Addons.catalogRaw(Addons.CINEMETA, type, "top", mapOf("search" to t.name)) } ?: return null
        fun norm(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
        val same = hits.filter { norm(it.name) == norm(t.name) }
        val hit = same.firstOrNull { t.year.isBlank() || it.year == t.year }
        val url = hit?.let { if (landscape) it.backdrop else it.poster }.orEmpty()
        cache[cacheKey] = url
        return url.ifEmpty { null }
    }
}
