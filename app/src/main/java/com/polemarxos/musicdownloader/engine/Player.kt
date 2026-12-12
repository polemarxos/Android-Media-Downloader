package com.polemarxos.musicdownloader.engine

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player as MediaPlayer
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** The little in-app player: listen to a search result (streamed) or a downloaded song. Main thread only. */
object Player {
    data class State(
        val track: Track? = null,
        /** True for a downloaded file (no download button in the player). */
        val local: Boolean = false,
        val loading: Boolean = false,
        val playing: Boolean = false,
        val positionMs: Long = 0,
        val durationMs: Long = 0,
        val error: String? = null,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var exo: ExoPlayer? = null
    private var loadJob: Job? = null
    private var tickJob: Job? = null

    @OptIn(UnstableApi::class)
    private fun player(context: Context): ExoPlayer = exo ?: ExoPlayer.Builder(context.applicationContext).build().also { p ->
        p.setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
            /* handleAudioFocus = */ true,
        )
        p.setHandleAudioBecomingNoisy(true)
        p.addListener(object : MediaPlayer.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _state.value = _state.value.copy(playing = isPlaying)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    MediaPlayer.STATE_READY -> _state.value = _state.value.copy(loading = false, durationMs = p.duration.coerceAtLeast(0))
                    MediaPlayer.STATE_BUFFERING -> _state.value = _state.value.copy(loading = true)
                    MediaPlayer.STATE_ENDED -> { p.seekTo(0); p.pause() }
                    else -> Unit
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                _state.value = _state.value.copy(loading = false, playing = false, error = "Can't play this song (${error.errorCodeName})")
            }
        })
        exo = p
    }

    /** Streams a search result. */
    fun play(context: Context, track: Track) {
        if (_state.value.track?.url == track.url && !_state.value.local && _state.value.error == null) {
            toggle(); return
        }
        loadJob?.cancel()
        exo?.stop()
        _state.value = State(track = track, loading = true)
        loadJob = scope.launch {
            try {
                val s = Engine.stream(track.url)
                start(context, Uri.parse(s.url), s.headers, if (s.isHls) MimeTypes.APPLICATION_M3U8 else null)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                _state.value = _state.value.copy(loading = false, error = e.message ?: "Can't play this song")
            }
        }
    }

    /** Plays a downloaded song. */
    fun playFile(context: Context, uri: Uri, track: Track) {
        loadJob?.cancel()
        _state.value = State(track = track, local = true, loading = true)
        start(context, uri, emptyMap(), null)
    }

    @OptIn(UnstableApi::class)
    private fun start(context: Context, uri: Uri, headers: Map<String, String>, mime: String?) {
        val http = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setDefaultRequestProperties(headers)
            .apply { headers["User-Agent"]?.let { setUserAgent(it) } }
        val factory = DefaultMediaSourceFactory(DefaultDataSource.Factory(context, http))
        val item = MediaItem.Builder().setUri(uri).apply { if (mime != null) setMimeType(mime) }.build()
        val p = player(context)
        p.setMediaSource(factory.createMediaSource(item))
        p.prepare()
        p.play()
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
                delay(500)
            }
        }
    }

    fun toggle() {
        val p = exo ?: return
        if (p.isPlaying) p.pause() else p.play()
    }

    fun pause() {
        exo?.pause()
    }

    fun seekTo(ms: Long) {
        exo?.seekTo(ms)
        _state.value = _state.value.copy(positionMs = ms)
    }

    fun close() {
        loadJob?.cancel()
        tickJob?.cancel()
        exo?.stop()
        _state.value = State()
    }

    /** Stops a downloaded song before files are deleted. */
    fun closeIfLocal() {
        if (_state.value.local) close()
    }
}
