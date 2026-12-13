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

    /** Cut silence at the start and end of songs. */
    var trimSilence: Boolean
        get() = p.getBoolean("trimSilence", true)
        set(v) = p.edit().putBoolean("trimSilence", v).apply()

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
