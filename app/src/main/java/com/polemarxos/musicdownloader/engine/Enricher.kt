package com.polemarxos.musicdownloader.engine

import android.content.Context
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

/** After a download: real artist/title, album, year, genre, album cover and lyrics, then a clean file name. */
object Enricher {
    // iTunes allows about 20 searches a minute: keep a gap between look-ups (playlists download many songs).
    private val gate = Mutex()
    private var lastLookup = 0L

    private suspend fun <T> gated(block: () -> T): T = gate.withLock {
        val wait = 3000 - (System.currentTimeMillis() - lastLookup)
        if (wait > 0) delay(wait)
        try { block() } finally { lastLookup = System.currentTimeMillis() }
    }

    /** Returns the file to save (it may have a new name). Never throws: on any problem the file stays as it is. */
    suspend fun enrich(context: Context, file: File, track: Track, albumInfo: Boolean, lyrics: Boolean): File {
        if (!albumInfo && !lyrics) return file
        return runCatching {
            val guessed = Online.guess(track)
            val confident = track.known != null || Regex("""\s[-–—]\s""").containsMatchIn(track.title)
            val duration = track.durationSeconds
            val info = if (albumInfo) gated { Online.albumInfo(guessed, duration) } else null
            val name = if (info != null) SongName(info.artist, info.title) else guessed
            // Timed lyrics (LRC) when there are any: this app and most music players show them in time with the song.
            val words = if (lyrics) Online.lyrics(name, duration)?.forFile else null

            var cover: File? = null
            if (info?.coverUrl != null && file.extension.lowercase() in setOf("mp3", "m4a")) {
                val c = File(file.parentFile, "cover.jpg")
                if (Online.download(info.coverUrl, c)) cover = c
            }
            val useName = info != null || confident
            val tags = SongTags(
                title = if (useName) name.title else null,
                artist = if (useName) name.artist else null,
                album = info?.album ?: track.known?.album,
                year = info?.year,
                genre = info?.genre,
                track = info?.trackNumber?.toString(),
                lyrics = words,
            )
            if (tags == SongTags()) return file
            Tags.write(context, file, tags, cover)
            cover?.delete()
            // "Artist - Title.mp3" instead of the video title.
            if (useName && track.known == null) {
                val target = File(file.parentFile, Links.safeName("${name.artist} - ${name.title}") + "." + file.extension)
                if (target.name != file.name && !target.exists() && file.renameTo(target)) return target
            }
            file
        }.getOrDefault(file)
    }
}
