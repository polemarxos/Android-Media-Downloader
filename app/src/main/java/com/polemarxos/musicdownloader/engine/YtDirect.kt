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
 * Instant playing: asks YouTube for the stream links directly (one HTTPS request, about 0.2 s) instead of
 * starting yt-dlp, which on a phone is a whole Python program and needs several seconds every time.
 *
 * YouTube now wants a special token ("PO token") or its player code solved for most of its apps. yt-dlp keeps
 * a list of the apps ("clients") that need neither (`_DEFAULT_JSLESS_CLIENTS`, in Dec 2026: visionOS). The app
 * reads that list and the clients' details from the installed yt-dlp, so when YouTube changes things and
 * yt-dlp updates, this follows. If anything here fails, the caller falls back to yt-dlp itself.
 */
object YtDirect {
    /** One of YouTube's apps: the fields of its "client" object, its number and its user agent. */
    data class Client(val key: String, val fields: Map<String, Any>, val nameId: Int) {
        val version get() = fields["clientVersion"]?.toString().orEmpty()
        val userAgent get() = fields["userAgent"]?.toString()
            ?: "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15"
    }

    /** yt-dlp 2026.12.12's visionOS client (tested: direct links, no token, no player code). */
    private val DEFAULT = listOf(
        Client(
            "visionos",
            mapOf(
                "clientName" to "VISIONOS",
                "clientVersion" to "1.02",
                "deviceMake" to "Apple",
                "deviceModel" to "RealityDevice17,1",
                "userAgent" to "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15",
                "osName" to "visionOS",
                "osVersion" to "26.5.23O471",
            ),
            101,
        ),
    )

    @Volatile private var clients: List<Client> = DEFAULT

    /** Reads the current clients from the installed yt-dlp (after the engine starts or updates). */
    fun refresh(context: Context) {
        runCatching { readClients(context) }
            .onSuccess { found ->
                // Never lose the tested built-in client: an older or newer engine may not list it.
                val list = found.orEmpty()
                clients = list + DEFAULT.filter { d -> list.none { it.key == d.key } }
            }
            .onFailure { Log.w("YtDirect", "using built-in client values: ${it.message}") }
    }

    private fun readClients(context: Context): List<Client>? {
        val base = File(context.noBackupFilesDir, "youtubedl-android")
        val bin = File(base, "yt-dlp/yt-dlp").takeIf { it.isFile }
            ?: base.walkTopDown().maxDepth(3).firstOrNull { it.isFile && it.name == "yt-dlp" }
            ?: return null
        ZipFile(bin).use { zip ->
            fun read(suffix: String) = zip.entries().asSequence().firstOrNull { it.name.endsWith(suffix) }
                ?.let { zip.getInputStream(it).bufferedReader().readText() }
            val clientsSrc = read("extractor/youtube/_base.py") ?: return null
            val names = read("extractor/youtube/_video.py")?.let { jslessClients(it) }.orEmpty()
            return (names + DEFAULT.map { it.key }).distinct().mapNotNull { parseClient(clientsSrc, it) }
        }
    }

    /** yt-dlp's list of clients that need no player code: `_DEFAULT_JSLESS_CLIENTS = ('visionos',)`. */
    fun jslessClients(src: String): List<String> {
        val m = Regex("""_DEFAULT_JSLESS_CLIENTS\s*=\s*\(([^)]*)\)""").find(src) ?: return emptyList()
        return Regex("""'([\w-]+)'""").findAll(m.groupValues[1]).map { it.groupValues[1] }.toList()
    }

    /** The '[key]' entry of yt-dlp's INNERTUBE_CLIENTS; null if missing or if it needs the player code. */
    fun parseClient(src: String, key: String): Client? {
        val start = src.indexOf("    '$key': {")
        if (start < 0) return null
        val end = src.indexOf("\n    },", start).takeIf { it > 0 } ?: minOf(src.length, start + 2500)
        val block = src.substring(start, end)
        if (Regex("""'REQUIRE_JS_PLAYER'\s*:\s*True""").containsMatchIn(block)) return null
        val clientStart = block.indexOf("'client': {").takeIf { it >= 0 } ?: return null
        val clientBlock = block.substring(clientStart, block.indexOf('}', clientStart).takeIf { it > 0 } ?: block.length)
        val fields = LinkedHashMap<String, Any>()
        Regex("""'(\w+)'\s*:\s*(?:'([^']*)'|(\d+))""").findAll(clientBlock).forEach { m ->
            val (k, str, num) = m.destructured
            if (k != "client") fields[k] = if (num.isNotEmpty()) num.toInt() else str
        }
        val id = Regex("""'INNERTUBE_CONTEXT_CLIENT_NAME'\s*:\s*(\d+)""").find(block)?.groupValues?.get(1)?.toIntOrNull()
            ?: return null
        if (fields["clientName"] == null || fields["clientVersion"] == null) return null
        return Client(key, fields, id)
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
        val ps = o.optJSONObject("playabilityStatus")
        if (ps?.optString("status") != "OK") {
            lastProblem = listOfNotNull(ps?.optString("status")?.ifBlank { null }, ps?.optString("reason")?.ifBlank { null })
                .joinToString(": ").ifBlank { "no answer" }
            return null
        }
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

    /** Asks YouTube, trying each client in turn; null if none can play this video this way. */
    fun player(videoId: String): Player? {
        for (c in clients) {
            val p = runCatching { player(videoId, c) }
                .onFailure { lastProblem = it.message ?: it.javaClass.simpleName; Log.w("YtDirect", "${c.key}: $lastProblem") }
                .getOrNull()
            if (p != null) {
                lastClient = c.key
                return p
            }
        }
        return null
    }

    /** Which client answered last (for the playing check). */
    @Volatile var lastClient: String? = null

    /** The clients tried, in order (for the playing check). */
    fun clientNames(): String = clients.joinToString(", ") { "${it.key} ${it.version}" }

    /** Why the last direct request didn't work (YouTube's own words when it gave a reason) – for the playing check. */
    @Volatile var lastProblem: String? = null

    private fun player(videoId: String, c: Client): Player? {
        val client = JSONObject()
        c.fields.forEach { (k, v) -> client.put(k, v) }
        client.put("hl", "en")
        val body = JSONObject()
            .put("context", JSONObject().put("client", client))
            .put("videoId", videoId)
            .put("contentCheckOk", true)
            .put("racyCheckOk", true)
        val req = Request.Builder()
            .url("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
            .header("User-Agent", c.userAgent)
            .header("X-YouTube-Client-Name", c.nameId.toString())
            .header("X-YouTube-Client-Version", c.version)
            .header("Origin", "https://www.youtube.com")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()
        Engine.http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) {
                lastProblem = "HTTP ${r.code}"
                return null
            }
            return parsePlayer(r.body!!.string(), c.userAgent)
        }
    }
}
