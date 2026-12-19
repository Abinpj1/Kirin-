package com.raman.coverflix.data

import android.content.Context
import org.json.JSONObject

/**
 * What this device has learned about each stream source (a Stremio addon or a CloudStream source), so the ranker can
 * put what actually works first and skip what is down.
 *  - an EMPTY answer is alive, never a strike (plenty of sources have nothing for a niche title);
 *  - only hard errors (and links that repeatedly fail to play) mark a source dead;
 *  - a dead mark is never permanent: it expires after [RECHECK_MS] and the source is asked again.
 */
object SourceHealth {
    enum class Fetch { OK, EMPTY, SLOW, ERROR }

    data class Record(
        /** Streams from this source that really played for a while. */
        val plays: Int = 0,
        /** Playback failures in a row (reset by a success). */
        val playFails: Int = 0,
        /** Hard fetch errors in a row (reset by any answer). */
        val errors: Int = 0,
        /** Exponential moving average of how long the source takes to answer, ms. 0 = unknown. */
        val avgMs: Long = 0,
        /** When it was marked dead (0 = not dead). */
        val deadAt: Long = 0,
        val checkedAt: Long = 0
    )

    private const val RECHECK_MS = 30 * 60_000L
    private const val BAD_URL_MS = 30 * 60_000L
    private const val PREFS = "coverflix_health"

    private var sp: android.content.SharedPreferences? = null
    private val records = HashMap<String, Record>()
    private val badUrls = HashMap<String, Long>()
    private val notes = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** Why a source's last attempt went wrong, for the Source health page. null clears it. Kept in memory only. */
    fun setNote(source: String, text: String?) { if (text == null) notes.remove(source) else notes[source] = text }
    fun note(source: String): String? = notes[source]

    @Synchronized
    fun init(context: Context) {
        if (sp != null) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        sp = p
        p.all.forEach { (k, v) ->
            runCatching {
                val o = JSONObject(v as String)
                records[k] = Record(
                    o.optInt("plays"), o.optInt("playFails"), o.optInt("errors"),
                    o.optLong("avgMs"), o.optLong("deadAt"), o.optLong("checkedAt")
                )
            }
        }
    }

    @Synchronized fun record(source: String): Record = records[source] ?: Record()

    @Synchronized
    fun all(): Map<String, Record> = records.toMap()

    /** True while a FRESH dead mark is inside the recheck window. */
    @Synchronized
    fun isSkippable(source: String): Boolean {
        val r = records[source] ?: return false
        return r.deadAt > 0 && System.currentTimeMillis() - r.deadAt < RECHECK_MS
    }

    /** A source asked for streams: how it went and how long it took. */
    @Synchronized
    fun recordFetch(source: String, outcome: Fetch, ms: Long) {
        val r = record(source)
        val avg = if (r.avgMs <= 0) ms else (r.avgMs * 0.7 + ms * 0.3).toLong()
        val next = when (outcome) {
            Fetch.ERROR -> {
                val e = r.errors + 1
                r.copy(errors = e, deadAt = if (e >= 2) System.currentTimeMillis() else r.deadAt, checkedAt = System.currentTimeMillis())
            }
            // OK, EMPTY and SLOW all mean "answered": alive. SLOW only feeds the average.
            else -> r.copy(errors = 0, deadAt = 0, avgMs = avg, checkedAt = System.currentTimeMillis())
        }
        put(source, next)
    }

    /** A stream from [source] either played for a while (ok) or could not be started / kept stalling. */
    @Synchronized
    fun recordPlayback(source: String, ok: Boolean) {
        if (source.isBlank()) return
        val r = record(source)
        val next = if (ok) r.copy(plays = r.plays + 1, playFails = 0, deadAt = 0)
        else {
            val f = r.playFails + 1
            r.copy(playFails = f, deadAt = if (f >= 3) System.currentTimeMillis() else r.deadAt)
        }
        put(source, next.copy(checkedAt = System.currentTimeMillis()))
    }

    @Synchronized
    fun markBadUrl(url: String) {
        badUrls[url] = System.currentTimeMillis()
        if (badUrls.size > 400) {
            val cut = System.currentTimeMillis() - BAD_URL_MS
            badUrls.entries.removeAll { it.value < cut }
        }
    }

    @Synchronized
    fun isBad(url: String): Boolean {
        val at = badUrls[url] ?: return false
        return System.currentTimeMillis() - at < BAD_URL_MS
    }

    @Synchronized
    fun reset() {
        records.clear()
        badUrls.clear()
        notes.clear()
        sp?.edit()?.clear()?.apply()
    }

    private fun put(source: String, r: Record) {
        records[source] = r
        sp?.edit()?.putString(
            source,
            JSONObject().put("plays", r.plays).put("playFails", r.playFails).put("errors", r.errors)
                .put("avgMs", r.avgMs).put("deadAt", r.deadAt).put("checkedAt", r.checkedAt).toString()
        )?.apply()
    }
}
