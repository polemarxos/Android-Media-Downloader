package com.polemarxos.musicdownloader.engine

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.media3.common.Player as MediaPlayer

/**
 * The app's player: streams a search result, or plays downloaded songs one after another.
 * Plays on in the background through [PlaybackService]. Main thread only.
 */
object Player {
    data class State(
        val track: Track? = null,
        /** A downloaded file (no download button in the player). */
        val local: Boolean = false,
        val loading: Boolean = false,
        val playing: Boolean = false,
        val positionMs: Long = 0,
        val durationMs: Long = 0,
        val error: String? = null,
        val hasNext: Boolean = false,
        val hasPrevious: Boolean = false,
    )

    data class LyricsState(val forUrl: String, val loading: Boolean, val lyrics: Lyrics?)

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state

    private val _lyrics = MutableStateFlow<LyricsState?>(null)
    val lyrics: StateFlow<LyricsState?> = _lyrics

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var exo: ExoPlayer? = null
    private var queue: List<Track> = emptyList()
    private var queueLocal = false
    private var loadJob: Job? = null
    private var tickJob: Job? = null
    private var controller: ListenableFuture<MediaController>? = null
    private val lyricsCache = mutableMapOf<String, Lyrics?>()

    @OptIn(UnstableApi::class)
    fun player(context: Context): ExoPlayer = exo ?: ExoPlayer.Builder(context.applicationContext).build().also { p ->
        p.setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
            /* handleAudioFocus = */ true,
        )
        p.setHandleAudioBecomingNoisy(true)
        p.addListener(object : MediaPlayer.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _state.value = _state.value.copy(playing = isPlaying)
                if (isPlaying && tapNs != 0L) {
                    Engine.note("sound after ${"%.1f".format(java.util.Locale.ROOT, (System.nanoTime() - tapNs) / 1e9)} s (tap → playing)")
                    tapNs = 0L
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    MediaPlayer.STATE_READY -> _state.value = _state.value.copy(loading = false, durationMs = p.duration.coerceAtLeast(0))
                    MediaPlayer.STATE_BUFFERING -> _state.value = _state.value.copy(loading = true)
                    MediaPlayer.STATE_ENDED -> { p.seekTo(0, 0); p.pause() }
                    else -> Unit
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val i = p.currentMediaItemIndex
                queue.getOrNull(i)?.let { t ->
                    _state.value = _state.value.copy(
                        track = t, positionMs = 0, durationMs = 0, error = null,
                        hasNext = i < queue.lastIndex, hasPrevious = i > 0,
                    )
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val t = _state.value.track
                // YouTube refused the link (expired, or made by an older engine): once, get a fresh one and try again.
                val ctx = appContext
                if (!queueLocal && t != null && ctx != null && retriedUrl != t.url &&
                    error.errorCode in PlaybackException.ERROR_CODE_IO_UNSPECIFIED..PlaybackException.ERROR_CODE_IO_UNSPECIFIED + 999
                ) {
                    retriedUrl = t.url
                    load(ctx, t, p.currentPosition.coerceAtLeast(0), fresh = true)
                    return
                }
                _state.value = _state.value.copy(loading = false, playing = false, error = "Can't play this song (${error.errorCodeName})")
            }
        })
        exo = p
    }

    /** Connecting a controller starts [PlaybackService] (background playback + notification). */
    private fun connectSession(context: Context) {
        if (controller != null) return
        val token = SessionToken(context.applicationContext, ComponentName(context.applicationContext, PlaybackService::class.java))
        controller = MediaController.Builder(context.applicationContext, token).buildAsync()
    }

    private fun metadata(t: Track): MediaMetadata = MediaMetadata.Builder()
        .setTitle(t.known?.title ?: t.title)
        .setArtist(t.known?.artist ?: t.uploader.ifBlank { null })
        .setAlbumTitle(t.known?.album)
        .apply { t.thumbnail?.let { setArtworkUri(Uri.parse(it)) } }
        .build()

    /** Streams a search result (tap again to pause / resume); [startMs] starts at a chapter. */
    fun play(context: Context, track: Track, startMs: Long = 0) {
        val s = _state.value
        if (s.track?.url == track.url && !s.local && s.error == null) {
            if (startMs > 0) { seekTo(startMs); exo?.play() } else toggle()
            return
        }
        retriedUrl = null
        load(context, track, startMs, fresh = s.track?.url == track.url && s.error != null)
    }

    private var appContext: Context? = null
    /** The song already retried once after an error (so a broken one doesn't loop). */
    private var retriedUrl: String? = null

    /** [fresh] = forget the saved link and make sure the engine is up to date first. */
    /** When the song was tapped (for the playing check). */
    private var tapNs = 0L

    private fun load(context: Context, track: Track, startMs: Long, fresh: Boolean) {
        appContext = context.applicationContext
        tapNs = System.nanoTime()
        loadJob?.cancel()
        exo?.stop()
        queue = listOf(track)
        queueLocal = false
        _state.value = State(track = track, loading = true)
        loadJob = scope.launch {
            try {
                if (fresh) {
                    Engine.forget(track.url)
                    Engine.updateYtDlp(context.applicationContext)
                }
                val st = Engine.stream(track.url)
                val http = httpFactory(st.headers)
                val item = MediaItem.Builder().setUri(st.url).setMediaMetadata(metadata(track))
                    .apply { if (st.isHls) setMimeType(MimeTypes.APPLICATION_M3U8) }.build()
                start(context, listOf(item), 0, http, startMs)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                _state.value = _state.value.copy(loading = false, error = e.message ?: "Can't play this song")
            }
        }
    }

    /** Plays downloaded songs in order, starting at [start]; next / previous go through the list. */
    fun playFiles(context: Context, songs: List<Pair<Uri, Track>>, start: Int) {
        if (songs.isEmpty()) return
        loadJob?.cancel()
        queue = songs.map { it.second }
        queueLocal = true
        val i = start.coerceIn(0, songs.lastIndex)
        _state.value = State(track = queue[i], local = true, loading = true, hasNext = i < queue.lastIndex, hasPrevious = i > 0)
        val items = songs.map { (uri, t) -> MediaItem.Builder().setUri(uri).setMediaMetadata(metadata(t)).build() }
        start(context, items, i, httpFactory(emptyMap()))
    }

    @OptIn(UnstableApi::class)
    private fun httpFactory(headers: Map<String, String>) = DefaultHttpDataSource.Factory()
        .setAllowCrossProtocolRedirects(true)
        .setDefaultRequestProperties(headers)
        .apply { headers["User-Agent"]?.let { setUserAgent(it) } }

    @OptIn(UnstableApi::class)
    private fun start(context: Context, items: List<MediaItem>, index: Int, http: DefaultHttpDataSource.Factory, startMs: Long = 0) {
        val factory = DefaultMediaSourceFactory(DefaultDataSource.Factory(context, http))
        val p = player(context)
        p.setMediaSources(items.map { factory.createMediaSource(it) }, index, startMs)
        p.prepare()
        p.play()
        connectSession(context)
        startTicking()
    }

    private fun startTicking() {
        if (tickJob?.isActive == true) return
        tickJob = scope.launch {
            while (isActive) {
                exo?.let { p ->
                    if (_state.value.track != null) {
                        _state.value = _state.value.copy(positionMs = p.currentPosition, durationMs = p.duration.coerceAtLeast(0))
                    }
                }
                delay(250)
            }
        }
    }

    /** For the store screenshots only. */
    @androidx.annotation.VisibleForTesting
    internal fun showPreview(state: State) {
        _state.value = state
    }

    fun toggle() {
        val p = exo ?: return
        if (p.isPlaying) p.pause() else p.play()
    }

    fun pause() {
        exo?.pause()
    }

    fun next() { exo?.let { if (it.hasNextMediaItem()) it.seekToNextMediaItem() } }

    fun previous() {
        val p = exo ?: return
        if (p.currentPosition > 3000 || !p.hasPreviousMediaItem()) p.seekTo(0) else p.seekToPreviousMediaItem()
    }

    fun seekTo(ms: Long) {
        exo?.seekTo(ms)
        _state.value = _state.value.copy(positionMs = ms)
    }

    fun close() {
        loadJob?.cancel()
        tickJob?.cancel()
        exo?.stop()
        exo?.clearMediaItems()
        queue = emptyList()
        _state.value = State()
        controller?.let { f -> runCatching { if (f.isDone) f.get().release() else f.cancel(true) } }
        controller = null
    }

    /** Stops a downloaded song before files are deleted or changed. */
    fun closeIfLocal() {
        if (_state.value.local) close()
    }

    /** Finds lyrics for the song that is playing (online first; for downloads also the ones saved in the file). */
    fun loadLyrics(context: Context, fileUri: String?, fileName: String?) {
        val t = _state.value.track ?: return
        if (_lyrics.value?.forUrl == t.url && _lyrics.value?.loading == false) return
        if (lyricsCache.containsKey(t.url)) {
            _lyrics.value = LyricsState(t.url, false, lyricsCache[t.url]); return
        }
        _lyrics.value = LyricsState(t.url, true, null)
        scope.launch {
            val found = withContext(Dispatchers.IO) {
                val name = Online.guess(t)
                val online = runCatching { Online.lyrics(name, t.durationSeconds ?: (_state.value.durationMs / 1000.0).takeIf { it > 0 }) }.getOrNull()
                online ?: fileUri?.let { uri ->
                    runCatching {
                        val f = Tags.copyToCache(context, Uri.parse(uri), fileName ?: "song.mp3", "lyrics")
                        Tags.read(context, f).lyrics?.let { Lyrics(it, null) }.also { f.delete() }
                    }.getOrNull()
                }
            }
            lyricsCache[t.url] = found
            if (_state.value.track?.url == t.url) _lyrics.value = LyricsState(t.url, false, found)
        }
    }
}
