<img src="docs/icon.png" width="96" align="right" alt="">

# Media Downloader for Android

Search, play and download **music and videos** on your phone: YouTube, YouTube Music, SoundCloud, Spotify links and [many more sites](https://github.com/yt-dlp/yt-dlp/blob/master/supportedsites.md). The little brother of [Music Downloader for Windows](https://github.com/polemarxos/Music-Downloader).

<p align="center">
  <img src="store/screenshots/1.png" width="23%" alt="Search with songs and videos">
  <img src="store/screenshots/2.png" width="23%" alt="A pasted Spotify playlist">
  <img src="store/screenshots/3.png" width="23%" alt="Downloads">
  <img src="store/screenshots/settings.png" width="23%" alt="Settings">
</p>

## Features

- **One search** for songs (YouTube Music) and videos (YouTube), with **All · Songs · Videos** filters and "Load more".
- **Tap to play**: songs play in the music player at the bottom (also in the background and from the notification); videos open full-screen with picture and sound. Tap ⬇ to download.
- **Download as music or video**: MP3, M4A or Opus with cover art, album info and lyrics, or MP4 video up to the quality you choose, with optional compression (H.264 / H.265) and subtitles.
- **Paste or share a link**: YouTube, SoundCloud, **Spotify** songs, albums and playlists (found on YouTube with the right artist and title) and every other site yt-dlp supports. Listen first, then download all or only the songs you pick.
- **Chapters**: long videos and mixes show their chapters; play from any chapter or download only the chapters you tick, as separate songs or videos.
- **Downloads list**: several downloads at once, resume after closing the app, retry, select and delete, Wi-Fi only.
- **Duplicates**: warns before downloading a song you already have and finds duplicate files.
- **Edit tags**, trim silence, follow playlists, search history, light/dark theme and accent colours.
- **Saves where every player finds it**: songs in `Music/Media Downloader`, videos in `Movies/Media Downloader` (each playlist in its own folder), or everything in `Download`.
- **Updates itself**: when a new version is released, the app shows what's new, downloads the APK inside the app (with a progress bar) and opens the installer. The download engine (yt-dlp) keeps itself up to date too.

## Install

Download the APK from the [latest release](../../releases/latest):

| File | For |
|---|---|
| `MediaDownloader-arm64-v8a.apk` | almost every phone from the last years – try this first |
| `MediaDownloader-armeabi-v7a.apk` | older 32-bit phones |
| `MediaDownloader.apk` | every phone (bigger download) |
| `MediaDownloader-x86_64.apk` | emulators, Chromebooks |

The `MusicDownloader-*.apk` files in each release are only for phones with a version before 1.6.0: since 1.6.0 the package name is `com.polemarxos.mediadownloader` (before: `com.polemarxos.musicdownloader`). Old versions update to that file by themselves, which then installs the new app, hands over the settings, downloads list and followed playlists, and offers to remove the old copy.

Open the file on your phone and allow installing from your browser / file manager when Android asks. Android 7.0 or newer. It's also in the Agora app store (Applications tab).

## How it works

The app bundles [yt-dlp](https://github.com/yt-dlp/yt-dlp) with Python and ffmpeg through [youtubedl-android](https://github.com/JunkFood02/youtubedl-android). Playback uses Media3 / ExoPlayer. Spotify playlists are read from Spotify's public embed page (up to 100 songs), no account needed. Lyrics come from LRCLIB, album info and covers from the iTunes Search API.

## Building

```
./gradlew testDebugUnitTest assembleRelease
```

APKs end up in `app/build/outputs/apk/release/`. Kotlin + Jetpack Compose, Android Gradle Plugin 8.13, JDK 17+.

### Releases

The version is `appVersion` in `app/build.gradle.kts` and `appVersionCode` goes up by exactly 1 every release. Bump both and add a section to `CHANGES.md` (a test checks they match). Pushing that to `main` builds, tests and publishes the GitHub release with the APKs – installed apps then offer the update.

This repository was called `Android-Music-Downloader` until December 2026. GitHub forwards the old name here, so older versions of the app still find their updates; since 1.5.3 the app asks for `polemarxos/Android-Media-Downloader` directly (and falls back to the old name).

### Signing

All APKs must be signed with the same key, otherwise Android refuses to install an update over the old version. The build uses `keystore/release.jks` from this repository. To use a private key instead, add these repository secrets (Settings → Secrets and variables → Actions): `SIGNING_KEYSTORE_BASE64` (the .jks file, base64), `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS`, `SIGNING_KEY_PASSWORD`. Note that switching keys means everyone has to uninstall once and install the new APK.

### Screenshots

The screenshots are rendered from the real screens on the JVM (Robolectric + Roborazzi):
`./gradlew testDebugUnitTest -Pscreenshots --tests '*StoreScreenshots*'` → `store/screenshots/`.
`--tests '*LayoutCheck*'` renders every screen and dialog on a small phone with large text to catch overlapping text (run it separately).

### Agora store

Every release is also published to the Agora app store (Applications tab):
`python3 tools/publish_agora.py --store <BoardGames-Android clone> --apk <arm64 release APK>`.
It updates only this app's files there (APK, icon, screenshots, changelog, source zip, its apps.json entry).

## Note

Only download what you have the right to download.
