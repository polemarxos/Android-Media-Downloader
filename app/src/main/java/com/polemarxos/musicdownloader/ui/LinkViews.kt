package com.polemarxos.musicdownloader.ui

import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.view.textclassifier.TextClassifier
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.polemarxos.musicdownloader.MainViewModel
import com.polemarxos.musicdownloader.engine.Followed
import com.polemarxos.musicdownloader.engine.LinkContent
import com.polemarxos.musicdownloader.engine.Links

/** Title and actions above the songs of a pasted link. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LinkHeader(vm: MainViewModel, c: LinkContent) {
    val kind = when (Links.spotify(c.url)?.first) {
        "playlist" -> "Spotify playlist"
        "album" -> "Spotify album"
        "track" -> "Spotify song"
        else -> if (c.isCollection) "Playlist" else "Song"
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(c.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    "$kind · " + (if (c.tracks.size == 1) "1 song" else "${c.tracks.size} songs") +
                        if (Links.isSpotify(c.url)) " · played from YouTube" else "",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { vm.closeLink() }) { Icon(Icons.Rounded.Close, "Close") }
        }
        if (c.tracks.size > 1) {
            FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                DownloadChoice(vm, { video -> vm.downloadMany(c.tracks, video) }) { click ->
                    Button(onClick = click) {
                        Icon(Icons.Rounded.Download, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Download all")
                    }
                }
                if (c.isCollection && !Followed.isFollowed(c.url)) {
                    OutlinedButton(onClick = { vm.followLink() }) {
                        Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Follow")
                    }
                }
            }
        }
    }
}

/** The sites whose links can be pasted (yt-dlp knows 1000+; these are the main ones for music). */
val supportedSites = listOf(
    "YouTube", "YouTube Music", "Spotify", "SoundCloud", "Bandcamp", "Mixcloud", "Audiomack", "Vimeo",
    "TikTok", "Instagram", "Facebook", "X (Twitter)", "Twitch", "Dailymotion", "Reddit", "Bilibili", "Archive.org",
)

/** Under the empty search box: which sites' links work, and the link that is in the clipboard. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PasteHint(vm: MainViewModel) {
    val context = LocalContext.current
    var clipHasLink by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { clipHasLink = clipboardHasLink(context) }
    Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 4.dp)) {
        AssistChip(
            onClick = {
                val clip = (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                    .primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
                if (!clip.isNullOrBlank() && Links.isLink(clip)) vm.handleShared(clip)
                else vm.message = "Copy a link first (in the other app: Share → Copy link)"
            },
            label = { Text(if (clipHasLink) "Paste the link you copied" else "Paste a link") },
            leadingIcon = { Icon(Icons.Rounded.ContentPaste, null, Modifier.size(AssistChipDefaults.IconSize)) },
            colors = if (clipHasLink) AssistChipDefaults.assistChipColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                labelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                leadingIconContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ) else AssistChipDefaults.assistChipColors(),
        )
        Text(
            "Links from these sites work (songs, albums, playlists, videos):",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp, bottom = 4.dp),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            supportedSites.forEach { site ->
                Text(
                    site, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
            val uri = LocalUriHandler.current
            Text(
                "+ 1000 more sites", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable { uri.openUri("https://github.com/yt-dlp/yt-dlp/blob/master/supportedsites.md") }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}

/**
 * Whether the clipboard seems to hold a link. On Android 12+ this uses Android's own classification,
 * so the clipboard isn't read (no "pasted from clipboard" notice).
 */
private fun clipboardHasLink(context: Context): Boolean = runCatching {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    if (!cm.hasPrimaryClip()) return false
    if (Build.VERSION.SDK_INT >= 31) {
        val d = cm.primaryClipDescription ?: return false
        d.classificationStatus == android.content.ClipDescription.CLASSIFICATION_COMPLETE &&
            d.getConfidenceScore(TextClassifier.TYPE_URL) >= 0.5f
    } else {
        val text = cm.primaryClip?.getItemAt(0)?.text?.toString() ?: return false
        Links.isLink(text)
    }
}.getOrDefault(false)

/** "This video has 12 chapters – split it into songs?" */
@Composable
fun ChapterDialog(vm: MainViewModel) {
    val q = vm.chapterQuestion ?: return
    AlertDialog(
        onDismissRequest = { vm.dismissChapters() },
        icon = { Icon(Icons.Rounded.ContentCut, null) },
        title = { Text("This video has ${q.chapters.size} chapters") },
        text = {
            Column {
                Text(
                    "Split it into ${q.chapters.size} separate songs? Each one gets its own name, album cover and lyrics (when they can be found).",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.size(8.dp))
                LazyColumn(Modifier.heightIn(max = 260.dp)) {
                    itemsIndexed(q.chapters) { i, c ->
                        Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("${i + 1}.", Modifier.width(28.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                com.polemarxos.musicdownloader.engine.Chapters.cleanTitle(c.title), Modifier.weight(1f),
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            Text(Links.formatDuration(c.end - c.start), color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { vm.answerChapters(split = true) }) { Text("Split into ${q.chapters.size} songs") } },
        dismissButton = { TextButton(onClick = { vm.answerChapters(split = false) }) { Text("Keep as one file") } },
    )
}
