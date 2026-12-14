package com.raman.coverflix.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/** The folder the viewer picked for downloads (Storage Access Framework, so no storage permission is needed). */
object DownloadFolder {
    private const val PREFS = "reikai_download_folder"
    private const val ACCESS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

    var uri by mutableStateOf<Uri?>(null)
        private set
    /** True once the question was answered (folder picked or skipped), so it is only asked at first start. */
    var asked by mutableStateOf(false)
        private set
    private var loaded = false

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    fun init(c: Context) {
        if (loaded) return
        loaded = true
        uri = prefs(c).getString("tree", null)?.let(Uri::parse)
        asked = prefs(c).getBoolean("asked", false)
    }

    fun choose(c: Context, tree: Uri) {
        val resolver = c.applicationContext.contentResolver
        if (runCatching { resolver.takePersistableUriPermission(tree, ACCESS) }.isFailure) {
            Toast.makeText(c, "That folder can't be used. Pick another one.", Toast.LENGTH_LONG).show()
            return
        }
        uri?.takeIf { it != tree }?.let { old -> runCatching { resolver.releasePersistableUriPermission(old, ACCESS) } }
        uri = tree
        asked = true
        prefs(c).edit().putString("tree", tree.toString()).putBoolean("asked", true).apply()
    }

    fun skip(c: Context) {
        asked = true
        prefs(c).edit().putBoolean("asked", true).apply()
    }

    /** The picked folder, as something readable ("Movies/Reikai"). */
    fun label(): String? = uri?.let {
        runCatching { DocumentsContract.getTreeDocumentId(it).substringAfter(':').ifBlank { "Storage root" } }.getOrNull()
    }

    fun usable(c: Context): Boolean {
        val u = uri ?: return false
        return c.contentResolver.persistedUriPermissions.any { it.uri == u && it.isWritePermission }
    }

    fun safeName(name: String) = name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ").trim().take(120).ifBlank { "download" }

    /** A (sub)folder of the picked one, created when missing. */
    @Synchronized
    fun directory(c: Context, vararg path: String): Uri? {
        val tree = uri ?: return null
        var id = DocumentsContract.getTreeDocumentId(tree)
        for (part in path) {
            val name = safeName(part)
            var found: String? = null
            c.contentResolver.query(
                DocumentsContract.buildChildDocumentsUriUsingTree(tree, id),
                arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null
            )?.use { while (found == null && it.moveToNext()) if (it.getString(1) == name) found = it.getString(0) }
            id = found ?: DocumentsContract.createDocument(
                c.contentResolver, DocumentsContract.buildDocumentUriUsingTree(tree, id), DocumentsContract.Document.MIME_TYPE_DIR, name
            )?.let { DocumentsContract.getDocumentId(it) } ?: return null
        }
        return DocumentsContract.buildDocumentUriUsingTree(tree, id)
    }

    fun create(c: Context, dir: Uri, mime: String, name: String): Uri? =
        DocumentsContract.createDocument(c.contentResolver, dir, mime, safeName(name))
}

/** Opens the system folder picker. Some TV boxes have none, which must not crash the app. */
@Composable
fun rememberFolderPicker(): () -> Unit {
    val ctx = LocalContext.current
    DownloadFolder.init(ctx)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null) {
            DownloadFolder.choose(ctx, tree)
            DownloadExport.catchUp(ctx)
        }
    }
    return {
        runCatching { launcher.launch(DownloadFolder.uri) }.onFailure {
            DownloadFolder.skip(ctx)
            Toast.makeText(ctx, "This device has no folder picker. Downloads stay inside the app.", Toast.LENGTH_LONG).show()
        }
    }
}

/** For installs that finished onboarding before the folder question existed, or that skipped the tutorial. */
@Composable
fun DownloadFolderDialog() {
    val ctx = LocalContext.current
    val pick = rememberFolderPicker()
    FlixDialog(
        onDismiss = { DownloadFolder.skip(ctx) },
        title = "Where should downloads go?",
        subtitle = "Pick a folder and finished downloads are saved there too."
    ) {
        DialogOption("Choose folder", false, pick, subtitle = "For example Downloads or Movies", icon = Ti.Download)
        DialogOption("Not now", false, { DownloadFolder.skip(ctx) }, subtitle = "Keep downloads inside the app", icon = Ti.X)
    }
}
