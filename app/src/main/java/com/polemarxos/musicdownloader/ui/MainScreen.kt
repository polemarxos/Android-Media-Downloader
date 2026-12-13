package com.polemarxos.musicdownloader.ui

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
                title = { Text(when (tab.intValue) { 0 -> "Music Downloader"; 1 -> "Downloads"; else -> "Playlists" }) },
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
    vm.collection?.let { CollectionDialog(it, vm) }
    UpdateDialog(vm)
    DuplicateDialog(vm)
    DuplicatesFinder(vm)
    TagEditor(vm)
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
        OutlinedTextField(
            value = vm.query,
            onValueChange = { vm.onQueryChange(it) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                .onFocusChanged { focused = it.isFocused },
            placeholder = { Text("Search songs or paste a link") },
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            trailingIcon = {
                if (vm.query.isNotEmpty()) {
                    IconButton(onClick = { vm.clearQuery() }) { Icon(Icons.Rounded.Close, "Clear") }
                } else {
                    IconButton(onClick = {
                        val clip = (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                            .primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
                        if (!clip.isNullOrBlank()) vm.handleShared(clip)
                        else vm.message = "The clipboard is empty"
                    }) { Icon(Icons.Rounded.ContentPaste, "Paste link") }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(28.dp),
            keyboardOptions = KeyboardOptions(imeAction = if (isLink) ImeAction.Go else ImeAction.Search),
            keyboardActions = KeyboardActions(onAny = { focus.clearFocus(); vm.submit() }),
        )

        if (isLink) {
            val kind = when {
                Links.isSpotify(vm.query) -> "Spotify link – songs are found on YouTube"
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
                    Icon(Icons.Rounded.Download, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Download")
                }
            }
        } else {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Source.entries.forEachIndexed { i, s ->
                    SegmentedButton(
                        selected = vm.source == s,
                        onClick = { vm.changeSource(s) },
                        shape = SegmentedButtonDefaults.itemShape(i, Source.entries.size),
                    ) { Text(s.label) }
                }
            }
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
            vm.searching -> CenterMessage("Searching ${vm.source.label}…", null, busy = true)
            isLink -> Unit
            vm.results.isEmpty() && vm.searchedFor != null -> CenterMessage("No results", "Try other words or the other source.")
            vm.results.isEmpty() -> CenterMessage(
                "Find a song",
                "Search YouTube, YouTube Music or SoundCloud – tap a song to listen, tap the download icon to save it. Or paste a YouTube, SoundCloud or Spotify link (songs, playlists, albums). " +
                    "You can also share a link to this app.",
                icon = true,
            )
            else -> ResultList(vm, vm.results)
        }
    }
}

@Composable
internal fun CenterMessage(title: String, text: String?, busy: Boolean = false, icon: Boolean = false) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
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
