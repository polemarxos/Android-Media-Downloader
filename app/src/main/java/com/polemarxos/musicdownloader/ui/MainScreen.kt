package com.polemarxos.musicdownloader.ui

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Downloading
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import com.polemarxos.musicdownloader.engine.Player
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.polemarxos.musicdownloader.MainViewModel
import com.polemarxos.musicdownloader.engine.DownloadStatus
import com.polemarxos.musicdownloader.engine.Downloads
import com.polemarxos.musicdownloader.engine.Engine
import com.polemarxos.musicdownloader.engine.Links
import com.polemarxos.musicdownloader.engine.Source

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(vm: MainViewModel, tab: MutableIntState) {
    val snackbar = remember { SnackbarHostState() }
    var showSettings by remember { mutableStateOf(false) }
    val items by Downloads.items.collectAsState()
    val active = items.count { it.status == DownloadStatus.Queued || it.status == DownloadStatus.Running }

    LaunchedEffect(vm.message) {
        vm.message?.let {
            snackbar.showSnackbar(it)
            vm.message = null
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.onResume() }
    val deleteLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        vm.afterDeleteRequest(it.resultCode == android.app.Activity.RESULT_OK)
    }
    LaunchedEffect(vm.deleteRequest) {
        vm.deleteRequest?.let { deleteLauncher.launch(IntentSenderRequest.Builder(it.intentSender).build()) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    androidx.compose.foundation.text.BasicText(
                        when (tab.intValue) { 0 -> "Media Downloader"; 1 -> "Downloads"; else -> "Playlists" },
                        maxLines = 1,
                        style = MaterialTheme.typography.titleLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                        autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(
                            minFontSize = 14.sp, maxFontSize = MaterialTheme.typography.titleLarge.fontSize,
                        ),
                    )
                },
                actions = {
                    IconButton(onClick = { showSettings = true }) {
                        Icon(Icons.Rounded.Settings, contentDescription = "Settings")
                    }
                },
            )
        },
        bottomBar = {
          Column {
            PlayerBar(vm)
            NavigationBar {
                NavigationBarItem(
                    selected = tab.intValue == 0,
                    onClick = { tab.intValue = 0 },
                    icon = { Icon(Icons.Rounded.Search, null) },
                    label = { Text("Search") },
                )
                NavigationBarItem(
                    selected = tab.intValue == 1,
                    onClick = { tab.intValue = 1 },
                    icon = {
                        BadgedBox(badge = { if (active > 0) Badge { Text("$active") } }) {
                            Icon(Icons.Rounded.Downloading, null)
                        }
                    },
                    label = { Text("Downloads") },
                )
                NavigationBarItem(
                    selected = tab.intValue == 2,
                    onClick = { tab.intValue = 2 },
                    icon = { Icon(Icons.AutoMirrored.Rounded.QueueMusic, null) },
                    label = { Text("Playlists") },
                )
            }
          }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (tab.intValue) {
                0 -> SearchTab(vm)
                1 -> DownloadsTab(vm)
                else -> PlaylistsTab(vm)
            }
        }
    }

    if (showSettings) SettingsSheet(vm) { showSettings = false }
    ChaptersSheet(vm)
    UpdateDialog(vm)
    MoveDialog(vm)
    DuplicateDialog(vm)
    DuplicatesFinder(vm)
    TagEditor(vm)
    vm.videoToPlay?.let { VideoPlayer(vm, it) { vm.videoToPlay = null } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchTab(vm: MainViewModel) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val engine by Engine.state.collectAsState()
    val isLink = vm.isLink
    var focused by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        SearchBox(
            value = vm.query,
            onValueChange = { vm.onQueryChange(it) },
            onFocus = { focused = it },
            onSubmit = { focus.clearFocus(); vm.submit() },
            isLink = isLink,
            onClear = { vm.clearQuery() },
            onPaste = {
                val clip = (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                    .primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
                if (!clip.isNullOrBlank()) vm.handleShared(clip)
                else vm.message = "The clipboard is empty"
            },
        )

        if (isLink && vm.showingLink) {
            vm.linkContent?.let { LinkHeader(vm, it) }
        } else if (isLink) {
            val kind = when {
                Links.isSpotify(vm.query) -> "Spotify link – you can listen to the songs and download them (found on YouTube)"
                else -> "Link – a song, playlist or album"
            }
            Text(
                kind,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
            Button(
                onClick = { focus.clearFocus(); vm.openLink() },
                enabled = !vm.readingLink,
                modifier = Modifier.fillMaxWidth().padding(16.dp).height(52.dp),
            ) {
                if (vm.readingLink) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(12.dp))
                    Text("Reading link…")
                } else {
                    Icon(Icons.AutoMirrored.Rounded.QueueMusic, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Show songs")
                }
            }
        } else {
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("all" to "All", "songs" to "Songs", "videos" to "Videos").forEach { (f, label) ->
                    androidx.compose.material3.FilterChip(
                        selected = vm.searchFilter == f,
                        onClick = { vm.changeFilter(f) },
                        label = { Text(label, maxLines = 1) },
                        leadingIcon = when (f) {
                            "songs" -> ({ Icon(Icons.Rounded.MusicNote, null, Modifier.size(18.dp)) })
                            "videos" -> ({ Icon(Icons.Rounded.Movie, null, Modifier.size(18.dp)) })
                            else -> null
                        },
                    )
                }
            }
            if (vm.query.isEmpty() && !focused) PasteHint(vm)
        }

        Spacer(Modifier.height(8.dp))

        if (focused && !isLink) {
            val q = vm.query.trim()
            val recent = vm.history.filter { q.isEmpty() || (it.contains(q, ignoreCase = true) && !it.equals(q, true)) }.take(if (q.isEmpty()) 15 else 4)
            val online = vm.suggestions.filter { s -> recent.none { it.equals(s, true) } && !s.equals(q, true) }
            if (recent.isNotEmpty() || online.isNotEmpty()) {
                SuggestionList(
                    recent = recent,
                    online = if (q.isEmpty()) emptyList() else online,
                    onPick = { focus.clearFocus(); vm.searchFor(it) },
                    onFill = { vm.onQueryChange(it) },
                    onRemove = { vm.removeFromHistory(it) },
                    onClear = if (q.isEmpty()) ({ vm.clearHistory() }) else null,
                )
                return@Column
            }
        }

        when {
            engine == Engine.State.Starting && (vm.searching || vm.readingLink) ->
                CenterMessage("Getting ready…", "The first start takes a few seconds.", busy = true)
            engine == Engine.State.Failed ->
                CenterMessage("The download engine could not start", Engine.startError ?: "")
            vm.searching -> CenterMessage("Searching…", null, busy = true)
            isLink && !vm.showingLink -> Unit
            vm.results.isEmpty() && vm.searchedFor != null -> CenterMessage(
                "No results",
                if (vm.searchFilter == "all") "Try other words." else "Nothing here – try the “All” filter.",
            )
            vm.results.isEmpty() -> CenterMessage(
                "Find music or videos",
                "Type above to search YouTube Music and YouTube. Tap a result to play it, ⬇ to download it as music or video, long-press to pick several. " +
                    "Links can also be shared straight to this app.",
                icon = true,
            )
            else -> ResultList(vm, vm.results, isVideo = if (vm.showingLink) ({ vm.isVideoTrack(it) }) else ({ !vm.isSong(it) }),
                labels = !vm.showingLink && vm.searchFilter == "all")
        }
    }
}

@Composable
internal fun CenterMessage(title: String, text: String?, busy: Boolean = false, icon: Boolean = false) {
    // Scrolls when it doesn't fit (small screens, big text); centered otherwise.
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
    Column(
        Modifier.fillMaxWidth().verticalScroll(androidx.compose.foundation.rememberScrollState())
            .heightIn(min = maxHeight).padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (busy) {
            CircularProgressIndicator()
            Spacer(Modifier.height(16.dp))
        }
        if (icon) {
            Icon(
                Icons.Rounded.LibraryMusic, null, Modifier.size(64.dp),
                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
            )
            Spacer(Modifier.height(16.dp))
        }
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (!text.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
    }
}
