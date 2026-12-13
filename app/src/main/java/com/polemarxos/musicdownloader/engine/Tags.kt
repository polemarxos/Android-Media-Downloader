package com.polemarxos.musicdownloader.engine

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import org.json.JSONObject
import java.io.File

data class SongTags(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val year: String? = null,
    val genre: String? = null,
    val track: String? = null,
    val lyrics: String? = null,
)

/** Reads and writes song tags with the bundled ffprobe / ffmpeg (no re-encoding). */
object Tags {
    /** ffprobe `-show_entries format_tags:stream_tags -of json` → tags (keys in any case; mp3 lyrics are "lyrics-eng"). */
    fun parseProbe(json: String): SongTags {
        val all = mutableMapOf<String, String>()
        val o = runCatching { JSONObject(json) }.getOrNull() ?: return SongTags()
        fun take(tags: JSONObject?) {
            tags ?: return
            for (k in tags.keys()) all.putIfAbsent(k.lowercase(), tags.optString(k))
        }
        take(o.optJSONObject("format")?.optJSONObject("tags"))
        o.optJSONArray("streams")?.let { s -> for (i in 0 until s.length()) take(s.optJSONObject(i)?.optJSONObject("tags")) }
        fun get(vararg keys: String) = keys.firstNotNullOfOrNull { k -> all[k]?.takeIf { it.isNotBlank() } }
        val lyrics = all.entries.firstOrNull { it.key == "lyrics" || it.key.startsWith("lyrics-") || it.key == "unsyncedlyrics" }?.value
        return SongTags(
            title = get("title"),
            artist = get("artist", "album_artist"),
            album = get("album"),
            year = get("date", "year")?.take(4),
            genre = get("genre"),
            track = get("track", "tracknumber")?.substringBefore('/'),
            lyrics = lyrics?.takeIf { it.isNotBlank() },
        )
    }

    fun read(context: Context, file: File): SongTags = runCatching {
        val r = Ffmpeg.ffprobe(context, listOf("-v", "error", "-show_entries", "format_tags:stream_tags", "-of", "json", file.absolutePath))
        parseProbe(r.output)
    }.getOrDefault(SongTags())

    /** ffmpeg arguments that copy [input] to [output] with new tags (and a new cover, mp3/m4a only). */
    fun writeArgs(input: String, output: String, tags: SongTags, cover: String?): List<String> {
        val ext = output.substringAfterLast('.').lowercase()
        val coverOk = cover != null && (ext == "mp3" || ext == "m4a")
        val a = mutableListOf("-y", "-hide_banner", "-loglevel", "error", "-i", input)
        if (coverOk) a += listOf("-i", cover!!)
        a += listOf("-map", "0:a")
        a += if (coverOk) listOf("-map", "1:v") else listOf("-map", "0:v?")
        a += listOf("-c", "copy", "-disposition:v", "attached_pic", "-map_metadata", "0")
        // Ogg/Opus keeps tags on the audio stream; mp3/m4a on the file.
        val metaOpt = if (ext == "opus" || ext == "ogg") "-metadata:s:a:0" else "-metadata"
        fun meta(k: String, v: String?) { if (v != null) a += listOf(metaOpt, "$k=$v") }
        meta("title", tags.title)
        meta("artist", tags.artist)
        meta("album", tags.album)
        meta("date", tags.year)
        meta("genre", tags.genre)
        meta("track", tags.track)
        if (ext == "mp3") {
            a += listOf("-id3v2_version", "3")
        } else {
            meta("lyrics", tags.lyrics ?: "")
        }
        a += output
        return a
    }

    /** Writes tags into [file] in place. Returns false (file unchanged) if ffmpeg failed. */
    fun write(context: Context, file: File, tags: SongTags, cover: File?): Boolean {
        val tmp = File(file.parentFile, "tag-" + file.name)
        return try {
            val r = Ffmpeg.ffmpeg(context, writeArgs(file.absolutePath, tmp.absolutePath, tags, cover?.absolutePath))
            if (r.code != 0 || !tmp.exists() || tmp.length() < 1024) {
                Log.w("Tags", "ffmpeg failed: ${r.output}")
                tmp.delete()
                return false
            }
            if (file.extension.equals("mp3", true)) Id3Lyrics.write(tmp, tags.lyrics)
            file.delete()
            tmp.renameTo(file)
        } catch (e: Throwable) {
            Log.w("Tags", "write failed", e)
            tmp.delete()
            false
        }
    }

    // ---- files in the music folder (content:// links) ----

    /** Copies a saved song to the cache so ffmpeg can work on it. */
    fun copyToCache(context: Context, uri: Uri, name: String, dirName: String = "edit"): File {
        val dir = File(context.cacheDir, dirName).apply { deleteRecursively(); mkdirs() }
        val f = File(dir, Links.safeName(name))
        if (uri.scheme == "file") File(uri.path!!).copyTo(f, overwrite = true)
        else context.contentResolver.openInputStream(uri)!!.use { input -> f.outputStream().use { input.copyTo(it) } }
        return f
    }

    /** Writes the edited file back over the saved song and lets Android re-read its tags. */
    fun writeBack(context: Context, uri: Uri, file: File) {
        if (uri.scheme == "file") {
            file.copyTo(File(uri.path!!), overwrite = true)
            MediaScannerConnection.scanFile(context, arrayOf(uri.path), null, null)
            return
        }
        val r = context.contentResolver
        if (Build.VERSION.SDK_INT >= 29) {
            runCatching { r.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 1) }, null, null) }
        }
        r.openOutputStream(uri, "wt")!!.use { out -> file.inputStream().use { it.copyTo(out) } }
        if (Build.VERSION.SDK_INT >= 29) {
            // Clearing IS_PENDING makes Android scan the file again (new title/artist/album in music apps).
            runCatching { r.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null) }
        }
    }
}
