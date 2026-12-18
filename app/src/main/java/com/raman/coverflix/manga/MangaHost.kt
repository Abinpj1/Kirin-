package com.raman.coverflix.manga

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.raman.coverflix.ani.AniHost
import com.raman.coverflix.ani.ChildFirstPathClassLoader
import com.raman.coverflix.data.Http
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.SourceFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.protobuf.ProtoBuf
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.addSingleton
import java.io.File
import java.security.MessageDigest

/** An installed manga extension APK, saved privately as "<package>@<versionCode>.apk" (never installed as an app). */
data class MangaInstalled(val pkg: String, val code: Long, val file: File)

class MangaSourceRef(val pkg: String, val extName: String, val nsfw: Boolean, val source: Source)

/** Loads Mihon / Tachiyomi extensions (extension-lib 1.4 – 1.7) and exposes their sources. */
@OptIn(ExperimentalSerializationApi::class)
class MangaHost private constructor(private val app: Context) {
    private val dir = File(app.filesDir, "manga_ext").apply { mkdirs() }
    private val loaded = HashMap<String, List<MangaSourceRef>>()
    /** Lock-free copy for the UI, so drawing never waits on an extension that is still loading. */
    @Volatile private var snapshot: List<MangaSourceRef> = emptyList()

    /** Bumped whenever the set of sources changes, so screens re-read it. */
    var version by mutableIntStateOf(0)
        private set

    init {
        AniHost.get(app) // registers Application, Json, NetworkHelper and the JavaScript engine with Injekt
        runCatching {
            Injekt.addSingleton<Context>(app)
            Injekt.addSingleton<ProtoBuf>(ProtoBuf)
        }.onFailure { Log.w(TAG, "service registration failed", it) }
    }

    fun installed(): List<MangaInstalled> = dir.listFiles { f -> f.extension == "apk" }.orEmpty().mapNotNull { f ->
        val p = f.nameWithoutExtension.split('@')
        if (p.size != 2) null else MangaInstalled(p[0], p[1].toLongOrNull() ?: 0, f)
    }

    private var startupDone = false

    /** Why an extension file could not start, by file name. Shown on the Sources page so a failure is never silent. */
    private val loadErrors = java.util.concurrent.ConcurrentHashMap<String, String>()
    fun problems(): List<String> = loadErrors.map { "${it.key.substringBefore('@')}: ${it.value}" }

    private fun fail(file: File, why: String): List<MangaSourceRef>? {
        loadErrors[file.name] = why
        Log.w(TAG, "${file.name}: $why")
        return null
    }

    /** Forget everything that was loaded and start every installed extension again. */
    suspend fun reloadAll() {
        withContext(Dispatchers.IO) {
            synchronized(loaded) { loaded.clear(); snapshot = emptyList(); loadErrors.clear(); startupDone = false }
        }
        ensureLoaded()
    }

    suspend fun ensureLoaded() = withContext(Dispatchers.IO) {
        synchronized(loaded) {
            if (!startupDone) {
                installed().forEach { load(it.file) }
                startupDone = true
            }
        }
        withContext(Dispatchers.Main) { version++ }
    }

    fun sources(): List<MangaSourceRef> = snapshot
    fun ref(id: Long): MangaSourceRef? = sources().firstOrNull { it.source.id == id }

    suspend fun source(id: Long): Source? {
        ref(id)?.let { return it.source }
        ensureLoaded()
        return ref(id)?.source
    }

    suspend fun install(ext: MangaExtension, store: MangaStoreInfo) {
        withContext(Dispatchers.IO) {
            val tmp = File(dir, "${ext.pkg}.download")
            try {
                Http.download(ext.apkUrl, tmp, 180_000)
                val info = archiveInfo(tmp) ?: error("Not a valid extension file")
                if (info.packageName != ext.pkg) error("The downloaded file doesn’t match the listed extension")
                // Extensions run code inside the app: only accept APKs signed with the key their store publishes.
                if (store.signingKey.isNotBlank() && signatures(info).none { it.equals(store.signingKey, true) })
                    error("Signature doesn’t match the repository key. Not installed.")
                val target = File(dir, "${ext.pkg}@${ext.code}.apk")
                uninstallBlocking(ext.pkg)
                if (!tmp.renameTo(target)) error("Couldn’t save the extension")
                synchronized(loaded) {
                    if (load(target) == null) {
                        target.setWritable(true); target.delete()
                        error("${ext.name} couldn’t be loaded: ${loadErrors[target.name] ?: "unknown reason"}")
                    }
                }
            } finally {
                tmp.delete()
            }
        }
        version++
    }

    fun uninstall(pkg: String) {
        uninstallBlocking(pkg)
        version++
    }

    private fun uninstallBlocking(pkg: String) = synchronized(loaded) {
        installed().filter { it.pkg == pkg }.forEach {
            loaded.remove(it.file.absolutePath)
            it.file.setWritable(true)
            it.file.delete()
        }
        snapshot = loaded.values.flatten()
    }

    @Suppress("DEPRECATION")
    private fun archiveInfo(file: File): PackageInfo? {
        var flags = PackageManager.GET_CONFIGURATIONS or PackageManager.GET_META_DATA or PackageManager.GET_SIGNATURES
        if (Build.VERSION.SDK_INT >= 28) flags = flags or PackageManager.GET_SIGNING_CERTIFICATES
        return app.packageManager.getPackageArchiveInfo(file.absolutePath, flags)?.also {
            it.applicationInfo?.sourceDir = file.absolutePath
            it.applicationInfo?.publicSourceDir = file.absolutePath
        }
    }

    @Suppress("DEPRECATION")
    private fun signatures(info: PackageInfo): List<String> {
        val certs = (if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners else null) ?: info.signatures
        return certs.orEmpty().map { c ->
            MessageDigest.getInstance("SHA-256").digest(c.toByteArray()).joinToString("") { "%02x".format(it) }
        }
    }

    private fun load(file: File): List<MangaSourceRef>? {
        loaded[file.absolutePath]?.let { return it }
        return try {
            if (file.canWrite()) file.setReadOnly() // Android 14+ refuses to load writable code
            val info = archiveInfo(file) ?: return fail(file, "Android could not read the extension file")
            if (info.reqFeatures.orEmpty().none { it.name == "tachiyomi.extension" }) return fail(file, "not a Mihon / Tachiyomi extension")
            val meta = info.applicationInfo?.metaData ?: return fail(file, "the extension has no metadata")
            val lib = meta.getFloat("tachiyomix.extensionLib").takeIf { it > 0f }?.toString()?.toDoubleOrNull()
                ?: info.versionName?.substringBeforeLast('.')?.toDoubleOrNull() ?: return fail(file, "could not read the extension version")
            if (lib < 1.4 || lib > 1.7) return fail(file, "extension version $lib is not supported (Reikai supports 1.4 to 1.7)")
            val name = meta.getString("tachiyomix.name")
                ?: info.applicationInfo?.loadLabel(app.packageManager)?.toString()?.removePrefix("Tachiyomi: ")
                ?: info.packageName
            val nsfw = meta.getInt("tachiyomix.contentWarning", 0) >= 2 || meta.getInt("tachiyomi.extension.nsfw", 0) == 1
            val loader = ChildFirstPathClassLoader(file.absolutePath, null, app.classLoader)
            val refs = meta.getString("tachiyomi.extension.class").orEmpty().split(';').map { it.trim() }
                .filter { it.isNotEmpty() }
                .flatMap { raw ->
                    val cn = if (raw.startsWith(".")) info.packageName + raw else raw
                    runCatching {
                        when (val obj = Class.forName(cn, false, loader).getDeclaredConstructor().newInstance()) {
                            is SourceFactory -> obj.createSources()
                            is Source -> listOf(obj)
                            else -> emptyList()
                        }
                    }.onFailure {
                        Log.w(TAG, "can't create $cn", it)
                        val root = generateSequence<Throwable>(it) { t -> t.cause }.last()
                        loadErrors[file.name] = "could not start $cn: ${root.javaClass.simpleName}: ${root.message}"
                    }.getOrDefault(emptyList())
                }
                .map { MangaSourceRef(info.packageName, name, nsfw, it) }
            if (refs.isEmpty()) { if (!loadErrors.containsKey(file.name)) loadErrors[file.name] = "it registered no sources"; null } else refs.also {
                loadErrors.remove(file.name)
                loaded[file.absolutePath] = it
                snapshot = loaded.values.flatten()
            }
        } catch (t: Throwable) {
            Log.w(TAG, "load failed for ${file.name}", t)
            loadErrors[file.name] = "${t.javaClass.simpleName}: ${t.message}"
            null
        }
    }

    companion object {
        private const val TAG = "MangaExt"
        @Volatile private var inst: MangaHost? = null
        fun get(c: Context): MangaHost = inst ?: synchronized(this) { inst ?: MangaHost(c.applicationContext).also { inst = it } }
    }
}
