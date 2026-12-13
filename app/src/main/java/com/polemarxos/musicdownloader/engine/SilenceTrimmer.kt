package com.polemarxos.musicdownloader.engine

import android.content.Context
import android.util.Log
import java.io.File

/**
 * Cuts silence at the start and end of a song. ffmpeg's silencedetect finds it, then the audio is cut
 * without re-encoding (no quality loss); tags and cover art are kept.
 */
object SilenceTrimmer {
    data class Cut(val start: Double, val end: Double)

    private const val KEEP = 0.1        // seconds of silence left at each end, so it doesn't sound clipped
    private const val MIN_SILENCE = 0.5 // shorter pauses are left alone (silencedetect d= uses the same)

    fun detectArgs(input: String) =
        listOf("-hide_banner", "-nostats", "-i", input, "-af", "silencedetect=n=-50dB:d=$MIN_SILENCE", "-f", "null", "-")

    fun cutArgs(input: String, output: String, cut: Cut) = listOf(
        "-y", "-hide_banner", "-loglevel", "error",
        "-ss", "%.3f".format(java.util.Locale.ROOT, cut.start), "-to", "%.3f".format(java.util.Locale.ROOT, cut.end),
        "-i", input, "-i", input,
        "-map", "0:a", "-map", "1:v?", "-c", "copy", "-disposition:v", "attached_pic",
        "-map_metadata", "1", "-id3v2_version", "3", output,
    )

    /** Reads silencedetect output; null when there is nothing worth cutting. */
    fun plan(output: String): Cut? {
        val duration = Regex("""Duration:\s*(\d+):(\d+):(\d+(?:\.\d+)?)""").find(output)?.let {
            it.groupValues[1].toDouble() * 3600 + it.groupValues[2].toDouble() * 60 + it.groupValues[3].toDouble()
        } ?: return null
        val silences = mutableListOf<Pair<Double, Double?>>()
        for (line in output.lines()) {
            Regex("""silence_start:\s*(-?[\d.]+)""").find(line)?.let { silences += it.groupValues[1].toDouble() to null }
            Regex("""silence_end:\s*([\d.]+)""").find(line)?.let {
                if (silences.isNotEmpty() && silences.last().second == null)
                    silences[silences.lastIndex] = silences.last().first to it.groupValues[1].toDouble()
            }
        }
        if (silences.isEmpty()) return null
        var start = 0.0
        var end = duration
        val first = silences.first()
        if (first.first <= 0.1 && first.second != null && first.second!! < duration - 1) {
            start = maxOf(0.0, first.second!! - KEEP)
        }
        val last = silences.last()
        val lastEnd = last.second ?: duration
        if (lastEnd >= duration - 0.3 && last.first > start + 1 && duration - last.first >= MIN_SILENCE) {
            end = minOf(duration, last.first + KEEP)
        }
        if (start < MIN_SILENCE - KEEP && end > duration - MIN_SILENCE + KEEP) return null
        if (end - start < 1) return null
        return Cut(start, end)
    }

    /** Trims [file] in place. Returns true when something was cut; on any problem the file stays as it was. */
    fun trim(context: Context, file: File): Boolean {
        return try {
            val detect = Ffmpeg.ffmpeg(context, detectArgs(file.absolutePath), 120).output
            val cut = plan(detect) ?: return false
            val tmp = File(file.parentFile, "trim-" + file.name)
            val (code, out) = Ffmpeg.ffmpeg(context, cutArgs(file.absolutePath, tmp.absolutePath, cut), 120)
            if (code != 0 || !tmp.exists() || tmp.length() < 1024) {
                Log.w("SilenceTrimmer", "cut failed: $out")
                tmp.delete()
                return false
            }
            file.delete()
            tmp.renameTo(file)
        } catch (e: Throwable) {
            Log.w("SilenceTrimmer", "trim failed", e)
            false
        }
    }
}
