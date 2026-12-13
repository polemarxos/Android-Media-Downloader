package com.polemarxos.musicdownloader.engine

import android.content.Context
import android.util.Log
import java.io.File
import java.util.Locale

/** Splits a long video (an album, a mix) into one song per chapter. */
object Chapters {
    /** Worth asking about: at least 2 chapters that are each long enough to be a song. */
    fun worthSplitting(chapters: List<Chapter>) = chapters.size >= 2 && chapters.count { it.end - it.start >= 30 } >= 2

    /** "01. Song", "1) Song", "0:00 Song", "[03:20] Song" → "Song". */
    fun cleanTitle(title: String): String {
        var t = title.trim()
        t = t.replace(Regex("""^\[?\(?\d{1,2}:\d{2}(?::\d{2})?\)?]?\s*[-–—:|]?\s*"""), "")
        t = t.replace(Regex("""^\d{1,3}\s*[.)\-–—:]\s*"""), "")
        return t.trim().ifEmpty { title.trim() }
    }

    /** The song a chapter is: "Artist - Title" chapters keep their artist, others get the video's. */
    fun trackFor(chapter: Chapter, video: Track, number: Int, count: Int): Track {
        val title = cleanTitle(chapter.title)
        val hasArtist = Regex("""\s[-–—]\s""").containsMatchIn(title)
        val artist = Online.cleanArtist(video.known?.artist ?: video.uploader)
        return Track(
            url = "${video.url}#chapter$number",
            title = if (hasArtist || artist.isBlank()) title else "$artist - $title",
            uploader = video.uploader,
            durationSeconds = chapter.end - chapter.start,
            thumbnail = video.thumbnail,
        )
    }

    fun cutArgs(input: String, output: String, c: Chapter, title: String, album: String, number: Int, count: Int) = listOf(
        "-y", "-hide_banner", "-loglevel", "error",
        "-ss", "%.3f".format(Locale.ROOT, c.start), "-to", "%.3f".format(Locale.ROOT, c.end),
        "-i", input, "-i", input,
        "-map", "0:a", "-map", "1:v?", "-c", "copy", "-disposition:v", "attached_pic",
        "-map_metadata", "1",
    ) + (if (output.endsWith(".opus") || output.endsWith(".ogg")) "-metadata:s:a:0" else "-metadata").let { m ->
        listOf(m, "title=$title", m, "album=$album", m, "track=$number/$count")
    } + listOf("-id3v2_version", "3", output)

    /** Cuts a video into one MP4 per chapter (stream copy: fast, may start at the nearest key frame). */
    fun splitVideo(context: Context, file: File, chapters: List<Chapter>, album: String): List<File> {
        val dir = File(file.parentFile, "parts").apply { deleteRecursively(); mkdirs() }
        val out = mutableListOf<File>()
        chapters.forEachIndexed { i, c ->
            val title = cleanTitle(c.title)
            val part = File(dir, "%02d %s.mp4".format(Locale.ROOT, i + 1, Links.safeName(title, 100)))
            val args = listOf(
                "-y", "-hide_banner", "-loglevel", "error",
                "-ss", "%.3f".format(Locale.ROOT, c.start), "-to", "%.3f".format(Locale.ROOT, c.end), "-i", file.absolutePath,
                "-map", "0:V?", "-map", "0:a?", "-map", "0:s?", "-c", "copy", "-avoid_negative_ts", "make_zero",
                "-map_metadata", "0", "-metadata", "title=$title", "-metadata", "album=$album",
                "-metadata", "track=${i + 1}/${chapters.size}", "-movflags", "+faststart", part.absolutePath,
            )
            val r = Ffmpeg.ffmpeg(context, args, 1800)
            if (r.code == 0 && part.exists() && part.length() > 1024) out += part
            else Log.w("Chapters", "video cut ${i + 1} failed: ${r.output}")
        }
        if (out.isEmpty()) throw RuntimeException("Could not split the chapters")
        return out
    }

    /** Cuts [file] into one file per chapter (the video's cover goes into each). Returns the parts in order. */
    fun split(context: Context, file: File, chapters: List<Chapter>, album: String): List<File> {
        val dir = File(file.parentFile, "parts").apply { deleteRecursively(); mkdirs() }
        val out = mutableListOf<File>()
        chapters.forEachIndexed { i, c ->
            val title = cleanTitle(c.title)
            val part = File(dir, "%02d %s.%s".format(Locale.ROOT, i + 1, Links.safeName(title, 100), file.extension))
            val r = Ffmpeg.ffmpeg(context, cutArgs(file.absolutePath, part.absolutePath, c, title, album, i + 1, chapters.size))
            if (r.code == 0 && part.exists() && part.length() > 1024) out += part
            else Log.w("Chapters", "cut ${i + 1} failed: ${r.output}")
        }
        if (out.isEmpty()) throw RuntimeException("Could not split the chapters")
        return out
    }
}
