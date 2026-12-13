package com.polemarxos.musicdownloader.engine

import android.app.PendingIntent
import android.app.RecoverableSecurityException
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.File

/** The songs already in this app's music folder (and the old "Music Downloader" one): duplicate checks, the duplicate finder and deleting. */
object Library {
    data class Song(
        val uri: Uri,
        val name: String,
        val title: String?,
        val artist: String?,
        val size: Long,
        val durationMs: Long,
        val folder: String,
    ) {
        val keys: Set<String> by lazy { Dupes.keysFor(name, title, artist) }

        /** A finished entry for the Downloads list. */
        fun toDownloadItem() = DownloadItem(
            id = "lib-$uri",
            track = Track(
                url = uri.toString(),
                title = title?.takeIf { it.isNotBlank() } ?: name.substringBeforeLast('.'),
                uploader = artist ?: "",
                durationSeconds = if (durationMs > 0) durationMs / 1000.0 else null,
            ),
            folder = folder.ifEmpty { null },
            status = DownloadStatus.Done,
            progress = 1f,
            detail = MusicStore.folderLabel(folder.ifEmpty { null }),
            fileUri = uri.toString(),
            fileName = name,
        )
    }

    private val _songs = MutableStateFlow<List<Song>>(emptyList())
    val songs: StateFlow<List<Song>> = _songs

    suspend fun refresh(context: Context) = withContext(Dispatchers.IO) {
        _songs.value = runCatching { scan(context) }.getOrDefault(emptyList())
    }

    private fun scan(context: Context): List<Song> {
        val out = mutableListOf<Song>()
        val collection = if (Build.VERSION.SDK_INT >= 29) MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        else MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        @Suppress("DEPRECATION")
        val pathCol = if (Build.VERSION.SDK_INT >= 29) MediaStore.MediaColumns.RELATIVE_PATH else MediaStore.MediaColumns.DATA
        val roots = MusicStore.relativeRoots
        val patterns = roots.map { if (Build.VERSION.SDK_INT >= 29) "$it%" else "%/$it%" }
        val cols = arrayOf(
            MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST, MediaStore.MediaColumns.SIZE, MediaStore.Audio.Media.DURATION, pathCol,
        )
        context.contentResolver.query(collection, cols, patterns.joinToString(" OR ") { "$pathCol LIKE ?" }, patterns.toTypedArray(), null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val path = c.getString(6) ?: ""
                val root = roots.firstOrNull { path.contains(it) } ?: roots[0]
                val folder = path.substringAfter(root, "").substringBeforeLast('/', "")
                    .let { if (Build.VERSION.SDK_INT >= 29) it.trimEnd('/') else it }
                out += Song(
                    uri = ContentUris.withAppendedId(collection, id),
                    name = c.getString(1) ?: "",
                    title = c.getString(2),
                    artist = c.getString(3)?.takeIf { it != "<unknown>" },
                    size = c.getLong(4),
                    durationMs = c.getLong(5),
                    folder = folder,
                )
            }
        }
        return out
    }

    /** A song in the library that looks like [track], or null. */
    fun findCopy(track: Track): Song? {
        val keys = Dupes.keysFor(track)
        return _songs.value.firstOrNull { Dupes.same(it.keys, keys) }
    }

    /** Groups of songs that look like the same song (length within 10 s). The best copy (largest) is first. */
    fun duplicateGroups(): List<List<Song>> {
        val groups = mutableListOf<MutableList<Song>>()
        for (s in _songs.value.sortedByDescending { it.size }) {
            val g = groups.firstOrNull { g ->
                Dupes.same(g[0].keys, s.keys) &&
                    (g[0].durationMs <= 0 || s.durationMs <= 0 || kotlin.math.abs(g[0].durationMs - s.durationMs) <= 10_000)
            }
            if (g != null) g += s else groups += mutableListOf(s)
        }
        return groups.filter { it.size > 1 }
    }

    /**
     * Deletes the files. Files this app saved are deleted directly; for others (e.g. after a reinstall)
     * Android must ask the user, so a PendingIntent for that question is returned.
     */
    suspend fun delete(context: Context, uris: List<Uri>): PendingIntent? = withContext(Dispatchers.IO) {
        val needAsk = mutableListOf<Uri>()
        var ask: PendingIntent? = null
        for (uri in uris) {
            try {
                if (uri.scheme == "file") File(uri.path!!).delete()
                else context.contentResolver.delete(uri, null, null)
            } catch (e: SecurityException) {
                needAsk += uri
                if (Build.VERSION.SDK_INT == 29 && e is RecoverableSecurityException && ask == null) {
                    ask = e.userAction.actionIntent
                }
            }
        }
        if (needAsk.isNotEmpty() && Build.VERSION.SDK_INT >= 30) {
            ask = MediaStore.createDeleteRequest(context.contentResolver, needAsk)
        }
        _songs.value = runCatching { scan(context) }.getOrDefault(_songs.value)
        ask
    }
}
