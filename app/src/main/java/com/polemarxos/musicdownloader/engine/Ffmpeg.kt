package com.polemarxos.musicdownloader.engine

import android.content.Context
import java.io.File
import java.util.concurrent.TimeUnit

/** Runs the ffmpeg / ffprobe that come with youtubedl-android directly (they need its library folders). */
object Ffmpeg {
    data class Result(val code: Int, val output: String)

    fun ffmpeg(context: Context, args: List<String>, timeoutSec: Long = 180) = run(context, "libffmpeg.so", args, timeoutSec)

    fun ffprobe(context: Context, args: List<String>, timeoutSec: Long = 60) = run(context, "libffprobe.so", args, timeoutSec)

    private fun run(context: Context, binary: String, args: List<String>, timeoutSec: Long): Result {
        val base = File(context.noBackupFilesDir, "youtubedl-android/packages")
        val bin = File(context.applicationInfo.nativeLibraryDir, binary)
        val pb = ProcessBuilder(listOf(bin.absolutePath) + args).redirectErrorStream(binary == "libffmpeg.so")
        pb.environment()["LD_LIBRARY_PATH"] = "${base}/python/usr/lib:${base}/ffmpeg/usr/lib"
        pb.environment()["TMPDIR"] = context.cacheDir.absolutePath
        val p = pb.start()
        val out = StringBuilder()
        val reader = Thread { p.inputStream.bufferedReader().forEachLine { out.appendLine(it) } }.apply { start() }
        if (binary != "libffmpeg.so") Thread { p.errorStream.bufferedReader().forEachLine { } }.start()
        // Process.waitFor(timeout) needs Android 8, so wait in steps.
        val deadline = System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(timeoutSec)
        var code: Int? = null
        while (code == null) {
            code = try { p.exitValue() } catch (_: IllegalThreadStateException) { null }
            if (code == null) {
                if (System.currentTimeMillis() > deadline) {
                    p.destroy()
                    throw RuntimeException("$binary took too long")
                }
                Thread.sleep(50)
            }
        }
        reader.join(2000)
        return Result(code, out.toString())
    }
}
