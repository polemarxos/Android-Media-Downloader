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

    /** Audio bitrates offered in Settings ("0" = best variable bitrate). */
    val audioQualities = listOf("0", "320K", "256K", "192K", "128K", "96K")

    fun build(track: Track, format: String, outputDir: String, split: Boolean = false, quality: String = "0"): List<String> {
        val f = if (format in formats) format else "mp3"
        val q = if (quality in audioQualities) quality else "0"
        val args = mutableListOf(
            "--no-playlist",
            "--no-mtime",
            "-x", "--audio-format", f, "--audio-quality", q,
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

    /**
     * Video download: best video up to [maxHeight] (null = any) + best audio, merged into MP4.
     * [compatible] prefers H.264/AAC, which every phone and TV plays.
     */
    /** "el,en" → yt-dlp --sub-langs value matching el, el-GR, el-orig, en, en-US… */
    fun subLangs(codes: String): String = codes.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        .joinToString(",") { "$it,$it-orig,$it-[A-Za-z]+" }

    fun buildVideo(track: Track, outputDir: String, maxHeight: Int?, compatible: Boolean,
                   subtitles: String = "off", autoSubtitles: Boolean = false): List<String> {
        val sort = listOfNotNull(maxHeight?.let { "res:$it" }, if (compatible) "vcodec:h264" else null, if (compatible) "acodec:m4a" else null)
        val args = mutableListOf("--no-playlist", "--no-mtime", "-f", "bv*+ba/b")
        if (sort.isNotEmpty()) args += listOf("-S", sort.joinToString(","))
        args += listOf("--merge-output-format", "mp4", "--embed-metadata", "--embed-thumbnail", "--convert-thumbnails", "jpg")
        if (subtitles != "off" && subtitles.isNotBlank()) {
            // Subtitles go inside the MP4 (players let you switch them on/off).
            args += listOf("--write-subs", "--sub-langs", subLangs(subtitles), "--embed-subs")
            if (autoSubtitles) args += "--write-auto-subs"
        }
        val known = track.known
        val name = if (known != null) Links.safeName("${known.artist} - ${known.title}").replace("%", "%%") else "%(title).150B"
        args += listOf("-o", "$outputDir/$name.%(ext)s")
        return args
    }

    val videoExtensions = setOf("mp4", "mkv", "webm", "mov")

    val audioExtensions = setOf("mp3", "m4a", "opus", "ogg", "webm", "aac", "flac", "wav")

    /** The last "ERROR: …" line of yt-dlp's output, without the prefix, for a short message. */
    fun shortError(output: String?): String {
        if (output.isNullOrBlank()) return "Download failed"
        val lines = output.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val err = lines.lastOrNull { it.startsWith("ERROR:") } ?: lines.lastOrNull() ?: return "Download failed"
        return err.removePrefix("ERROR:").trim().replace(Regex("""^\[[^\]]+]\s*[^:]*:\s*"""), "").trim().take(300)
    }
}
