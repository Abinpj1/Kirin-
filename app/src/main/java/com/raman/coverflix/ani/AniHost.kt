package com.raman.coverflix.ani

import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import com.raman.coverflix.data.Http
import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import eu.kanade.tachiyomi.animesource.AnimeSource
import eu.kanade.tachiyomi.animesource.AnimeSourceFactory
import eu.kanade.tachiyomi.network.JavaScriptEngine
import eu.kanade.tachiyomi.network.NetworkHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.addSingleton
import uy.kohesive.injekt.api.addSingletonFactory
import java.io.File
import java.util.Collections

/** One Aniyomi extension APK on disk, saved as "<package>@<versionCode>@<repoTag>.apk". */
data class AniInstalled(val pkg: String, val code: Int, val repoTag: String, val file: File) {
    val fileId: String get() = file.nameWithoutExtension
}

/** A source an installed extension registered. */
class AniSourceRef(val fileId: String, val extName: String, val libVersion: Double, val source: AnimeCatalogueSource)

/**
 * Runs Aniyomi anime extensions (.apk) inside Reikai. The APK is downloaded from an extension repository, class-loaded
 * from its private file (it is never installed as an app) and its sources are exposed for searching. The Aniyomi source
 * API, its network helpers and Injekt are provided by Reikai, so extensions built for extension-lib 12 to 16 run as is.
 * Every call into an extension is isolated so a broken extension can never take the app down.
 */
class AniHost private constructor(private val app: Context) {
    private val dir: File by lazy { File(app.filesDir, DIR).apply { mkdirs() } }
    private val loaded = Collections.synchronizedMap(HashMap<String, List<AniSourceRef>>())

    init {
        runCatching {
            val application = app.applicationContext as Application
            Injekt.addSingleton(application)
            Injekt.addSingleton(Json { ignoreUnknownKeys = true; explicitNulls = false })
            Injekt.addSingletonFactory { NetworkHelper(application) }
            Injekt.addSingletonFactory { JavaScriptEngine(application) }
        }.onFailure { Log.w(TAG, "couldn't register the extension services", it) }
    }

    fun tag(repoUrl: String): String = Integer.toHexString(repoUrl.lowercase().hashCode())

    fun installed(): List<AniInstalled> = listInstalled(app)

    /** Download (or update) [ext] from [repoBase] and load it. Returns the number of sources it registered. */
    suspend fun install(ext: AniExt, repoBase: String, repoUrl: String): Int = withContext(Dispatchers.IO) {
        installed().filter { it.pkg == ext.pkg && it.repoTag == tag(repoUrl) }.forEach { remove(it) }
        val f = File(dir, "${ext.pkg}@${ext.code}@${tag(repoUrl)}.apk")
        Http.download(ext.apkUrl(repoBase), f, 180_000)
        val refs = load(f)
        if (refs == null) {
            f.setWritable(true); f.delete()
            throw IllegalStateException("${ext.name} couldn’t be loaded (it may need a newer KIRIN)")
        }
        refs.size
    }

    fun uninstall(ext: AniExt, repoUrl: String) {
        installed().filter { it.pkg == ext.pkg && it.repoTag == tag(repoUrl) }.forEach { remove(it) }
    }

    fun uninstallRepo(repoUrl: String) = installed().filter { it.repoTag == tag(repoUrl) }.forEach { remove(it) }

    private fun remove(i: AniInstalled) {
        loaded.remove(i.file.absolutePath)
        runCatching { i.file.setWritable(true); i.file.delete() }
    }

    @Volatile private var startupDone = false

    /** Load every installed extension once per process (idempotent, safe to call from anywhere). */
    suspend fun ensureLoaded() {
        if (startupDone) return
        withContext(Dispatchers.IO) {
            synchronized(this@AniHost) {
                if (startupDone) return@withContext
                installed().forEach { load(it.file) }
                startupDone = true
            }
        }
    }

    /** Sources of every installed extension. */
    fun sources(): List<AniSourceRef> = synchronized(loaded) { loaded.values.flatten() }

    /** Reads the extension's manifest from the APK and instantiates the sources it declares. Null = not a usable extension. */
    private fun load(file: File): List<AniSourceRef>? {
        loaded[file.absolutePath]?.let { return it }
        return try {
            // Android 14+ refuses to load code from a file the app can still write to.
            if (file.canWrite()) file.setReadOnly()
            val pm = app.packageManager
            @Suppress("DEPRECATION")
            val info = pm.getPackageArchiveInfo(
                file.absolutePath, PackageManager.GET_CONFIGURATIONS or PackageManager.GET_META_DATA
            ) ?: return null
            val features = info.reqFeatures?.map { it.name }.orEmpty()
            if (FEATURE !in features) return null
            val libVersion = info.versionName?.substringBeforeLast('.')?.toDoubleOrNull() ?: return null
            if (libVersion < LIB_MIN || libVersion > LIB_MAX) return null
            val meta = info.applicationInfo?.metaData ?: return null
            val classNames = (meta.getString(META_CLASS).orEmpty()).split(";")
                .map { it.trim() }.filter { it.isNotEmpty() }
                .map { if (it.startsWith(".")) info.packageName + it else it }
            if (classNames.isEmpty()) return null

            val loader = ChildFirstPathClassLoader(file.absolutePath, null, app.classLoader)
            val fileId = file.nameWithoutExtension
            val extName = (info.applicationInfo?.loadLabel(pm)?.toString() ?: info.packageName).removePrefix("Aniyomi: ")
            val refs = ArrayList<AniSourceRef>()
            for (cn in classNames) {
                val obj = runCatching { Class.forName(cn, false, loader).getDeclaredConstructor().newInstance() }
                    .onFailure { Log.w(TAG, "can't create $cn: ${it.message}") }.getOrNull() ?: continue
                val made: List<AnimeSource> = when (obj) {
                    is AnimeSourceFactory -> runCatching { obj.createSources() }.getOrDefault(emptyList())
                    is AnimeSource -> listOf(obj)
                    else -> emptyList()
                }
                made.filterIsInstance<AnimeCatalogueSource>().forEach { refs.add(AniSourceRef(fileId, extName, libVersion, it)) }
            }
            if (refs.isEmpty()) return null
            loaded[file.absolutePath] = refs
            refs
        } catch (t: Throwable) {
            Log.w(TAG, "load failed for ${file.name}: ${t.message}")
            null
        }
    }

    companion object {
        const val TAG = "Aniyomi"
        private const val DIR = "aniyomi"
        private const val FEATURE = "tachiyomi.animeextension"
        private const val META_CLASS = "tachiyomi.animeextension.class"
        private const val LIB_MIN = 12.0
        private const val LIB_MAX = 17.0

        /** Installed extension files, read straight from disk so the UI can count them without starting anything. */
        fun listInstalled(context: Context): List<AniInstalled> =
            File(context.applicationContext.filesDir, DIR).listFiles()?.filter { it.isFile && it.extension == "apk" }?.mapNotNull { f ->
                val p = f.nameWithoutExtension.split('@')
                if (p.size < 3) null else AniInstalled(p[0], p[1].toIntOrNull() ?: 0, p[2], f)
            }.orEmpty()

        @Volatile private var inst: AniHost? = null
        fun get(context: Context): AniHost = inst ?: synchronized(this) { inst ?: AniHost(context.applicationContext).also { inst = it } }
    }
}
