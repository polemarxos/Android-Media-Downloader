package com.polemarxos.musicdownloader.engine

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

/** Puts finished songs into the phone's Music/Music Downloader folder, where every music player finds them. */
object MusicStore {
    const val FOLDER = "Music Downloader"

    fun folderLabel(sub: String?) = "Music/$FOLDER" + (sub?.let { "/" + Links.safeName(it) } ?: "")

    data class Saved(val uri: Uri, val name: String)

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

    private fun saveMediaStore(context: Context, file: File, sub: String?): Saved {
        val resolver = context.contentResolver
        val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, file.name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime(file.extension))
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/" + FOLDER + (sub?.let { "/$it" } ?: "") + "/")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
            put(MediaStore.Audio.Media.IS_MUSIC, 1)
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
        var dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), FOLDER)
        if (sub != null) dir = File(dir, sub)
        if (!dir.exists() && !dir.mkdirs()) throw RuntimeException("No permission to write to the Music folder")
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
