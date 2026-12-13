package com.polemarxos.musicdownloader.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.polemarxos.musicdownloader.UpdateState
import com.polemarxos.musicdownloader.engine.Engine
import com.polemarxos.musicdownloader.engine.LinkContent
import com.polemarxos.musicdownloader.engine.Library
import com.polemarxos.musicdownloader.engine.Followed
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.polemarxos.musicdownloader.engine.MusicStore
import com.polemarxos.musicdownloader.update.Updater

private val formatInfo = listOf(
    "mp3" to "MP3 – plays everywhere",
    "m4a" to "M4A – best quality from YouTube, smaller",
    "opus" to "Opus – smallest files",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(vm: MainViewModel, onClose: () -> Unit) {
    val ytdlp by Engine.version.collectAsState()
    ModalBottomSheet(onDismissRequest = onClose) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp).navigationBarsPadding()
        ) {
            Text("Settings", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(16.dp))
            Text("Audio format", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            formatInfo.forEach { (f, label) ->
                Row(
                    Modifier.fillMaxWidth().clickable { vm.changeFormat(f) }.padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = vm.format == f, onClick = { vm.changeFormat(f) })
                    Text(label)
                }
            }
            Text(
                "Songs are saved to ${MusicStore.folderLabel(null)}; playlists get their own folder inside it.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            HorizontalDivider(Modifier.padding(vertical = 16.dp))
            Text("Music", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            SwitchRow("Trim silence at the start and end", vm.trimSilence, vm::changeTrimSilence)
            SwitchRow("Find album, year, genre & album cover online", vm.albumInfo, vm::changeAlbumInfo)
            SwitchRow("Find lyrics and save them in the song", vm.lyricsSetting, vm::changeLyrics)

            HorizontalDivider(Modifier.padding(vertical = 16.dp))
            Text("Downloading", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            SwitchRow("Download only on Wi-Fi", vm.wifiOnly, vm::changeWifiOnly)
            SwitchRow("Sync followed playlists when the app starts", vm.autoSync, vm::changeAutoSync)
            FolderSetting(vm)
            HorizontalDivider(Modifier.padding(vertical = 16.dp))
            Text("Updates", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            SwitchRow("Check for app updates on start", vm.checkAppUpdates, vm::changeCheckAppUpdates)
            SwitchRow("Keep the download engine up to date", vm.updateEngine, vm::changeUpdateEngine)
            Spacer(Modifier.height(8.dp))
            Row {
                OutlinedButton(onClick = { vm.checkForUpdates(manual = true) }, enabled = vm.update !is UpdateState.Checking) {
                    Text(if (vm.update is UpdateState.Checking) "Checking…" else "Check for updates")
                }
                Spacer(Modifier.width(8.dp))
                OutlinedButton(onClick = { vm.updateEngineNow() }, enabled = !vm.engineUpdating) {
                    Text("Update engine")
                }
            }
            vm.engineStatus?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
            }

            HorizontalDivider(Modifier.padding(vertical = 16.dp))
            Text(
                "Music Downloader ${Updater.currentVersion}" + (if (ytdlp.isNotBlank()) " · yt-dlp $ytdlp" else ""),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "github.com/${Updater.REPO}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FolderSetting(vm: MainViewModel) {
    var base by remember { mutableStateOf(vm.baseFolder) }
    var name by remember { mutableStateOf(vm.folderName) }
    val changed = base != vm.baseFolder || name.trim() != vm.folderName
    Text("Save songs to", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        listOf("Music", "Download").forEachIndexed { i, b ->
            SegmentedButton(
                selected = base == b, onClick = { base = b },
                shape = SegmentedButtonDefaults.itemShape(i, 2),
            ) { Text("$b folder") }
        }
    }
    androidx.compose.material3.OutlinedTextField(
        value = name, onValueChange = { name = it }, singleLine = true,
        label = { Text("Folder name") }, modifier = Modifier.fillMaxWidth(),
        supportingText = { Text("Songs go to $base/${name.trim().ifEmpty { "Music Downloader" }}") },
    )
    if (changed) {
        TextButton(onClick = { vm.changeFolder(base, name) }) { Text("Use this folder") }
    }
}

@Composable
private fun SwitchRow(text: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

/** Playlist / album link: pick the songs to download. */
@Composable
fun CollectionDialog(content: LinkContent, vm: MainViewModel) {
    // Songs already in the music folder start unticked and are marked.
    val existing = remember(content) { content.tracks.map { Library.findCopy(it) != null } }
    val selected = remember(content) { mutableStateListOf(*Array(content.tracks.size) { !existing[it] }) }
    val count = selected.count { it }
    var follow by remember(content) { mutableStateOf(content.isCollection && Followed.isFollowed(content.url)) }
    AlertDialog(
        onDismissRequest = { vm.dismissCollection() },
        title = { Text(content.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column {
                Text(
                    "${content.tracks.size} songs · saved to ${MusicStore.folderLabel(content.title)}",
                    style = MaterialTheme.typography.bodySmall,
                )
                val have = existing.count { it }
                if (have > 0) Text(
                    if (have == 1) "1 song is already in your music and is unticked." else "$have songs are already in your music and are unticked.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { for (i in selected.indices) selected[i] = true }) { Text("All") }
                    TextButton(onClick = { for (i in selected.indices) selected[i] = false }) { Text("None") }
                }
                if (content.isCollection && content.url.isNotBlank()) {
                    Row(
                        Modifier.fillMaxWidth().clickable { follow = !follow },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = follow, onCheckedChange = { follow = it })
                        Column {
                            Text("Follow this playlist")
                            Text("Sync in Playlists downloads songs added later", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    itemsIndexed(content.tracks) { i, t ->
                        Row(
                            Modifier.fillMaxWidth().clickable { selected[i] = !selected[i] },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = selected[i], onCheckedChange = { selected[i] = it })
                            Column {
                                Text(t.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val sub = listOf(t.uploader, if (existing[i]) "In your music" else "").filter { it.isNotBlank() }.joinToString(" · ")
                                if (sub.isNotBlank()) Text(
                                    sub, style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = count > 0 || follow,
                onClick = { vm.downloadCollection(content.tracks.filterIndexed { i, _ -> selected[i] }, follow) },
            ) { Text(if (count == 0) "Follow" else if (count == 1) "Download 1 song" else "Download $count songs") }
        },
        dismissButton = { TextButton(onClick = { vm.dismissCollection() }) { Text("Cancel") } },
    )
}

@Composable
fun UpdateDialog(vm: MainViewModel) {
    val s = vm.update
    val update = when (s) {
        is UpdateState.Available -> s.update
        is UpdateState.Downloading -> s.update
        is UpdateState.Ready -> s.update
        is UpdateState.Failed -> s.update ?: return
        else -> return
    }
    AlertDialog(
        onDismissRequest = { if (s !is UpdateState.Downloading) vm.dismissUpdate() },
        title = { Text("Update available: ${update.version}") },
        text = {
            Column {
                Text("You have ${Updater.currentVersion}.", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
                Column(Modifier.heightIn(max = 280.dp).verticalScroll(rememberScrollState())) {
                    Text(update.notes.replace(Regex("(?m)^#+\\s*"), "").replace("**", ""))
                }
                when (s) {
                    is UpdateState.Downloading -> {
                        Spacer(Modifier.height(12.dp))
                        LinearProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth())
                        Text(
                            "Downloading… ${(s.progress * 100).toInt()}% of ${update.apk.size / (1024 * 1024)} MB",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    is UpdateState.Ready -> {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "Downloaded. Tap Install – if Android asks, allow Music Downloader to install updates.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    is UpdateState.Failed -> {
                        Spacer(Modifier.height(12.dp))
                        Text(s.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                    else -> Unit
                }
            }
        },
        confirmButton = {
            when (s) {
                is UpdateState.Available -> TextButton(onClick = { vm.startUpdate() }) { Text("Update") }
                is UpdateState.Failed -> TextButton(onClick = { vm.startUpdate() }) { Text("Try again") }
                is UpdateState.Ready -> TextButton(onClick = { vm.install() }) { Text("Install") }
                else -> Unit
            }
        },
        dismissButton = {
            Row {
                if (s is UpdateState.Available) TextButton(onClick = { vm.skipUpdate() }) { Text("Skip") }
                TextButton(onClick = { vm.dismissUpdate() }) { Text(if (s is UpdateState.Downloading) "Cancel" else "Later") }
            }
        },
    )
}
