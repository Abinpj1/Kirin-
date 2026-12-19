package com.raman.coverflix.ui

import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.raman.coverflix.MainActivity
import com.raman.coverflix.R
import com.raman.coverflix.data.AniList
import com.raman.coverflix.data.Http
import com.raman.coverflix.data.Kind
import com.raman.coverflix.data.Prefs
import com.raman.coverflix.data.TMDB_KEY
import com.raman.coverflix.data.Title
import com.raman.coverflix.data.Tmdb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/** Which alerts the viewer wants. Compose state, so the settings page updates live. */
object NotifyPrefs {
    private const val FILE = "reikai_notify"
    var enabled by mutableStateOf(true)
        private set
    var releases by mutableStateOf(true)
        private set
    var trending by mutableStateOf(true)
        private set
    var anime by mutableStateOf(true)
        private set
    private var loaded = false

    fun init(c: Context) {
        if (loaded) return
        val sp = c.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        enabled = sp.getBoolean("enabled", true)
        releases = sp.getBoolean("releases", true)
        trending = sp.getBoolean("trending", true)
        anime = sp.getBoolean("anime", true)
        loaded = true
    }

    private fun put(c: Context, k: String, v: Boolean) =
        c.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putBoolean(k, v).apply()

    fun updateEnabled(c: Context, v: Boolean) { enabled = v; put(c, "enabled", v); ReleaseNotifier.schedule(c) }
    fun updateReleases(c: Context, v: Boolean) { releases = v; put(c, "releases", v) }
    fun updateTrending(c: Context, v: Boolean) { trending = v; put(c, "trending", v) }
    fun updateAnime(c: Context, v: Boolean) { anime = v; put(c, "anime", v) }
}

/** Runs [ReleaseNotifier.run] every few hours in the background (WorkManager keeps it alive across reboots). */
class ReleaseWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result = try {
        ReleaseNotifier.run(applicationContext)
        Result.success()
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        if (runAttemptCount < 2) Result.retry() else Result.success()
    }
}

/**
 * Push notifications for what's new, the way OTT apps do it:
 *  - New releases: movies that just became available to stream (digital release in the last 10 days) and new series.
 *  - Trending: a title that has just climbed into today's top 3.
 *  - Anime: every new episode of an anime on your list, plus premieres of popular new shows.
 * Each title / episode is announced once. A run posts at most a handful, grouped together, and tapping one opens it.
 */
object ReleaseNotifier {
    private const val WORK = "reikai_alerts"
    private const val STATE = "reikai_notify_state"
    private const val GROUP = "reikai_alerts"
    private const val CH_RELEASES = "releases"
    private const val CH_TRENDING = "trending"
    private const val CH_ANIME = "anime_airing"
    const val EXTRA_OPEN = "reikai_open_title"
    private const val MAX_PER_RUN = 6

    private class Alert(val key: String, val channel: String, val title: String, val text: String, val open: Title, val image: String?)

    // ── scheduling ──

    fun schedule(c: Context) {
        NotifyPrefs.init(c)
        val wm = WorkManager.getInstance(c.applicationContext)
        if (!NotifyPrefs.enabled) { wm.cancelUniqueWork(WORK); return }
        val req = PeriodicWorkRequestBuilder<ReleaseWorker>(3, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInitialDelay(20, TimeUnit.MINUTES)
            .build()
        wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, req)
    }

    /** "Check now" in Settings. */
    fun checkNow(c: Context) {
        val req = OneTimeWorkRequestBuilder<ReleaseWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(c.applicationContext).enqueueUniqueWork("${WORK}_now", ExistingWorkPolicy.REPLACE, req)
    }

    fun permitted(c: Context): Boolean =
        (Build.VERSION.SDK_INT < 33 ||
            c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            NotificationManagerCompat.from(c).areNotificationsEnabled()

    /** Android 13+: ask once (after the first screens), never nag. */
    fun askPermissionOnce(a: Activity) {
        NotifyPrefs.init(a)
        if (!NotifyPrefs.enabled || Build.VERSION.SDK_INT < 33 || permitted(a)) return
        val sp = a.getSharedPreferences(STATE, Context.MODE_PRIVATE)
        if (sp.getBoolean("asked", false)) return
        sp.edit().putBoolean("asked", true).apply()
        a.requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 42)
    }

    fun requestPermission(a: Activity) {
        if (Build.VERSION.SDK_INT >= 33 && a.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            a.requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 42)
        } else {
            // Already granted but switched off in system settings: open the app's notification page.
            runCatching {
                a.startActivity(
                    Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, a.packageName)
                )
            }
        }
    }

    // ── the check ──

    suspend fun run(c: Context) {
        NotifyPrefs.init(c)
        if (!NotifyPrefs.enabled || !permitted(c)) return
        channels(c)
        val sp = c.getSharedPreferences(STATE, Context.MODE_PRIVATE)
        val seen = LinkedHashSet<String>().apply {
            runCatching { JSONArray(sp.getString("seen", "[]")).let { a -> (0 until a.length()).forEach { add(a.getString(it)) } } }
        }
        val alerts = ArrayList<Alert>()
        val nowSec = System.currentTimeMillis() / 1000

        if (NotifyPrefs.anime) runCatching { alerts += animeAlerts(c, sp.getLong("anime_at", nowSec - 6 * 3600), nowSec, seen) }
            .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
        if (NotifyPrefs.releases) runCatching { alerts += releaseAlerts(seen) }
            .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
        if (NotifyPrefs.trending) runCatching { alerts += trendingAlerts(seen, alerts) }
            .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }

        val posting = alerts.distinctBy { it.key }.take(MAX_PER_RUN)
        posting.forEach { post(c, it) }
        if (posting.size > 1) summary(c, posting.size)

        // Remember everything announced (and everything we chose not to announce this run, so it can't pile up).
        alerts.forEach { seen.add(it.key) }
        val trimmed = seen.toList().takeLast(600)
        sp.edit().putString("seen", JSONArray(trimmed).toString()).putLong("anime_at", nowSec).apply()
    }

    /** New episodes of anime on the viewer's list; premieres (episode 1) of popular new shows. */
    private suspend fun animeAlerts(c: Context, fromSec: Long, toSec: Long, seen: Set<String>): List<Alert> {
        val follow = Prefs(c).readTitles("watchlist").filter { it.kind == Kind.ANIME }
        val followIds = follow.filter { it.src == AniList.SRC }.map { it.id }.toSet()
        val followMal = follow.mapNotNull { it.malId.takeIf { m -> m.isNotBlank() } }.toSet()
        val q = """
            query(${'$'}from:Int,${'$'}to:Int,${'$'}page:Int){
              Page(page:${'$'}page,perPage:50){
                pageInfo{hasNextPage}
                airingSchedules(airingAt_greater:${'$'}from,airingAt_lesser:${'$'}to,sort:TIME_DESC){
                  episode airingAt media{ ${AniList.LITE} isAdult popularity }
                }
              }
            }
        """
        val out = ArrayList<Alert>()
        val premieres = ArrayList<Pair<Int, Alert>>()
        var page = 1
        while (page <= 4) {
            val vars = JSONObject().put("from", fromSec.coerceAtLeast(toSec - 24 * 3600)).put("to", toSec).put("page", page)
            val pg = JSONObject(Http.postJson(AniList.URL, JSONObject().put("query", q).put("variables", vars).toString()))
                .optJSONObject("data")?.optJSONObject("Page") ?: break
            val arr = pg.optJSONArray("airingSchedules") ?: break
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val m = o.optJSONObject("media") ?: continue
                if (m.optBoolean("isAdult")) continue
                val t = AniList.parse(m) ?: continue
                val ep = o.optInt("episode")
                val key = "a:${t.id}:$ep"
                if (key in seen) continue
                val followed = t.id in followIds || (t.malId.isNotBlank() && t.malId in followMal)
                val total = m.optInt("episodes").takeIf { it > 0 }?.let { " of $it" }.orEmpty()
                when {
                    followed -> out += Alert(
                        key, CH_ANIME, "${t.name}: Episode $ep is out",
                        "Episode $ep$total just aired. Tap to watch.", t, t.backdrop ?: t.poster
                    )
                    ep == 1 && m.optInt("popularity") >= 8_000 -> premieres += m.optInt("popularity") to Alert(
                        key, CH_ANIME, "New anime: ${t.name}",
                        "Episode 1 just aired. Tap to start watching.", t, t.backdrop ?: t.poster
                    )
                }
            }
            if (pg.optJSONObject("pageInfo")?.optBoolean("hasNextPage") != true) break
            page++
        }
        return out.take(4) + premieres.sortedByDescending { it.first }.take(2).map { it.second }
    }

    /** Movies that reached streaming (digital release) in the last 10 days, and series that just premiered. */
    private suspend fun releaseAlerts(seen: Set<String>): List<Alert> {
        val today = LocalDate.now()
        val from = today.minusDays(10)
        val adult = "&include_adult=false"
        val movies = Tmdb.list(
            TMDB_KEY, "/discover/movie",
            "&sort_by=popularity.desc&with_release_type=4&release_date.gte=$from&release_date.lte=$today&vote_count.gte=10$adult",
            forced = Kind.MOVIE
        )
        val shows = Tmdb.list(
            TMDB_KEY, "/discover/tv",
            "&sort_by=popularity.desc&first_air_date.gte=$from&first_air_date.lte=$today&vote_count.gte=5$adult&without_genres=16",
            forced = Kind.SERIES
        )
        fun alerts(list: List<Title>, n: Int, what: String) = list.asSequence()
            .filter { it.poster != null && "t:${it.key}" !in seen }
            .take(n)
            .map { t ->
                Alert(
                    "t:${t.key}", CH_RELEASES, "Now streaming: ${t.name}",
                    listOf(what, t.year).filter { it.isNotBlank() }.joinToString(" · ") +
                        (t.overview.takeIf { it.isNotBlank() }?.let { " — ${it.take(110)}${if (it.length > 110) "…" else ""}" } ?: ""),
                    t, t.backdrop ?: t.poster
                )
            }.toList()
        return alerts(movies, 2, "New movie") + alerts(shows, 1, "New series")
    }

    /** A title that has just entered today's top 3 (and wasn't already announced as a new release). */
    private suspend fun trendingAlerts(seen: Set<String>, already: List<Alert>): List<Alert> {
        val list = Tmdb.list(TMDB_KEY, "/trending/all/day")
            .filter { it.kind == Kind.MOVIE || it.kind == Kind.SERIES }
        val taken = already.map { it.key }.toSet()
        return list.take(3).withIndex()
            .filter { (_, t) -> t.poster != null && "t:${t.key}" !in seen && "t:${t.key}" !in taken }
            .take(1)
            .map { (i, t) ->
                Alert(
                    "t:${t.key}", CH_TRENDING, "#${i + 1} trending today: ${t.name}",
                    (if (t.kind == Kind.MOVIE) "Movie" else "Series") + (t.year.takeIf { it.isNotBlank() }?.let { " · $it" } ?: "") +
                        " · Everyone's watching it. Tap to see why.",
                    t, t.backdrop ?: t.poster
                )
            }
    }

    // ── posting ──

    private fun channels(c: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = c.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CH_RELEASES, "New releases", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Movies and series that just became available to stream"
        })
        nm.createNotificationChannel(NotificationChannel(CH_TRENDING, "Trending", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Titles climbing into today's top 3"
        })
        nm.createNotificationChannel(NotificationChannel(CH_ANIME, "New anime episodes", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "New episodes of anime on your list and premieres of popular new shows"
        })
    }

    private fun openIntent(c: Context, t: Title, code: Int): PendingIntent {
        val i = Intent(c, MainActivity::class.java)
            .setAction("com.raman.coverflix.OPEN_TITLE.$code")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(EXTRA_OPEN, t.toJson().toString())
        return PendingIntent.getActivity(c, code, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private suspend fun post(c: Context, a: Alert) {
        val id = a.key.hashCode()
        val art = a.image?.let { image(it, 1024) }
        val b = NotificationCompat.Builder(c, a.channel)
            .setSmallIcon(R.drawable.ic_stat_reikai)
            .setColor(0xFFE50914.toInt())
            .setContentTitle(a.title)
            .setContentText(a.text)
            .setAutoCancel(true)
            .setGroup(GROUP)
            .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
            .setContentIntent(openIntent(c, a.open, id))
        if (art != null) {
            b.setLargeIcon(art)
            b.setStyle(NotificationCompat.BigPictureStyle().bigPicture(art).bigLargeIcon(null as Bitmap?).setSummaryText(a.text))
        } else {
            b.setStyle(NotificationCompat.BigTextStyle().bigText(a.text))
        }
        runCatching { NotificationManagerCompat.from(c).notify(id, b.build()) }   // SecurityException if revoked mid-run
    }

    private fun summary(c: Context, n: Int) {
        val b = NotificationCompat.Builder(c, CH_RELEASES)
            .setSmallIcon(R.drawable.ic_stat_reikai)
            .setColor(0xFFE50914.toInt())
            .setContentTitle("$n new on KIRIN")
            .setGroup(GROUP).setGroupSummary(true).setAutoCancel(true)
        runCatching { NotificationManagerCompat.from(c).notify(GROUP.hashCode(), b.build()) }
    }

    private val imgClient by lazy {
        OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(12, TimeUnit.SECONDS).build()
    }

    /** Backdrop for the expanded notification, scaled down to at most [maxW] px wide. Null on any failure. */
    private suspend fun image(url: String, maxW: Int): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            imgClient.newCall(Request.Builder().url(url).build()).execute().use { r ->
                if (!r.isSuccessful) return@use null
                val bytes = r.body.bytes()
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                var sample = 1
                while (bounds.outWidth / (sample * 2) >= maxW) sample *= 2
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            }
        }.getOrNull()
    }
}
