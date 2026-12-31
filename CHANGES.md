# Changes

## 1.9.0
- New: Settings → Downloads → Sign in to YouTube. When YouTube asks to "confirm you're not a bot", downloads (and playing, if needed) can use your sign-in. It is kept only inside the app and used only when YouTube asks. A spare Google account is best – YouTube may flag accounts used for downloading.
- If Google doesn't allow signing in inside the app, you can import a cookies.txt file from a browser instead.
- A download that fails because of the bot check now says so plainly and tells you how to fix it.

## 1.8.1
- Fixed: downloads could fail where playing worked. Downloads now ask YouTube the same quick way as playing (no player code), and only use the slower way if YouTube says no.
- Download results and errors (with YouTube's reason) are shown in Settings → About → Debug log.

## 1.8.0
- Lyrics that follow the music: downloaded songs now get timed lyrics in the file (when they exist), so the current line is highlighted while the song plays – in this app and in most other music players. Tap a line to jump there.
- Songs you downloaded before get their timed lyrics the first time they play; they are saved into the song after it finishes (nothing extra on your phone).
- "Earlier" and "Later" buttons in the lyrics move them by half a second, remembered for each song – for music videos with an intro.

## 1.7.2
- "Playing check" in Settings → About is now called "Debug log". It is kept only in memory (never saved to the phone's storage), holds at most the last 20 lines and starts empty every time the app opens.

## 1.7.1
- Faster playing: the engine first tries the way that doesn't need YouTube's player code (working that code out was the slow part on phones), and only uses the slower way when YouTube says no.
- The playing check shows whether the engine is kept running and which way each song took.

## 1.7.0
- Much faster playing when YouTube asks for a bot check (as your playing check showed): the engine now stays loaded in the background instead of starting again for every song – that start was most of the 11 seconds. It is ready a few seconds after the app opens.
- After YouTube asks for a bot check, the quick way is skipped for 30 minutes instead of being tried (and refused) for every song.

## 1.6.6
- Fixed: the quick way of playing could be switched off by the engine on your phone, so every song and video still took about 8 seconds. The tested quick way is now always used first.
- The playing check also shows the engine version and which quick way answered.

## 1.6.5
- Video downloads say "Finding the video…" instead of "Finding the song…".
- New: Settings → About → Playing check. It shows, for the last songs and videos you played, whether YouTube answered the quick way or the slower engine had to be used, how long it took and YouTube's reason. You can copy it.

## 1.6.4
- Fixed: songs and videos took about 8 seconds to start. YouTube had stopped answering the quick request of 1.6.3, so every tap fell back to the slow engine – twice. The app now asks YouTube the way that works today (about 0.2 s), and keeps following the download engine's knowledge when YouTube changes again.

## 1.6.3
- Songs and videos now start almost instantly: the app asks YouTube for the stream directly (one quick request) instead of starting the download engine, which needed several seconds every time. The engine is still used when that doesn't work, and for downloads.
- Chapters of long videos are added a moment after playing starts.

## 1.6.2
- Much faster playing: songs and videos are now looked up the quick way (one request to YouTube instead of downloading its web page and player code); if that doesn't work for a song, the app falls back to the full way by itself.
- The song you tap comes first: background look-ups pause until it plays, and look-ups that are no longer needed (after a new search or filter) are really stopped instead of slowing the phone down.
- The engine check at start no longer holds up playing for more than a few seconds.

## 1.6.1
- Fixed: songs and videos could not play after moving to the new app ("Can't play this song"). The download engine is now checked for updates every time the app starts, and searching, playing and downloading wait for that check.
- Faster playing: the first 10 results of the list you're looking at (also after switching All / Songs / Videos) are prepared in the background, two at a time; a result starts getting ready the moment your finger touches it; and prepared songs stay ready for 4 hours instead of 30 minutes.
- If YouTube refuses a song or video while playing, the app gets a fresh link and tries again by itself.

## 1.6.0
- New package name: com.polemarxos.mediadownloader (use this as the external downloader in ReVanced / Morphe).
- If you had the previous version, the app asks you once to install the new app. Your settings, downloads list and followed playlists move along, and your songs and videos stay where they are. Afterwards it offers to remove the old copy.

## 1.5.4
- Settings → About shows the app's package name with a copy button, so you can paste it as the external downloader in YouTube ReVanced, Morphe and similar apps. Videos you send from there open right in the app.
- The About link points to the new GitHub page (Android-Media-Downloader).
- A pasted video link now says "Video" (not "Song · 1 song") and shows the video's picture as a wide thumbnail; playlists of videos say "N videos".

## 1.5.3
- Updates keep working if the app's GitHub page gets a new name ("Android-Media-Downloader").

## 1.5.2
- The app is now called Media Downloader.
- Settings → Save to: the choices are now "Music & Movies folders" (songs in Music, videos in Movies) and "Downloads folder", so it's clear where each goes.
- New downloads go to Music/Media Downloader and Movies/Media Downloader. Songs you already have in the old "Music Downloader" folder still count for duplicate checks and the Downloads list. If you picked your own folder name, nothing changes.

## 1.5.1
- Tapping a video now shows the video (picture and sound, up to 720p) in a full-screen player instead of only playing the sound. From there you can download it or switch to "Listen only".
- Songs still play in the music player at the bottom.
- New setting (Settings → Video → Tapping a video): "Watch the video" or "Listen only" to save data.
- The first videos in the results are prepared in the background, so they start quickly.

## 1.5.0
- Search finds songs and videos together: songs (from YouTube Music) are marked SONG, videos have wide pictures with their length and are marked VIDEO. Use the All · Songs · Videos filter to see only one kind.
- When you tap ⬇, the menu suggests what fits: Music first for songs, Video first for videos.
- Chapters: songs and videos with chapters show "12 chapters" – open the list to see them, tap one to play from there, tick the ones you want and download them as separate songs or videos. The player shows the chapter that is playing and has a Chapters button.
- Downloaded videos play inside the app, full screen (with subtitles you can switch on).
- Video subtitles: choose a language in Settings → Video (also YouTube's automatic subtitles if you want); they are saved inside the video.
- Downloads that were interrupted (app closed, phone restarted) continue where they stopped.
- Appearance: choose light, dark or the phone's theme, and an accent colour (or the colours of your wallpaper).

## 1.4.1
- Fixed text squeezed or cut off on small screens and with large text: the app name, the "selected" bar (Music and Video buttons now on their own row), the Follow button, the Downloads header and the start screen.
- The player at the bottom gives the song title more room (the download button moved to the second row).
- Choosing Video for a Spotify song now gets the music video instead of an audio-only upload.
- Clearing the search box after opening a link no longer leaves its songs on the screen.
- The "Downloads finished" notification counts videos too.
- Chapter lengths line up with their names.

## 1.4.0
- The app is now called Music/Video Downloader, with a new icon.
- Download videos too: tap ⬇ and choose Music or Video. When you select several songs, there are Music and Video buttons. Videos are saved as MP4 in Movies/Music Downloader.
- New Settings screen, organized in sections: Downloads, Music, Video, Playlists & search, Updates.
- Music quality: choose the bitrate (best, 320, 256, 192, 128 or 96 kbps).
- Video quality: choose the highest resolution (360p up to 4K) and whether videos must play on every device (H.264).
- Video compression: Off, Light, Medium or Strong, with H.264 or the smaller H.265.
- New settings: what the download button does (ask, always music, always video), how many downloads run at once, what to do with albums and mixes that have chapters (ask, always split, keep as one file), and clear the search history.

## 1.3.1
- Slimmer search bar, without text inside.
- Under the search bar you can now see which sites' links work: YouTube, YouTube Music, Spotify, SoundCloud, Bandcamp, Mixcloud, Audiomack, Vimeo, TikTok, Instagram, Facebook, X, Twitch, Dailymotion, Reddit, Bilibili, Archive.org and 1000+ more.
- The player at the bottom shows the whole song title again: previous / next and lyrics moved to the row with the seek bar.

## 1.3.0
- Songs start playing much faster: the download engine now keeps its cache (before, every song started from zero), and the first results are prepared in the background while you look at the list.
- Pasted or shared links (Spotify, YouTube, SoundCloud) now open as a list of songs: tap a song to listen, tap ⬇ to download it, or use "Download all" / "Follow".
- Select several songs: long-press a song in the results, tap others, then "Download". Songs you already have are skipped.
- Chapters: when a long video (a full album, a mix) has chapters, the app tells you and asks whether to split it into separate songs. Each song gets its own name, album cover and lyrics when they can be found.
- One search instead of three tabs: it searches YouTube Music (official songs first) and YouTube together. For Spotify or SoundCloud, paste a link.
- Clearer hints that Spotify links work: a "Paste a Spotify / YouTube / SoundCloud link" button under the search box, which lights up when you have copied a link.

## 1.2.0
- Music keeps playing in the background, with controls on the lock screen and in the notification. Downloaded songs play one after another (next / previous).
- Lyrics: the player shows them (synced lyrics follow the song), and they are saved in every downloaded song.
- Album info: after downloading, the real artist, title, album, year, genre and the album cover are looked up online; files get clean "Artist - Title" names.
- Edit tags: in Downloads, tap ⋮ → Edit tags & lyrics (with "Find album info & lyrics online"). Also Share and Delete there.
- Follow playlists: when downloading a playlist, tick "Follow this playlist". The new Playlists tab syncs them and downloads only songs added since.
- Search: recent searches and suggestions while typing, YouTube Music as a third source, and "Load more" at the end of the results.
- Settings: download only on Wi-Fi, choose the save folder (Music or Download, any folder name), sync playlists on start, turn album info / lyrics on or off.

## 1.1.1
- Your earlier downloads are back in the Downloads list: the songs already in Music/Music Downloader are added to it once (the list was empty after updating from 1.0.0, which didn't save it).

## 1.1.0
- Tap a song to listen to it before downloading; tap the download icon to download. A small player with a seek bar shows at the bottom.
- Tap a finished download to play it.
- Long-press in Downloads to select songs, then delete them from the list and (if you want) from the phone.
- Duplicate warning: the app tells you when a song is already in your music before downloading it, marks those songs in search results, and leaves them unticked in playlists.
- "Find duplicates" (Downloads menu) shows songs saved more than once and deletes the extra copies.
- Silence at the start and end of songs is cut (without re-encoding, no quality loss). Can be turned off in Settings.
- The download list is kept when the app is closed.
- Nicer, rounded icons.

## 1.0.0
- First version of Music Downloader for Android.
- Search YouTube or SoundCloud and download songs with one tap.
- Paste or share a link: YouTube, SoundCloud and Spotify songs, playlists and albums (Spotify songs are found on YouTube and tagged with the right artist and title).
- Choose the songs of a playlist before downloading; each playlist gets its own folder in Music/Music Downloader.
- MP3, M4A or Opus, with cover art and tags.
- Downloads keep going in the background, two at a time, with a progress notification.
- The app updates itself: new versions are downloaded inside the app and installed with one tap.
- The download engine (yt-dlp) keeps itself up to date.
