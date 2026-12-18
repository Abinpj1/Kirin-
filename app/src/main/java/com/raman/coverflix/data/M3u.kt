package com.raman.coverflix.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

data class M3uChannel(
    val name: String, val url: String, val group: String, val logo: String,
    /** Request headers the playlist asks for (User-Agent, Referer, Origin, Cookie ...). */
    val headers: Map<String, String> = emptyMap()
)

/** Downloads and reads an M3U / M3U8 playlist. Channels keep the order of the file. */
object M3u {
    /** The last playlist that was loaded, so opening the page again is instant. */
    var cacheUrl: String = ""
    var cache: List<M3uChannel> = emptyList()

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .callTimeout(120, TimeUnit.SECONDS)
        .build()

    private val attr = Regex("""([A-Za-z0-9_-]+)="([^"]*)"""")

    suspend fun load(url: String): List<M3uChannel> = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(url.trim())
            .header("User-Agent", "VLC/3.0.20 LibVLC/3.0.20")
            .header("Accept", "*/*")
            .build()
        val text = client.newCall(req).execute().use { r ->
            if (!r.isSuccessful) error("The server answered HTTP ${r.code}")
            r.body.string()
        }
        val list = parse(text)
        if (list.isEmpty()) error("No channels found. Is that really an M3U playlist link?")
        cacheUrl = url.trim()
        cache = list
        list
    }

    /** Name of the private header that carries a ClearKey licence to the player. It is never sent over the network. */
    const val CLEARKEY_HEADER = "X-Reikai-ClearKey"

    private fun b64(hex: String): String? {
        if (hex.length % 2 != 0 || !hex.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) return null
        val bytes = ByteArray(hex.length / 2) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
        return android.util.Base64.encodeToString(bytes, android.util.Base64.URL_SAFE or android.util.Base64.NO_PADDING or android.util.Base64.NO_WRAP)
    }

    /** "kidHex:keyHex" (several separated by commas) or a ready-made {"keys":[...]} JSON, turned into a ClearKey licence. */
    private fun clearKeyJson(text: String): String? {
        val t = text.trim()
        if (t.startsWith("{") && t.contains("\"keys\"")) return t
        val keys = t.split(',').mapNotNull { part ->
            val kid = b64(part.substringBefore(':').trim()) ?: return@mapNotNull null
            val key = b64(part.substringAfter(':', "").trim()) ?: return@mapNotNull null
            "{\"kty\":\"oct\",\"k\":\"$key\",\"kid\":\"$kid\"}"
        }
        return if (keys.isEmpty()) null else "{\"keys\":[" + keys.joinToString(",") + "],\"type\":\"temporary\"}"
    }

    private fun decode(v: String) = runCatching { java.net.URLDecoder.decode(v, "UTF-8") }.getOrDefault(v)

    /** "User-Agent=x&Referer=y" (also what follows a "|" after a stream link). */
    private fun pairs(text: String, into: MutableMap<String, String>) {
        text.split('&').forEach { part ->
            val i = part.indexOf('=')
            if (i > 0) into[part.substring(0, i).trim()] = decode(part.substring(i + 1).trim())
        }
    }

    fun parse(raw: String): List<M3uChannel> {
        val out = ArrayList<M3uChannel>()
        var name = ""
        var group = ""
        var logo = ""
        val headers = LinkedHashMap<String, String>()
        for (line0 in raw.removePrefix("\uFEFF").lineSequence()) {
            val line = line0.trim()
            if (line.isEmpty()) continue
            when {
                line.startsWith("#EXTINF", true) -> {
                    val attrs = attr.findAll(line).associate { it.groupValues[1].lowercase() to it.groupValues[2] }
                    group = attrs["group-title"].orEmpty()
                    logo = attrs["tvg-logo"].orEmpty()
                    // Remove the quoted attributes first, so a comma inside one can't cut the name short.
                    name = attr.replace(line, "").substringAfter(',', "").trim()
                    if (name.isEmpty()) name = attrs["tvg-name"].orEmpty()
                }
                line.startsWith("#EXTGRP:", true) -> if (group.isEmpty()) group = line.substringAfter(':').trim()
                line.startsWith("#EXTVLCOPT:", true) -> {
                    val body = line.substringAfter(':')
                    val key = body.substringBefore('=').trim().lowercase()
                    val value = body.substringAfter('=', "").trim()
                    when (key) {
                        "http-user-agent" -> headers["User-Agent"] = value
                        "http-referrer", "http-referer" -> headers["Referer"] = value
                        "http-origin" -> headers["Origin"] = value
                        "http-cookie" -> headers["Cookie"] = value
                    }
                }
                line.startsWith("#EXTHTTP:", true) ->
                    Regex("\"([^\"]+)\"\\s*:\\s*\"([^\"]*)\"").findAll(line.substringAfter(':')).forEach {
                        val k = it.groupValues[1]
                        headers[if (k.equals("cookie", true)) "Cookie" else k] = it.groupValues[2]
                    }
                line.startsWith("#KODIPROP:", true) -> {
                    val body = line.substringAfter(':')
                    if (body.startsWith("inputstream.adaptive.stream_headers=", true)) pairs(body.substringAfter('='), headers)
                    if (body.startsWith("inputstream.adaptive.license_key=", true))
                        clearKeyJson(body.substringAfter('='))?.let { headers[CLEARKEY_HEADER] = it }
                }
                line.startsWith("#") -> Unit
                else -> {
                    // Kodi style: https://host/stream.m3u8|User-Agent=x&Referer=y
                    val bar = line.indexOf('|')
                    val link = if (bar > 0) line.substring(0, bar) else line
                    val h = LinkedHashMap(headers)
                    if (bar > 0) pairs(line.substring(bar + 1), h)
                    out.add(M3uChannel(name.ifBlank { link.substringAfter("://").substringBefore('/') }, link, group, logo, h))
                    name = ""; group = ""; logo = ""; headers.clear()
                }
            }
        }
        return out
    }
}
