package com.polemarxos.musicdownloader.ui

import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.polemarxos.musicdownloader.MainViewModel
import com.polemarxos.musicdownloader.engine.DownloadItem
import com.polemarxos.musicdownloader.engine.DownloadStatus
import com.polemarxos.musicdownloader.engine.Downloads
import com.polemarxos.musicdownloader.engine.Library
import com.polemarxos.musicdownloader.engine.Links
import com.polemarxos.musicdownloader.engine.Player
import com.polemarxos.musicdownloader.engine.Track

@Composable
fun Thumb(url: String?, size: Int = 56, wide: Boolean = false, badge: String? = null, overlay: (@Composable () -> Unit)? = null) {
    Box(
        (if (wide) Modifier.width((size * 2).dp).height((size * 9 / 8).dp) else Modifier.size(size.dp)).clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Rounded.MusicNote, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        if (url != null) {
            AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        if (!badge.isNullOrEmpty() && overlay == null) {
            Text(
                badge, color = Color.White, style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp)
                    .background(Color.Black.copy(alpha = 0.75f), RoundedCornerShape(4.dp)).padding(horizontal = 4.dp, vertical = 1.dp),
            )
        }
        if (overlay != null) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
                overlay()
            }
        }
    }
}

private fun subtitle(t: Track) =
    listOf(t.uploader, Links.formatDuration(t.durationSeconds)).filter { it.isNotBlank() }.joinToString(" · ")

/** Search results: tap = listen, download icon = download, long-press = select several to download. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ResultList(vm: MainViewModel, results: List<Track>, videos: Boolean = false, isVideo: ((Track) -> Boolean)? = null, labels: Boolean = true) {
    // Narrow screen or big text: smaller video pictures, so titles keep their room.
    val compact = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp /
        androidx.compose.ui.platform.LocalDensity.current.fontScale < 330
    val downloads by Downloads.items.collectAsState()
    val library by Library.songs.collectAsState()
    val player by Player.state.collectAsState()
    val infoVersion by com.polemarxos.musicdownloader.engine.Engine.infoVersion.collectAsState()
    val haptics = LocalHapticFeedback.current
    var selected by remember(results) { mutableStateOf(emptySet<String>()) }
    val selecting = selected.isNotEmpty()
    Column(Modifier.fillMaxSize()) {
        if (selecting) {
            Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { selected = emptySet() }) { Icon(Icons.Rounded.Close, "Stop selecting") }
                        Text("${selected.size} selected", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        IconButton(onClick = { selected = results.map { it.url }.toSet() }) { Icon(Icons.Rounded.SelectAll, "Select all") }
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        androidx.compose.material3.FilledTonalButton(
                            onClick = { vm.downloadMany(results.filter { it.url in selected }, video = false); selected = emptySet() },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.MusicNote, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Music", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        androidx.compose.material3.FilledTonalButton(
                            onClick = { vm.downloadMany(results.filter { it.url in selected }, video = true); selected = emptySet() },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.Movie, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Video", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
            items(results) { t ->
                val state = downloads.lastOrNull { it.track.url == t.url }?.status
                val inLibrary = remember(library, t) { Library.findCopy(t) != null }
                val current = player.track?.url == t.url && !player.local
                val isSelected = t.url in selected
                val toggle = { selected = if (isSelected) selected - t.url else selected + t.url }
                Row(
                    Modifier.fillMaxWidth()
                        .background(
                            when {
                                isSelected -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
                                current -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                                else -> Color.Transparent
                            }
                        )
                        // Finger down: start getting it ready, so it plays sooner when the tap ends.
                        .pointerInput(t.url) {
                            awaitEachGesture { awaitFirstDown(requireUnconsumed = false); vm.warm(t) }
                        }
                        .combinedClickable(
                            onClick = { if (selecting) toggle() else vm.tap(t) },
                            onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); toggle() },
                        )
                        .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val wide = isVideo?.invoke(t) ?: videos
                    Thumb(t.thumbnail, size = if (wide) (if (compact) 44 else 56) else 56, wide = wide,
                        badge = if (wide) Links.formatDuration(t.durationSeconds) else null, overlay = when {
                        isSelected -> ({ Icon(Icons.Rounded.CheckCircle, "Selected", tint = Color.White) })
                        !current -> null
                        else -> ({
                            when {
                                player.loading -> CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = Color.White)
                                player.playing -> Icon(Icons.Rounded.GraphicEq, "Playing", tint = Color.White)
                                else -> Icon(Icons.Rounded.PlayArrow, "Paused", tint = Color.White)
                            }
                        })
                    })
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(t.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val sub = if (wide) t.uploader else subtitle(t)
                        if (isVideo != null && labels) {
                            // Mixed list: say what each result is.
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    if (wide) "VIDEO" else "SONG", style = MaterialTheme.typography.labelSmall,
                                    color = if (wide) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.background(
                                        if (wide) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.primaryContainer,
                                        RoundedCornerShape(4.dp),
                                    ).padding(horizontal = 4.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                if (sub.isNotEmpty()) Small(sub)
                            }
                        } else if (sub.isNotEmpty()) Small(sub)
                        if (inLibrary || state == DownloadStatus.Done) {
                            Text("In your music", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                        val chapters = remember(infoVersion, t.url) {
                            com.polemarxos.musicdownloader.engine.Engine.cachedInfo(t.url)?.chapters?.size ?: 0
                        }
                        if (chapters >= 2) {
                            Text(
                                "$chapters chapters ›", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.clickable { vm.openChapters(t) }.padding(vertical = 2.dp),
                            )
                        }
                    }
                    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                        when {
                            selecting -> Unit
                            t.url in vm.checking || state == DownloadStatus.Queued || state == DownloadStatus.Running ->
                                CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                            else -> DownloadChoice(vm, { video -> vm.download(t, video) }, videoFirst = wide) { click ->
                                IconButton(onClick = click) {
                                    if (state == DownloadStatus.Done) Icon(Icons.Rounded.DownloadDone, "Downloaded", tint = MaterialTheme.colorScheme.primary)
                                    else Icon(Icons.Rounded.Download, "Download", tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
            }
            if (vm.canLoadMore) {
                item {
                    Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                        if (vm.loadingMore) CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.dp)
                        else TextButton(onClick = { vm.loadMore() }) { Text("Load more") }
                    }
                }
            }
        }
    }
}

/** Downloads: tap a finished song to play it; long-press to select songs and delete them. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DownloadsTab(vm: MainViewModel) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val items by Downloads.items.collectAsState()
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var confirmDelete by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val validSelection = selected.filter { id -> items.any { it.id == id } }.toSet()
    val selecting = validSelection.isNotEmpty()

    if (items.isEmpty()) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { vm.showDuplicates = true }) { Text("Find duplicates") }
            }
            CenterMessage("No downloads yet", "Songs you download are saved to ${com.polemarxos.musicdownloader.engine.MusicStore.folderLabel(null)}.", icon = true)
        }
        return
    }
    val failed = items.count { it.status == DownloadStatus.Failed }
    val finished = items.count { it.status != DownloadStatus.Queued && it.status != DownloadStatus.Running }
    val active = items.size - finished
    val selectable = items.filter { it.status != DownloadStatus.Running && it.status != DownloadStatus.Queued }

    Column(Modifier.fillMaxSize()) {
        Surface(color = if (selecting) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface) {
            Row(
                Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (selecting) {
                    IconButton(onClick = { selected = emptySet() }) { Icon(Icons.Rounded.Close, "Stop selecting") }
                    Text("${validSelection.size} selected", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = { selected = selectable.map { it.id }.toSet() }) { Icon(Icons.Rounded.SelectAll, "Select all") }
                    IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Rounded.DeleteOutline, "Delete") }
                } else {
                    Text(
                        if (active > 0 || failed > 0) "" else "Long-press to select", Modifier.weight(1f).padding(start = 12.dp),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    if (active > 0) TextButton(onClick = { Downloads.cancelAll() }) { Text("Cancel all") }
                    if (failed > 0) TextButton(onClick = { Downloads.retryFailed(context) }) { Text("Retry failed") }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "More") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            if (selectable.isNotEmpty()) DropdownMenuItem(text = { Text("Select all") }, onClick = {
                                menu = false; selected = selectable.map { it.id }.toSet()
                            })
                            DropdownMenuItem(text = { Text("Find duplicates") }, onClick = { menu = false; vm.showDuplicates = true })
                            if (finished > 0) DropdownMenuItem(text = { Text("Clear finished from list") }, onClick = {
                                menu = false; Downloads.clearFinished()
                            })
                        }
                    }
                }
            }
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
            items(items.asReversed(), key = { it.id }) { d ->
                val canSelect = d.status != DownloadStatus.Running && d.status != DownloadStatus.Queued
                val isSelected = d.id in validSelection
                val toggle = { selected = if (isSelected) validSelection - d.id else validSelection + d.id }
                DownloadRow(
                    d = d,
                    selecting = selecting,
                    selected = isSelected,
                    modifier = Modifier.combinedClickable(
                        onClick = {
                            when {
                                selecting -> if (canSelect) toggle()
                                d.status == DownloadStatus.Done -> vm.playDownload(d)
                            }
                        },
                        onLongClick = {
                            if (canSelect) {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                toggle()
                            }
                        },
                    ),
                    onRetry = { Downloads.retry(context, d.id) },
                    onCancel = { Downloads.cancel(d.id) },
                    onPlay = { vm.playDownload(d) },
                    onEdit = { vm.openTagEditor(d) },
                    onShare = {
                        d.fileUri?.let { uri ->
                            val send = android.content.Intent(android.content.Intent.ACTION_SEND)
                                .setType(if (d.video) "video/*" else "audio/*")
                                .putExtra(android.content.Intent.EXTRA_STREAM, android.net.Uri.parse(uri))
                                .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            runCatching { context.startActivity(android.content.Intent.createChooser(send, "Share song")) }
                        }
                    },
                    onDelete = { selected = setOf(d.id); confirmDelete = true },
                )
            }
        }
    }

    if (confirmDelete) {
        val chosen = items.filter { it.id in validSelection }
        val withFiles = chosen.count { it.fileUri != null }
        var alsoFiles by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            icon = { Icon(Icons.Rounded.DeleteOutline, null) },
            title = { Text(if (chosen.size == 1) "Delete 1 song?" else "Delete ${chosen.size} songs?") },
            text = {
                Column {
                    Text("They are removed from this list.")
                    if (withFiles > 0) {
                        Row(
                            Modifier.fillMaxWidth().clickable { alsoFiles = !alsoFiles },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = alsoFiles, onCheckedChange = { alsoFiles = it })
                            Text("Also delete the music files from the phone ($withFiles)")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    vm.deleteDownloads(validSelection, alsoFiles && withFiles > 0)
                    selected = emptySet()
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun DownloadRow(
    d: DownloadItem,
    selecting: Boolean,
    selected: Boolean,
    modifier: Modifier,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
    onPlay: () -> Unit,
    onEdit: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    val player by Player.state.collectAsState()
    val current = player.local && player.track?.url == d.track.url
    Row(
        modifier.fillMaxWidth()
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f) else Color.Transparent)
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Thumb(
            d.track.thumbnail, 48,
            overlay = when {
                selected -> ({ Icon(Icons.Rounded.CheckCircle, "Selected", tint = Color.White) })
                current && player.playing -> ({ Icon(Icons.Rounded.GraphicEq, "Playing", tint = Color.White) })
                else -> null
            },
        )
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
                DownloadStatus.Queued -> Small(if (d.video) "Video · waiting…" else "Waiting…")
                DownloadStatus.Done -> Small((if (d.video) "Video · " else "") + "Saved · ${d.detail}")
                DownloadStatus.Failed -> Text(
                    d.error ?: "Failed", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error, maxLines = 3, overflow = TextOverflow.Ellipsis,
                )
                DownloadStatus.Cancelled -> Small("Cancelled")
            }
        }
        Spacer(Modifier.width(4.dp))
        if (selecting) {
            Spacer(Modifier.size(48.dp))
        } else when (d.status) {
            DownloadStatus.Queued, DownloadStatus.Running ->
                IconButton(onClick = onCancel) { Icon(Icons.Rounded.Close, "Cancel") }
            DownloadStatus.Done -> Box {
                var menu by remember { mutableStateOf(false) }
                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "More") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(if (current && player.playing) "Pause" else "Play") },
                        leadingIcon = { Icon(if (current && player.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null) },
                        onClick = { menu = false; if (current) Player.toggle() else onPlay() },
                    )
                    if (!d.video) DropdownMenuItem(text = { Text("Edit tags & lyrics") }, leadingIcon = { Icon(Icons.Rounded.Edit, null) },
                        onClick = { menu = false; onEdit() })
                    DropdownMenuItem(text = { Text("Share") }, leadingIcon = { Icon(Icons.Rounded.Share, null) },
                        onClick = { menu = false; onShare() })
                    DropdownMenuItem(text = { Text("Delete") }, leadingIcon = { Icon(Icons.Rounded.DeleteOutline, null) },
                        onClick = { menu = false; onDelete() })
                }
            }
            DownloadStatus.Failed, DownloadStatus.Cancelled -> Row(verticalAlignment = Alignment.CenterVertically) {
                if (d.status == DownloadStatus.Failed) Icon(Icons.Rounded.ErrorOutline, null, tint = MaterialTheme.colorScheme.error)
                IconButton(onClick = onRetry) { Icon(Icons.Rounded.Refresh, "Retry") }
            }
        }
    }
}

@Composable
internal fun Small(text: String) {
    if (text.isBlank()) return
    Text(
        text, style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
}
