package com.raman.coverflix.ui

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * In-app sign-in for AniList / MyAnimeList. The provider's own login page opens inside Reikai (no browser
 * hop); you sign in there with your username and password. When the provider redirects back to
 * coverflix://anilist or coverflix://mal the page is intercepted here and handed to AppData.handleAuthRedirect,
 * so the app only ever receives the OAuth token / code, never the password.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun TrackerSignInDialog(label: String, url: String, onDismiss: () -> Unit, onRedirect: (Uri) -> Unit) {
    val cs = MaterialTheme.colorScheme
    var progress by remember { mutableFloatStateOf(0f) }
    var loading by remember { mutableStateOf(true) }
    var web by remember { mutableStateOf<WebView?>(null) }
    // Back walks the login page's history first, then closes the sheet.
    BackHandler { if (web?.canGoBack() == true) web?.goBack() else onDismiss() }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)
    ) {
        Column(Modifier.fillMaxSize().background(cs.background).statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 20.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(Ti.X, "Close", onDismiss, solid = 1f)
                Column(Modifier.padding(start = 14.dp)) {
                    DialogTitle("Sign in to $label")
                    Text("You're on $label's own page. KIRIN never sees your password.", color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
            }
            Box(Modifier.fillMaxWidth()) {
                if (loading) LinearProgressIndicator(
                    progress = { progress }, modifier = Modifier.fillMaxWidth(),
                    color = cs.primary, trackColor = cs.surfaceContainerHighest
                )
            }
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.saveFormData = false
                        CookieManager.getInstance().setAcceptCookie(true)
                        setBackgroundColor(android.graphics.Color.BLACK)
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                val u = request.url
                                if (u.scheme == "coverflix") { onRedirect(u); return true }
                                return false
                            }
                            override fun onPageFinished(view: WebView, url: String?) { loading = false }
                            override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) { loading = true }
                        }
                        webChromeClient = object : android.webkit.WebChromeClient() {
                            override fun onProgressChanged(view: WebView, newProgress: Int) { progress = newProgress / 100f }
                        }
                        web = this
                        loadUrl(url)
                    }
                },
                onRelease = { it.stopLoading(); it.destroy(); web = null }
            )
        }
    }
}
