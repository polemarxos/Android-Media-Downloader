package com.polemarxos.musicdownloader.engine

/** Helpers for recognising links the user typed, pasted or shared. Pure Kotlin (unit tested). */
object Links {
    private val urlRegex = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)
    private val spotifyUri = Regex("""spotify:(track|album|playlist):([A-Za-z0-9]{10,})""")
    private val spotifyUrl = Regex(
        """https?://(?:open|play)\.spotify\.com/(?:intl-[a-z]{2}(?:-[a-z]{2})?/)?(?:embed/)?(track|album|playlist)/([A-Za-z0-9]{10,})""",
        RegexOption.IGNORE_CASE
    )

    /** The first http(s) link in [text] (shared text often has words around it), or null. */
    fun extractUrl(text: String): String? {
        spotifyUri.find(text)?.let { return "https://open.spotify.com/${it.groupValues[1]}/${it.groupValues[2]}" }
        val m = urlRegex.find(text) ?: return null
        return m.value.trimEnd('.', ',', ')', ']', '!', '?')
    }

    fun isLink(text: String): Boolean = extractUrl(text.trim()) != null

    /** Spotify (type, id) for a Spotify link, e.g. ("playlist", "37i9dQZF1DXcBWIGoYBM5M"); null otherwise. */
    fun spotify(url: String): Pair<String, String>? {
        spotifyUri.find(url)?.let { return it.groupValues[1].lowercase() to it.groupValues[2] }
        val m = spotifyUrl.find(url) ?: return null
        return m.groupValues[1].lowercase() to m.groupValues[2]
    }

    fun isSpotify(url: String) = spotify(url) != null

    /** YouTube or YouTube Music (watch, youtu.be, shorts, music). */
    fun isYouTube(url: String): Boolean =
        Regex("""^https?://([\w-]+\.)?(youtube\.com|youtu\.be|youtube-nocookie\.com)/""", RegexOption.IGNORE_CASE).containsMatchIn(url)

    private val featRegex = Regex("""\s*[(\[](?:feat\.?|ft\.?|featuring|with)\s[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)
    private val dashExtras = Regex(
        """\s+-\s+(?:\d{4}\s+)?(?:remaster(?:ed)?|single version|radio edit|mono|stereo|\d{4} remaster(?:ed)?).*$""",
        RegexOption.IGNORE_CASE
    )

    /** Song title without "(feat. …)" and "- Remastered 2011" style extras, for a better YouTube match. */
    fun cleanTitle(title: String): String {
        var t = title.replace(' ', ' ')
        t = featRegex.replace(t, "")
        t = dashExtras.replace(t, "")
        return t.replace(Regex("\\s+"), " ").trim().ifEmpty { title.trim() }
    }

    /** First artist of "A, B & C" (Spotify uses a no-break space after commas). */
    fun firstArtist(artists: String): String =
        artists.replace(' ', ' ').split(",").first().trim()

    /** yt-dlp search that finds a Spotify song on YouTube. */
    fun youtubeQueryFor(artists: String, title: String): String {
        val a = firstArtist(artists)
        val t = cleanTitle(title)
        return "ytsearch1:" + (if (a.isNotEmpty()) "$a - $t" else t) + " audio"
    }

    /** A file or folder name that is safe on Android storage. */
    fun safeName(name: String, maxLength: Int = 120): String {
        val cleaned = name.replace(' ', ' ')
            .replace(Regex("""[\\/:*?"<>|\u0000-\u001F]"""), "_")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trim('.')
        val cut = if (cleaned.length > maxLength) cleaned.substring(0, maxLength).trim() else cleaned
        return cut.ifEmpty { "Unknown" }
    }

    /** Escapes text for the replacement part of yt-dlp's --replace-in-metadata (Python re.sub). */
    fun regexReplacement(text: String): String = text.replace("\\", "\\\\")

    /** "3:07" / "1:02:03" for a duration in seconds. */
    fun formatDuration(seconds: Double?): String {
        if (seconds == null || seconds <= 0) return ""
        val s = seconds.toLong()
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
    }
}
