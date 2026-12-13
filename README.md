<img src="docs/icon.png" width="96" align="right" alt="">

# Media Downloader for Android

A simple video and music downloader for Android, the little brother of [Music Downloader for Windows](https://github.com/polemarxos/Music-Downloader).

- **Search** YouTube or SoundCloud and tap a song to download it.
- **Paste or share a link** – YouTube, SoundCloud or **Spotify** (songs, playlists, albums). Spotify songs are found on YouTube and saved with the right artist and title. For playlists you can pick which songs you want.
- Saves **MP3, M4A or Opus** with cover art and tags to `Music/Media Downloader` (videos in `Movies/Media Downloader`) (each playlist in its own folder), where every music player finds them.
- Downloads keep going in the background with a notification.
- **Updates itself**: when a new version is released, the app shows what's new, downloads the APK inside the app (with a progress bar) and opens the installer. The download engine (yt-dlp) keeps itself up to date too.

## Install

Download the APK from the [latest release](https://github.com/polemarxos/Android-Music-Downloader/releases/latest):

| File | For |
|---|---|
| `MusicDownloader-arm64-v8a.apk` | almost every phone from the last years – try this first |
| `MusicDownloader-armeabi-v7a.apk` | older 32-bit phones |
| `MusicDownloader.apk` | every phone (bigger download) |
| `MusicDownloader-x86_64.apk` | emulators, Chromebooks |

Open the file on your phone and allow installing from your browser / file manager when Android asks. Android 7.0 or newer.

## How it works

The app bundles [yt-dlp](https://github.com/yt-dlp/yt-dlp) with Python and ffmpeg through [youtubedl-android](https://github.com/JunkFood02/youtubedl-android). Spotify playlists are read from Spotify's public embed page (up to 100 songs), no account needed.

## Building

```
./gradlew testDebugUnitTest assembleRelease
```

APKs end up in `app/build/outputs/apk/release/`. Kotlin + Jetpack Compose, Android Gradle Plugin 8.13, JDK 17+.

### Releases

The version is `appVersion` in `app/build.gradle.kts`. Bump it and add a section to `CHANGES.md` (a test checks they match). Pushing that to `main` builds, tests and publishes the GitHub release with the APKs – installed apps then offer the update.

### Signing

All APKs must be signed with the same key, otherwise Android refuses to install an update over the old version. The build uses `keystore/release.jks` from this repository. To use a private key instead, add these repository secrets (Settings → Secrets and variables → Actions): `SIGNING_KEYSTORE_BASE64` (the .jks file, base64), `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS`, `SIGNING_KEY_PASSWORD`. Note that switching keys means everyone has to uninstall once and install the new APK.

## Note

Only download what you have the right to download.

### Agora store

Every release is also published to the Agora app store (Applications tab):
`python3 tools/publish_agora.py --store <BoardGames-Android clone> --apk <arm64 release APK>`.
It updates only this app's files there (APK, icon, screenshots, changelog, source zip, its apps.json entry).
The versionCode (`appVersionCode` in `app/build.gradle.kts`) goes up by exactly 1 with every release.
Store screenshots are rendered from the real screens: `./gradlew testDebugUnitTest -Pscreenshots --tests '*StoreScreenshots*'`.
