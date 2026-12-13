package com.polemarxos.musicdownloader.engine

/** Builds the yt-dlp options for one download. Pure Kotlin (unit tested; also checked against real yt-dlp). */
object YtDlpArgs {
    val formats = listOf("mp3", "m4a", "opus")

    /** Crops the cover to a square, like album art. */
    private const val SQUARE_COVER =
        "ThumbnailsConvertor+ffmpeg_o:-c:v mjpeg -qmin 1 -qscale:v 1 -vf crop=\"'if(gt(ih,iw),iw,ih)':'if(gt(iw,ih),ih,iw)'\""

    /** A literal value for --parse-metadata's FROM part ("#" keeps a one-word value from being read as a field name). */
    private fun literalFrom(value: String) =
        "#" + value.replace("%", "%%").replace(":", "\\:").trimEnd('\\')

    fun build(track: Track, format: String, outputDir: String, split: Boolean = false): List<String> {
        val f = if (format in formats) format else "mp3"
        val args = mutableListOf(
            "--no-playlist",
            "--no-mtime",
            "-x", "--audio-format", f, "--audio-quality", "0",
            "--embed-metadata",
        )
        // Skip the talking / non-music parts of music videos when SponsorBlock knows them.
        // Not when splitting into chapters: cutting parts out would move the chapter times.
        if (!split) args += listOf("--sponsorblock-remove", "music_offtopic")
        if (f == "mp3" || f == "m4a") {
            args += listOf("--embed-thumbnail", "--convert-thumbnails", "jpg", "--ppa", SQUARE_COVER)
        }
        val known = track.known
        val name = if (known != null) {
            // Spotify songs: name and tag the file with the real artist and title, not the YouTube video title.
            args += listOf("--parse-metadata", literalFrom(known.artist) + ":#(?P<artist>.+)")
            args += listOf("--parse-metadata", literalFrom(known.title) + ":#(?P<title>.+)")
            if (!known.album.isNullOrBlank()) args += listOf("--parse-metadata", literalFrom(known.album) + ":#(?P<album>.+)")
            Links.safeName("${known.artist} - ${known.title}").replace("%", "%%")
        } else {
            "%(title).150B"
        }
        args += listOf("-o", "$outputDir/$name.%(ext)s")
        return args
    }

    val audioExtensions = setOf("mp3", "m4a", "opus", "ogg", "webm", "aac", "flac", "wav")

    /** The last "ERROR: …" line of yt-dlp's output, without the prefix, for a short message. */
    fun shortError(output: String?): String {
        if (output.isNullOrBlank()) return "Download failed"
        val lines = output.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val err = lines.lastOrNull { it.startsWith("ERROR:") } ?: lines.lastOrNull() ?: return "Download failed"
        return err.removePrefix("ERROR:").trim().replace(Regex("""^\[[^\]]+]\s*[^:]*:\s*"""), "").trim().take(300)
    }
}
