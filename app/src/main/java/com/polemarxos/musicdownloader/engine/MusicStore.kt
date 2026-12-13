package com.polemarxos.musicdownloader.engine

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

/** Puts finished songs into Music/<folder> and videos into Movies/<folder>, where every player finds them. */
object MusicStore {
    /** "Music" or "Download" (set from Settings at start and when changed). */
    @Volatile var base: String = "Music"
    /** The folder inside [base]. */
    @Volatile var folder: String = DEFAULT_FOLDER

    const val DEFAULT_FOLDER = "Media Downloader"
    /** The default folder of versions before 1.5.2; songs saved there still count (duplicates, Downloads list). */
    const val OLD_FOLDER = "Music Downloader"

    val FOLDER: String get() = folder

    private val baseDir: String
        get() = if (base == "Download") Environment.DIRECTORY_DOWNLOADS else Environment.DIRECTORY_MUSIC

    /** e.g. "Music/Media Downloader/My Playlist". */
    fun folderLabel(sub: String?) = "$baseDir/$folder" + (sub?.let { "/" + Links.safeName(it) } ?: "")

    /** The relative path pattern of everything this app saves (for MediaStore queries). */
    val relativeRoot: String get() = "$baseDir/$folder/"

    /** Every folder whose songs belong to this app: the current one and the old default. */
    val relativeRoots: List<String> get() = listOf(relativeRoot, "$baseDir/$OLD_FOLDER/").distinct()

    data class Saved(val uri: Uri, val name: String)

    /** Where videos go: Movies/<folder> (or Download/<folder>/Videos). */
    fun videoFolderLabel(sub: String?) =
        (if (base == "Download") "${Environment.DIRECTORY_DOWNLOADS}/$folder/Videos" else "${Environment.DIRECTORY_MOVIES}/$folder") +
            (sub?.let { "/" + Links.safeName(it) } ?: "")

    fun saveVideo(context: Context, file: File, subFolder: String?): Saved {
        val label = videoFolderLabel(subFolder)
        if (Build.VERSION.SDK_INT < 29) {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStorageDirectory(), label)
            if (!dir.exists() && !dir.mkdirs()) throw RuntimeException("No permission to write to $label")
            var target = File(dir, file.name)
            var n = 1
            while (target.exists()) target = File(dir, "${file.nameWithoutExtension} ($n).${file.extension}").also { n++ }
            file.copyTo(target)
            val latch = java.util.concurrent.CountDownLatch(1)
            var scanned: Uri? = null
            MediaScannerConnection.scanFile(context, arrayOf(target.absolutePath), null) { _, uri -> scanned = uri; latch.countDown() }
            latch.await(5, java.util.concurrent.TimeUnit.SECONDS)
            return Saved(scanned ?: Uri.fromFile(target), target.name)
        }
        val resolver = context.contentResolver
        val collection = if (base == "Download") MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        else MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
            put(MediaStore.MediaColumns.MIME_TYPE, if (file.extension.equals("webm", true)) "video/webm" else "video/mp4")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "$label/")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values) ?: throw RuntimeException("Could not create the file in $label")
        try {
            resolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } catch (e: Throwable) {
            resolver.delete(uri, null, null)
            throw e
        }
        val name = resolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: file.name
        return Saved(uri, name)
    }

    fun save(context: Context, file: File, subFolder: String?): Saved {
        val sub = subFolder?.let { Links.safeName(it) }
        return if (Build.VERSION.SDK_INT >= 29) saveMediaStore(context, file, sub) else saveLegacy(context, file, sub)
    }

    private fun mime(ext: String) = when (ext.lowercase()) {
        "mp3" -> "audio/mpeg"
        "m4a", "aac" -> "audio/mp4"
        "opus", "ogg" -> "audio/ogg"
        "webm" -> "audio/webm"
        "flac" -> "audio/flac"
        "wav" -> "audio/wav"
        else -> "audio/*"
    }

    @androidx.annotation.RequiresApi(29)
    private fun saveMediaStore(context: Context, file: File, sub: String?): Saved {
        val resolver = context.contentResolver
        val collection = if (base == "Download") MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        else MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime(file.extension))
            put(MediaStore.MediaColumns.RELATIVE_PATH, baseDir + "/" + folder + (sub?.let { "/$it" } ?: "") + "/")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
            if (base != "Download") put(MediaStore.Audio.Media.IS_MUSIC, 1)
        }
        val uri = resolver.insert(collection, values) ?: throw RuntimeException("Could not create the file in the Music folder")
        try {
            resolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } catch (e: Throwable) {
            resolver.delete(uri, null, null)
            throw e
        }
        // The system may have renamed it ("Song (1).mp3") if the name was taken.
        val name = resolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: file.name
        return Saved(uri, name)
    }

    @Suppress("DEPRECATION")
    private fun saveLegacy(context: Context, file: File, sub: String?): Saved {
        var dir = File(Environment.getExternalStoragePublicDirectory(baseDir), folder)
        if (sub != null) dir = File(dir, sub)
        if (!dir.exists() && !dir.mkdirs()) throw RuntimeException("No permission to write to the $baseDir folder")
        var target = File(dir, file.name)
        var n = 1
        while (target.exists()) target = File(dir, "${file.nameWithoutExtension} ($n).${file.extension}").also { n++ }
        file.copyTo(target)
        // Wait briefly for the media scanner so we get a content:// link that music players can open.
        val latch = java.util.concurrent.CountDownLatch(1)
        var scanned: Uri? = null
        MediaScannerConnection.scanFile(context, arrayOf(target.absolutePath), null) { _, uri -> scanned = uri; latch.countDown() }
        latch.await(5, java.util.concurrent.TimeUnit.SECONDS)
        return Saved(scanned ?: Uri.fromFile(target), target.name)
    }
}
