package com.raman.coverflix.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

data class M3uChannel(val name: String, val url: String, val group: String, val logo: String)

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

    fun parse(raw: String): List<M3uChannel> {
        val out = ArrayList<M3uChannel>()
        var name = ""
        var group = ""
        var logo = ""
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
                line.startsWith("#") -> Unit
                else -> {
                    out.add(M3uChannel(name.ifBlank { line.substringAfter("://").substringBefore('/') }, line, group, logo))
                    name = ""; group = ""; logo = ""
                }
            }
        }
        return out
    }
}
