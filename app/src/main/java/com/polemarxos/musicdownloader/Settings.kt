package com.polemarxos.musicdownloader

import android.content.Context
import android.content.SharedPreferences
import com.polemarxos.musicdownloader.engine.Source

class Settings(context: Context) {
    private val p: SharedPreferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var format: String
        get() = p.getString("format", "mp3") ?: "mp3"
        set(v) = p.edit().putString("format", v).apply()

    var source: Source
        get() = runCatching { Source.valueOf(p.getString("source", Source.YouTube.name)!!) }.getOrDefault(Source.YouTube)
        set(v) = p.edit().putString("source", v.name).apply()

    /** Music bitrate for yt-dlp --audio-quality: "0" = best (variable), or "320K", "192K"… */
    var audioQuality: String
        get() = p.getString("audioQuality", "0") ?: "0"
        set(v) = p.edit().putString("audioQuality", v).apply()

    /** Long videos with chapters: "ask", "split" or "never". */
    var chapterMode: String
        get() = p.getString("chapterMode", "ask") ?: "ask"
        set(v) = p.edit().putString("chapterMode", v).apply()

    /** Highest video resolution (lines); 0 = best available. */
    var videoMaxHeight: Int
        get() = p.getInt("videoMaxHeight", 1080)
        set(v) = p.edit().putInt("videoMaxHeight", v).apply()

    /** Prefer H.264 + AAC (plays everywhere) over VP9/AV1. */
    var videoCompatible: Boolean
        get() = p.getBoolean("videoCompatible", true)
        set(v) = p.edit().putBoolean("videoCompatible", v).apply()

    /** Re-encode downloaded videos to make them smaller: "off", "light", "medium", "strong". */
    var videoCompression: String
        get() = p.getString("videoCompression", "off") ?: "off"
        set(v) = p.edit().putString("videoCompression", v).apply()

    /** Codec for compression: "h264" (fast, plays everywhere) or "h265" (smaller, slower). */
    var compressionCodec: String
        get() = p.getString("compressionCodec", "h264") ?: "h264"
        set(v) = p.edit().putString("compressionCodec", v).apply()

    /** Look: "system", "light" or "dark". */
    var themeMode: String
        get() = p.getString("themeMode", "system") ?: "system"
        set(v) = p.edit().putString("themeMode", v).apply()

    /** Accent colour (see ui/Theme.kt); "dynamic" = from the wallpaper on Android 12+. */
    var accent: String
        get() = p.getString("accent", "dynamic") ?: "dynamic"
        set(v) = p.edit().putString("accent", v).apply()

    /** Video subtitles: "off" or comma-separated language codes ("en", "el,en"…). */
    var subtitles: String
        get() = p.getString("subtitles", "off") ?: "off"
        set(v) = p.edit().putString("subtitles", v).apply()

    /** Also use YouTube's automatic (machine-made) subtitles when there are no real ones. */
    var autoSubtitles: Boolean
        get() = p.getBoolean("autoSubtitles", false)
        set(v) = p.edit().putBoolean("autoSubtitles", v).apply()

    /** Tapping a video: "watch" (picture + sound) or "listen" (sound only, less data). */
    var videoTap: String
        get() = p.getString("videoTap", "watch") ?: "watch"
        set(v) = p.edit().putString("videoTap", v).apply()

    /** Search filter: "all", "songs" or "videos". */
    var searchFilter: String
        get() = p.getString("searchFilter", "all") ?: "all"
        set(v) = p.edit().putString("searchFilter", v).apply()

    /** What the download button does: "ask", "music" or "video". */
    var downloadType: String
        get() = p.getString("downloadType", "ask") ?: "ask"
        set(v) = p.edit().putString("downloadType", v).apply()

    /** How many downloads run at the same time (1–3). */
    var parallelDownloads: Int
        get() = p.getInt("parallelDownloads", 2).coerceIn(1, 3)
        set(v) = p.edit().putInt("parallelDownloads", v.coerceIn(1, 3)).apply()

    /** Cut silence at the start and end of songs. */
    var trimSilence: Boolean
        get() = p.getBoolean("trimSilence", true)
        set(v) = p.edit().putBoolean("trimSilence", v).apply()

    /** Look up album, year, genre and the album cover online after downloading. */
    var albumInfo: Boolean
        get() = p.getBoolean("albumInfo", true)
        set(v) = p.edit().putBoolean("albumInfo", v).apply()

    /** Find lyrics online and save them in the song file. */
    var lyrics: Boolean
        get() = p.getBoolean("lyrics", true)
        set(v) = p.edit().putBoolean("lyrics", v).apply()

    /** Download only on Wi-Fi (or another unmetered network). */
    var wifiOnly: Boolean
        get() = p.getBoolean("wifiOnly", false)
        set(v) = p.edit().putBoolean("wifiOnly", v).apply()

    /** Where songs are saved: "Music" or "Download", and the folder inside it. */
    var baseFolder: String
        get() = p.getString("baseFolder", "Music") ?: "Music"
        set(v) = p.edit().putString("baseFolder", v).apply()

    var folderName: String
        get() = p.getString("folderName", null) ?: com.polemarxos.musicdownloader.engine.MusicStore.DEFAULT_FOLDER
        set(v) = p.edit().putString("folderName", v).apply()

    /** Sync followed playlists when the app starts. */
    var autoSync: Boolean
        get() = p.getBoolean("autoSync", false)
        set(v) = p.edit().putBoolean("autoSync", v).apply()

    /** Recent searches, newest first. */
    var searchHistory: List<String>
        get() = runCatching {
            val a = org.json.JSONArray(p.getString("searchHistory", "[]"))
            (0 until a.length()).map { a.getString(it) }
        }.getOrDefault(emptyList())
        set(v) = p.edit().putString("searchHistory", org.json.JSONArray(v.take(20)).toString()).apply()

    /** Check GitHub for a new version of the app when it starts. */
    var checkAppUpdates: Boolean
        get() = p.getBoolean("checkAppUpdates", true)
        set(v) = p.edit().putBoolean("checkAppUpdates", v).apply()

    /** Keep the download engine (yt-dlp) up to date — YouTube changes often. */
    var updateEngine: Boolean
        get() = p.getBoolean("updateEngine", true)
        set(v) = p.edit().putBoolean("updateEngine", v).apply()

    var lastEngineUpdate: Long
        get() = p.getLong("lastEngineUpdate", 0)
        set(v) = p.edit().putLong("lastEngineUpdate", v).apply()

    /** The songs already in the music folder were added to the Downloads list once. */
    var libraryImported: Boolean
        get() = p.getBoolean("libraryImported", false)
        set(v) = p.edit().putBoolean("libraryImported", v).apply()

    /** A version the user chose to skip in the update dialog. */
    var skippedVersion: String
        get() = p.getString("skippedVersion", "") ?: ""
        set(v) = p.edit().putString("skippedVersion", v).apply()
}
