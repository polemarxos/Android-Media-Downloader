package com.polemarxos.musicdownloader.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.polemarxos.musicdownloader.BuildConfig
import com.polemarxos.musicdownloader.engine.Engine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import kotlin.coroutines.coroutineContext

/**
 * Self-update from GitHub Releases. The APK is downloaded by the app itself (not Android's download
 * manager) into its own cache, checked, and then handed to the system installer.
 */
object Updater {
    /**
     * The GitHub repository, newest name first. If the repository is renamed (or not yet), the next name
     * is tried; GitHub also redirects an old name to the new one, so older versions keep updating.
     */
    val REPOS = listOf("polemarxos/Android-Media-Downloader", "polemarxos/Android-Music-Downloader")

    /** The name that answered last (for the About link). */
    @Volatile var REPO: String = REPOS.first()
        private set
    val currentVersion: String get() = BuildConfig.VERSION_NAME

    /** [moving] = the old-package copy installing the new app (same or newer version). */
    data class Update(val version: String, val notes: String, val apk: Versions.Asset, val pageUrl: String, val moving: Boolean = false)

    /** The newer release, or null when this is the newest version. Throws on network errors. */
    suspend fun check(legacy: Boolean = false): Update? = withContext(Dispatchers.IO) {
        for (repo in REPOS) {
            try {
                return@withContext check(repo, legacy).also { REPO = repo }
            } catch (_: RepoMissing) {
            }
        }
        null // no release found under any name
    }

    private class RepoMissing : RuntimeException()

    private fun check(repo: String, legacy: Boolean): Update? {
        val req = Request.Builder()
            .url("https://api.github.com/repos/$repo/releases/latest")
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "MediaDownloader-Android/$currentVersion")
            .build()
        Engine.http.newCall(req).execute().use { resp ->
            if (resp.code == 404) throw RepoMissing() // no such repository (name) or no release yet
            if (!resp.isSuccessful) throw RuntimeException("GitHub answered ${resp.code}")
            val release = Versions.parseRelease(resp.body!!.string())
            val apk = Versions.pickApk(release.assets, Build.SUPPORTED_ABIS.toList()) ?: return null
            // The old-package copy moves to the new app as soon as the release has it, even at the same version.
            val moving = legacy && apk.name.startsWith("MediaDownloader", ignoreCase = true)
            if (!moving && !Versions.isNewer(release.version, currentVersion)) return null
            return Update(release.version, Versions.shortNotes(release.notes), apk, release.pageUrl, moving)
        }
    }

    private fun updateDir(context: Context) = File(context.cacheDir, "updates")

    /** Downloads the APK with progress (0..1). Returns the checked file. */
    suspend fun download(context: Context, update: Update, progress: (Float) -> Unit): File =
        withContext(Dispatchers.IO) {
            val dir = updateDir(context)
            dir.deleteRecursively()
            dir.mkdirs()
            val part = File(dir, "update.apk.part")
            val target = File(dir, "MediaDownloader-${update.version}.apk")
            val req = Request.Builder().url(update.apk.url)
                .header("User-Agent", "MediaDownloader-Android/$currentVersion").build()
            Engine.http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw RuntimeException("Download failed (${resp.code})")
                val body = resp.body!!
                val total = body.contentLength().takeIf { it > 0 } ?: update.apk.size
                body.byteStream().use { input ->
                    part.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        var done = 0L
                        var lastReport = 0L
                        while (true) {
                            coroutineContext.ensureActive()
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            done += n
                            if (total > 0 && done - lastReport > 256 * 1024) {
                                lastReport = done
                                progress((done.toFloat() / total).coerceIn(0f, 1f))
                            }
                        }
                    }
                }
            }
            if (update.apk.size > 0 && part.length() != update.apk.size) {
                part.delete()
                throw RuntimeException("The download was incomplete, please try again")
            }
            // Make sure it really is this app, in the expected version, before installing.
            @Suppress("DEPRECATION")
            val info = context.packageManager.getPackageArchiveInfo(part.absolutePath, 0)
            val expected = if (update.moving) Migration.NEW_PACKAGE else context.packageName
            if (info == null || info.packageName != expected) {
                part.delete()
                throw RuntimeException("The downloaded file is not a Media Downloader APK")
            }
            part.renameTo(target)
            progress(1f)
            target
        }

    /** Android 8+: the user must allow this app to install updates once. */
    fun canInstall(context: Context): Boolean =
        Build.VERSION.SDK_INT < 26 || context.packageManager.canRequestPackageInstalls()

    fun openInstallPermissionSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    /** Opens the system installer for the downloaded APK. */
    fun install(context: Context, apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", apk)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    /** Removes old update files (called at start). */
    fun cleanUp(context: Context) {
        updateDir(context).listFiles()?.forEach { f ->
            val v = Regex("""MusicDownloader-(.+)\.apk""").find(f.name)?.groupValues?.get(1)
            if (v == null || !Versions.isNewer(v, currentVersion)) f.delete()
        }
    }
}
