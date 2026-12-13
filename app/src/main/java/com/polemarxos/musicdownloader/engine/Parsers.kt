package com.polemarxos.musicdownloader.engine

import org.json.JSONArray
import org.json.JSONObject

/** Turns yt-dlp and Spotify output into [Track]s. Pure Kotlin + org.json (unit tested). */
object Parsers {

    /** yt-dlp `--flat-playlist -J` output (a search, a playlist or a single video) → its content. */
    fun parseYtDlpJson(json: String, fallbackUrl: String = ""): LinkContent {
        val o = JSONObject(json.trim())
        val entries = o.optJSONArray("entries")
        if (o.optString("_type") == "playlist" || entries != null) {
            val list = mutableListOf<Track>()
            if (entries != null) for (i in 0 until entries.length()) {
                val e = entries.optJSONObject(i) ?: continue
                entryToTrack(e)?.let { list += it }
            }
            val title = o.optString("title").ifBlank { o.optString("id") }.ifBlank { "Playlist" }
            return LinkContent(title, list, isCollection = true)
        }
        val t = entryToTrack(o) ?: Track(fallbackUrl, o.optString("title").ifBlank { fallbackUrl })
        return LinkContent(t.title, listOf(t.copy(url = t.url.ifBlank { fallbackUrl })), isCollection = false)
    }

    private fun entryToTrack(e: JSONObject): Track? {
        val url = listOf("webpage_url", "url", "original_url")
            .map { e.optString(it) }
            .firstOrNull { it.startsWith("http") }
            ?: e.optString("id").takeIf { it.isNotBlank() && e.optString("ie_key").equals("Youtube", true) }
                ?.let { "https://www.youtube.com/watch?v=$it" }
            ?: return null
        val title = e.optString("title").ifBlank { e.optString("fulltitle") }.ifBlank { url }
        val uploader = listOf("artist", "uploader", "channel", "creator")
            .map { e.optString(it) }.firstOrNull { it.isNotBlank() && it != "null" } ?: ""
        val duration = e.optDouble("duration", Double.NaN).takeIf { !it.isNaN() }
        return Track(url, title, uploader, duration, bestThumbnail(e))
    }

    private fun bestThumbnail(e: JSONObject): String? {
        // YouTube: the biggest picture ("maxresdefault") is missing for many videos; hqdefault always exists.
        val id = e.optString("id")
        val yt = e.optString("extractor_key").equals("Youtube", true) || e.optString("ie_key").equals("Youtube", true)
        if (yt && Regex("""[\w-]{11}""").matches(id) && e.optString("thumbnail").contains("maxresdefault")) {
            return "https://i.ytimg.com/vi/$id/hqdefault.jpg"
        }
        e.optString("thumbnail").takeIf { it.startsWith("http") }?.let { return it }
        val arr: JSONArray = e.optJSONArray("thumbnails") ?: return null
        var best: String? = null
        var bestW = -1
        for (i in 0 until arr.length()) {
            val t = arr.optJSONObject(i) ?: continue
            val u = t.optString("url").takeIf { it.startsWith("http") } ?: continue
            val w = t.optInt("width", 0)
            // Prefer a medium size picture (about 400 px): big enough for the list, not a huge download.
            val score = when {
                w in 200..720 -> 20_000 - kotlin.math.abs(w - 400)
                w > 0 -> 10_000 - kotlin.math.abs(w - 400)
                else -> 0
            }
            if (score > bestW) { bestW = score; best = u }
        }
        return best
    }

    /** Reads the song list from a Spotify embed page (https://open.spotify.com/embed/{type}/{id}). */
    fun parseSpotifyEmbed(html: String): LinkContent {
        val m = Regex("""<script id="__NEXT_DATA__" type="application/json">(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)
            .find(html) ?: throw IllegalArgumentException("Spotify page not understood")
        val entity = JSONObject(m.groupValues[1])
            .getJSONObject("props").getJSONObject("pageProps")
            .getJSONObject("state").getJSONObject("data").getJSONObject("entity")
        val type = entity.optString("type")
        val name = entity.optString("name").ifBlank { entity.optString("title") }
        val image = entity.optJSONObject("coverArt")?.optJSONArray("sources")?.optJSONObject(0)?.optString("url")
            ?: entity.optJSONObject("visualIdentity")?.optJSONArray("image")?.optJSONObject(0)?.optString("url")

        if (type == "track") {
            val artists = entity.optJSONArray("artists")?.let { a ->
                (0 until a.length()).mapNotNull { a.optJSONObject(it)?.optString("name") }.joinToString(", ")
            } ?: entity.optString("subtitle")
            val t = spotifyTrack(name, artists, entity.optLong("duration"), image, album = null)
            return LinkContent(t.title, listOf(t), isCollection = false)
        }

        val list = entity.optJSONArray("trackList") ?: JSONArray()
        val tracks = (0 until list.length()).mapNotNull { i ->
            val e = list.optJSONObject(i) ?: return@mapNotNull null
            if (e.optString("entityType", "track") != "track") return@mapNotNull null
            spotifyTrack(e.optString("title"), e.optString("subtitle"), e.optLong("duration"), image,
                album = if (type == "album") name else null)
        }
        return LinkContent(name.ifBlank { "Spotify" }, tracks, isCollection = true)
    }

    private fun spotifyTrack(title: String, artists: String, durationMs: Long, image: String?, album: String?): Track {
        val artistText = artists.replace(' ', ' ').trim()
        return Track(
            url = Links.youtubeQueryFor(artistText, title),
            title = title,
            uploader = artistText,
            durationSeconds = if (durationMs > 0) durationMs / 1000.0 else null,
            thumbnail = image,
            known = KnownSong(Links.firstArtist(artistText), title, album),
        )
    }

    /** yt-dlp `-f … -j` output (for a search: one JSON line per video, the first is used) → stream + chapters. */
    fun parseInfo(output: String): Engine.Info {
        val line = output.lineSequence().map { it.trim() }.firstOrNull { it.startsWith("{") } ?: throw RuntimeException("No playable stream found")
        val o = JSONObject(line)
        var url = o.optString("url")
        var headers = o.optJSONObject("http_headers")
        var protocol = o.optString("protocol")
        val requested = o.optJSONArray("requested_formats")?.optJSONObject(0)
        if (url.isBlank() && requested != null) {
            url = requested.optString("url")
            headers = requested.optJSONObject("http_headers") ?: headers
            protocol = requested.optString("protocol")
        }
        if (!url.startsWith("http")) throw RuntimeException("No playable stream found")
        val map = mutableMapOf<String, String>()
        headers?.keys()?.forEach { k -> map[k] = headers.optString(k) }
        return Engine.Info(
            stream = Engine.Stream(url, map, protocol.contains("m3u8") || url.contains(".m3u8")),
            chapters = chapters(o),
            durationSeconds = o.optDouble("duration", Double.NaN).takeIf { !it.isNaN() },
            title = o.optString("title"),
        )
    }

    fun parseStream(json: String): Engine.Stream = parseInfo(json).stream

    fun chapters(o: JSONObject): List<Chapter> {
        val out = mutableListOf<Chapter>()
        o.optJSONArray("chapters")?.let { arr ->
            for (i in 0 until arr.length()) {
                val c = arr.optJSONObject(i) ?: continue
                out += Chapter(c.optDouble("start_time", 0.0), c.optDouble("end_time", 0.0), c.optString("title").ifBlank { "Part ${i + 1}" })
            }
        }
        return out.filter { it.end > it.start }
    }

    /** yt-dlp `-f video+audio -j` → the video and audio URLs (or one URL with both). */
    /** The same answer as an audio [Engine.Info] (sound stream + chapters), so one look-up serves both. */
    fun videoAsInfo(output: String, v: Engine.VideoStream): Engine.Info {
        val o = JSONObject(output.lineSequence().map { it.trim() }.first { it.startsWith("{") })
        return Engine.Info(Engine.Stream(v.audioUrl ?: v.videoUrl, v.headers, v.isHls), chapters(o),
            o.optDouble("duration", Double.NaN).takeIf { !it.isNaN() }, o.optString("title"))
    }

    fun parseVideoStream(output: String): Engine.VideoStream {
        val line = output.lineSequence().map { it.trim() }.firstOrNull { it.startsWith("{") } ?: throw RuntimeException("No video stream found")
        val o = JSONObject(line)
        fun headers(j: JSONObject?): Map<String, String> {
            val h = j?.optJSONObject("http_headers") ?: o.optJSONObject("http_headers") ?: return emptyMap()
            return h.keys().asSequence().associateWith { h.optString(it) }
        }
        val req = o.optJSONArray("requested_formats")
        if (req != null && req.length() >= 2) {
            val a = req.optJSONObject(0)
            val b = req.optJSONObject(1)
            val video = if (a.optString("vcodec") != "none") a else b
            val audio = if (video === a) b else a
            return Engine.VideoStream(video.optString("url"), audio.optString("url"), headers(video),
                video.optString("protocol").contains("m3u8"))
        }
        val url = o.optString("url").takeIf { it.startsWith("http") } ?: throw RuntimeException("No video stream found")
        return Engine.VideoStream(url, null, headers(null), o.optString("protocol").contains("m3u8") || url.contains(".m3u8"))
    }
}
