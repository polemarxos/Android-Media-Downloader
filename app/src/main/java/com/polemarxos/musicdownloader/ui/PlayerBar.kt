package com.polemarxos.musicdownloader.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.polemarxos.musicdownloader.MainViewModel
import com.polemarxos.musicdownloader.engine.Library
import com.polemarxos.musicdownloader.engine.Links
import com.polemarxos.musicdownloader.engine.Player

/** The mini player above the bottom bar while something is playing. */
@Composable
fun PlayerBar(vm: MainViewModel) {
    val s by Player.state.collectAsState()
    val track = s.track ?: return
    var dragging by remember { mutableStateOf<Float?>(null) }
    var showLyrics by remember { mutableStateOf(false) }
    val downloads by com.polemarxos.musicdownloader.engine.Downloads.items.collectAsState()
    val localItem = if (s.local) downloads.firstOrNull { it.track.url == track.url || it.fileUri == track.url } else null
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, tonalElevation = 3.dp) {
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().padding(start = 12.dp, top = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Thumb(track.thumbnail, 44)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        track.known?.let { "${it.artist} - ${it.title}" } ?: track.title,
                        style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    val infoVersion by com.polemarxos.musicdownloader.engine.Engine.infoVersion.collectAsState()
                    val chapters = remember(infoVersion, track.url) {
                        if (s.local) emptyList() else com.polemarxos.musicdownloader.engine.Engine.cachedInfo(track.url)?.chapters.orEmpty()
                    }
                    val chapter = chapters.lastOrNull { it.start * 1000 <= s.positionMs }
                    val sub = when {
                        s.error != null -> s.error!!
                        s.loading && s.positionMs == 0L -> "Loading…"
                        else -> "${Links.formatDuration(s.positionMs / 1000.0).ifEmpty { "0:00" }} / ${Links.formatDuration(s.durationMs / 1000.0)}" +
                            (chapter?.let { " · " + com.polemarxos.musicdownloader.engine.Chapters.cleanTitle(it.title) } ?: "")
                    }
                    Text(
                        sub, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = if (s.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (s.loading) {
                    CircularProgressIndicator(Modifier.padding(12.dp).size(24.dp), strokeWidth = 2.dp)
                } else {
                    IconButton(onClick = { Player.toggle() }, enabled = s.error == null) {
                        Icon(if (s.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (s.playing) "Pause" else "Play")
                    }
                }
                IconButton(onClick = { Player.close() }) { Icon(Icons.Rounded.Close, "Close player") }
            }
            // Second row: lyrics, previous, seek bar, next – so the song title keeps its room.
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { showLyrics = true }) { Icon(Icons.Rounded.Lyrics, "Lyrics") }
                val infoV by com.polemarxos.musicdownloader.engine.Engine.infoVersion.collectAsState()
                val hasChapters = remember(infoV, track.url) {
                    !s.local && (com.polemarxos.musicdownloader.engine.Engine.cachedInfo(track.url)?.chapters?.size ?: 0) >= 2
                }
                if (hasChapters) IconButton(onClick = { vm.openChapters(track) }) {
                    Icon(Icons.AutoMirrored.Rounded.FormatListBulleted, "Chapters")
                }
                IconButton(onClick = { Player.previous() }, enabled = s.hasPrevious || s.positionMs > 3000) {
                    Icon(Icons.Rounded.SkipPrevious, "Previous")
                }
                if (s.durationMs > 0) {
                    Slider(
                        value = dragging ?: (s.positionMs.toFloat() / s.durationMs).coerceIn(0f, 1f),
                        onValueChange = { dragging = it },
                        onValueChangeFinished = {
                            dragging?.let { Player.seekTo((it * s.durationMs).toLong()) }
                            dragging = null
                        },
                        modifier = Modifier.weight(1f).height(28.dp),
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
                IconButton(onClick = { Player.next() }, enabled = s.hasNext) { Icon(Icons.Rounded.SkipNext, "Next") }
                if (!s.local) {
                    DownloadChoice(vm, { video -> vm.download(track, video) }) { click ->
                        IconButton(onClick = click) {
                            Icon(Icons.Rounded.Download, "Download", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
    if (showLyrics) LyricsSheet(localItem?.fileUri, localItem?.fileName) { showLyrics = false }
}

/** "You already have this song" before downloading. */
@Composable
fun DuplicateDialog(vm: MainViewModel) {
    val q = vm.duplicate ?: return
    AlertDialog(
        onDismissRequest = { vm.dismissDuplicate() },
        icon = { Icon(Icons.Rounded.ContentCopy, null) },
        title = { Text("Already downloaded") },
        text = { Text("You already have this song:\n\n${q.existing}\n\nDownload it again?") },
        confirmButton = { TextButton(onClick = { vm.downloadAnyway() }) { Text("Download again") } },
        dismissButton = { TextButton(onClick = { vm.dismissDuplicate() }) { Text("Cancel") } },
    )
}

/** Finds the same song saved more than once in Music/Music Downloader. Extra copies are pre-selected. */
@Composable
fun DuplicatesFinder(vm: MainViewModel) {
    if (!vm.showDuplicates) return
    val songs by Library.songs.collectAsState()
    val groups = remember(songs) { Library.duplicateGroups() }
    val chosen = remember(groups) { mutableStateListOf<String>().apply { groups.forEach { g -> g.drop(1).forEach { add(it.uri.toString()) } } } }
    AlertDialog(
        onDismissRequest = { vm.showDuplicates = false },
        icon = { Icon(Icons.Rounded.ContentCopy, null) },
        title = { Text(if (groups.isEmpty()) "No duplicates" else "${groups.size} songs saved more than once") },
        text = {
            if (groups.isEmpty()) {
                Text("Every song in ${com.polemarxos.musicdownloader.engine.MusicStore.folderLabel(null)} is there only once (${songs.size} songs checked).")
            } else {
                Column {
                    Text(
                        "The best copy (biggest file) is kept. Selected files will be deleted.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    LazyColumn(Modifier.heightIn(max = 380.dp)) {
                        items(groups) { g ->
                            HorizontalDivider(Modifier.padding(vertical = 6.dp))
                            g.forEach { song ->
                                val key = song.uri.toString()
                                Row(
                                    Modifier.fillMaxWidth().clickable { if (key in chosen) chosen.remove(key) else chosen.add(key) },
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Checkbox(checked = key in chosen, onCheckedChange = { if (it) chosen.add(key) else chosen.remove(key) })
                                    Column {
                                        Text(song.name, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                                        Text(
                                            listOfNotNull(
                                                song.folder.ifEmpty { null },
                                                Links.formatDuration(song.durationMs / 1000.0).ifEmpty { null },
                                                "%.1f MB".format(song.size / 1048576.0),
                                            ).joinToString(" · "),
                                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (groups.isNotEmpty()) {
                TextButton(enabled = chosen.isNotEmpty(), onClick = {
                    vm.showDuplicates = false
                    vm.deleteSongs(chosen.map { android.net.Uri.parse(it) })
                }) { Text("Delete ${chosen.size}", color = MaterialTheme.colorScheme.error) }
            }
        },
        dismissButton = { TextButton(onClick = { vm.showDuplicates = false }) { Text(if (groups.isEmpty()) "OK" else "Cancel") } },
    )
}
