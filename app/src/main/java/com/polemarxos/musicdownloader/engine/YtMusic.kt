package com.polemarxos.musicdownloader.engine

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * YouTube Music song search through its web API (artist, album, length and cover per song).
 * yt-dlp's YouTube Music search only gives titles, so it is only the fallback. Parsing is pure (unit tested).
 */
object YtMusic {
    data class Page(val tracks: List<Track>, val continuation: String?)

    private const val SONGS_FILTER = "EgWKAQIIAWoKEAkQBRAKEAMQBA%3D%3D"
    private const val API = "https://music.youtube.com/youtubei/v1/search?prettyPrint=false"

    private fun context() = JSONObject().put(
        "client", JSONObject().put("clientName", "WEB_REMIX").put("clientVersion", "1.20251208.03.00").put("hl", "en")
    )

    fun search(query: String, continuation: String?): Page {
        val body = JSONObject().put("context", context())
        val url = if (continuation == null) {
            body.put("query", query).put("params", SONGS_FILTER)
            API
        } else {
            "$API&ctoken=$continuation&continuation=$continuation&type=next"
        }
        val req = Request.Builder().url(url)
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36")
            .header("Origin", "https://music.youtube.com")
            .header("Referer", "https://music.youtube.com/")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()
        Engine.http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw RuntimeException("YouTube Music answered ${r.code}")
            return parse(r.body!!.string())
        }
    }

    /** Finds every song row anywhere in the answer (first page and "more" pages look different). */
    fun parse(json: String): Page {
        val tracks = mutableListOf<Track>()
        var token: String? = null
        fun walk(v: Any?) {
            when (v) {
                is JSONObject -> {
                    v.optJSONObject("musicResponsiveListItemRenderer")?.let { r -> row(r)?.let { tracks += it } }
                    v.optJSONObject("nextContinuationData")?.optString("continuation")?.takeIf { it.isNotBlank() }?.let { token = it }
                    v.optJSONObject("continuationCommand")?.optString("token")?.takeIf { it.isNotBlank() }?.let { token = it }
                    for (k in v.keys()) if (k != "musicResponsiveListItemRenderer") walk(v.opt(k))
                }
                is JSONArray -> for (i in 0 until v.length()) walk(v.opt(i))
            }
        }
        walk(JSONObject(json))
        return Page(tracks.distinctBy { it.url }, token)
    }

    private fun runs(col: JSONObject?): JSONArray? =
        col?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")?.optJSONObject("text")?.optJSONArray("runs")

    private fun row(r: JSONObject): Track? {
        val cols = r.optJSONArray("flexColumns") ?: return null
        val titleRuns = runs(cols.optJSONObject(0)) ?: return null
        val title = (0 until titleRuns.length()).joinToString("") { titleRuns.optJSONObject(it)?.optString("text") ?: "" }.trim()
        val videoId = r.optJSONObject("playlistItemData")?.optString("videoId")?.takeIf { it.isNotBlank() }
            ?: titleRuns.optJSONObject(0)?.optJSONObject("navigationEndpoint")?.optJSONObject("watchEndpoint")?.optString("videoId")?.takeIf { it.isNotBlank() }
            ?: return null
        val artists = mutableListOf<String>()
        var album: String? = null
        var duration: Double? = null
        val info = runs(cols.optJSONObject(1))
        if (info != null) {
            for (i in 0 until info.length()) {
                val run = info.optJSONObject(i) ?: continue
                val text = run.optString("text").trim()
                if (text.isEmpty() || text == "•" || text == "&" || text == ",") continue
                val page = run.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")
                    ?.optJSONObject("browseEndpointContextSupportedConfigs")?.optJSONObject("browseEndpointContextMusicConfig")
                    ?.optString("pageType") ?: ""
                when {
                    Regex("""^\d{1,2}:\d{2}(:\d{2})?$""").matches(text) ->
                        duration = text.split(':').fold(0.0) { acc, p -> acc * 60 + p.toDouble() }
                    page.contains("ARTIST") -> artists += text
                    page.contains("ALBUM") -> album = text
                    page.isEmpty() && artists.isEmpty() && text !in setOf("Song", "Video") && !text.contains(" plays") && !text.contains(" views") -> artists += text
                }
            }
        }
        val thumbs = r.optJSONObject("thumbnail")?.optJSONObject("musicThumbnailRenderer")?.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
        val thumb = thumbs?.optJSONObject(thumbs.length() - 1)?.optString("url")?.takeIf { it.startsWith("http") }
            ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
        val artist = artists.joinToString(", ")
        return Track(
            url = "https://music.youtube.com/watch?v=$videoId",
            title = title,
            uploader = listOfNotNull(artist.ifBlank { null }, album).joinToString(" · "),
            durationSeconds = duration,
            thumbnail = thumb,
            // Real artist and title: used for the file name and tags.
            known = if (artist.isNotBlank()) KnownSong(artists.first(), title, album) else null,
        )
    }
}
