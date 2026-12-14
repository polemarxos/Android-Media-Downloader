package com.polemarxos.musicdownloader.engine

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

/** Artist and title of a song, as far as we can tell. */
data class SongName(val artist: String, val title: String)

/** What the online look-ups found. */
data class AlbumInfo(
    val artist: String,
    val title: String,
    val album: String?,
    val year: String?,
    val genre: String?,
    val trackNumber: Int?,
    val coverUrl: String?,
)

data class Lyrics(val plain: String?, val synced: String?) {
    val text: String? get() = plain?.takeIf { it.isNotBlank() } ?: synced?.let { Online.lrcToPlain(it) }

    /** What goes into the song file: the timed lyrics when there are any (most players show them in time), else the text. */
    val forFile: String? get() = synced?.takeIf { Online.isLrc(it) } ?: text

    companion object {
        /** Lyrics read from a song file: timed if they are in LRC form ("[01:23.45] words"), else plain text. */
        fun fromTag(tag: String?): Lyrics? {
            val t = tag?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            return if (Online.isLrc(t)) Lyrics(Online.lrcToPlain(t), t) else Lyrics(t, null)
        }
    }
}

/** LRCLIB (lyrics) and iTunes Search (album, year, genre, cover). Parsing is pure Kotlin (unit tested). */
object Online {
    private val junk = Regex(
        """\s*[(\[](?:official|video|audio|lyric|lyrics|visuali[sz]er|hd|hq|4k|explicit|clean|music video|mv|full song|with lyrics)[^)\]]*[)\]]""",
        RegexOption.IGNORE_CASE
    )
    private val featPart = Regex("""\s*[(\[]?\s*\b(?:feat|ft|featuring)\b\.?\s[^)\]\-]*[)\]]?""", RegexOption.IGNORE_CASE)

    fun cleanArtist(a: String): String {
        var s = a.replace(' ', ' ').replace(Regex("""\s*-\s*Topic$""", RegexOption.IGNORE_CASE), "").trim()
        if (s.endsWith("VEVO")) {
            s = s.removeSuffix("VEVO")
            if (!s.contains(' ')) s = s.replace(Regex("""(?<=[a-z])(?=[A-Z])"""), " ") // "RickAstleyVEVO" → "Rick Astley"
        }
        return s.split(Regex(""",|\s&\s|\s(?:x|X|feat\.?|ft\.?)\s""")).first().trim()
    }

    fun cleanSongTitle(t: String): String {
        var s = junk.replace(t.replace(' ', ' '), "")
        s = featPart.replace(s, "")
        s = s.replace(Regex("""["“”]"""), "").replace(Regex("""\s*\|.*$"""), "")
        return s.replace(Regex("\\s+"), " ").trim().trim('-', ' ').ifEmpty { t.trim() }
    }

    /** "Artist - Title (Official Video)" by "ArtistVEVO" → Artist / Title. */
    fun guess(track: Track): SongName {
        track.known?.let { return SongName(it.artist, it.title) }
        val title = track.title.replace(' ', ' ')
        val dash = Regex("""\s[-–—]\s""").find(title)
        if (dash != null) {
            val left = title.substring(0, dash.range.first).trim()
            val right = title.substring(dash.range.last + 1).trim()
            if (left.isNotEmpty() && right.isNotEmpty()) return SongName(cleanArtist(left), cleanSongTitle(right))
        }
        return SongName(cleanArtist(track.uploader), cleanSongTitle(title))
    }

    // ---------------- lyrics ----------------

    fun parseLrclib(json: String): Lyrics? {
        val o = runCatching { JSONObject(json) }.getOrNull() ?: return null
        if (o.optBoolean("instrumental")) return null
        val plain = o.optString("plainLyrics").takeIf { it.isNotBlank() && it != "null" }
        val synced = o.optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" }
        return if (plain == null && synced == null) null else Lyrics(plain, synced)
    }

    /** Best entry of an LRCLIB /api/search answer: same title, same artist, length within 4 s; synced preferred. */
    fun pickLrclib(json: String, name: SongName, durationSec: Double?): Lyrics? {
        val arr = runCatching { JSONArray(json) }.getOrNull() ?: return null
        val wantTitle = Dupes.normalize(name.title)
        val wantArtist = Dupes.normalize(name.artist)
        var best: Pair<Int, Lyrics>? = null
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val l = parseLrclib(o.toString()) ?: continue
            val title = Dupes.normalize(o.optString("trackName"))
            val artist = Dupes.normalize(o.optString("artistName"))
            val titleOk = title == wantTitle || title == "$artist $wantTitle" || title.endsWith(" $wantTitle") && title.startsWith(artist)
            if (!titleOk) continue
            if (wantArtist.isNotEmpty() && artist != wantArtist && !artist.contains(wantArtist) && !wantArtist.contains(artist)) continue
            val d = o.optDouble("duration", 0.0)
            if (durationSec != null && d > 0 && kotlin.math.abs(d - durationSec) > 4) continue
            val score = (if (l.synced != null) 2 else 0) + (if (title == wantTitle) 1 else 0)
            if (best == null || score > best.first) best = score to l
        }
        return best?.second
    }

    /** "[01:02.50] words" lines → (milliseconds, words). */
    fun parseLrc(lrc: String): List<Pair<Long, String>> {
        val out = mutableListOf<Pair<Long, String>>()
        val tag = Regex("""\[(\d+):(\d{1,2})(?:[.:](\d{1,3}))?]""")
        for (line in lrc.lines()) {
            val tags = tag.findAll(line).toList()
            if (tags.isEmpty()) continue
            val words = line.substring(tags.last().range.last + 1).trim()
            for (t in tags) {
                val frac = t.groupValues[3]
                val ms = t.groupValues[1].toLong() * 60_000 + t.groupValues[2].toLong() * 1000 +
                    if (frac.isEmpty()) 0 else frac.padEnd(3, '0').take(3).toLong()
                out += ms to words
            }
        }
        return out.sortedBy { it.first }
    }

    fun lrcToPlain(lrc: String): String = parseLrc(lrc).joinToString("\n") { it.second }

    /** Timed lyrics (LRC) rather than plain text: at least three lines start with a time. */
    fun isLrc(text: String): Boolean = parseLrc(text).size >= 3

    fun lyrics(name: SongName, durationSec: Double?): Lyrics? {
        if (name.title.isBlank()) return null
        val get = "https://lrclib.net/api/get".toHttpUrl().newBuilder()
            .addQueryParameter("artist_name", name.artist)
            .addQueryParameter("track_name", name.title)
            .apply { if (durationSec != null && durationSec > 0) addQueryParameter("duration", durationSec.toInt().toString()) }
            .build()
        fetch(get.toString())?.let { body -> parseLrclib(body)?.let { return it } }
        val search = "https://lrclib.net/api/search".toHttpUrl().newBuilder()
            .addQueryParameter("q", "${name.artist} ${name.title}".trim()).build()
        return fetch(search.toString())?.let { pickLrclib(it, name, durationSec) }
    }

    // ---------------- album info ----------------

    private val compilation = Regex("""greatest|best of|\bhits\b|collection|essential|anthology|soundtrack|karaoke|tribute|\bnow\b.*\d|playlist""", RegexOption.IGNORE_CASE)
    private val edition = Regex("""deluxe|remaster|expanded|anniversary|edition|bonus""", RegexOption.IGNORE_CASE)

    /** Best iTunes result: same title and artist, length close; original albums before compilations and deluxe editions. */
    fun pickItunes(json: String, name: SongName, durationSec: Double?): AlbumInfo? {
        val arr = runCatching { JSONObject(json).optJSONArray("results") }.getOrNull() ?: return null
        val wantTitle = Dupes.normalize(cleanSongTitle(name.title))
        val wantArtist = Dupes.normalize(name.artist)
        var best: Pair<Int, AlbumInfo>? = null
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optString("kind") != "song") continue
            val trackName = o.optString("trackName")
            val title = Dupes.normalize(trackName)
            if (title != wantTitle) continue
            val artist = Dupes.normalize(o.optString("artistName"))
            if (wantArtist.isNotEmpty() && artist != wantArtist && !artist.startsWith("$wantArtist ") && !wantArtist.startsWith("$artist ")) continue
            val ms = o.optLong("trackTimeMillis", 0)
            var score = 100
            if (durationSec != null && ms > 0) {
                val diff = kotlin.math.abs(ms / 1000.0 - durationSec)
                if (diff > 15) continue
                score -= (diff * 2).toInt()
            }
            val album = o.optString("collectionName")
            if (compilation.containsMatchIn(album)) score -= 40
            if (edition.containsMatchIn(album)) score -= 15
            if (edition.containsMatchIn(trackName)) score -= 10
            if (o.optString("collectionArtistName").isNotBlank()) score -= 10 // "Various Artists" etc.
            if (album.endsWith(" - Single")) score -= 5
            val info = AlbumInfo(
                artist = o.optString("artistName"),
                title = trackName,
                album = album.ifBlank { null },
                year = o.optString("releaseDate").take(4).takeIf { it.length == 4 },
                genre = o.optString("primaryGenreName").ifBlank { null },
                trackNumber = o.optInt("trackNumber", 0).takeIf { it > 0 },
                coverUrl = o.optString("artworkUrl100").takeIf { it.startsWith("http") }?.replace("100x100bb", "1200x1200bb"),
            )
            if (best == null || score > best.first) best = score to info
        }
        return best?.second
    }

    fun albumInfo(name: SongName, durationSec: Double?): AlbumInfo? {
        if (name.title.isBlank()) return null
        val url = "https://itunes.apple.com/search".toHttpUrl().newBuilder()
            .addQueryParameter("term", "${name.artist} ${cleanSongTitle(name.title)}".trim())
            .addQueryParameter("entity", "song")
            .addQueryParameter("limit", "25")
            .build()
        return fetch(url.toString())?.let { pickItunes(it, name, durationSec) }
    }

    /** YouTube search suggestions while typing. */
    fun parseSuggestions(json: String): List<String> {
        val arr = runCatching { JSONArray(json).optJSONArray(1) }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
    }

    fun suggestions(query: String): List<String> {
        val url = "https://suggestqueries.google.com/complete/search".toHttpUrl().newBuilder()
            .addQueryParameter("client", "firefox").addQueryParameter("ds", "yt").addQueryParameter("q", query).build()
        return fetch(url.toString())?.let { parseSuggestions(it) } ?: emptyList()
    }

    fun download(url: String, target: java.io.File): Boolean = runCatching {
        Engine.http.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) return false
            target.outputStream().use { out -> r.body!!.byteStream().copyTo(out) }
            target.length() > 1000
        }
    }.getOrDefault(false)

    private fun fetch(url: String): String? = runCatching {
        Engine.http.newCall(
            Request.Builder().url(url).header("User-Agent", "MediaDownloader-Android (github.com/polemarxos/Android-Media-Downloader)").build()
        ).execute().use { r -> if (r.isSuccessful) r.body?.string() else null }
    }.getOrNull()
}
