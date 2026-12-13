package com.polemarxos.musicdownloader.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.polemarxos.musicdownloader.MainViewModel
import com.polemarxos.musicdownloader.engine.Chapters
import com.polemarxos.musicdownloader.engine.Links
import com.polemarxos.musicdownloader.engine.Player

/**
 * The chapters of a song or video: tap one to play from there, tick some and download them
 * as separate songs or videos – or download the whole thing as one file.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChaptersSheet(vm: MainViewModel) {
    val q = vm.chapterQuestion ?: return
    val player by Player.state.collectAsState()
    val selected = remember(q) { mutableStateListOf(*Array(q.chapters.size) { true }) }
    val chosen = q.chapters.filterIndexed { i, _ -> selected[i] }
    val playingThis = player.track?.url == q.track.url && !player.local
    val current = if (playingThis) q.chapters.indexOfLast { it.start * 1000 <= player.positionMs } else -1
    ModalBottomSheet(onDismissRequest = { vm.dismissChapters() }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        // The list scrolls; the download buttons stay visible at the bottom.
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.92f).padding(horizontal = 20.dp).navigationBarsPadding()) {
            Text(
                "${q.chapters.size} chapters", style = MaterialTheme.typography.titleLarge,
            )
            Text(
                q.track.known?.let { "${it.artist} - ${it.title}" } ?: q.track.title,
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Text(
                "Tap a chapter to play from there. Ticked chapters are downloaded as separate files.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { for (i in selected.indices) selected[i] = true }) { Text("All") }
                TextButton(onClick = { for (i in selected.indices) selected[i] = false }) { Text("None") }
            }
            HorizontalDivider()
            LazyColumn(Modifier.weight(1f)) {
                itemsIndexed(q.chapters) { i, c ->
                    Row(
                        Modifier.fillMaxWidth().clickable { vm.playChapter(q.track, c) }.padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = selected[i], onCheckedChange = { selected[i] = it })
                        Column(Modifier.weight(1f)) {
                            Text(
                                "${i + 1}. " + Chapters.cleanTitle(c.title), maxLines = 2, overflow = TextOverflow.Ellipsis,
                                color = if (i == current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                "${Links.formatDuration(c.start).ifEmpty { "0:00" }} – ${Links.formatDuration(c.end)}  (${Links.formatDuration(c.end - c.start)})",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { vm.playChapter(q.track, c) }) {
                            Icon(
                                if (i == current && player.playing) Icons.Rounded.GraphicEq else Icons.Rounded.PlayArrow,
                                "Play from here", tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
            HorizontalDivider()
            Text(
                if (chosen.isEmpty()) "Tick chapters to download them" else "Download ${chosen.size} chapter${if (chosen.size == 1) "" else "s"} as:",
                style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 10.dp, bottom = 6.dp),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = { vm.downloadChapters(q.track, chosen, video = false) }, enabled = chosen.isNotEmpty(),
                    modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.MusicNote, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Songs", maxLines = 1)
                }
                FilledTonalButton(onClick = { vm.downloadChapters(q.track, chosen, video = true) }, enabled = chosen.isNotEmpty(),
                    modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Movie, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Videos", maxLines = 1)
                }
            }
            DownloadChoice(vm, { video -> vm.downloadWhole(q.track, video) }, videoFirst = q.video == true) { click ->
                TextButton(onClick = {
                    // Asked from a Music or Video download: keep that choice.
                    when (q.video) {
                        true -> vm.downloadWhole(q.track, true)
                        false -> vm.downloadWhole(q.track, false)
                        null -> click()
                    }
                }, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        when (q.video) {
                            true -> "Download the whole video as one file"
                            false -> "Download the whole thing as one file"
                            null -> "Download the whole thing as one file…"
                        },
                        maxLines = 2,
                    )
                }
            }
            Spacer(Modifier.size(12.dp))
        }
    }
}
