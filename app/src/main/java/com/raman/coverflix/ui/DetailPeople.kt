package com.raman.coverflix.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.raman.coverflix.data.AniList
import com.raman.coverflix.data.AnimeCharacter
import com.raman.coverflix.data.AppData
import com.raman.coverflix.data.PersonPage
import com.raman.coverflix.data.PersonRef
import com.raman.coverflix.data.Title
import com.raman.coverflix.data.Tmdb

/** "Directed by  Name, Name": each name opens that person's page. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreditLine(label: String, people: List<PersonRef>, onPerson: (PersonRef) -> Unit, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.Center) {
        Text(label, color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        people.forEachIndexed { i, p ->
            Text(
                p.name + if (i < people.lastIndex) "," else "",
                Modifier.clip(RoundedCornerShape(6.dp)).clickable { onPerson(p) },
                color = cs.onSurface, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold
            )
        }
    }
}

/** Round portrait with the initials underneath while (or if) the photo doesn't load. */
@Composable
fun PersonAvatar(name: String, photo: String?, size: Dp, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Box(modifier.size(size).clip(CircleShape).background(cs.onSurface.copy(alpha = 0.08f)), Alignment.Center) {
        Text(
            name.split(" ").filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() },
            color = cs.onSurface.copy(alpha = 0.8f), fontWeight = FontWeight.Black,
            style = if (size > 64.dp) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleMedium
        )
        if (photo != null) AsyncImage(photo, name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

/** Anime page: every character with their voice actor. Tapping a card opens the voice actor's page. */
@Composable
fun CharactersSection(characters: List<AnimeCharacter>, onPerson: (PersonRef) -> Unit) {
    val cs = MaterialTheme.colorScheme
    var english by remember(characters) { mutableStateOf(false) }
    val hasEnglish = characters.any { it.voiceEn != null }
    Row(Modifier.padding(top = 30.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        SectionHeader("Characters & voice actors", Modifier.weight(1f))
        if (hasEnglish) {
            FlixChip("JP", !english, { english = false })
            Spacer(Modifier.width(6.dp))
            FlixChip("EN", english, { english = true })
        }
    }
    Column(Modifier.layout { m, c ->
        // let the row bleed to the screen edges despite the 20dp page padding
        val pad = 20.dp.roundToPx()
        val p = m.measure(c.copy(maxWidth = c.maxWidth + pad * 2))
        layout(c.maxWidth, p.height) { p.place(-pad, 0) }
    }) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(horizontal = 20.dp)) {
            items(characters, key = { it.id }) { ch ->
                val va = if (english) ch.voiceEn else ch.voiceJa
                Column(
                    Modifier.width(210.dp).clip(RoundedCornerShape(18.dp)).background(cs.surfaceContainerHigh)
                        .then(if (va != null) Modifier.clickable { onPerson(va) } else Modifier)
                        .padding(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PersonAvatar(ch.name, ch.image, 54.dp)
                        Column(Modifier.padding(start = 10.dp)) {
                            Text(ch.name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                            Text(ch.role, color = cs.primary, maxLines = 1, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    Box(Modifier.padding(vertical = 10.dp).fillMaxWidth().height(1.dp).background(cs.onSurface.copy(alpha = 0.08f)))
                    if (va != null) Row(verticalAlignment = Alignment.CenterVertically) {
                        PersonAvatar(va.name, va.photo, 38.dp)
                        Column(Modifier.padding(start = 10.dp)) {
                            Text(va.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                            Text(if (english) "English" else "Japanese", color = cs.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
                        }
                    } else Text(
                        "No voice actor listed", Modifier.padding(vertical = 8.dp), color = cs.onSurfaceVariant,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }
    }
}

/** An actor, director or voice actor: photo, facts, biography and everything they appear in. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PersonScreen(ref: PersonRef, data: AppData, onBack: () -> Unit, onOpen: (Title) -> Unit) {
    val cs = MaterialTheme.colorScheme
    var page by remember(ref) { mutableStateOf<PersonPage?>(null) }
    var failed by remember(ref) { mutableStateOf(false) }
    val needsKey = ref.source != PersonRef.ANILIST && data.tmdbKey.isBlank()

    LaunchedEffect(ref, data.tmdbKey) {
        if (needsKey) return@LaunchedEffect
        val p = runCatching {
            if (ref.source == PersonRef.ANILIST) AniList.staff(ref.id)
            else {
                val id = ref.id.ifBlank { Tmdb.personIdByName(data.tmdbKey, ref.name) }
                id?.let { Tmdb.person(data.tmdbKey, it) }
            }
        }.getOrNull()
        page = p
        failed = p == null
    }

    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val topBarHeight = topInset + 56.dp

    Box(Modifier.fillMaxSize().background(cs.background)) {
        val p = page
        when {
            needsKey -> Box(Modifier.fillMaxSize().padding(top = topBarHeight), Alignment.Center) {
                Note("Add a free TMDB API key in the app to open cast and crew pages.")
            }
            failed -> Box(Modifier.fillMaxSize().padding(top = topBarHeight), Alignment.Center) {
                Note("Couldn't load this page. Check your connection and try again.")
            }
            p == null -> Box(Modifier.fillMaxSize().padding(top = topBarHeight), Alignment.Center) {
                Loading()
            }
            else -> LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = topBarHeight + 8.dp, bottom = 48.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "head") {
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        PersonAvatar(p.name, p.photo ?: ref.photo, 112.dp)
                        Column(Modifier.padding(start = 16.dp)) {
                            Text(p.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
                            if (p.subtitle.isNotBlank()) Text(
                                p.subtitle, Modifier.padding(top = 2.dp), color = cs.primary,
                                style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
                if (p.facts.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }, key = "facts") {
                    Column(Modifier.fillMaxWidth().padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        p.facts.forEach { (k, v) ->
                            Row {
                                Text(k, Modifier.width(110.dp), color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                                Text(v, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
                if (p.bio.isNotBlank()) item(span = { GridItemSpan(maxLineSpan) }, key = "bio") {
                    var expanded by remember(ref) { mutableStateOf(false) }
                    Column(
                        Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(16.dp))
                            .clickable { expanded = !expanded }.animateContentSize()
                            .padding(vertical = 8.dp)
                    ) {
                        Text(
                            p.bio, maxLines = if (expanded) Int.MAX_VALUE else 5, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 22.sp), color = cs.onSurface.copy(alpha = 0.82f)
                        )
                        if (p.bio.length > 260) Text(
                            if (expanded) "Show less" else "Read more", Modifier.padding(top = 6.dp), color = cs.primary,
                            style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                p.sections.forEach { (title, credits) ->
                    item(span = { GridItemSpan(maxLineSpan) }, key = "h-$title") {
                        SectionHeader("$title  ·  ${credits.size}", Modifier.padding(top = 18.dp, bottom = 2.dp))
                    }
                    items(credits, key = { "$title-${it.title.key}" }) { c ->
                        Column(Modifier.fillMaxWidth()) {
                            PosterCard(
                                c.title, onClick = { onOpen(c.title) }, width = Dp.Unspecified, saved = data.isWatched(c.title),
                                onLongClick = { data.toggleWatch(c.title) }, modifier = Modifier.fillMaxWidth()
                            )
                            if (c.note.isNotBlank()) Text(
                                c.note, Modifier.fillMaxWidth().padding(top = 2.dp), maxLines = 2, overflow = TextOverflow.Ellipsis,
                                color = cs.primary, style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
                if (p.sections.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }, key = "none") {
                    Note("No titles listed yet.", Modifier.fillMaxWidth())
                }
            }
        }

        ProgressiveBlurEdge(top = true, height = 120.dp, modifier = Modifier.align(Alignment.TopCenter))
        Row(
            Modifier.align(Alignment.TopStart).fillMaxWidth()
                .statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GlassIconButton(Ti.ArrowLeft, "Back", onBack, solid = 1f)
            Text(
                ref.name, Modifier.padding(start = 14.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = cs.onSurface
            )
        }
    }
}
