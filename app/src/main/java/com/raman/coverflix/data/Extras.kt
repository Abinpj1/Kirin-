package com.raman.coverflix.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Two small settings added on top of Reikai: hide the "Who's watching?" screen, and the M3U playlist link. */
object Extras {
    private lateinit var sp: SharedPreferences
    private lateinit var hide: MutableState<Boolean>
    private lateinit var link: MutableState<String>
    private lateinit var lastManga: MutableState<Long>
    private lateinit var skipLang: MutableState<Boolean>
    private lateinit var ownKey: MutableState<String>
    private lateinit var useOwn: MutableState<Boolean>

    /** Safe to call many times. Must run before the first read. */
    fun init(c: Context) {
        if (::sp.isInitialized) return
        sp = c.applicationContext.getSharedPreferences("reikai_extras", Context.MODE_PRIVATE)
        hide = mutableStateOf(sp.getBoolean("hidePicker", false))
        link = mutableStateOf(sp.getString("m3uUrl", "") ?: "")
        lastManga = mutableStateOf(sp.getLong("lastMangaSource", 0L))
        skipLang = mutableStateOf(sp.getBoolean("skipLanguagePrompt", false))
        ownKey = mutableStateOf(sp.getString("tmdbOwnKey", "") ?: "")
        useOwn = mutableStateOf(sp.getBoolean("tmdbUseOwn", false))
    }

    /** True = skip the profile picker when the app opens. */
    var hidePicker: Boolean
        get() = hide.value
        set(v) { hide.value = v; sp.edit().putBoolean("hidePicker", v).apply() }

    /** The user's own TMDB v3 key (empty = none saved). The built-in key is never touched. */
    var ownTmdbKey: String
        get() = ownKey.value
        set(v) { ownKey.value = v; sp.edit().putString("tmdbOwnKey", v).apply() }

    /** True = the own key is used instead of the built-in one. Turn it off to go back to the built-in key. */
    var useOwnTmdb: Boolean
        get() = useOwn.value
        set(v) { useOwn.value = v; sp.edit().putBoolean("tmdbUseOwn", v).apply() }

    /** The key everything uses right now: the own key when it is switched on and saved, else the built-in one. */
    fun activeTmdbKey(): String = if (useOwn.value && ownKey.value.isNotBlank()) ownKey.value else TMDB_KEY

    /** True = pressing play does not ask for an audio language first ("Any language" is used). */
    var skipLanguagePrompt: Boolean
        get() = skipLang.value
        set(v) { skipLang.value = v; sp.edit().putBoolean("skipLanguagePrompt", v).apply() }

    /** The manga source that was open last. The Manga tab opens straight into it. */
    var lastMangaSource: Long
        get() = lastManga.value
        set(v) { lastManga.value = v; sp.edit().putLong("lastMangaSource", v).apply() }

    /** The saved M3U playlist link (empty = none). */
    var m3uUrl: String
        get() = link.value
        set(v) { link.value = v; sp.edit().putString("m3uUrl", v).apply() }
}

/** The Live TV page asks the app to play a channel here; App.kt picks it up and starts the normal player. */
object LivePlay {
    class Request(val url: String, val name: String, val headers: Map<String, String>)
    var pending by mutableStateOf<Request?>(null)
}
