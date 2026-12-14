package com.polemarxos.musicdownloader.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NorthWest
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.polemarxos.musicdownloader.MainViewModel
import com.polemarxos.musicdownloader.engine.Followed
import com.polemarxos.musicdownloader.engine.Online
import com.polemarxos.musicdownloader.engine.Player
import com.polemarxos.musicdownloader.engine.SongTags

/** Recent searches and YouTube suggestions under the search box. */
@Composable
fun SuggestionList(
    recent: List<String>,
    online: List<String>,
    onPick: (String) -> Unit,
    onFill: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClear: (() -> Unit)?,
) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
        if (onClear != null && recent.isNotEmpty()) {
            item {
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Recent searches", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    TextButton(onClick = onClear) { Text("Clear") }
                }
            }
        }
        items(recent) { r -> SuggestionRow(Icons.Rounded.History, r, { onPick(r) }, { onFill(r) }, { onRemove(r) }) }
        items(online) { r -> SuggestionRow(Icons.Rounded.Search, r, { onPick(r) }, { onFill(r) }, null) }
    }
}

@Composable
private fun SuggestionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    onPick: () -> Unit,
    onFill: () -> Unit,
    onRemove: (() -> Unit)?,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onPick).padding(start = 20.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(16.dp))
        Text(text, Modifier.weight(1f).padding(vertical = 12.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (onRemove != null) IconButton(onClick = onRemove) { Icon(Icons.Rounded.Close, "Remove", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        IconButton(onClick = onFill) { Icon(Icons.Rounded.NorthWest, "Edit", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

/** Followed playlists: "Sync" downloads the songs added since last time. */
@Composable
fun PlaylistsTab(vm: MainViewModel) {
    val list by Followed.list.collectAsState()
    if (list.isEmpty()) {
        CenterMessage(
            "No followed playlists",
            "Paste a YouTube, SoundCloud or Spotify playlist link in Search and tick “Follow this playlist”. " +
                "Sync then downloads only the songs that are new.",
            icon = true,
        )
        return
    }
    val anySyncing = list.any { it.syncing }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (list.size == 1) "1 playlist" else "${list.size} playlists", Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = { vm.syncAll() }, enabled = !anySyncing) {
                Icon(Icons.Rounded.Sync, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Sync all")
            }
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
            items(list, key = { it.url }) { p ->
                var menu by remember { mutableStateOf(false) }
                var confirm by remember { mutableStateOf(false) }
                Row(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Thumb(null, 48)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val info = buildString {
                            append("${p.songCount} songs")
                            if (p.lastSync > 0) append(" · synced ${ago(p.lastSync)}")
                            if (p.lastNew > 0) append(" · ${p.lastNew} new")
                        }
                        Small(info)
                        p.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, maxLines = 2) }
                    }
                    if (p.syncing) CircularProgressIndicator(Modifier.padding(12.dp).size(24.dp), strokeWidth = 2.dp)
                    else IconButton(onClick = { vm.syncPlaylist(p.url) }) { Icon(Icons.Rounded.Sync, "Sync", tint = MaterialTheme.colorScheme.primary) }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "More") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("Stop following") }, onClick = { menu = false; confirm = true })
                        }
                    }
                }
                if (confirm) {
                    AlertDialog(
                        onDismissRequest = { confirm = false },
                        title = { Text("Stop following?") },
                        text = { Text("“${p.title}” will no longer be synced. Songs you already downloaded stay.") },
                        confirmButton = { TextButton(onClick = { confirm = false; vm.unfollow(p.url) }) { Text("Stop following") } },
                        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
                    )
                }
            }
        }
    }
}

private fun ago(time: Long): String {
    val min = (System.currentTimeMillis() - time) / 60_000
    return when {
        min < 1 -> "just now"
        min < 60 -> "$min min ago"
        min < 48 * 60 -> "${min / 60} h ago"
        else -> "${min / (24 * 60)} days ago"
    }
}

/** Edit title, artist, album, year, genre, track number and lyrics; "Find online" fills them in. */
@Composable
fun TagEditor(vm: MainViewModel) {
    val e = vm.tagEdit ?: return
    var title by remember(e.tags) { mutableStateOf(e.tags.title.orEmpty()) }
    var artist by remember(e.tags) { mutableStateOf(e.tags.artist.orEmpty()) }
    var album by remember(e.tags) { mutableStateOf(e.tags.album.orEmpty()) }
    var year by remember(e.tags) { mutableStateOf(e.tags.year.orEmpty()) }
    var genre by remember(e.tags) { mutableStateOf(e.tags.genre.orEmpty()) }
    var track by remember(e.tags) { mutableStateOf(e.tags.track.orEmpty()) }
    var lyrics by remember(e.tags) { mutableStateOf(e.tags.lyrics.orEmpty()) }
    fun current() = SongTags(title, artist, album, year, genre, track, lyrics)
    val busy = e.busy != null
    AlertDialog(
        onDismissRequest = { if (!busy) vm.closeTagEditor() },
        title = { Text("Edit tags") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(e.item.fileName ?: e.item.track.title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (e.newCover != null) {
                    Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        AsyncImage(model = e.newCover, contentDescription = "New cover", modifier = Modifier.size(72.dp))
                        Spacer(Modifier.width(12.dp))
                        Text("New album cover", style = MaterialTheme.typography.bodySmall)
                    }
                }
                Field("Title", title) { title = it }
                Field("Artist", artist) { artist = it }
                Field("Album", album) { album = it }
                Row {
                    Box(Modifier.weight(1f)) { Field("Year", year, KeyboardType.Number) { year = it } }
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.weight(1f)) { Field("Track no.", track, KeyboardType.Number) { track = it } }
                }
                Field("Genre", genre) { genre = it }
                OutlinedTextField(
                    value = lyrics, onValueChange = { lyrics = it }, label = { Text("Lyrics") },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 240.dp).padding(top = 4.dp),
                    enabled = !busy,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { vm.findTagsOnline(current()) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                    Text("Find album info & lyrics online")
                }
                e.busy?.let {
                    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(it, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { vm.saveTags(current()) }, enabled = !busy && e.file != null) { Text("Save") } },
        dismissButton = { TextButton(onClick = { vm.closeTagEditor() }, enabled = !busy) { Text("Cancel") } },
    )
}

@Composable
private fun Field(label: String, value: String, type: KeyboardType = KeyboardType.Text, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = type),
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
    )
}

/** Lyrics of the song that is playing; synced lyrics follow the music. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LyricsSheet(fileUri: String?, fileName: String?, onClose: () -> Unit) {
    val context = LocalContext.current
    val player by Player.state.collectAsState()
    val ly by Player.lyrics.collectAsState()
    val track = player.track
    LaunchedEffect(track?.url) { Player.loadLyrics(context, fileUri, fileName) }
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().fillMaxHeight(0.85f).padding(horizontal = 24.dp)) {
            Text(track?.known?.let { "${it.artist} - ${it.title}" } ?: track?.title.orEmpty(),
                style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            HorizontalDivider(Modifier.padding(vertical = 12.dp))
            val state = ly
            when {
                state == null || state.loading || state.forUrl != track?.url -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                state.lyrics == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No lyrics found for this song.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                state.lyrics.synced != null -> {
                    // "Earlier / later" moves the lyrics for this song (videos often have an intro the album version hasn't).
                    val key = fileUri ?: track?.url.orEmpty()
                    val prefs = remember { context.getSharedPreferences("lyrics_offsets", android.content.Context.MODE_PRIVATE) }
                    var offset by remember(key) { mutableStateOf(prefs.getLong(key, 0L)) }
                    fun shift(by: Long) {
                        offset += by
                        prefs.edit().apply { if (offset == 0L) remove(key) else putLong(key, offset) }.apply()
                    }
                    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { shift(500) }, contentPadding = PaddingValues(horizontal = 12.dp)) { Text("Earlier", maxLines = 1) }
                        OutlinedButton(onClick = { shift(-500) }, contentPadding = PaddingValues(horizontal = 12.dp)) { Text("Later", maxLines = 1) }
                        if (offset != 0L) Text(
                            (if (offset > 0) "−" else "+") + "%.1f s".format(java.util.Locale.ROOT, kotlin.math.abs(offset) / 1000.0),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    SyncedLyrics(Online.parseLrc(state.lyrics.synced), player.positionMs, offset)
                }
                else -> Text(state.lyrics.text.orEmpty(), Modifier.verticalScroll(rememberScrollState()).padding(bottom = 32.dp),
                    style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@Composable
private fun SyncedLyrics(lines: List<Pair<Long, String>>, positionMs: Long, offsetMs: Long = 0) {
    val current = lines.indexOfLast { it.first <= positionMs + offsetMs + 300 }
    val listState = rememberLazyListState()
    LaunchedEffect(current) { if (current > 2) listState.animateScrollToItem(current - 2) }
    LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 200.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        itemsIndexed(lines) { i, (ms, words) ->
            Text(
                words.ifBlank { "♪" },
                modifier = Modifier.fillMaxWidth().clickable { Player.seekTo((ms - offsetMs).coerceAtLeast(0)) },
                style = if (i == current) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyLarge,
                fontWeight = if (i == current) FontWeight.Bold else FontWeight.Normal,
                color = if (i == current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Start,
            )
        }
    }
}
