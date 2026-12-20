package com.raman.coverflix.data

import android.content.Context
import android.util.JsonReader
import android.util.JsonToken
import android.util.JsonWriter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStreamReader
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/**
 * Xtream (Xtream Codes) live TV: a server address, a username and a password instead of a playlist link.
 * The channels become the same [M3uChannel]s the M3U page already shows. A big list is saved on the phone,
 * so opening Live TV again is instant; Refresh fetches it again.
 */
object Xtream {
    private const val UA = "VLC/3.0.20 LibVLC/3.0.20"
    private val streamHeaders = mapOf("User-Agent" to UA)

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .callTimeout(240, TimeUnit.SECONDS)
        .build()

    private var memKey = ""
    private var mem: List<M3uChannel> = emptyList()

    /** "magnum-ott.net:8080/c/" -> "http://magnum-ott.net:8080". */
    fun normalize(raw: String): String {
        var s = raw.trim()
        if (s.isEmpty()) return ""
        if (!s.contains("://")) s = "http://$s"
        s = s.substringBefore('?').trimEnd('/')
        for (tail in listOf("/player_api.php", "/get.php", "/portal.php", "/c")) {
            if (s.endsWith(tail, true)) s = s.dropLast(tail.length).trimEnd('/')
        }
        return s
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun api(base: String, user: String, pass: String) = "$base/player_api.php?username=${enc(user)}&password=${enc(pass)}"
    private fun keyOf(base: String, user: String, pass: String) = "$base|$user|$pass"

    /** What is already in memory for this account (empty when nothing). */
    fun memory(server: String, user: String, pass: String): List<M3uChannel> =
        if (memKey == keyOf(normalize(server), user, pass)) mem else emptyList()

    fun clear(ctx: Context) {
        memKey = ""; mem = emptyList()
        runCatching { File(ctx.filesDir, "xtream_live.json").delete() }
    }

    suspend fun channels(ctx: Context, server: String, user: String, pass: String, force: Boolean): List<M3uChannel> {
        val base = normalize(server)
        if (base.isEmpty() || user.isBlank() || pass.isBlank()) error("Fill in the server, username and password.")
        val key = keyOf(base, user, pass)
        if (!force) {
            if (memKey == key && mem.isNotEmpty()) return mem
            readCache(ctx, base, user, pass, key)?.let { memKey = key; mem = it; return it }
        }
        val ext = authenticate(base, user, pass)
        val cats = categories(base, user, pass)
        val list = streams(base, user, pass, cats, ext)
        if (list.isEmpty()) error("The server has no live channels for this account.")
        writeCache(ctx, key, ext, list)
        memKey = key; mem = list
        return list
    }

    // ---- network ----

    private suspend fun <T> call(url: String, block: (Response) -> T): T = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(url).header("User-Agent", UA).header("Accept", "*/*").build()
        client.newCall(req).await().use { r ->
            if (!r.isSuccessful) error("The server answered HTTP ${r.code}")
            block(r)
        }
    }

    private suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation { runCatching { cancel() } }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { if (cont.isActive) cont.resumeWith(Result.failure(e)) }
            override fun onResponse(call: Call, response: Response) { cont.resume(response) }
        })
    }

    /** Checks the login and returns the file type to use for channel links ("m3u8" or "ts"). */
    private suspend fun authenticate(base: String, user: String, pass: String): String {
        val text = try {
            call(api(base, user, pass)) { it.body.string() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IllegalStateException) {
            throw e
        } catch (e: Exception) {
            error("Could not reach that server. Check the address and your connection.")
        }
        val o = try { JSONObject(text) } catch (_: Exception) { error("That address did not answer like an Xtream server.") }
        val ui = o.optJSONObject("user_info") ?: error("The server did not accept those details.")
        if (ui.optString("auth", "1") == "0") error("Wrong username or password.")
        val status = ui.optString("status", "Active")
        if (status.isNotBlank() && !status.equals("Active", true)) error("This account is not active ($status).")
        val formats = ui.optJSONArray("allowed_output_formats")?.let { a -> (0 until a.length()).map { a.optString(it).lowercase() } }.orEmpty()
        return if (formats.isEmpty() || "m3u8" in formats) "m3u8" else formats.first()
    }

    private suspend fun categories(base: String, user: String, pass: String): Map<String, String> = try {
        val a = JSONArray(call(api(base, user, pass) + "&action=get_live_categories") { it.body.string() })
        val m = HashMap<String, String>()
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            m[o.optString("category_id")] = o.optString("category_name")
        }
        m
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        emptyMap() // channels still load, just without category names
    }

    private fun text(r: JsonReader): String = when (r.peek()) {
        JsonToken.STRING, JsonToken.NUMBER -> r.nextString()
        JsonToken.BOOLEAN -> r.nextBoolean().toString()
        JsonToken.NULL -> { r.nextNull(); "" }
        else -> { r.skipValue(); "" }
    }

    private fun link(base: String, user: String, pass: String, id: String, ext: String) = "$base/live/${enc(user)}/${enc(pass)}/$id.$ext"

    private suspend fun streams(base: String, user: String, pass: String, cats: Map<String, String>, ext: String): List<M3uChannel> =
        call(api(base, user, pass) + "&action=get_live_streams") { resp ->
            val out = ArrayList<M3uChannel>(4096)
            try {
                JsonReader(InputStreamReader(resp.body.byteStream(), "UTF-8")).use { r ->
                    r.beginArray()
                    while (r.hasNext()) {
                        var name = ""; var id = ""; var icon = ""; var cat = ""
                        r.beginObject()
                        while (r.hasNext()) {
                            when (r.nextName()) {
                                "name" -> name = text(r)
                                "stream_id" -> id = text(r)
                                "stream_icon" -> icon = text(r)
                                "category_id" -> cat = text(r)
                                else -> r.skipValue()
                            }
                        }
                        r.endObject()
                        // Some providers put heading lines such as "### SPAIN ###" in the list; they are not channels.
                        if (id.isBlank() || name.trim().startsWith("###")) continue
                        out.add(M3uChannel(name.ifBlank { "Channel $id" }, link(base, user, pass, id, ext), cats[cat].orEmpty(), icon, streamHeaders))
                    }
                    r.endArray()
                }
            } catch (e: IllegalStateException) {
                error("The channel list could not be read.")
            }
            out
        }

    // ---- the copy saved on the phone ----

    private fun writeCache(ctx: Context, key: String, ext: String, list: List<M3uChannel>) {
        runCatching {
            val tmp = File(ctx.filesDir, "xtream_live.tmp")
            JsonWriter(tmp.writer(Charsets.UTF_8).buffered()).use { w ->
                w.beginObject()
                w.name("key").value(key)
                w.name("ext").value(ext)
                w.name("channels").beginArray()
                for (c in list) {
                    val id = c.url.substringAfterLast('/').substringBeforeLast('.')
                    w.beginArray().value(c.name).value(id).value(c.logo).value(c.group).endArray()
                }
                w.endArray()
                w.endObject()
            }
            tmp.renameTo(File(ctx.filesDir, "xtream_live.json"))
        }
    }

    private fun readCache(ctx: Context, base: String, user: String, pass: String, key: String): List<M3uChannel>? {
        val f = File(ctx.filesDir, "xtream_live.json")
        if (!f.exists()) return null
        return runCatching {
            var savedKey = ""; var ext = "m3u8"
            val out = ArrayList<M3uChannel>(4096)
            JsonReader(f.reader(Charsets.UTF_8).buffered()).use { r ->
                r.beginObject()
                while (r.hasNext()) {
                    when (r.nextName()) {
                        "key" -> savedKey = r.nextString()
                        "ext" -> ext = r.nextString()
                        "channels" -> {
                            if (savedKey != key) return@use // a different account: ignore the saved copy
                            r.beginArray()
                            while (r.hasNext()) {
                                r.beginArray()
                                val name = r.nextString(); val id = r.nextString(); val icon = r.nextString(); val group = r.nextString()
                                r.endArray()
                                out.add(M3uChannel(name, link(base, user, pass, id, ext), group, icon, streamHeaders))
                            }
                            r.endArray()
                        }
                        else -> r.skipValue()
                    }
                }
            }
            out.takeIf { it.isNotEmpty() && savedKey == key }
        }.getOrNull()
    }
}
