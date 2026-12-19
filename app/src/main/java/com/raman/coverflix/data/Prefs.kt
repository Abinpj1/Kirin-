package com.raman.coverflix.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Built-in TMDB v3 key: the app always has full TMDB data, nothing to configure. */
const val TMDB_KEY = "67612b0ce0112310a4a1716914942dbc"

/** "Who's watching" profile. Each one has its own watchlist, recently viewed, continue watching and search history. */
data class UserProfile(
    val id: Int, val name: String, val avatar: Int,
    /** Anime character art used instead of the emoji avatar when not blank. */
    val avatarUrl: String = "",
    /** Wide anime art shown behind the profile header. Blank = use [bannerStyle]. */
    val bannerUrl: String = "",
    /** Gradient banner preset (see BannerStyles). -1 = take the colours of the avatar. */
    val bannerStyle: Int = -1,
    /** Favourite anime covers pinned on the profile (max 6). */
    val covers: List<String> = emptyList(),
    val bio: String = "",
    /** Profile lock: PBKDF2 hash + salt of the PIN. Blank = the profile is not locked. */
    val pinHash: String = "",
    val pinSalt: String = ""
) {
    val locked: Boolean get() = pinHash.isNotBlank()
}

class Prefs(ctx: Context) {
    val appCtx: Context = ctx.applicationContext
    private val sp = ctx.getSharedPreferences("coverflix", Context.MODE_PRIVATE)

    val tmdbKey: String get() { Extras.init(appCtx); return Extras.activeTmdbKey() }

    /** Pressing Play finds, checks and starts the best stream by itself instead of opening the list. */
    var autoResolve: Boolean
        get() = sp.getBoolean("auto_resolve", true)
        set(v) = sp.edit().putBoolean("auto_resolve", v).apply()

    /** When a stream dies or keeps buffering, move on to the next-best one at the same position. */
    var autoFailover: Boolean
        get() = sp.getBoolean("auto_failover", true)
        set(v) = sp.edit().putBoolean("auto_failover", v).apply()

    /** Highest resolution to prefer, 0 = best available. */
    var preferredQuality: Int
        get() = sp.getInt("pref_quality", 0)
        set(v) = sp.edit().putInt("pref_quality", v).apply()

    /** Whether torrents may be picked by Auto-resolve / failover (they upload while they download). */
    var autoTorrents: Boolean
        get() = sp.getBoolean("auto_torrents", true)
        set(v) = sp.edit().putBoolean("auto_torrents", v).apply()

    /**
     * First-run tutorial + profile creation done. Installs that already have profiles or library data from an
     * earlier version count as done, so only genuinely new users see it.
     */
    var onboarded: Boolean
        get() = sp.getBoolean("onboarded", sp.contains("profiles") || sp.contains("watchlist") || sp.contains("recent") || sp.contains("progress"))
        set(v) = sp.edit().putBoolean("onboarded", v).apply()

    var activeProfile: Int
        get() = sp.getInt("active_profile", 0)
        set(v) = sp.edit().putInt("active_profile", v).apply()

    /** 18+ content unlocked for the active profile (off by default; other profiles stay clean). */
    var adultUnlocked: Boolean
        get() = sp.getBoolean(pk("adult"), false)
        set(v) = sp.edit().putBoolean(pk("adult"), v).apply()

    /** Lock the app again after this many seconds in the background (0 = only on a fresh launch). */
    var relockSeconds: Int
        get() = sp.getInt("relock_s", 60)
        set(v) = sp.edit().putInt("relock_s", v).apply()

    private fun pk(name: String) = if (activeProfile == 0) name else "p$activeProfile:$name"

    fun readProfiles(): List<UserProfile> = runCatching {
        val a = JSONArray(sp.getString("profiles", "[]"))
        (0 until a.length()).map {
            a.getJSONObject(it).let { o ->
                UserProfile(
                    o.getInt("id"), o.getString("name"), o.optInt("avatar"),
                    avatarUrl = o.optString("avatarUrl"), bannerUrl = o.optString("bannerUrl"),
                    bannerStyle = o.optInt("bannerStyle", -1),
                    covers = o.optJSONArray("covers")?.let { c -> (0 until c.length()).map { i -> c.optString(i) }.filter { u -> u.isNotBlank() } }.orEmpty(),
                    bio = o.optString("bio"),
                    pinHash = o.optString("pinHash"), pinSalt = o.optString("pinSalt")
                )
            }
        }
    }.getOrDefault(emptyList()).ifEmpty { listOf(UserProfile(0, "You", 0)) }

    fun writeProfiles(list: List<UserProfile>) {
        val a = JSONArray()
        list.forEach {
            a.put(
                JSONObject().put("id", it.id).put("name", it.name).put("avatar", it.avatar)
                    .put("avatarUrl", it.avatarUrl).put("bannerUrl", it.bannerUrl).put("bannerStyle", it.bannerStyle)
                    .put("covers", JSONArray(it.covers)).put("bio", it.bio)
                    .put("pinHash", it.pinHash).put("pinSalt", it.pinSalt)
            )
        }
        sp.edit().putString("profiles", a.toString()).apply()
    }

    fun wipeProfile(id: Int) {
        val e = sp.edit()
        listOf("watchlist", "wlstatus", "recent", "progress", "history", "acct:anilist", "acct:mal", "library", "favchannels", "pending", "sync:anilist", "sync:mal", "adult").forEach { e.remove(if (id == 0) it else "p$id:$it") }
        e.apply()
    }

    fun readTitles(key: String): List<Title> = runCatching {
        val a = JSONArray(sp.getString(pk(key), "[]"))
        (0 until a.length()).mapNotNull { runCatching { Title.fromJson(a.getJSONObject(it)) }.getOrNull() }
    }.getOrDefault(emptyList())

    fun writeTitles(key: String, list: List<Title>) {
        val a = JSONArray()
        list.forEach { a.put(it.toJson()) }
        sp.edit().putString(pk(key), a.toString()).apply()
    }

    /** Status of each watchlist title ("My list"), keyed by Title.key. */
    fun readListStatus(): Map<String, ListStatus> = runCatching {
        val o = JSONObject(sp.getString(pk("wlstatus"), "{}"))
        o.keys().asSequence().mapNotNull { k -> runCatching { k to ListStatus.valueOf(o.getString(k)) }.getOrNull() }.toMap()
    }.getOrDefault(emptyMap())

    fun writeListStatus(m: Map<String, ListStatus>) {
        val o = JSONObject()
        m.forEach { (k, v) -> o.put(k, v.name) }
        sp.edit().putString(pk("wlstatus"), o.toString()).apply()
    }

    fun readAddons(): List<Addon> = runCatching {
        val a = JSONArray(sp.getString("addons", "[]"))
        (0 until a.length()).mapNotNull { i ->
            runCatching {
                val o = a.getJSONObject(i)
                val m = o.getString("manifest")
                Addon(o.getString("base"), JSONObject(m).getString("name"), m)
            }.getOrNull()
        }
    }.getOrDefault(emptyList())

    fun writeAddons(list: List<Addon>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("base", it.base).put("manifest", it.manifest)) }
        sp.edit().putString("addons", a.toString()).apply()
    }


    fun readRow(name: String): Pair<Long, List<Title>>? = runCatching {
        val o = JSONObject(sp.getString("row:$name", null) ?: return null)
        val a = o.getJSONArray("items")
        o.getLong("t") to (0 until a.length()).mapNotNull { runCatching { Title.fromJson(a.getJSONObject(it)) }.getOrNull() }
    }.getOrNull()

    fun writeRow(name: String, list: List<Title>) {
        val a = JSONArray()
        list.take(24).forEach { a.put(it.toJson()) }
        sp.edit().putString("row:$name", JSONObject().put("t", System.currentTimeMillis()).put("items", a).toString()).apply()
    }

    fun clearRows() {
        val e = sp.edit()
        sp.all.keys.filter { it.startsWith("row:") }.forEach { e.remove(it) }
        e.apply()
    }

    fun readHistory(): List<String> = runCatching {
        val a = JSONArray(sp.getString(pk("history"), "[]"))
        (0 until a.length()).map { a.getString(it) }
    }.getOrDefault(emptyList())

    fun writeHistory(list: List<String>) {
        sp.edit().putString(pk("history"), JSONArray(list).toString()).apply()
    }

    fun readProgress(): List<Progress> = runCatching {
        val a = JSONArray(sp.getString(pk("progress"), "[]"))
        (0 until a.length()).mapNotNull {
            runCatching {
                val o = a.getJSONObject(it)
                Progress(
                    Title.fromJson(o.getJSONObject("title")), o.getString("vid"), o.optString("label"),
                    o.optString("url"), o.optLong("pos"), o.optLong("dur"), o.optLong("upd"), o.optInt("ep")
                )
            }.getOrNull()
        }
    }.getOrDefault(emptyList())

    fun writeProgress(list: List<Progress>) {
        val a = JSONArray()
        list.forEach {
            a.put(JSONObject().put("title", it.title.toJson()).put("vid", it.videoId).put("label", it.label)
                .put("url", it.url).put("pos", it.pos).put("dur", it.dur).put("upd", it.updated).put("ep", it.episode))
        }
        sp.edit().putString(pk("progress"), a.toString()).apply()
    }

    /** Account with its tokens decrypted. Plain-text accounts from older versions are migrated to encrypted storage on read. */
    fun readAccount(service: String): TrackerAccount? = runCatching {
        val stored = sp.getString(pk("acct:$service"), null) ?: return null
        val plain = TokenStore.decrypt(stored) ?: return null
        val o = JSONObject(plain)
        val a = TrackerAccount(
            service, o.optString("token"), o.optString("refresh"), o.optLong("expires"),
            o.optString("userId"), o.optString("name"), o.str("avatar"), o.optBoolean("expired")
        )
        if (!TokenStore.isEncrypted(stored)) writeAccount(service, a)
        a
    }.getOrNull()

    fun writeAccount(service: String, a: TrackerAccount?) {
        val key = pk("acct:$service")
        if (a == null) { sp.edit().remove(key).apply(); return }
        val json = JSONObject().put("token", a.token).put("refresh", a.refresh).put("expires", a.expires)
            .put("userId", a.userId).put("name", a.name).put("avatar", a.avatar ?: JSONObject.NULL).put("expired", a.expired)
            .toString()
        // Fails closed: when the device can't encrypt, the session isn't persisted (never written as plain text).
        val enc = TokenStore.encrypt(json) ?: run { sp.edit().remove(key).apply(); return }
        sp.edit().putString(key, enc).apply()
    }

    fun readLibrary(): List<TrackEntry> = runCatching {
        val a = JSONArray(sp.getString(pk("library"), "[]"))
        (0 until a.length()).mapNotNull { runCatching { TrackEntry.fromJson(a.getJSONObject(it)) }.getOrNull() }
    }.getOrDefault(emptyList())

    fun writeLibrary(list: List<TrackEntry>) {
        val a = JSONArray()
        list.forEach { a.put(it.toJson()) }
        sp.edit().putString(pk("library"), a.toString()).apply()
    }

    /** Sign-in in flight: PKCE verifier (MAL) + state survive the trip to the browser. Encrypted, expires after 15 minutes. */
    class PendingAuth(val verifier: String, val state: String, val ts: Long)

    fun setPendingAuth(service: String, verifier: String?, state: String?) {
        val key = "auth_pending:$service"
        if (verifier == null || state == null) { sp.edit().remove(key).apply(); return }
        val enc = TokenStore.encrypt("$verifier|$state|${System.currentTimeMillis()}") ?: return
        sp.edit().putString(key, enc).apply()
    }

    fun pendingAuth(service: String): PendingAuth? {
        val raw = sp.getString("auth_pending:$service", null)?.let { TokenStore.decrypt(it) } ?: return null
        val p = raw.split("|")
        return if (p.size < 3) null else PendingAuth(p[0], p[1], p[2].toLongOrNull() ?: 0L)
    }

    fun readSyncTime(service: String): Long = sp.getLong(pk("sync:$service"), 0L)

    fun writeSyncTime(service: String, t: Long) {
        sp.edit().apply { if (t <= 0) remove(pk("sync:$service")) else putLong(pk("sync:$service"), t) }.apply()
    }

    fun readPending(): List<SyncOp> = runCatching {
        val a = JSONArray(sp.getString(pk("pending"), "[]"))
        (0 until a.length()).mapNotNull { runCatching { SyncOp.fromJson(a.getJSONObject(it)) }.getOrNull() }
    }.getOrDefault(emptyList())

    fun writePending(list: List<SyncOp>) {
        val a = JSONArray()
        list.forEach { a.put(it.toJson()) }
        sp.edit().putString(pk("pending"), a.toString()).apply()
    }

    /** Profile that started the sign-in, so the account lands on the right profile after the browser trip. */
    var authProfile: Int
        get() = sp.getInt("auth_profile", 0)
        set(v) = sp.edit().putInt("auth_profile", v).apply()


    fun readCsRepos(): List<CsRepo> = runCatching {
        val a = JSONArray(sp.getString("cs_repos", "[]"))
        (0 until a.length()).map {
            val o = a.getJSONObject(it)
            val l = o.getJSONArray("lists")
            CsRepo(o.getString("url"), o.optString("name"), o.optString("description"), (0 until l.length()).map { i -> l.getString(i) })
        }
    }.getOrDefault(emptyList())

    fun writeCsRepos(list: List<CsRepo>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("url", it.url).put("name", it.name).put("description", it.description).put("lists", JSONArray(it.pluginLists))) }
        sp.edit().putString("cs_repos", a.toString()).apply()
    }

    fun readNuvioRepos(): List<com.raman.coverflix.nuvio.NuvioRepo> = runCatching {
        val a = JSONArray(sp.getString("nuvio_repos", "[]"))
        (0 until a.length()).map {
            val o = a.getJSONObject(it)
            com.raman.coverflix.nuvio.NuvioRepo(o.getString("url"), o.optString("name"), o.optString("description"))
        }
    }.getOrDefault(emptyList())

    fun writeNuvioRepos(list: List<com.raman.coverflix.nuvio.NuvioRepo>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("url", it.url).put("name", it.name).put("description", it.description)) }
        sp.edit().putString("nuvio_repos", a.toString()).apply()
    }

    fun readAniRepos(): List<com.raman.coverflix.ani.AniRepo> = runCatching {
        val a = JSONArray(sp.getString("ani_repos", "[]"))
        (0 until a.length()).map {
            val o = a.getJSONObject(it)
            com.raman.coverflix.ani.AniRepo(o.getString("url"), o.optString("name"), o.getString("base"), o.optString("description"))
        }
    }.getOrDefault(emptyList())

    fun writeAniRepos(list: List<com.raman.coverflix.ani.AniRepo>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("url", it.url).put("name", it.name).put("base", it.base).put("description", it.description)) }
        sp.edit().putString("ani_repos", a.toString()).apply()
    }
}
