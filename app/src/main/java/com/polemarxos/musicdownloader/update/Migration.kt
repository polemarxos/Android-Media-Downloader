package com.polemarxos.musicdownloader.update

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.ParcelFileDescriptor
import android.os.Process
import java.io.File
import java.io.FileNotFoundException

/**
 * Moving from the old package name (com.polemarxos.musicdownloader, up to 1.5.4) to the new one
 * (com.polemarxos.mediadownloader, from 1.6.0).
 *
 * Android sees two package names as two different apps, so:
 * - Releases carry the new app as MediaDownloader-*.apk and, under the old file names
 *   (MusicDownloader-*.apk, which old versions look for), the same app built with the old package name.
 *   That old-package build ("bridge") offers to install the new app instead of updating itself.
 * - On its first start the new app copies the settings, the downloads list and the followed playlists
 *   from the old one (through [MigrationProvider], only for apps signed with the same key), then offers
 *   to remove the old copy.
 */
object Migration {
    const val OLD_PACKAGE = "com.polemarxos.musicdownloader"
    const val NEW_PACKAGE = "com.polemarxos.mediadownloader"

    /** What moves to the new app (paths inside the app's data folder). */
    val FILES = listOf("shared_prefs/settings.xml", "files/downloads.json", "files/followed.json")

    /** This is the old-package build. */
    fun isLegacy(context: Context) = context.packageName == OLD_PACKAGE

    fun isInstalled(context: Context, pkg: String): Boolean = try {
        context.packageManager.getPackageInfo(pkg, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    /** The other copy that is still on the phone, or null. */
    fun otherCopy(context: Context): String? {
        val other = if (isLegacy(context)) NEW_PACKAGE else OLD_PACKAGE
        return other.takeIf { isInstalled(context, it) }
    }

    /**
     * New app, before anything reads the settings: copy the old app's data once. Done when it worked, or when
     * the old app isn't there (a fresh install). An old version without the hand-over is asked again next time.
     */
    fun importFromOld(context: Context) {
        if (context.packageName != NEW_PACKAGE) return
        val marker = File(context.filesDir, ".moved-from-old-app")
        if (marker.exists()) return
        if (!isInstalled(context, OLD_PACKAGE)) {
            marker.writeText("fresh install")
            return
        }
        var copied = 0
        for (name in FILES) {
            runCatching {
                context.contentResolver.openInputStream(Uri.parse("content://$OLD_PACKAGE.migrate/$name"))?.use { input ->
                    val target = File(context.applicationInfo.dataDir, name)
                    target.parentFile?.mkdirs()
                    val tmp = File(target.path + ".tmp")
                    tmp.outputStream().use { input.copyTo(it) }
                    tmp.renameTo(target)
                    copied++
                }
            }
        }
        if (copied > 0) marker.writeText("copied $copied files")
    }

    fun uninstallIntent(pkg: String): Intent =
        Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun openIntent(context: Context, pkg: String): Intent? =
        context.packageManager.getLaunchIntentForPackage(pkg)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}

/** Hands the files in [Migration.FILES] to the other copy of this app – only if it is signed with the same key. */
class MigrationProvider : ContentProvider() {
    override fun onCreate() = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val ctx = context ?: throw FileNotFoundException()
        if (ctx.packageManager.checkSignatures(Binder.getCallingUid(), Process.myUid()) != PackageManager.SIGNATURE_MATCH) {
            throw SecurityException("Only Media Downloader itself may read this")
        }
        val name = uri.path?.trimStart('/') ?: throw FileNotFoundException()
        if (name !in Migration.FILES) throw FileNotFoundException(name)
        val f = File(ctx.applicationInfo.dataDir, name)
        if (!f.exists()) throw FileNotFoundException(name)
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
}
