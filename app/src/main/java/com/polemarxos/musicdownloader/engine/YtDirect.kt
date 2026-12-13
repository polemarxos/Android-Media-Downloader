package com.polemarxos.musicdownloader.engine

import android.content.Context
import android.util.Log
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipFile

/**
 * Instant playing: asks YouTube for the stream links directly (one HTTPS request, well under a second)
 * instead of starting yt-dlp, which on a phone is a whole Python program and needs several seconds just
 * to start. Uses YouTube's VR app client, whose links work without signatures or player code – the same
 * client yt-dlp itself uses. Its version numbers are read from the installed yt-dlp, so they stay current
 * when the engine updates. If anything here fails, the caller falls back to yt-dlp.
 */
object YtDirect {
    data class Client(
        val version: String, val userAgent: String, val sdk: Int,
        val osVersion: String, val make: String, val model: String,
    )

    /** Values from yt-dlp (2025); replaced by the ones in the installed yt-dlp when they can be read. */
    private val DEFAULT = Client(
        version = "1.65.10",
        userAgent = "com.google.android.apps.youtube.vr.oculus/1.65.10 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
        sdk = 32, osVersion = "12L", make = "Oculus", model = "Quest 3",
    )

    @Volatile private var client: Client = DEFAULT

    /** Reads the VR client's current values from yt-dlp's own source (call after the engine is ready or updated). */
    fun refresh(context: Context) {
        runCatching { readClient(context) }
            .onSuccess { if (it != null) client = it }
            .onFailure { Log.w("YtDirect", "using built-in client values: ${it.message}") }
    }

    private fun readClient(context: Context): Client? {
        val base = File(context.noBackupFilesDir, "youtubedl-android")
        val bin = File(base, "yt-dlp/yt-dlp").takeIf { it.isFile }
            ?: base.walkTopDown().maxDepth(3).firstOrNull { it.isFile && it.name == "yt-dlp" }
            ?: return null
        ZipFile(bin).use { zip ->
            val entry = zip.entries().asSequence().firstOrNull { it.name.endsWith("extractor/youtube/_base.py") }
                ?: zip.getEntry("yt_dlp/extractor/youtube.py") ?: return null
            val src = zip.getInputStream(entry).bufferedReader().readText()
            return parseClient(src)
        }
    }

    /** The 'android_vr' block of yt-dlp's INNERTUBE_CLIENTS. */
    fun parseClient(src: String): Client? {
        val start = src.indexOf("'android_vr':")
        if (start < 0) return null
        val block = src.substring(start, minOf(src.length, start + 1500))
        fun str(key: String) = Regex("""'$key'\s*:\s*'([^']*)'""").find(block)?.groupValues?.get(1)
        val version = str("clientVersion") ?: return null
        val ua = str("userAgent") ?: return null
        return Client(
            version = version,
            userAgent = ua,
            sdk = Regex("""'androidSdkVersion'\s*:\s*(\d+)""").find(block)?.groupValues?.get(1)?.toIntOrNull() ?: DEFAULT.sdk,
            osVersion = str("osVersion") ?: DEFAULT.osVersion,
            make = str("deviceMake") ?: DEFAULT.make,
            model = str("deviceModel") ?: DEFAULT.model,
        )
    }

    fun videoId(url: String): String? =
        Regex("""[?&]v=([\w-]{11})""").find(url)?.groupValues?.get(1)
            ?: Regex("""(?:youtu\.be/|/shorts/|/embed/|/live/)([\w-]{11})""").find(url)?.groupValues?.get(1)

    data class Format(val url: String, val mime: String, val bitrate: Long, val height: Int)
    data class Player(val title: String, val durationSeconds: Double?, val formats: List<Format>, val headers: Map<String, String>) {
        /** Best sound: AAC (plays everywhere) first, then Opus. */
        fun audio(): Format? =
            formats.filter { it.mime.startsWith("audio/mp4") }.maxByOrNull { it.bitrate }
                ?: formats.filter { it.mime.startsWith("audio/") }.maxByOrNull { it.bitrate }

        /** Picture up to 720p, H.264 first (smooth on every phone). */
        fun video(): Format? {
            val v = formats.filter { it.mime.startsWith("video/") && it.height in 1..720 }
            return v.filter { "avc1" in it.mime }.maxWithOrNull(compareBy({ it.height }, { it.bitrate }))
                ?: v.maxWithOrNull(compareBy({ it.height }, { it.bitrate }))
        }
    }

    /** Parses YouTube's player answer; null when it can't be played this way. */
    fun parsePlayer(json: String, userAgent: String): Player? {
        val o = JSONObject(json)
        if (o.optJSONObject("playabilityStatus")?.optString("status") != "OK") return null
        val sd = o.optJSONObject("streamingData") ?: return null
        val out = mutableListOf<Format>()
        for (key in listOf("adaptiveFormats", "formats")) {
            val arr = sd.optJSONArray(key) ?: continue
            for (i in 0 until arr.length()) {
                val f = arr.optJSONObject(i) ?: continue
                val url = f.optString("url")
                if (url.isBlank()) continue // ciphered: only yt-dlp can use it
                out += Format(url, f.optString("mimeType"), f.optLong("bitrate"), f.optInt("height"))
            }
        }
        if (out.isEmpty()) return null
        val details = o.optJSONObject("videoDetails")
        return Player(
            title = details?.optString("title").orEmpty(),
            durationSeconds = details?.optString("lengthSeconds")?.toDoubleOrNull(),
            formats = out,
            headers = mapOf("User-Agent" to userAgent),
        )
    }

    /** One request to YouTube; null if this video can't be played this way. */
    fun player(videoId: String): Player? {
        val c = client
        val body = JSONObject()
            .put("context", JSONObject().put("client", JSONObject()
                .put("clientName", "ANDROID_VR")
                .put("clientVersion", c.version)
                .put("deviceMake", c.make)
                .put("deviceModel", c.model)
                .put("androidSdkVersion", c.sdk)
                .put("userAgent", c.userAgent)
                .put("osName", "Android")
                .put("osVersion", c.osVersion)
                .put("hl", "en")
                .put("gl", "US")))
            .put("videoId", videoId)
            .put("contentCheckOk", true)
            .put("racyCheckOk", true)
        val req = Request.Builder()
            .url("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
            .header("User-Agent", c.userAgent)
            .header("X-YouTube-Client-Name", "28")
            .header("X-YouTube-Client-Version", c.version)
            .header("Origin", "https://www.youtube.com")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()
        Engine.http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) return null
            return parsePlayer(r.body!!.string(), c.userAgent)
        }
    }
}
