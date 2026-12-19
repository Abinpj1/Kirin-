package com.raman.coverflix.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.raman.coverflix.data.Extras
import com.raman.coverflix.data.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Settings → TMDB key: use your own TMDB key, or go back to the built-in one at any time. */
@Composable
internal fun TmdbKeyPage(onBack: () -> Unit) {
    val ctx = LocalContext.current
    Extras.init(ctx)
    val cs = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var input by remember { mutableStateOf(Extras.ownTmdbKey) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    PageScaffold("TMDB key", "Titles, posters and Nuvio plugins", onBack) {
        item {
            InfoCard(
                "Reikai has a built-in TMDB key, so everything works without setting anything. You can use your own free key " +
                    "(TMDB v3 API key) instead. It is used for titles, posters and details, and it is given to your Nuvio plugins, " +
                    "which need it to find streams. If your key stops working, switch back to the built-in one here."
            )
        }
        item {
            SwitchRow(
                "Use my own key",
                if (Extras.useOwnTmdb && Extras.ownTmdbKey.isNotBlank()) "Your key is in use" else "The built-in key is in use",
                Extras.useOwnTmdb && Extras.ownTmdbKey.isNotBlank()
            ) { on ->
                if (!on) {
                    Extras.useOwnTmdb = false
                    message = "Back on the built-in key."
                } else if (Extras.ownTmdbKey.isBlank()) {
                    message = "Save your key first, with the button below."
                } else {
                    Extras.useOwnTmdb = true
                    message = "Using your own key."
                }
            }
        }
        item {
            Column(Modifier.fillMaxWidth().flixCard().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Your TMDB key", fontWeight = FontWeight.Bold)
                Text(
                    "At themoviedb.org: Settings, then API. Copy the \u201CAPI Key\u201D (32 letters and numbers), not the long token.",
                    color = cs.mutedText, style = MaterialTheme.typography.bodySmall
                )
                ProfileField(input, { input = it.trim() }, "Paste your key")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    BouncyButton(if (busy) "Testing\u2026" else "Save and test", Ti.Check, {
                        val key = input.trim()
                        when {
                            busy -> Unit
                            key.length != 32 || !key.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' } ->
                                message = "That doesn\u2019t look like a v3 key. It has 32 letters and numbers."
                            else -> {
                                busy = true
                                scope.launch {
                                    val ok = keyWorks(key)
                                    busy = false
                                    if (ok) {
                                        Extras.ownTmdbKey = key
                                        Extras.useOwnTmdb = true
                                        message = "The key works and is now in use."
                                    } else {
                                        message = "TMDB did not accept that key (or could not be reached). Nothing was changed."
                                    }
                                }
                            }
                        }
                    }, Modifier.weight(1f))
                    if (Extras.ownTmdbKey.isNotBlank()) FlixChip("Remove", false, {
                        Extras.ownTmdbKey = ""
                        Extras.useOwnTmdb = false
                        input = ""
                        message = "Your key was removed. The built-in key is in use."
                    })
                }
            }
        }
        message?.let { m -> item { InfoCard(m) } }
    }
}

/** Asks TMDB a harmless question with the key. */
private suspend fun keyWorks(key: String): Boolean = withContext(Dispatchers.IO) {
    runCatching { JSONObject(Http.get("https://api.themoviedb.org/3/configuration?api_key=$key")).has("images") }.getOrDefault(false)
}
