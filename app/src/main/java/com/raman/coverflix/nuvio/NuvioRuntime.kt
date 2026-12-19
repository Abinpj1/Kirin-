package com.raman.coverflix.nuvio

import android.content.Context
import android.util.Base64
import android.util.Log
import com.dokar.quickjs.QuickJs
import com.dokar.quickjs.binding.asyncFunction
import com.dokar.quickjs.binding.function
import com.raman.coverflix.cs.CfClearance
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Runs a Nuvio scraper (a JavaScript file exposing `getStreams(tmdbId, mediaType, season, episode)`) inside QuickJS.
 * Each run gets its own sandbox: no file or app access, only the network bridge below.
 */
object NuvioRuntime {
    private const val TAG = "Nuvio"
    private const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/125.0.0.0 Safari/537.36"
    private const val MAX_BODY = 12L * 1024 * 1024

    @Volatile private var prelude: String? = null

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .cookieJar(com.raman.coverflix.cs.WebkitCookieJar())
            .addInterceptor(com.lagradost.cloudstream3.network.CloudflareKiller())
            .addNetworkInterceptor(CfClearance.interceptor)
            .connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    private fun prelude(ctx: Context): String =
        prelude ?: ctx.applicationContext.assets.open("nuvio/prelude.js").bufferedReader().use { it.readText() }.also { prelude = it }

    private fun jsString(s: String) = JSONObject.quote(s)

    /** Runs [code]'s getStreams and returns the raw stream objects it produced. Throws when the scraper itself fails. */
    suspend fun getStreams(ctx: Context, label: String, code: String, tmdbId: String, mediaType: String, season: Int?, episode: Int?, tmdbKey: String = ""): List<JSONObject> =
        withContext(Dispatchers.IO) {
            val js = QuickJs.create(Dispatchers.IO)
            try {
                js.function("__log") { args -> Log.d(TAG, "[$label] " + args.joinToString(" ")); "" }
                js.asyncFunction("__sleep") { args -> delay(((args.getOrNull(0) as? Number)?.toLong() ?: 0L).coerceIn(0L, 30_000L)); "" }
                js.asyncFunction("__http") { args -> http(args) }
                js.evaluate<Any?>(prelude(ctx), "prelude.js")
                // What the Nuvio apps give every plugin: the TMDB key and the plugin's settings. Plugins read them as globals.
                js.evaluate<Any?>(
                    "globalThis.TMDB_API_KEY = ${jsString(tmdbKey)}; globalThis.SCRAPER_ID = ${jsString(label)}; globalThis.SCRAPER_SETTINGS = {};",
                    "host.js"
                )
                js.evaluate<Any?>(code, "scraper.js")
                val out = js.evaluate<String?>(
                    "await __reikaiRun(${jsString(tmdbId)}, ${jsString(mediaType)}, ${season ?: "null"}, ${episode ?: "null"})", "run.js"
                ).orEmpty()
                val a = JSONArray(out.ifBlank { "[]" })
                (0 until a.length()).mapNotNull { a.optJSONObject(it) }
            } finally {
                runCatching { js.close() }
            }
        }

    private suspend fun http(a: Array<Any?>): String {
        return try {
            val method = ((a.getOrNull(0) as? String) ?: "GET").uppercase()
            val url = a[1] as String
            val headers = JSONObject((a.getOrNull(2) as? String) ?: "{}")
            val body = a.getOrNull(3) as? String
            val b64 = (a.getOrNull(4) as? String) == "1"
            val timeout = ((a.getOrNull(5) as? Number)?.toLong() ?: 20_000L).coerceIn(1_000L, 60_000L)
            val follow = (a.getOrNull(6) as? String) != "manual"

            val rb = Request.Builder().url(url)
            var contentType: String? = null
            headers.keys().forEach { k ->
                val v = headers.optString(k)
                if (k.equals("content-type", true)) contentType = v
                if (!k.equals("content-length", true) && !k.equals("host", true)) rb.header(k, v)
            }
            if (!headers.keys().asSequence().any { it.equals("user-agent", true) }) rb.header("User-Agent", CfClearance.userAgent ?: UA)
            val mt = (contentType ?: "text/plain;charset=UTF-8").toMediaTypeOrNull()
            val reqBody = if (method == "GET" || method == "HEAD") null else {
                val bytes = if (body == null) ByteArray(0) else if (b64) Base64.decode(body, Base64.DEFAULT) else body.toByteArray()
                bytes.toRequestBody(mt)
            }
            rb.method(method, reqBody)

            val c = client.newBuilder().followRedirects(follow).followSslRedirects(follow)
                .callTimeout(timeout, TimeUnit.MILLISECONDS).build()
            await(c.newCall(rb.build())).use { r -> describe(r) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            JSONObject().put("error", e.message ?: e.javaClass.simpleName).toString()
        }
    }

    private fun describe(r: Response): String {
        val ct = r.header("Content-Type").orEmpty().lowercase()
        val src = r.body.source()
        src.request(MAX_BODY + 1)
        val bytes = src.buffer.readByteArray(minOf(src.buffer.size, MAX_BODY))
        val o = JSONObject().put("status", r.code).put("statusText", r.message).put("url", r.request.url.toString())
        val h = JSONObject()
        r.headers.names().forEach { n -> h.put(n.lowercase(), r.headers.values(n).joinToString(", ")) }
        o.put("headers", h)
        val binary = ct.startsWith("image/") || ct.startsWith("video/") || ct.startsWith("audio/") ||
            ct.contains("octet-stream") || ct.contains("zip") || ct.contains("font") || ct.contains("pdf")
        if (binary) o.put("b64", Base64.encodeToString(bytes, Base64.NO_WRAP))
        else o.put("text", String(bytes, r.body.contentType()?.charset(Charsets.UTF_8) ?: Charsets.UTF_8))
        return o.toString()
    }

    private suspend fun await(call: Call): Response = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { if (cont.isActive) cont.resumeWithException(e) }
            override fun onResponse(call: Call, response: Response) { if (cont.isActive) cont.resume(response) else response.close() }
        })
    }
}
