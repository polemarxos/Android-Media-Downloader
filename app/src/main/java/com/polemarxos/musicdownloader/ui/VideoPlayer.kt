package com.polemarxos.musicdownloader.ui

import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.ui.PlayerView
import com.polemarxos.musicdownloader.MainViewModel
import com.polemarxos.musicdownloader.MainViewModel.VideoSource
import com.polemarxos.musicdownloader.engine.Engine

/**
 * Full-screen video player: a downloaded video, or a video streamed from the web (picture + sound, up to 720p).
 * Streamed videos have Download and "Listen only" buttons.
 */
@OptIn(UnstableApi::class)
@Composable
fun VideoPlayer(vm: MainViewModel, source: VideoSource, onClose: () -> Unit) {
    val context = LocalContext.current
    val player = remember(source) { ExoPlayer.Builder(context).build().apply { playWhenReady = true } }
    var loading by remember(source) { mutableStateOf(source is VideoSource.Web) }
    var error by remember(source) { mutableStateOf<String?>(null) }
    // YouTube refused the link (expired, or made by an older engine): once, get a fresh one and try again.
    var attempt by remember(source) { mutableStateOf(0) }
    DisposableEffect(player) {
        val listener = object : androidx.media3.common.Player.Listener {
            override fun onPlayerError(e: androidx.media3.common.PlaybackException) {
                if (source is VideoSource.Web && attempt == 0) {
                    loading = true
                    attempt = 1
                } else {
                    error = e.errorCodeName
                }
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener); player.release() }
    }

    LaunchedEffect(source, attempt) {
        when (source) {
            is VideoSource.File -> {
                player.setMediaItem(MediaItem.fromUri(source.uri))
                player.prepare()
            }
            is VideoSource.Web -> try {
                if (attempt > 0) {
                    Engine.forget(source.track.url)
                    Engine.updateYtDlp(context.applicationContext)
                }
                val s = Engine.videoStream(source.track.url)
                val http = DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true)
                    .setDefaultRequestProperties(s.headers).apply { s.headers["User-Agent"]?.let { setUserAgent(it) } }
                val factory = DefaultMediaSourceFactory(DefaultDataSource.Factory(context, http))
                fun item(url: String) = MediaItem.Builder().setUri(url).apply { if (s.isHls) setMimeType(MimeTypes.APPLICATION_M3U8) }.build()
                val video = factory.createMediaSource(item(s.videoUrl))
                player.setMediaSource(if (s.audioUrl != null) MergingMediaSource(video, factory.createMediaSource(item(s.audioUrl))) else video)
                player.prepare()
                player.play()
                loading = false
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                loading = false
                error = e.message ?: "Can't play this video"
            }
        }
    }

    val title = when (source) {
        is VideoSource.File -> source.title
        is VideoSource.Web -> source.track.title
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        this.player = player
                        setShowSubtitleButton(true)
                        setShowNextButton(false)
                        setShowPreviousButton(false)
                        keepScreenOn = true
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
            when {
                loading -> Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = Color.White)
                    Text("Loading the video…", color = Color.White, modifier = Modifier.padding(top = 12.dp))
                }
                error != null -> Text(
                    "Can't play this video:\n$error", color = Color.White, textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.Center).padding(32.dp),
                )
            }
            // Top bar: close, title and (for web videos) download / listen only.
            Row(
                Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.7f), Color.Transparent)))
                    .statusBarsPadding().padding(4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Close video", tint = Color.White) }
                Text(title, color = Color.White, style = MaterialTheme.typography.titleSmall, maxLines = 2,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (source is VideoSource.Web) {
                    IconButton(onClick = { onClose(); vm.play(source.track) }) {
                        Icon(Icons.Rounded.Headphones, "Listen only", tint = Color.White)
                    }
                    DownloadChoice(vm, { video -> vm.download(source.track, video) }, videoFirst = true) { click ->
                        IconButton(onClick = click) { Icon(Icons.Rounded.Download, "Download", tint = Color.White) }
                    }
                }
            }
        }
    }
}
