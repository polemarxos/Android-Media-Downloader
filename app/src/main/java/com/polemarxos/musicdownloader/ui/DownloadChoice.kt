package com.polemarxos.musicdownloader.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.polemarxos.musicdownloader.MainViewModel

fun videoLabel(height: Int) = if (height <= 0) "best quality" else if (height >= 2160) "4K" else "${height}p"

/**
 * A download button. With "Download as: Ask" (Settings) it opens a small menu Music / Video;
 * otherwise it downloads straight away as music or video.
 * [content] draws the button and gets the click handler.
 */
@Composable
fun DownloadChoice(vm: MainViewModel, onPick: (video: Boolean) -> Unit, videoFirst: Boolean = false, content: @Composable (onClick: () -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        content {
            when (vm.downloadType) {
                "music" -> onPick(false)
                "video" -> onPick(true)
                else -> open = true
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            val music: @Composable () -> Unit = {
                DropdownMenuItem(
                    text = { Text("Music (${vm.format.uppercase()})") },
                    leadingIcon = { Icon(Icons.Rounded.MusicNote, null) },
                    onClick = { open = false; onPick(false) },
                )
            }
            val video: @Composable () -> Unit = {
                DropdownMenuItem(
                    text = { Text("Video (MP4, ${videoLabel(vm.videoMaxHeight)})") },
                    leadingIcon = { Icon(Icons.Rounded.Movie, null) },
                    onClick = { open = false; onPick(true) },
                )
            }
            if (videoFirst) { video(); music() } else { music(); video() }
        }
    }
}
