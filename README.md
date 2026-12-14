<div align="center">

<img src="assets/icon.png" alt="Reikai icon" width="128" height="128">

# Reikai

**Free streaming for movies, series, anime and manga, in one Material 3 Expressive app for Android phones, tablets and Android TV.**

[![Latest release](https://img.shields.io/github/v/release/raman-codes-6368/Reikai?style=for-the-badge)](https://github.com/raman-codes-6368/Reikai/releases/latest)
![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white)
![Android TV](https://img.shields.io/badge/Android%20TV-supported-3DDC84?style=for-the-badge&logo=androidtv&logoColor=white)
![Free](https://img.shields.io/badge/Price-Free-brightgreen?style=for-the-badge)

</div>

---

## Screenshots

<p align="center">
  <img src="assets/screenshot1.jpg" width="31%" alt="Details page">
  <img src="assets/screenshot2.jpg" width="31%" alt="Movies home">
  <img src="assets/screenshot3.jpg" width="31%" alt="Anime home">
</p>

<p align="center">
  <img src="assets/screenshot4.jpg" width="75%" alt="Player">
</p>

---

## What is Reikai?

Reikai is a free, ad-free streaming app for Android. Browse movies, series, anime and manga channels, press **Play**, and Reikai finds a working stream for you from the sources you add.

Reikai **does not host, store or upload any media**. It is a player and a catalog browser. Streams come from the addons and CloudStream repositories that you install yourself.

## Features

**Browse**
- **Movies & Series**: hero carousel, trending, top 10, new releases, popular and more, with genre discovery.
- **Anime**: trending, this season, upcoming, top rated and movies, with season and franchise pages.
- **Manga**: a Mihon-compatible reader with extensions (lib 1.4 – 1.7, managed in Settings → Manga), library categories, updates, history, downloads, migration and Mihon backup import.
- **Free films**: public-domain movies from the Internet Archive that stream in the app.
- **Search**: one search across movies, series, anime, with history and filters.
- **Airing details**: anime seasons show when the next episode airs (day and local time), an airing schedule lists what releases today and through the week, and optional notifications tell you when new episodes are out.

**Watch**
- **Nuvio plugin repositories**: add a Nuvio `manifest.json` (or GitHub / Codeberg repo link) in Settings → Sources, install the JavaScript scrapers you want and they are searched on every Play. Scrapers run in a QuickJS sandbox.
- **Aniyomi extension repositories**: add an anime extension repo (`index.min.json`, `aniyomi://add-repo?url=…` or `user/repo`), install extensions and their sources are searched on every Play. Supports extension-lib 12 to 16.
- **Choose audio first**: pick a language (or Subbed / Dubbed for anime) before streams are searched. Matching relies on how each source labels its streams.
- **Auto-resolve**: asks every source at once, checks the best links and starts the one that works.
- **Smart failover**: if a stream dies or stalls, playback moves to the next best one at the same position.
- **Ranked stream list**: direct and HLS links first, healthy torrents next, low-quality copies last. Pick your preferred quality.
- **Torrent streaming**: torrent results play directly, with seeking.
- **Player**: gestures for brightness, volume and seeking, double-tap to seek, hold for 2x speed, picture settings, subtitles, episode browser, and an option to open an external player.
- **Subtitle styling**: pick a built-in font or import your own TTF / OTF, then tune boldness, italic, size, alignment, wrap width, letter and line spacing, edge style, outline thickness and opacity, shadow intensity, offset and softness, background (per line or one box, with corner rounding) and colours, with a live preview. Place subtitles anywhere on screen, and choose whether ASS / SSA / WebVTT files keep their own placement and colours or follow your settings (Settings → Subtitles, or the player's Subtitles panel).
- **People**: details pages show the director and cast; each name opens an in-app page with a biography and filmography (anime shows characters and voice actors). Cast pages use your TMDB key; voice actor pages use AniList.
- **Watch page**: video on top with title info, episodes and quick actions (sources, audio, subtitles, speed) underneath; go full screen any time.
- **Mini player**: minimise the video into a floating mini player that keeps playing while you browse. Drag it to any corner, tap to reopen. A video left open is waiting, paused, in the mini player the next time you start the app.
- **Downloads**: save titles for offline viewing.
- **Continue watching** with resume, plus trailers on the details page.

**Your account and library**
- **Profiles**: several profiles with avatars, optional PIN lock and an 18+ content gate.
- **AniList and MyAnimeList sync**: pull your list and write status, episodes and score back.
- **Watchlist**, recently viewed and personal lists.

**Look and feel**
- Material 3 Expressive design with springy motion, pure black theme and a custom accent colour.
- Font choices: JetBrains Sans, Google Sans Flex, Plus Jakarta Sans or your system font.
- Customisable navigation bar, card style and text size.

**Android TV**
- Runs on Android TV and Google TV and appears on the TV home screen.
- Ten-foot layout: a side menu instead of the bottom bar, focus rings and lift on every card and button, shorter hero banner.
- Remote controls in the player: left / right to seek, OK to play or pause, up / down to show controls, Back hides the controls first. Media keys work too (play/pause, fast-forward, rewind, next and previous episode).
- Videos open straight into full screen on TV.

**Layout**
- On the first start Reikai asks whether to use the **Mobile** or **TV** layout, with the detected one already marked.
- **Auto** detects TVs from the system TV mode, Android TV features, a launch from the TV home screen or the absence of a touchscreen.
- Change it any time in **Settings → Layout** or **Settings → Appearance → Layout**. The switch applies instantly.

**Updates**
- Reikai checks GitHub for new releases and shows an update popup with the release notes and one-tap download and install. You can turn this off in **Settings → About Reikai**.

---

## What's new in v0.1.7

### More subtitle customization
- **Text**: italic or upright, left / centre / right alignment, wrap width, text opacity, letter and line spacing.
- **Edge style**: quick presets for none, outline, shadow, raised or outline + shadow, with separate outline and shadow controls (thickness, opacity, offset, softness, colour).
- **Background**: one box or one per line, with opacity, colour and corner rounding.
- **Position**: bottom, middle or top presets, height from the bottom and a sideways shift.
- Font choices include built-in fonts and your own imported TTF / OTF, with a live preview.

### Improved UI
- **One icon family**: every icon in the app now comes from [Tabler Icons](https://tabler.io/icons), including the navigation bar, settings, GitHub / Reddit links and notifications.
- **Player**: the previous and next episode buttons use the Tabler skip icons instead of the old hand-drawn ones.
- Consistent stroke weight and filled / outline states across screens.
- **Director on the details page**: the director's name (or the creator for series) sits just under the Download button and opens their page.
- **Cast and crew pages**: tap a cast member to see their photo, biography and every movie and series they appear in, plus what they directed.
- **Anime characters and voice actors**: anime details list the characters with their voice actors (Japanese or English). Tap a character to open the voice actor's page with every anime and role they voiced.

### Bug fixes and polish
- Fixed icons that looked slightly different from screen to screen.
- General stability fixes and polish across the player and settings.
- Version bumped to 0.1.7 (version code 8).

## v0.1.6

### New Manga section in Settings
- **Manga sources**: browse, pin and configure every installed source.
- **Manga extensions**: add repositories, then install, update or uninstall extensions.
- **Manga settings**: reader, library, categories, updates, downloads and backup.
- The **Manga** tab now focuses on reading: Library, Updates, History, Downloads and search.

### Improved player UI
- Player panels slide in from the side, with an optional side panel for episodes.
- Choose which player buttons to show, and whether they have labels.
- More subtitle options: font, colour, outline, background opacity and position.
- The original language is marked **(Original)** in the audio list.
- **Skip intro / recap / outro** buttons for anime and series, when timing data is available.
- Compact **Episodes** button and haptic feedback on player controls.

### Bug fixes and polish
- Fixed manga sources failing with `CloudflareInterceptor must be present in default client`.
- Cloudflare checks for sources are attempted in the background. If one needs a tap, use **Open in WebView**, then **Retry**.
- Added the app version information that some manga extensions require.
- Repositories, addons, sources and installed manga extensions now show a chevron so it's clear they open.
- Removed unused imports and disabled code.
- Version bumped to 0.1.6 (version code 8).

## v0.1.5

- **Update installer**: the downloaded update can now be installed even when the device has no app-specific external storage.
- **Network identity**: Reikai now sends its real version in the `User-Agent` of API requests instead of a hard-coded one.
- Version bumped to 0.1.5 (version code 7).

## v0.1.4

- **Android TV support**: TV home screen banner, side-menu navigation, D-pad focus everywhere and remote controls in the player.
- **Mobile / TV layout picker** on first start, with auto-detection, plus a Layout setting to switch at any time.
- **Watch page and mini player**: watch with details and episodes below the video, or shrink it to a draggable mini player while you browse. The mini player has an expand button on TV.
- **Airing details**: next-episode air date and time on anime seasons, a weekly airing schedule and new-episode notifications.
- TV fixes: trailers and the video surface no longer trap the remote, hidden screens can't take focus, and picture-in-picture is skipped on TVs that don't support it.

## v0.1.3

- Choose the audio language before playing; anime offers Subbed or Dubbed.
- Playback position is kept when the app moves to another stream.
- Dragging the seek bar on a stream that can't seek now tries another source instead of restarting.

---

## Add a CloudStream repository

Reikai can use CloudStream plugins for extra sources. Only add repositories that have the right to provide their content.

1. In Reikai open **Profile → Settings → Sources**.
2. Under **CloudStream**, paste the repository link and tap **Add**.
3. Open the repository and tap **Install** on the plugins you want.

You can also add Stremio or Nuvio addons from the same Sources page.

> Repositories and plugins are made by third parties. Reikai is not affiliated with them and is not responsible for their content.

---

## Install

1. Open the [latest release](https://github.com/raman-codes-6368/Reikai/releases/latest).
2. Download the `.apk` file.
3. Open it on your phone and allow installing from your browser or file manager if Android asks.

**On Android TV:** sideload the same `.apk` with a file manager or an app like *Downloader*, then open Reikai from the TV home screen and pick **TV** when asked.

Requires Android 8.0 (API 26) or newer.

## Build from source

1. Clone the repository and open it in Android Studio.
2. Let Gradle sync, then run the `app` configuration.

Toolchain: AGP 9.2.1, Kotlin 2.5.0, compileSdk 37, minSdk 26.

**Optional: AniList and MyAnimeList sign-in.** Add your own public client IDs to `local.properties` (this file is git-ignored). No client secret is used.

```
ANILIST_CLIENT_ID=your_anilist_client_id
MAL_CLIENT_ID=your_mal_client_id
```

Redirect URLs: `coverflix://anilist` and `coverflix://mal`. Without these IDs the app builds fine and the Accounts page says sign-in isn't set up.

**Optional: richer catalogs.** Add a free TMDB API key in the app to get more rows and title art.

---

## Developer

Made by **Raman Singh**. GitHub: [raman-codes-6368](https://github.com/raman-codes-6368). Support and a UPI QR code are in **Settings → About developer**.

## Disclaimer

Reikai does not host any media and does not provide streams. You are responsible for what you watch and for following the laws in your country. This product uses the TMDB API but is not endorsed or certified by TMDB.

## Licence

Reikai bundles the CloudStream library, which is licensed under GPL-3.0. Distributed builds must comply with GPL-3.0.

## Manga credits

The manga source API (`eu.kanade.tachiyomi.source`) and the reader / library behaviour are adapted from [Mihon](https://github.com/mihonapp/mihon), Apache License 2.0 (see `MIHON_LICENSE`).
