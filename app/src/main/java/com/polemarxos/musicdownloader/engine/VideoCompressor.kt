package com.polemarxos.musicdownloader.engine

import android.content.Context
import android.util.Log
import java.io.File

/** Makes downloaded videos smaller by re-encoding them (H.264 or H.265) with the bundled ffmpeg. */
object VideoCompressor {
    /** Constant-quality levels (higher = smaller file, lower quality). */
    fun crf(level: String, hevc: Boolean): Int? = when (level) {
        "light" -> if (hevc) 26 else 23
        "medium" -> if (hevc) 30 else 27
        "strong" -> if (hevc) 34 else 31
        else -> null
    }

    fun args(input: String, output: String, level: String, hevc: Boolean): List<String>? {
        val q = crf(level, hevc) ?: return null
        return listOf(
            "-y", "-hide_banner", "-loglevel", "error", "-i", input,
            // 0:V = the real video (not the cover picture), 0:a = sound
            "-map", "0:V:0", "-map", "0:a:0?", "-map", "0:s?", "-c:s", "mov_text",
            "-c:v", if (hevc) "libx265" else "libx264", "-preset", if (hevc) "fast" else "veryfast", "-crf", q.toString(),
        ) + (if (hevc) listOf("-tag:v", "hvc1", "-x265-params", "log-level=error") else emptyList()) + listOf(
            "-pix_fmt", "yuv420p",
            "-c:a", "aac", "-b:a", "128k", "-map_metadata", "0", "-movflags", "+faststart", output,
        )
    }

    /** Returns the compressed file, or the original when ffmpeg fails or the result isn't smaller. */
    fun compress(context: Context, file: File, level: String, codec: String): File {
        val out = File(file.parentFile, "small-" + file.nameWithoutExtension + ".mp4")
        val a = args(file.absolutePath, out.absolutePath, level, codec == "h265") ?: return file
        return try {
            val r = Ffmpeg.ffmpeg(context, a, timeoutSec = 4 * 3600)
            if (r.code != 0 || !out.exists() || out.length() < 1024 || out.length() >= file.length()) {
                Log.w("VideoCompressor", "not used: ${r.output.takeLast(500)}")
                out.delete()
                file
            } else {
                val target = File(file.parentFile, file.nameWithoutExtension + ".mp4")
                file.delete()
                if (out.renameTo(target)) target else out
            }
        } catch (e: Throwable) {
            Log.w("VideoCompressor", "failed", e)
            out.delete()
            file
        }
    }
}
