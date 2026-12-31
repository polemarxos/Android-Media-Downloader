package com.polemarxos.musicdownloader.ui

import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Android
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.selection.selectable
import com.polemarxos.musicdownloader.engine.Links
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.SettingsSuggest
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.polemarxos.musicdownloader.MainViewModel
import com.polemarxos.musicdownloader.UpdateState
import com.polemarxos.musicdownloader.engine.Engine
import com.polemarxos.musicdownloader.engine.MusicStore
import com.polemarxos.musicdownloader.update.Updater

/** One option of a choice: stored value, label and an optional explanation. */
private data class Opt<T>(val value: T, val label: String, val hint: String? = null)

private val downloadTypes = listOf(
    Opt("ask", "Ask every time", "Tap ⬇ and choose Music or Video"),
    Opt("music", "Always music"), Opt("video", "Always video"),
)
private val formats = listOf(
    Opt("mp3", "MP3", "Plays everywhere"), Opt("m4a", "M4A", "Best quality from YouTube, a bit smaller"),
    Opt("opus", "Opus", "Smallest files, newer players only"),
)
private val audioQualities = listOf(
    Opt("0", "Best", "Highest quality (variable bitrate)"), Opt("320K", "320 kbps", "Very high"),
    Opt("256K", "256 kbps", "High"), Opt("192K", "192 kbps", "Good – about 1.4 MB a minute"),
    Opt("128K", "128 kbps", "Smaller – about 1 MB a minute"), Opt("96K", "96 kbps", "Smallest – fine for speech"),
)
private val chapterModes = listOf(
    Opt("ask", "Ask every time"), Opt("split", "Always split into songs"), Opt("never", "Keep as one file"),
)
private val videoHeights = listOf(
    Opt(360, "360p", "Smallest"), Opt(480, "480p"), Opt(720, "720p HD"), Opt(1080, "1080p Full HD"),
    Opt(1440, "1440p"), Opt(2160, "4K"), Opt(0, "Best available", "Can be very big"),
)
private val videoTaps = listOf(
    Opt("watch", "Watch the video", "Picture and sound, up to 720p"),
    Opt("listen", "Listen only", "Sound only – uses much less data"),
)
private val compressions = listOf(
    Opt("off", "Off", "Keep the video as downloaded"),
    Opt("light", "Light", "A little smaller, same look"),
    Opt("medium", "Medium", "About half the size"),
    Opt("strong", "Strong", "Smallest, lower quality"),
)
private val codecs = listOf(
    Opt("h264", "H.264", "Faster, plays on every device"),
    Opt("h265", "H.265 (HEVC)", "About 30 % smaller, slower to make; most phones from 2016 on play it"),
)
private val themes = listOf(Opt("system", "Same as the phone"), Opt("dark", "Dark"), Opt("light", "Light"))
private val accentOpts = listOf(
    Opt("dynamic", "From your wallpaper", "Android 12 and newer; purple on older phones"),
    Opt("purple", "Purple"), Opt("blue", "Blue"), Opt("green", "Green"), Opt("orange", "Orange"),
    Opt("red", "Red"), Opt("pink", "Pink"), Opt("teal", "Teal"),
)
private val subtitleOpts = listOf(
    Opt("off", "Off"), Opt("en", "English"), Opt("el", "Greek"), Opt("el,en", "Greek + English"),
    Opt("es", "Spanish"), Opt("fr", "French"), Opt("de", "German"), Opt("it", "Italian"),
)
private val parallel = listOf(Opt(1, "1 at a time", "Kindest to slow connections"), Opt(2, "2 at a time"), Opt(3, "3 at a time"))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(vm: MainViewModel, onClose: () -> Unit) {
    val ytdlp by Engine.version.collectAsState()
    val uri = LocalUriHandler.current
    var folderDialog by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = { Text("Settings") },
                        navigationIcon = { IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
                    )
                },
            ) { pad ->
                LazyColumn(
                    Modifier.padding(pad).fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    item {
                        Section("Downloads") {
                            Choice(Icons.Rounded.Download, "Download button", downloadTypes, vm.downloadType, vm::changeDownloadType)
                            SettingRow(Icons.Rounded.Folder, "Save to",
                                "Songs: ${MusicStore.folderLabel(null)}\nVideos: ${MusicStore.videoFolderLabel(null)}") { folderDialog = true }
                            Toggle(Icons.Rounded.Wifi, "Only on Wi-Fi", "Wait for Wi-Fi before downloading", vm.wifiOnly, vm::changeWifiOnly)
                            Choice(Icons.Rounded.Layers, "Downloads at the same time", parallel, vm.parallelDownloads, vm::changeParallelDownloads)
                            YouTubeAccountRows { icon, title, subtitle, onClick -> SettingRow(icon, title, subtitle, onClick = onClick) }
                        }
                    }
                    item {
                        Section("Appearance") {
                            Choice(Icons.Rounded.DarkMode, "Theme", themes, vm.themeMode, vm::changeThemeMode)
                            Choice(Icons.Rounded.Palette, "Accent colour", accentOpts, vm.accent, vm::changeAccent)
                        }
                    }
                    item {
                        Section("Music") {
                            Choice(Icons.Rounded.AudioFile, "Format", formats, vm.format, vm::changeFormat)
                            Choice(Icons.Rounded.HighQuality, "Quality", audioQualities, vm.audioQuality, vm::changeAudioQuality)
                            Toggle(Icons.Rounded.GraphicEq, "Trim silence", "Cut silence at the start and end", vm.trimSilence, vm::changeTrimSilence)
                            Toggle(Icons.Rounded.Image, "Album info & cover", "Find album, year, genre and the album cover online",
                                vm.albumInfo, vm::changeAlbumInfo)
                            Toggle(Icons.Rounded.Lyrics, "Lyrics", "Find lyrics and save them in the song – timed when possible, so they follow the music", vm.lyricsSetting, vm::changeLyrics)
                            Choice(Icons.Rounded.ContentCut, "Albums & mixes with chapters", chapterModes, vm.chapterMode, vm::changeChapterMode)
                        }
                    }
                    item {
                        Section("Video") {
                            Choice(Icons.Rounded.PlayCircle, "Tapping a video", videoTaps, vm.videoTap, vm::changeVideoTap)
                            Choice(Icons.Rounded.Movie, "Download quality", videoHeights, vm.videoMaxHeight, vm::changeVideoMaxHeight)
                            Toggle(Icons.Rounded.Tv, "Plays on every device", "H.264 video. Off: sometimes sharper (VP9/AV1), but not every player supports it",
                                vm.videoCompatible, vm::changeVideoCompatible)
                            Choice(Icons.Rounded.ClosedCaption, "Subtitles", subtitleOpts, vm.subtitles, vm::changeSubtitles,
                                extra = "Saved inside the video; switch them on or off in the player")
                            if (vm.subtitles != "off") {
                                Toggle(Icons.Rounded.Subtitles, "Automatic subtitles too", "Use YouTube's machine-made subtitles when there are no real ones",
                                    vm.autoSubtitles, vm::changeAutoSubtitles)
                            }
                            Choice(Icons.Rounded.Compress, "Compression", compressions, vm.videoCompression, vm::changeVideoCompression,
                                extra = "Done on the phone after downloading – takes a while for long videos")
                            if (vm.videoCompression != "off") {
                                Choice(Icons.Rounded.Memory, "Compression type", codecs, vm.compressionCodec, vm::changeCompressionCodec)
                            }
                        }
                    }
                    item {
                        Section("Playlists & search") {
                            Toggle(Icons.Rounded.Sync, "Sync playlists on start", "Download new songs of followed playlists when the app opens",
                                vm.autoSync, vm::changeAutoSync)
                            SettingRow(Icons.Rounded.History, "Clear search history",
                                if (vm.history.isEmpty()) "No recent searches" else "${vm.history.size} recent searches") { vm.clearHistory() }
                        }
                    }
                    item {
                        Section("Updates") {
                            Toggle(Icons.Rounded.SystemUpdate, "Check for app updates", "When the app starts", vm.checkAppUpdates, vm::changeCheckAppUpdates)
                            Toggle(Icons.Rounded.SettingsSuggest, "Keep the download engine up to date", "Checked when the app starts (yt-dlp) – needed when YouTube changes",
                                vm.updateEngine, vm::changeUpdateEngine)
                            SettingRow(Icons.Rounded.SystemUpdate, if (vm.update is UpdateState.Checking) "Checking…" else "Check for updates now",
                                "You have ${Updater.currentVersion}") { vm.checkForUpdates(manual = true) }
                            SettingRow(Icons.Rounded.SettingsSuggest, if (vm.engineUpdating) "Updating the engine…" else "Update the download engine now",
                                vm.engineStatus ?: (if (ytdlp.isNotBlank()) "yt-dlp $ytdlp" else null)) { vm.updateEngineNow() }
                        }
                    }
                    item {
                        Section("About") {
                            SettingRow(Icons.Rounded.Info, "Media Downloader ${Updater.currentVersion}", "github.com/${Updater.REPO}") {
                                uri.openUri("https://github.com/${Updater.REPO}")
                            }
                            PackageNameRow()
                            DebugLogRow()
                            SettingRow(Icons.AutoMirrored.Rounded.QueueMusic, "Only download what you have the right to download", null) { }
                        }
                    }
                }
            }
        }
    }
    if (folderDialog) FolderDialog(vm) { folderDialog = false }
}

/** Shows how the last songs and videos were looked up and how long they took – to find out why playing is slow. */
@Composable
private fun DebugLogRow() {
    var open by remember { mutableStateOf(false) }
    SettingRow(Icons.Rounded.BugReport, "Debug log", "How the last songs and videos were found and how long it took · cleared when the app starts") { open = true }
    if (!open) return
    val log by Engine.playLog.collectAsState()
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text("Debug log") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "“instant” = asked YouTube directly (should take under a second). “engine” = YouTube didn't answer " +
                        "the direct request, so the download engine was used (several seconds); YouTube's reason is in brackets.",
                    style = MaterialTheme.typography.bodySmall,
                )
                val engine by Engine.version.collectAsState()
                Text("Engine $engine (kept running: ${com.polemarxos.musicdownloader.engine.WarmEngine.status}) · quick way: ${com.polemarxos.musicdownloader.engine.YtDirect.clientNames()}", style = MaterialTheme.typography.bodySmall)
                if (log.isEmpty()) Text("Nothing yet – play a song or a video, then come back here.")
                log.forEach { Text(it, style = MaterialTheme.typography.bodyMedium) }
            }
        },
        confirmButton = { TextButton(onClick = { open = false }) { Text("Close") } },
        dismissButton = {
            if (log.isNotEmpty()) TextButton(onClick = {
                val cm = context.getSystemService(android.content.ClipboardManager::class.java)
                cm?.setPrimaryClip(android.content.ClipData.newPlainText("Debug log",
                    (listOf("Engine ${Engine.version.value} (kept running: ${com.polemarxos.musicdownloader.engine.WarmEngine.status}) · quick way: ${com.polemarxos.musicdownloader.engine.YtDirect.clientNames()}") + log).joinToString("\n")))
                if (android.os.Build.VERSION.SDK_INT < 33) android.widget.Toast.makeText(context, "Copied", android.widget.Toast.LENGTH_SHORT).show()
            }) { Text("Copy") }
        },
    )
}

/**
 * The package name with a copy button, for apps that send videos to an "external downloader"
 * (YouTube ReVanced, Morphe, …): they share the link to this package, which opens it here.
 */
@Composable
private fun PackageNameRow() {
    val context = LocalContext.current
    val pkg = context.packageName
    val copy = {
        val cm = context.getSystemService(android.content.ClipboardManager::class.java)
        cm?.setPrimaryClip(android.content.ClipData.newPlainText("Package name", pkg))
        // Android 13+ shows its own "Copied" message.
        if (android.os.Build.VERSION.SDK_INT < 33) android.widget.Toast.makeText(context, "Copied $pkg", android.widget.Toast.LENGTH_SHORT).show()
    }
    SettingRow(
        Icons.Rounded.Android, "Package name",
        "$pkg\nPaste it as the external downloader in YouTube ReVanced, Morphe and similar apps",
        trailing = { IconButton(onClick = copy) { Icon(Icons.Rounded.ContentCopy, "Copy package name") } },
        onClick = copy,
    )
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Text(
        title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 8.dp, top = 16.dp, bottom = 6.dp),
    )
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) { Column { content() } }
}

@Composable
private fun SettingRow(icon: ImageVector, title: String, subtitle: String?, trailing: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        }
    }
}

@Composable
private fun Toggle(icon: ImageVector, title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) =
    SettingRow(icon, title, subtitle, trailing = { Switch(checked = checked, onCheckedChange = onChange) }) { onChange(!checked) }

@Composable
private fun <T> Choice(icon: ImageVector, title: String, options: List<Opt<T>>, value: T, onPick: (T) -> Unit, extra: String? = null) {
    var open by remember { mutableStateOf(false) }
    val current = options.firstOrNull { it.value == value } ?: options.first()
    SettingRow(icon, title, current.label + (current.hint?.let { " – $it" } ?: "")) { open = true }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            icon = { Icon(icon, null) },
            title = { Text(title) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (extra != null) Text(extra, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 8.dp))
                    options.forEach { o ->
                        Row(
                            Modifier.fillMaxWidth().clickable { onPick(o.value); open = false }.padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = o.value == value, onClick = { onPick(o.value); open = false })
                            Column {
                                Text(o.label)
                                o.hint?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { open = false }) { Text("Close") } },
        )
    }
}

@Composable
internal fun FolderDialog(vm: MainViewModel, onClose: () -> Unit) {
    var base by remember { mutableStateOf(vm.baseFolder) }
    var name by remember { mutableStateOf(vm.folderName) }
    val n = Links.safeName(name.ifBlank { MusicStore.DEFAULT_FOLDER })
    AlertDialog(
        onDismissRequest = onClose,
        icon = { Icon(Icons.Rounded.Folder, null) },
        title = { Text("Save to") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    Triple("Music", "Music & Movies folders", "Songs in Music, videos in Movies"),
                    Triple("Download", "Downloads folder", "Songs and videos together in Download"),
                ).forEach { (b, label, hint) ->
                    Row(
                        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
                            .selectable(selected = base == b, onClick = { base = b }, role = androidx.compose.ui.semantics.Role.RadioButton)
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = base == b, onClick = null, modifier = Modifier.padding(horizontal = 8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(label, style = MaterialTheme.typography.bodyLarge)
                            Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, label = { Text("Folder name") },
                    modifier = Modifier.fillMaxWidth())
                Text(
                    if (base == "Download") "Songs: Download/$n\nVideos: Download/$n/Videos" else "Songs: Music/$n\nVideos: Movies/$n",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text("Playlists get their own folder inside it.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClick = { vm.changeFolder(base, name); onClose() }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
    )
}
