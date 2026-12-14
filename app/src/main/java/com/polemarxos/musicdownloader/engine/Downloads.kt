package com.polemarxos.musicdownloader.engine

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID

/** The download list shown in the Downloads tab. Downloads run in [DownloadService]. */
object Downloads {
    private val _items = MutableStateFlow<List<DownloadItem>>(emptyList())
    val items: StateFlow<List<DownloadItem>> = _items

    /** Restores the list saved by [History] (at app start, before anything is added). */
    fun restore(items: List<DownloadItem>) {
        _items.update { if (it.isEmpty()) items else it }
    }

    /** Adds already-saved songs at the start (oldest end) of the list, skipping files the list has. */
    fun addFinished(songs: List<DownloadItem>) {
        _items.update { list ->
            val known = list.mapNotNull { it.fileUri }.toSet()
            songs.filter { it.fileUri !in known } + list
        }
    }

    fun add(context: Context, tracks: List<Track>, folder: String? = null, chapters: List<Chapter>? = null, video: Boolean = false) {
        if (tracks.isEmpty()) return
        val new = tracks.map { DownloadItem(id = UUID.randomUUID().toString(), track = it, folder = folder, chapters = chapters, video = video) }
        _items.update { it + new }
        DownloadService.start(context)
    }

    fun update(id: String, change: (DownloadItem) -> DownloadItem) {
        _items.update { list -> list.map { if (it.id == id) change(it) else it } }
    }

    /** Takes the next waiting song and marks it as running; null when nothing waits. */
    fun claimNext(): DownloadItem? {
        var claimed: DownloadItem? = null
        _items.update { list ->
            val i = list.indexOfFirst { it.status == DownloadStatus.Queued }
            if (i < 0) { claimed = null; list } else {
                val c = list[i].copy(status = DownloadStatus.Running, progress = 0f, detail = "Starting…", error = null)
                claimed = c
                list.toMutableList().also { it[i] = c }
            }
        }
        return claimed
    }

    fun hasQueued() = _items.value.any { it.status == DownloadStatus.Queued }

    fun cancel(id: String) {
        val item = _items.value.firstOrNull { it.id == id } ?: return
        when (item.status) {
            DownloadStatus.Queued -> update(id) { it.copy(status = DownloadStatus.Cancelled, detail = "") }
            DownloadStatus.Running -> {
                update(id) { it.copy(status = DownloadStatus.Cancelled, detail = "") }
                Engine.cancel(id)
            }
            else -> Unit
        }
    }

    fun cancelAll() {
        _items.value.filter { it.status == DownloadStatus.Queued || it.status == DownloadStatus.Running }
            .forEach { cancel(it.id) }
    }

    fun retry(context: Context, id: String) {
        update(id) { it.copy(status = DownloadStatus.Queued, progress = 0f, error = null, detail = "") }
        DownloadService.start(context)
    }

    fun retryFailed(context: Context) {
        _items.update { list ->
            list.map {
                if (it.status == DownloadStatus.Failed || it.status == DownloadStatus.Cancelled)
                    it.copy(status = DownloadStatus.Queued, progress = 0f, error = null, detail = "") else it
            }
        }
        DownloadService.start(context)
    }

    fun remove(id: String) {
        _items.update { list -> list.filterNot { it.id == id && it.status != DownloadStatus.Running } }
    }

    /** Replaces one entry by several (a video split into its chapters). */
    fun replace(id: String, items: List<DownloadItem>) {
        _items.update { list -> list.flatMap { if (it.id == id) items else listOf(it) } }
    }

    /** Removes these entries from the list (running ones are left alone). */
    fun removeAll(ids: Set<String>) {
        _items.update { list -> list.filterNot { it.id in ids && it.status != DownloadStatus.Running } }
    }

    fun clearFinished() {
        _items.update { list -> list.filter { it.status == DownloadStatus.Queued || it.status == DownloadStatus.Running } }
    }

    /** A short text for a yt-dlp output line, or null to keep the previous text. */
    fun describe(line: String, video: Boolean = false): String? {
        val l = line.trim()
        return when {
            l.startsWith("[download]") && l.contains("%") -> {
                val pct = Regex("""(\d+(?:\.\d+)?)%""").find(l)?.groupValues?.get(1)?.toDoubleOrNull()
                val speed = Regex("""at\s+(\S+/s)""").find(l)?.groupValues?.get(1)
                listOfNotNull(pct?.let { "${it.toInt()}%" }, speed).joinToString(" · ").ifEmpty { null }
            }
            l.startsWith("[ExtractAudio]") -> "Converting…"
            l.startsWith("[Merger]") -> "Joining video and sound…"
            l.startsWith("[SponsorBlock]") || l.startsWith("[ModifyChapters]") -> "Removing non-music parts…"
            l.startsWith("[ThumbnailsConvertor]") || l.startsWith("[EmbedThumbnail]") -> "Adding cover…"
            l.startsWith("[Metadata]") -> "Adding tags…"
            l.startsWith("[youtube") || l.startsWith("[soundcloud") || l.startsWith("[info]") -> if (video) "Finding the video…" else "Finding the song…"
            else -> null
        }
    }
}
