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
        title = { Text(if (update.moving) "Media Downloader has moved" else "Update available: ${update.version}") },
        text = {
            Column {
                if (update.moving) {
                    Text(
                        "Media Downloader is now a new app on your phone. Install it once – your settings, downloads list " +
                            "and followed playlists come along, and your songs and videos stay where they are. " +
                            "Afterwards you can remove this old copy.",
                    )
                } else {
                    Text("You have ${Updater.currentVersion}.", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    Column(Modifier.heightIn(max = 280.dp).verticalScroll(rememberScrollState())) {
                        Text(update.notes.replace(Regex("(?m)^#+\\s*"), "").replace("**", ""))
                    }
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
                            "Downloaded. Tap Install – if Android asks, allow Media Downloader to install updates.",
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
                is UpdateState.Available -> TextButton(onClick = { vm.startUpdate() }) { Text(if (update.moving) "Install new app" else "Update") }
                is UpdateState.Failed -> TextButton(onClick = { vm.startUpdate() }) { Text("Try again") }
                is UpdateState.Ready -> TextButton(onClick = { vm.install() }) { Text("Install") }
                else -> Unit
            }
        },
        dismissButton = {
            Row {
                if (s is UpdateState.Available && !update.moving) TextButton(onClick = { vm.skipUpdate() }) { Text("Skip") }
                TextButton(onClick = { vm.dismissUpdate() }) { Text(if (s is UpdateState.Downloading) "Cancel" else "Later") }
            }
        },
    )
}

/** Moving to the new package name: open the new app (old copy) or remove the old copy (new app). */
@Composable
fun MoveDialog(vm: MainViewModel) {
    val notice = vm.moveNotice ?: return
    when (notice) {
        MainViewModel.MoveNotice.NewAppInstalled -> AlertDialog(
            onDismissRequest = { vm.dismissMoveNotice() },
            title = { Text("The new Media Downloader is installed") },
            text = { Text("This is the old copy. Use the new app from now on – your settings and lists are already there. You can remove this one.") },
            confirmButton = { TextButton(onClick = { vm.openNewApp() }) { Text("Open new app") } },
            dismissButton = {
                Row {
                    TextButton(onClick = { vm.removeOldCopy() }) { Text("Remove this one") }
                }
            },
        )
        MainViewModel.MoveNotice.RemoveOldApp -> AlertDialog(
            onDismissRequest = { vm.dismissMoveNotice() },
            title = { Text("Remove the old copy?") },
            text = { Text("Media Downloader moved to this new app and brought your settings and lists along. The old copy is still installed – remove it so you don't have two icons. Your songs and videos stay.") },
            confirmButton = { TextButton(onClick = { vm.removeOldCopy() }) { Text("Remove") } },
            dismissButton = { TextButton(onClick = { vm.dismissMoveNotice() }) { Text("Later") } },
        )
    }
}
