@file:OptIn(ExperimentalLayoutApi::class)

package com.raman.coverflix.ui

import androidx.compose.foundation.layout.widthIn
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.raman.coverflix.data.AniList
import com.raman.coverflix.data.AppData
import kotlinx.coroutines.launch
import kotlin.math.abs

private enum class Step {
    WELCOME, LANGUAGE, LAYOUT, LOOK, PLAYBACK, ALERTS, DOWNLOADS,
    TOUR_HOME, TOUR_ANIME, TOUR_PLAYER, TOUR_SETTINGS, PROFILE
}

private val AccentChoices get() = ThemePresets.map { it.seed }

/**
 * First launch: one choice per page (language, layout, look, playback, alerts), then a tour of the app, then the
 * profile. Every choice applies at once and can be changed later in Settings.
 */
@Composable
fun OnboardingScreen(data: AppData, onDone: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val steps = Step.entries
    val total = steps.size
    val profilePage = total - 1
    // Saveable: changing the language rebuilds the activity and must come back to the same page.
    val pager = rememberPagerState(pageCount = { total })
    var name by rememberSaveable { mutableStateOf("") }
    var bio by rememberSaveable { mutableStateOf("") }
    var avatar by rememberSaveable { mutableStateOf(data.activeProfile.avatar) }
    var avatarUrl by rememberSaveable { mutableStateOf("") }
    var characters by rememberSaveable { mutableStateOf(false) }
    val draft = data.activeProfile.copy(name = name, bio = bio, avatar = avatar, avatarUrl = avatarUrl)
    remember { NotifyPrefs.init(ctx) }

    val page = pager.currentPage
    val onProfile = page == profilePage
    val canFinish = name.isNotBlank()

    fun go(to: Int) { scope.launch { pager.animateScrollToPage(to.coerceIn(0, total - 1)) } }
    fun finish() {
        if (!canFinish) return
        if (!LangPrefs.chosen) LangPrefs.set(ctx, LangPrefs.tag)
        if (!FlixLayout.chosen) FlixLayout.choose(FlixLayout.mode)
        data.updateProfile(draft.copy(name = name.trim(), bio = bio.trim()))
        onDone()
    }
    BackHandler(enabled = page > 0) { go(page - 1) }

    Box(
        Modifier.fillMaxSize().tvOverlay().background(cs.background)
            .scrimClickable { }
            .drawBehind {
                drawRect(
                    Brush.radialGradient(
                        listOf(cs.primary.copy(alpha = 0.20f), Color.Transparent),
                        center = Offset(size.width * 0.5f, size.height * 0.20f), radius = size.width * 0.95f
                    )
                )
            }
    ) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()
                .then(if (FlixLayout.isTv) Modifier.align(Alignment.Center).widthIn(max = 620.dp) else Modifier)
        ) {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp), Alignment.CenterStart) {
                    if (page > 0) GlassIconButton(Ti.ArrowLeft, "Back", { go(page - 1) }, solid = 1f, size = 40.dp)
                }
                // One progress bar reads better than a long row of dots.
                val done by animateFloatAsState((page + 1f) / total, flixSpring(0.9f, 300f), label = "progress")
                Box(Modifier.weight(1f).padding(horizontal = 16.dp).height(5.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.14f))) {
                    Box(Modifier.fillMaxWidth(done.coerceIn(0f, 1f)).height(5.dp).background(cs.primary))
                }
                if (!onProfile) Text(
                    "Skip", Modifier.clip(CircleShape).clickable { go(profilePage) }.padding(horizontal = 14.dp, vertical = 8.dp),
                    color = cs.onSurfaceVariant, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold
                )
            }

            HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth()) { p ->
                Box(
                    Modifier.fillMaxSize().graphicsLayer {
                        val offset = (pager.currentPage - p) + pager.currentPageOffsetFraction
                        alpha = (1f - abs(offset)).coerceIn(0f, 1f)
                    }
                ) {
                    when (steps[p]) {
                        Step.WELCOME -> WelcomeStep()
                        Step.LANGUAGE -> LanguageStep()
                        Step.LAYOUT -> LayoutStep()
                        Step.LOOK -> LookStep()
                        Step.PLAYBACK -> PlaybackStep(data)
                        Step.ALERTS -> AlertsStep()
                        Step.DOWNLOADS -> DownloadsStep()
                        Step.TOUR_HOME -> TourStep(
                            Ti.Movie, "Find your way around",
                            Ti.Movie to "Movies, Anime, Manga and Profile are on the navigation bar, or the side menu on TV.",
                            Ti.Play to "Continue watching is split by type: movies and series on Movies, anime on Anime (synced with AniList and MyAnimeList).",
                            Ti.Search to "Search and Downloads sit at the top of each feed. Long-press a poster to save it."
                        )
                        Step.TOUR_ANIME -> TourStep(
                            Ti.Sparkles, "Anime and manga",
                            Ti.CalendarEvent to "The calendar button on Anime opens the airing schedule.",
                            Ti.ListCheck to "Connect AniList or MyAnimeList in Settings, Anime accounts.",
                            Ti.Book to "Add manga extensions and set up the reader in Settings, Manga."
                        )
                        Step.TOUR_PLAYER -> TourStep(
                            Ti.Play, "Inside the player",
                            Ti.Server to "Sources lists every link found. Switch if one stalls.",
                            Ti.Captions to "Pick audio and subtitle tracks, and style subtitles your way.",
                            Ti.Adjustments to "Choose which buttons show in Settings, Player. Skip intro and episodes are there too."
                        )
                        Step.TOUR_SETTINGS -> TourStep(
                            Ti.Puzzle, "Add your sources",
                            Ti.Puzzle to "Settings, Sources takes CloudStream, Aniyomi, Nuvio and Stremio. All are searched together.",
                            Ti.Bolt to "Settings, Streaming controls auto-resolve, quality and source health.",
                            Ti.Lock to "Settings, Security has profile lock. Settings is the gear on your Profile tab."
                        )
                        Step.PROFILE -> ProfileSetup(
                            draft, { name = it.name; bio = it.bio; avatar = it.avatar; avatarUrl = it.avatarUrl },
                            characters, { characters = it }
                        )
                    }
                }
            }

            BouncyButton(
                if (onProfile) "Start watching" else if (page == 0) "Get started" else "Next",
                if (onProfile) Ti.Play else Ti.ChevronRight,
                {
                    // Moving on from the folder page counts as an answer, so it isn't asked a second time.
                    if (steps[page] == Step.DOWNLOADS && DownloadFolder.uri == null) DownloadFolder.skip(ctx)
                    if (onProfile) finish() else go(page + 1)
                },
                Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp)
                    .graphicsLayer { alpha = if (onProfile && !canFinish) 0.4f else 1f },
                vPad = 18.dp
            )
        }
    }
}

/** Title, one line of help, then the page's controls. */
@Composable
private fun StepPage(title: String, help: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp)) {
        Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
        Text(
            help, Modifier.padding(top = 8.dp, bottom = 20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyLarge
        )
        content()
    }
}

@Composable
private fun <T> ChoiceRow(label: String, options: List<Pair<T, String>>, selected: T, onPick: (T) -> Unit) {
    Text(label, Modifier.padding(top = 16.dp, bottom = 8.dp), fontWeight = FontWeight.Bold)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (value, text) -> FlixChip(text, value == selected, { onPick(value) }) }
    }
}

@Composable
private fun WelcomeStep() {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        Image(painterResource(com.raman.coverflix.R.drawable.reikai_logo), null, Modifier.size(140.dp))
        Text(
            "Welcome to Reikai", Modifier.padding(top = 28.dp), style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Black, textAlign = TextAlign.Center
        )
        Text(
            "Set it up your way in a few steps. You can change everything later in Settings.",
            Modifier.padding(top = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun LanguageStep() {
    val ctx = LocalContext.current
    val tag = LangPrefs.tag
    StepPage("Choose your language", "Reikai switches to it straight away.") {
        DialogOption(
            "System default", tag.isBlank(), { applyLanguage(ctx, "") },
            subtitle = Lang.current(ctx).native, icon = Ti.Language
        )
        AppLanguages.all.forEach { l ->
            DialogOption(
                l.native, tag.equals(l.tag, ignoreCase = true), { applyLanguage(ctx, l.tag) },
                subtitle = l.english.takeIf { it != l.native }
            )
        }
    }
}

@Composable
private fun LayoutStep() {
    val device = if (FlixLayout.detectedTv) "TV" else "Mobile"
    StepPage("Choose a layout", "Pick how you will control the app.") {
        DialogOption(
            "Mobile", FlixLayout.mode == LayoutMode.MOBILE, { FlixLayout.choose(LayoutMode.MOBILE) },
            subtitle = "Touch controls and a bottom bar", icon = Ti.DeviceMobile
        )
        DialogOption(
            "TV", FlixLayout.mode == LayoutMode.TV, { FlixLayout.choose(LayoutMode.TV) },
            subtitle = "Remote control and a side menu", icon = Ti.DeviceTv
        )
        DialogOption(
            "Automatic", FlixLayout.mode == LayoutMode.AUTO, { FlixLayout.choose(LayoutMode.AUTO) },
            subtitle = "Uses $device on this device", icon = Ti.Adjustments
        )
    }
}

@Composable
private fun LookStep() {
    val ui = FlixUiPrefs
    StepPage("Make it yours", "Colour, posters and navigation.") {
        ChoiceRow("Theme", listOf(ThemeChoice.DARK to "Dark", ThemeChoice.AMOLED to "AMOLED Dark"), ui.themeChoice) { ui.updateThemeChoice(it) }
        Spacer(Modifier.height(16.dp))
        Text("Accent colour", Modifier.padding(bottom = 10.dp), fontWeight = FontWeight.Bold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AccentChoices.forEach { c ->
                Box(
                    Modifier.size(44.dp).bounceClick { ui.setAccent(c) }.clip(CircleShape).background(c)
                        .border(if (ui.seed == c) 3.dp else 0.dp, if (ui.seed == c) Color.White else Color.Transparent, CircleShape)
                )
            }
        }
        ChoiceRow("Text size", listOf(0.9f to "Small", 1f to "Default", 1.15f to "Large"), ui.fontScale) { ui.updateFontScale(it) }
        SwitchRow("Compact posters", "Fit more titles on screen", ui.compactPosters) { ui.updateCompactPosters(it) }
        SwitchRow("Rating badges", "Show scores on posters", ui.showRatingBadge) { ui.updateShowRatingBadge(it) }
        if (!FlixLayout.isTv) {
            ChoiceRow("Navigation labels", NavLabelMode.entries.map { it to it.label }, ui.navLabelMode) { ui.updateNavLabelMode(it) }
            SwitchRow("Hide bar while scrolling", "More room for posters", ui.navHideOnScroll) { ui.updateNavHideOnScroll(it) }
        }
    }
}

@Composable
private fun PlaybackStep(data: AppData) {
    val p = PlayerPrefs
    StepPage("Playback", "How videos start and behave.") {
        SwitchRow("Auto-resolve", "Play the best working link without asking", data.autoResolve) { data.updateAutoResolve(it) }
        ChoiceRow(
            "Preferred quality", listOf(0 to "Best available", 2160 to "4K", 1080 to "1080p", 720 to "720p", 480 to "480p"),
            data.preferredQuality
        ) { data.updatePreferredQuality(it) }
        ChoiceRow("Subtitle size", listOf(0.042f to "Small", 0.0533f to "Default", 0.066f to "Large"), p.subtitleSize) { p.updateSubtitleSize(it) }
        ChoiceRow("Skip back / forward", listOf(5 to "5s", 10 to "10s", 15 to "15s", 30 to "30s"), p.seekSeconds) { p.updateSeekSeconds(it) }
        SwitchRow("Play next episode", "Continue automatically", p.autoNext) { p.updateAutoNext(it) }
        if (!FlixLayout.isTv) SwitchRow("Picture in picture", "Float the video when you leave the app", p.autoPip) { p.updateAutoPip(it) }
    }
}

@Composable
private fun AlertsStep() {
    val ctx = LocalContext.current
    var allowed by remember { mutableStateOf(ReleaseNotifier.permitted(ctx)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = ReleaseNotifier.permitted(ctx) }
    fun ask() {
        if (android.os.Build.VERSION.SDK_INT >= 33 && !allowed) launcher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
    }
    StepPage("Notifications", "Choose what Reikai may tell you about.") {
        SwitchRow("Allow notifications", "Android will ask for permission", NotifyPrefs.enabled) {
            NotifyPrefs.updateEnabled(ctx, it); if (it) ask()
        }
        if (NotifyPrefs.enabled) {
            SwitchRow("New releases", "Movies and series", NotifyPrefs.releases) { NotifyPrefs.updateReleases(ctx, it) }
            SwitchRow("Trending", "Popular titles", NotifyPrefs.trending) { NotifyPrefs.updateTrending(ctx, it) }
            SwitchRow("Anime episodes", "When a new episode airs", NotifyPrefs.anime) { NotifyPrefs.updateAnime(ctx, it) }
            if (!allowed && android.os.Build.VERSION.SDK_INT >= 33) BouncyButton("Allow on this device", Ti.Bell, { ask() }, Modifier.padding(top = 12.dp), filled = false)
        }
    }
}

@Composable
private fun DownloadsStep() {
    val pick = rememberFolderPicker()
    StepPage("Download folder", "Finished downloads are saved here as normal files. The app also keeps its own copy for offline playback.") {
        val chosen = DownloadFolder.label()
        DialogOption(
            if (chosen == null) "Choose folder" else "Saving to $chosen", chosen != null, pick,
            subtitle = if (chosen == null) "For example Downloads or Movies" else "Tap to change", icon = Ti.Download
        )
    }
}

@Composable
private fun TourStep(hero: ImageVector, title: String, vararg points: Pair<ImageVector, String>) {
    val cs = MaterialTheme.colorScheme
    StepPage(title, "A quick tour.") {
        Box(
            Modifier.align(Alignment.CenterHorizontally).size(108.dp).clip(RoundedCornerShape(32.dp))
                .background(cs.primary.copy(alpha = 0.16f)),
            Alignment.Center
        ) { Icon(hero, null, Modifier.size(50.dp), tint = cs.primary) }
        Spacer(Modifier.height(20.dp))
        points.forEach { (icon, text) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.Top) {
                Icon(icon, null, Modifier.size(24.dp), tint = cs.primary)
                Text(text, Modifier.padding(start = 16.dp), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

/** Last page: live preview, name, optional bio and an avatar (emoji or anime character art). Everything else is editable later. */
@Composable
private fun ProfileSetup(
    draft: com.raman.coverflix.data.UserProfile, onDraft: (com.raman.coverflix.data.UserProfile) -> Unit,
    characters: Boolean, onCharacters: (Boolean) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(4.dp))
        ProfilePic(draft, 112.dp, selected = true)
        Text(
            "Create your profile", Modifier.padding(top = 16.dp),
            style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black, textAlign = TextAlign.Center
        )
        Text(
            "Your watchlist, progress and lists live in your profile. You can add more profiles later.",
            Modifier.padding(top = 8.dp, bottom = 20.dp), color = cs.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center
        )
        ProfileField(draft.name, { onDraft(draft.copy(name = it.take(16))) }, "Your name")
        Spacer(Modifier.height(8.dp))
        ProfileField(draft.bio, { onDraft(draft.copy(bio = it.take(80))) }, "Bio (optional)")
        Row(Modifier.fillMaxWidth().padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FlixChip("Emoji", !characters, { onCharacters(false) })
            FlixChip("Anime characters", characters, { onCharacters(true) })
        }
        Spacer(Modifier.height(14.dp))
        if (!characters) FlowRow(
            Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AvatarStyles.indices.forEach { i ->
                ProfileAvatar(
                    i, 52.dp, Modifier.bounceClick { onDraft(draft.copy(avatar = i, avatarUrl = "")) },
                    selected = draft.avatarUrl.isBlank() && i == draft.avatar
                )
            }
        } else ImagePicker(
            AniList.PickKind.CHARACTER, setOf(draft.avatarUrl), 68.dp, 68.dp, "Search characters"
        ) { onDraft(draft.copy(avatarUrl = it)) }
        Spacer(Modifier.height(16.dp))
    }
}
