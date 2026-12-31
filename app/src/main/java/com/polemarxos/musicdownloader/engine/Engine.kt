package com.polemarxos.musicdownloader.engine

import kotlinx.coroutines.launch
import android.content.Context
import android.util.Log
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/** Everything that talks to yt-dlp (bundled Python + ffmpeg) and to Spotify. */
object Engine {
    enum class State { Starting, Ready, Failed }

    private val _state = MutableStateFlow(State.Starting)
    val state: StateFlow<State> = _state
    var startError: String? = null
        private set

    private val _version = MutableStateFlow("")
    val version: StateFlow<String> = _version

    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private const val BROWSER_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36"

    /** yt-dlp updates must not run while it is in use. */
    private val updateLock = Mutex()

    /** Unpacks Python, yt-dlp and ffmpeg (first start takes a few seconds). Call on a background thread. */
    fun start(context: Context) {
        if (_state.value == State.Ready) return
        try {
            cacheDir = java.io.File(context.cacheDir, "yt-dlp").apply { mkdirs() }.absolutePath
            appContext = context.applicationContext
            YoutubeDL.getInstance().init(context)
            FFmpeg.getInstance().init(context)
            _version.value = YoutubeDL.getInstance().version(context) ?: ""
            YtDirect.refresh(context)
            _state.value = State.Ready
        } catch (e: Throwable) {
            Log.e("Engine", "start failed", e)
            startError = e.message ?: e.toString()
            _state.value = State.Failed
        }
    }

    private suspend fun awaitReady() {
        val s = state.first { it != State.Starting }
        if (s == State.Failed) throw IllegalStateException("The download engine could not start: $startError")
    }

    /** yt-dlp's cache (YouTube player code, solved signatures). Without it every run starts from zero – slow. */
    private var cacheDir: String? = null
    private var appContext: Context? = null

    /** Completed once the start-up engine check is done (or skipped), so nothing runs with an outdated yt-dlp. */
    val startupCheck = kotlinx.coroutines.CompletableDeferred<Unit>()

    /** Drops the saved stream links of [url] (after YouTube refused one). */
    fun forget(url: String) {
        infoCache.remove(url)
        videoCache.remove(url)
        fullLookup += url // the quick way failed for this one: use yt-dlp's full way next time
    }

    // ---- Instant playing without yt-dlp (YtDirect); yt-dlp stays the fallback ----

    private val background = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)

    /** The last look-ups for playing: how they were done and how long they took (Settings → About → Debug log). */
    // Kept in memory only (never written to disk), at most 20 lines, and empty again every time the app starts.
    val playLog = kotlinx.coroutines.flow.MutableStateFlow<List<String>>(emptyList())

    /** Adds a line to the debug log. */
    fun note(text: String) {
        val time = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.ROOT).format(java.util.Date())
        playLog.value = (listOf("$time · $text") + playLog.value).take(20)
    }

    private fun logPlay(what: String, url: String, startNs: Long, how: String) {
        val ms = (System.nanoTime() - startNs) / 1_000_000
        val time = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.ROOT).format(java.util.Date())
        val line = "$time · $what ${YtDirect.videoId(url) ?: url.take(40)} · ${"%.1f".format(java.util.Locale.ROOT, ms / 1000.0)} s · $how"
        Log.i("Engine", line)
        playLog.value = (listOf(line) + playLog.value).take(20)
    }

    /** After YouTube asks for a bot check, the quick way is skipped for a while (it would only cost time). */
    @Volatile private var directPausedUntil = 0L

    private fun direct(url: String): YtDirect.Player? {
        YtDirect.lastProblem = null
        if (url in fullLookup) return null
        if (System.currentTimeMillis() < directPausedUntil) {
            YtDirect.lastProblem = "skipped: YouTube asked for a bot check a moment ago"
            return null
        }
        val id = YtDirect.videoId(url) ?: return null
        val p = try {
            YtDirect.player(id)
        } catch (e: Throwable) {
            Log.w("Engine", "direct look-up failed for $url: ${e.message}")
            null
        }
        if (p == null && YtDirect.lastProblem?.startsWith("LOGIN_REQUIRED") == true) {
            directPausedUntil = System.currentTimeMillis() + 30 * 60_000L
        }
        return p
    }

    private fun directInfo(url: String): Info? {
        val p = direct(url) ?: return null
        val a = p.audio() ?: return null
        return remember(url, Info(Stream(a.url, p.headers, false), emptyList(), p.durationSeconds, p.title))
    }

    private fun directVideo(url: String): VideoStream? {
        val p = direct(url) ?: return null
        val v = p.video() ?: return null
        val muxed = "mp4a" in v.mime || "opus" in v.mime
        val a = if (muxed) null else p.audio() ?: return null
        val vs = VideoStream(v.url, a?.url, p.headers, false)
        videoCache[url] = System.currentTimeMillis() to vs
        if (cachedInfo(url) == null) {
            remember(url, Info(Stream((a ?: v).url, p.headers, false), emptyList(), p.durationSeconds, p.title))
        }
        return vs
    }

    /** Caches a direct look-up; long videos get their chapters from yt-dlp afterwards, in the background. */
    private fun remember(url: String, i: Info): Info {
        infoCache[url] = System.currentTimeMillis() to i
        infoVersion.value++
        if ((i.durationSeconds ?: 0.0) >= 6 * 60) {
            background.launch {
                kotlinx.coroutines.delay(2_000) // let the song start first
                runCatching {
                    val full = lookup(url, "bestaudio[ext=m4a]/bestaudio/best", "chapters", Parsers::parseInfo) { true }.second
                    if (full.chapters.isNotEmpty()) {
                        val cur = cachedInfo(url) ?: i
                        infoCache[url] = System.currentTimeMillis() to cur.copy(chapters = full.chapters)
                        infoVersion.value++
                    }
                }
            }
        }
        return i
    }

    /** Links the quick way didn't work for (see [quickArgs]). */
    private val fullLookup: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    /**
     * The quick way to look up a YouTube stream for playing: one request to YouTube's VR client, which gives
     * direct links – no web page, no player code to download and no signature puzzle to solve (that is where
     * most of the waiting went). If it doesn't work, the full way is used ([lookup]).
     */
    private const val FULL = "youtube:skip=dash,hls,translated_subs"

    /** Runs a play look-up: the quick way first (YouTube only), the full way if that fails or gives nothing. */
    /** yt-dlp with only the client that needs no player code (YouTube's player code is very slow in QuickJS). */
    private const val NO_JS = "youtube:player_client=visionos;skip=dash,hls,translated_subs"

    /** Downloads: same client, but with all formats (a download may want the best DASH audio/video). */
    private const val DOWNLOAD_NO_JS = "youtube:player_client=visionos"

    /** After YouTube refuses the no-player-code way, it is skipped for a while (it would only cost time). */
    @Volatile private var noJsPausedUntil = 0L

    /** How the last engine look-up of a link was done (for the debug log). */
    private val routes = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** The user's YouTube sign-in, only for yt-dlp's normal way (the quick way doesn't use it). */
    private fun cookiesFor(extractorArgs: String?): String? =
        if (extractorArgs == NO_JS || extractorArgs == DOWNLOAD_NO_JS) null else YouTubeAccount.cookiesPath(appContext)

    private fun isBotCheck(e: Throwable) =
        (e.message ?: "").let { "not a bot" in it || "LOGIN_REQUIRED" in it || "Sign in to confirm" in it }

    private suspend fun <T> lookup(url: String, format: String, id: String, parse: (String) -> T, ok: (T) -> Boolean): Pair<String, T> {
        fun request(args: String) = YoutubeDLRequest(url).apply {
            addOption("-f", format)
            addOption("--no-playlist")
            addOption("-j")
            addOption("--no-warnings")
            addOption("--extractor-args", args)
        }
        val ctx = appContext
        var warm = ctx != null && WarmEngine.usable
        kotlinx.coroutines.withTimeoutOrNull(8_000) { startupCheck.await() }
        updateLock.withLock { } // if yt-dlp is being updated right now, wait for it

        /** One yt-dlp run: in the engine kept running if possible, else a fresh one. */
        suspend fun attempt(extractorArgs: String): String {
            if (warm && ctx != null) {
                val args = listOf("-f", format, "--no-playlist", "--no-warnings", "--extractor-args", extractorArgs) +
                    (cacheDir?.let { listOf("--cache-dir", it) } ?: emptyList()) +
                    (cookiesFor(extractorArgs)?.let { listOf("--cookies", it) } ?: emptyList()) +
                    listOf("--js-runtimes", "quickjs:" + WarmEngine.quickJs(ctx).absolutePath, url)
                try {
                    return WarmEngine.extract(args)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: WarmEngine.YtDlpError) {
                    throw e
                } catch (e: Throwable) {
                    Log.w("Engine", "engine kept running not used: ${e.message}")
                    warm = false
                }
            }
            return run(request(extractorArgs).apply { cookiesFor(extractorArgs)?.let { addOption("--cookies", it) } }, "$id-${System.nanoTime()}")
        }

        // 1. Without YouTube's player code (quick): skipped for a while after YouTube refused it.
        val youTube = Links.isYouTube(url) || url.startsWith("ytsearch")
        if (youTube && System.currentTimeMillis() >= noJsPausedUntil) {
            try {
                val out = attempt(NO_JS)
                val v = parse(out)
                if (ok(v)) {
                    routes[url] = "${if (warm) "engine kept running" else "engine started"}, no player code"
                    return out to v
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (isBotCheck(e)) noJsPausedUntil = System.currentTimeMillis() + 30 * 60_000L
                Log.w("Engine", "no-player-code way failed: ${e.message}")
            }
        }
        // 2. yt-dlp's normal way (solves YouTube's player code).
        val out = attempt(FULL)
        routes[url] = "${if (warm) "engine kept running" else "engine started"}, player code solved" +
            if (youTube && System.currentTimeMillis() < noJsPausedUntil) " (no-code way refused)" else ""
        return out to parse(out)
    }

    private fun forgetAll() {
        infoCache.clear()
        videoCache.clear()
    }

    private suspend fun run(request: YoutubeDLRequest, id: String, progress: ((Float, String) -> Unit)? = null): String {
        awaitReady()
        kotlinx.coroutines.withTimeoutOrNull(8_000) { startupCheck.await() }
        cacheDir?.let { request.addOption("--cache-dir", it) }
        updateLock.withLock { } // if yt-dlp is being updated right now, wait for it to finish
        try {
            // yt-dlp runs as its own process: when the caller gives up (new search, another song), stop it too,
            // instead of letting it use the phone's CPU and network while the next one waits.
            return coroutineScope {
                val job = async(Dispatchers.IO) {
                    YoutubeDL.getInstance().execute(request, id) { p, _, line -> progress?.invoke(p, line) }.out
                }
                try {
                    job.await()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    runCatching { YoutubeDL.getInstance().destroyProcessById(id) }
                    throw e
                }
            }
        } catch (e: YoutubeDL.CanceledException) {
            throw e
        } catch (e: YoutubeDLException) {
            throw RuntimeException(YtDlpArgs.shortError(e.message), e)
        }
    }

    data class SearchPage(val tracks: List<Track>, val more: Boolean, val continuation: String? = null)

    /** Where a combined search is: how many YouTube results were fetched, and YouTube Music's next page. */
    data class SearchState(val youtubeCount: Int = 0, val musicToken: String? = null, val musicDone: Boolean = false)

    data class CombinedPage(val tracks: List<Track>, val state: SearchState, val more: Boolean)

    private fun videoId(url: String) = Regex("""[?&]v=([\w-]{11})""").find(url)?.groupValues?.get(1)
        ?: Regex("""youtu\.be/([\w-]{11})""").find(url)?.groupValues?.get(1) ?: url

    /**
     * The search: YouTube Music songs first (official tracks with artist, album and cover), then YouTube
     * videos, without doubles. [shown] = results already in the list (to skip doubles on "Load more").
     */
    suspend fun searchAll(query: String, state: SearchState = SearchState(), shown: List<Track> = emptyList()): CombinedPage =
        coroutineScope {
            val music = async(Dispatchers.IO) {
                if (state.musicDone) null else runCatching { YtMusic.search(query.trim(), state.musicToken) }.getOrNull()
            }
            val youtube = async { search(query, Source.YouTube, start = state.youtubeCount) }
            val m = music.await()
            val y = runCatching { youtube.await() }
            if (m == null && y.isFailure) throw y.exceptionOrNull()!!
            val seen = shown.map { videoId(it.url) }.toMutableSet()
            val out = mutableListOf<Track>()
            for (t in (m?.tracks.orEmpty() + y.getOrNull()?.tracks.orEmpty())) if (seen.add(videoId(t.url))) out += t
            val next = SearchState(
                youtubeCount = state.youtubeCount + (y.getOrNull()?.tracks?.size ?: 0),
                musicToken = m?.continuation,
                musicDone = m == null || m.continuation == null,
            )
            CombinedPage(out, next, (y.getOrNull()?.more == true) || !next.musicDone)
        }

    /**
     * One page of search results. [start] = how many results are already shown ("Load more").
     * YouTube Music uses its own API (with [continuation]) and falls back to yt-dlp.
     */
    suspend fun search(query: String, source: Source, start: Int = 0, continuation: String? = null, count: Int = 25): SearchPage =
        withContext(Dispatchers.IO) {
            val q = query.trim()
            if (source == Source.YouTubeMusic) {
                val page = runCatching { YtMusic.search(q, continuation) }.getOrNull()
                if (page != null && page.tracks.isNotEmpty()) return@withContext SearchPage(page.tracks, page.continuation != null, page.continuation)
                if (continuation != null) return@withContext SearchPage(emptyList(), false)
            }
            val target = if (source == Source.YouTubeMusic) "https://music.youtube.com/search?q=" + java.net.URLEncoder.encode(q, "UTF-8") + "#songs"
            else "${source.searchPrefix}${start + count}:$q"
            val req = YoutubeDLRequest(target)
            req.addOption("--flat-playlist")
            req.addOption("-J")
            req.addOption("--no-warnings")
            req.addOption("--playlist-start", start + 1)
            req.addOption("--playlist-end", start + count)
            val tracks = Parsers.parseYtDlpJson(run(req, "search-${System.nanoTime()}")).tracks.map {
                // YouTube Music via yt-dlp has no pictures: use the video's.
                if (it.thumbnail == null && it.url.contains("watch?v=")) it.copy(thumbnail = "https://i.ytimg.com/vi/${it.url.substringAfter("v=").take(11)}/hqdefault.jpg") else it
            }
            SearchPage(tracks, tracks.size >= count)
        }

    /** Reads what a pasted link contains: one song, or the songs of a playlist / album. */
    suspend fun readLink(url: String): LinkContent = withContext(Dispatchers.IO) {
        val spotify = Links.spotify(url)
        if (spotify != null) return@withContext readSpotify(spotify.first, spotify.second).copy(url = url)
        val req = YoutubeDLRequest(url)
        req.addOption("--flat-playlist")
        req.addOption("--no-playlist") // a watch?v=…&list=… link means the one song
        req.addOption("-J")
        req.addOption("--no-warnings")
        Parsers.parseYtDlpJson(run(req, "link-${System.nanoTime()}"), url).copy(url = url)
    }

    private fun readSpotify(type: String, id: String): LinkContent {
        val req = Request.Builder()
            .url("https://open.spotify.com/embed/$type/$id")
            .header("User-Agent", BROWSER_UA)
            .header("Accept-Language", "en")
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw RuntimeException("Spotify answered ${resp.code} – is the link right and public?")
            val content = Parsers.parseSpotifyEmbed(resp.body!!.string())
            if (content.tracks.isEmpty()) throw RuntimeException("No songs found in this Spotify link")
            return content
        }
    }

    /** A direct audio stream for listening before downloading. */
    data class Stream(val url: String, val headers: Map<String, String>, val isHls: Boolean)

    /** Everything one full yt-dlp look-up gives: the stream to play and the video's chapters. */
    data class Info(val stream: Stream, val chapters: List<Chapter>, val durationSeconds: Double?, val title: String)

    private val infoCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, Info>>()
    private val infoLocks = java.util.concurrent.ConcurrentHashMap<String, Mutex>()

    /** Goes up whenever a look-up finishes (the list redraws "12 chapters" labels). */
    val infoVersion = MutableStateFlow(0)

    fun cachedInfo(url: String): Info? =
        infoCache[url]?.takeIf { System.currentTimeMillis() - it.first < LINK_LIFE }?.second

    /** YouTube's stream links work for about 6 hours; keep them 4 (an expired one is fetched again by itself). */
    private const val LINK_LIFE = 4 * 3600_000L

    /** Stream + chapters of a song (cached; a second caller for the same song waits for the first). */
    suspend fun info(url: String): Info = withContext(Dispatchers.IO) {
        cachedInfo(url)?.let { return@withContext it }
        infoLocks.getOrPut(url) { Mutex() }.withLock {
            cachedInfo(url)?.let { return@withLock it }
            val t0 = System.nanoTime()
            directInfo(url)?.let { logPlay("song", url, t0, "instant (${YtDirect.lastClient})"); return@withLock it }
            val why = YtDirect.lastProblem ?: if (url in fullLookup) "instant way failed before" else "not a YouTube link"
            val i = try {
                lookup(url, "bestaudio[ext=m4a]/bestaudio/best", "info", Parsers::parseInfo) { it.stream.url.isNotBlank() }.second
            } catch (e: Throwable) {
                if (e !is kotlinx.coroutines.CancellationException) logPlay("song", url, t0, "engine failed (instant: $why)")
                throw e
            }
            logPlay("song", url, t0, "${routes.remove(url) ?: "engine"} (instant: $why)")
            infoCache[url] = System.currentTimeMillis() to i
            infoVersion.value++
            i
        }
    }

    suspend fun stream(url: String): Stream = info(url).stream

    /** Picture and sound for watching: [audioUrl] is null when one stream has both. */
    data class VideoStream(val videoUrl: String, val audioUrl: String?, val headers: Map<String, String>, val isHls: Boolean)

    private val videoCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, VideoStream>>()

    private fun cachedVideo(url: String): VideoStream? =
        videoCache[url]?.takeIf { System.currentTimeMillis() - it.first < LINK_LIFE }?.second

    /** Picture + sound for watching (cached; a second caller for the same video waits for the first). */
    suspend fun videoStream(url: String): VideoStream = withContext(Dispatchers.IO) {
        cachedVideo(url)?.let { return@withContext it }
        videoLocks.getOrPut(url) { Mutex() }.withLock { cachedVideo(url) ?: videoStreamNow(url) }
    }

    private val videoLocks = java.util.concurrent.ConcurrentHashMap<String, Mutex>()

    private suspend fun videoStreamNow(url: String): VideoStream {
        val t0 = System.nanoTime()
        directVideo(url)?.let { logPlay("video", url, t0, "instant (${YtDirect.lastClient})"); return it }
        val why = YtDirect.lastProblem ?: if (url in fullLookup) "instant way failed before" else "not a YouTube link"
        try {
            return videoByEngine(url).also { logPlay("video", url, t0, "${routes.remove(url) ?: "engine"} (instant: $why)") }
        } catch (e: Throwable) {
            if (e !is kotlinx.coroutines.CancellationException) logPlay("video", url, t0, "engine failed (instant: $why)")
            throw e
        }
    }

    private suspend fun videoByEngine(url: String): VideoStream {
        // Up to 720p H.264 + AAC: plays smoothly on every phone without using much data.
        val (out, v) = lookup(
            url, "bv*[height<=720][vcodec^=avc1]+ba[ext=m4a]/bv*[height<=720]+ba/b[height<=720]/b", "watch",
            Parsers::parseVideoStream,
        ) { it.videoUrl.isNotBlank() }
        videoCache[url] = System.currentTimeMillis() to v
        if (cachedInfo(url) == null) {
            runCatching { Parsers.videoAsInfo(out, v) }.getOrNull()?.let {
                infoCache[url] = System.currentTimeMillis() to it
                infoVersion.value++
            }
        }
        return v
    }

    /** Looks up the first songs of a list in the background, so tapping them plays right away. */
    suspend fun prefetch(tracks: List<Track>, watch: (Track) -> Boolean = { false }) = coroutineScope {
        // One at a time, top to bottom: a phone runs one yt-dlp well; several at once make each of them slow.
        for (t in tracks) {
            if (if (watch(t)) cachedVideo(t.url) != null else cachedInfo(t.url) != null) continue
            try {
                warm(t, watch(t))
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Throwable) {
            }
        }
    }

    /** Gets [t] ready to play (also when the finger touches it, before the tap is finished). */
    suspend fun warm(t: Track, watch: Boolean) {
        if (watch) videoStream(t.url) else info(t.url)
    }

    /** Downloads one song as audio into [workDir]; returns the audio file(s). */
    suspend fun download(
        item: DownloadItem,
        settings: com.polemarxos.musicdownloader.Settings,
        workDir: File,
        progress: (Float, String) -> Unit,
    ): List<File> = withContext(Dispatchers.IO) {
        // After a restart yt-dlp continues a half-downloaded .part file; anything else (a file that was being
        // compressed, trimmed or tagged when the app stopped) is thrown away and done again.
        if (workDir.listFiles().orEmpty().none { it.name.endsWith(".part") || it.name.endsWith(".ytdl") }) workDir.deleteRecursively()
        workDir.mkdirs()
        fun request(extractorArgs: String?) = YoutubeDLRequest(item.track.url).apply {
            if (item.video) {
                addCommands(YtDlpArgs.buildVideo(item.track, workDir.absolutePath, settings.videoMaxHeight.takeIf { it > 0 },
                    settings.videoCompatible, settings.subtitles, settings.autoSubtitles))
            } else {
                addCommands(YtDlpArgs.build(item.track, settings.format, workDir.absolutePath,
                    split = !item.chapters.isNullOrEmpty(), quality = settings.audioQuality))
            }
            extractorArgs?.let { addOption("--extractor-args", it) }
        }
        val what = if (item.video) "download video" else "download song"
        val t0 = System.nanoTime()
        // Like playing: first the way without YouTube's player code (fast, and it works where YouTube asks
        // for a bot check), then yt-dlp's normal way if YouTube refuses that.
        val youTube = Links.isYouTube(item.track.url) || item.track.url.startsWith("ytsearch")
        var done = false
        if (youTube && System.currentTimeMillis() >= noJsPausedUntil) {
            try {
                run(request(DOWNLOAD_NO_JS), item.id, progress)
                done = true
                logPlay(what, item.track.url, t0, "no player code")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: YoutubeDL.CanceledException) {
                throw e
            } catch (e: Throwable) {
                if (isBotCheck(e)) noJsPausedUntil = System.currentTimeMillis() + 30 * 60_000L
                Log.w("Engine", "download without player code failed: ${e.message}")
                note("$what: quick way failed (${e.message?.take(150)}), trying the normal way")
                // Start the normal way clean (other formats may have been picked).
                workDir.listFiles().orEmpty().forEach { it.deleteRecursively() }
            }
        }
        if (!done) {
            val cookies = cookiesFor(null)
            try {
                run(request(null).apply { cookies?.let { addOption("--cookies", it) } }, item.id, progress)
                logPlay(what, item.track.url, t0, if (cookies != null) "player code solved, signed in" else "player code solved")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: YoutubeDL.CanceledException) {
                throw e
            } catch (e: Throwable) {
                logPlay(what, item.track.url, t0, "FAILED${if (cookies != null) " (signed in)" else ""}: ${e.message?.take(200)}")
                if (isBotCheck(e)) {
                    throw RuntimeException(
                        if (cookies == null) "YouTube asks to confirm you're not a bot. Sign in under Settings → YouTube account (a spare Google account is best), then tap Retry."
                        else "YouTube still asks to confirm you're not a bot, even signed in. Try again later, or sign in again under Settings → YouTube account.",
                        e,
                    )
                }
                throw e
            }
        }
        val wanted = if (item.video) YtDlpArgs.videoExtensions else YtDlpArgs.audioExtensions
        val files = workDir.listFiles().orEmpty().filter { it.isFile && it.extension.lowercase() in wanted }
        if (files.isEmpty()) throw RuntimeException("yt-dlp finished but no ${if (item.video) "video" else "audio"} file was made")
        files
    }

    fun cancel(id: String) {
        runCatching { YoutubeDL.getInstance().destroyProcessById(id) }
    }

    /** Updates yt-dlp to its newest stable version. Returns a short status text. */
    suspend fun updateYtDlp(context: Context): String = withContext(Dispatchers.IO) {
        awaitReady()
        updateLock.withLock {
            try {
                val status = YoutubeDL.getInstance().updateYoutubeDL(context, YoutubeDL.UpdateChannel.STABLE)
                _version.value = YoutubeDL.getInstance().version(context) ?: _version.value
                YtDirect.refresh(context)
                if (status == YoutubeDL.UpdateStatus.DONE) {
                    forgetAll() // links from the old version may be refused
                    WarmEngine.restart()
                    "Updated to ${_version.value}"
                } else {
                    "Already up to date (${_version.value})"
                }
            } catch (e: Throwable) {
                "Update failed: ${e.message ?: e}"
            }
        }
    }
}
