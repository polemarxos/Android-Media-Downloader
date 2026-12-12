package com.polemarxos.musicdownloader.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.polemarxos.musicdownloader.engine.DownloadItem
import com.polemarxos.musicdownloader.engine.DownloadStatus
import com.polemarxos.musicdownloader.engine.Downloads
import com.polemarxos.musicdownloader.engine.Links
import com.polemarxos.musicdownloader.engine.Track

@Composable
fun Thumb(url: String?, size: Int = 56) {
    Box(
        Modifier.size(size.dp).clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Filled.MusicNote, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        if (url != null) {
            AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

private fun subtitle(t: Track) =
    listOf(t.uploader, Links.formatDuration(t.durationSeconds)).filter { it.isNotBlank() }.joinToString(" · ")

@Composable
fun ResultList(results: List<Track>, downloads: List<DownloadItem>, onDownload: (Track) -> Unit) {
    LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
        items(results) { t ->
            val state = downloads.lastOrNull { it.track.url == t.url }?.status
            Row(
                Modifier.fillMaxWidth()
                    .clickable(enabled = state == null || state == DownloadStatus.Failed || state == DownloadStatus.Cancelled) { onDownload(t) }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Thumb(t.thumbnail)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(t.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    val sub = subtitle(t)
                    if (sub.isNotEmpty()) {
                        Text(
                            sub, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    when (state) {
                        DownloadStatus.Queued, DownloadStatus.Running ->
                            CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                        DownloadStatus.Done ->
                            Icon(Icons.Filled.CheckCircle, "Downloaded", tint = MaterialTheme.colorScheme.primary)
                        else -> IconButton(onClick = { onDownload(t) }) {
                            Icon(Icons.Filled.Download, "Download", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DownloadsTab() {
    val context = LocalContext.current
    val items by Downloads.items.collectAsState()
    if (items.isEmpty()) {
        CenterMessage("No downloads yet", "Songs you download are saved to Music/Music Downloader.")
        return
    }
    val failed = items.count { it.status == DownloadStatus.Failed }
    val finished = items.count { it.status != DownloadStatus.Queued && it.status != DownloadStatus.Running }
    val active = items.size - finished
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (active > 0) TextButton(onClick = { Downloads.cancelAll() }) { Text("Cancel all") }
            if (failed > 0) TextButton(onClick = { Downloads.retryFailed(context) }) { Text("Retry failed") }
            if (finished > 0) TextButton(onClick = { Downloads.clearFinished() }) { Text("Clear finished") }
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
            items(items.asReversed(), key = { it.id }) { d -> DownloadRow(d) }
        }
    }
}

@Composable
private fun DownloadRow(d: DownloadItem) {
    val context = LocalContext.current
    val open = {
        d.fileUri?.let { uri ->
            try {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(uri), "audio/*")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                )
            } catch (_: ActivityNotFoundException) {
            }
        }
        Unit
    }
    Row(
        Modifier.fillMaxWidth()
            .clickable(enabled = d.status == DownloadStatus.Done) { open() }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Thumb(d.track.thumbnail, 48)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                d.track.known?.let { "${it.artist} - ${it.title}" } ?: d.track.title,
                style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            when (d.status) {
                DownloadStatus.Running -> {
                    Spacer(Modifier.height(4.dp))
                    if (d.progress > 0f) LinearProgressIndicator(progress = { d.progress }, modifier = Modifier.fillMaxWidth())
                    else LinearProgressIndicator(Modifier.fillMaxWidth())
                    Small(d.detail)
                }
                DownloadStatus.Queued -> Small("Waiting…")
                DownloadStatus.Done -> Small("Saved · ${d.detail}")
                DownloadStatus.Failed -> Text(
                    d.error ?: "Failed", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error, maxLines = 3, overflow = TextOverflow.Ellipsis,
                )
                DownloadStatus.Cancelled -> Small("Cancelled")
            }
        }
        Spacer(Modifier.width(4.dp))
        when (d.status) {
            DownloadStatus.Queued, DownloadStatus.Running ->
                IconButton(onClick = { Downloads.cancel(d.id) }) { Icon(Icons.Outlined.Close, "Cancel") }
            DownloadStatus.Done ->
                IconButton(onClick = open) { Icon(Icons.Filled.PlayArrow, "Play", tint = MaterialTheme.colorScheme.primary) }
            DownloadStatus.Failed, DownloadStatus.Cancelled -> Row {
                if (d.status == DownloadStatus.Failed) {
                    Icon(Icons.Filled.ErrorOutline, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 12.dp))
                }
                IconButton(onClick = { Downloads.retry(context, d.id) }) { Icon(Icons.Outlined.Refresh, "Retry") }
            }
        }
    }
}

@Composable
private fun Small(text: String) {
    if (text.isBlank()) return
    Text(
        text, style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
}
