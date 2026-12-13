package com.polemarxos.musicdownloader.engine

import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Writes lyrics into an MP3 as a real ID3 "USLT" frame (ffmpeg only writes a custom TXXX field that
 * music players don't read). Keeps all other tags and the cover. Pure Kotlin (unit tested).
 */
object Id3Lyrics {
    fun write(file: File, lyrics: String?) {
        file.writeBytes(withLyrics(file.readBytes(), lyrics))
    }

    /** The MP3 bytes with the lyrics replaced (null/blank = remove lyrics). */
    fun withLyrics(mp3: ByteArray, lyrics: String?): ByteArray {
        var version = 3
        val frames = mutableListOf<ByteArray>()
        var audioStart = 0
        if (mp3.size >= 10 && mp3[0] == 'I'.code.toByte() && mp3[1] == 'D'.code.toByte() && mp3[2] == '3'.code.toByte()) {
            version = mp3[3].toInt()
            val flags = mp3[5].toInt() and 0xFF
            val size = syncsafe(mp3, 6)
            audioStart = 10 + size + (if (flags and 0x10 != 0) 10 else 0)
            if (version !in 3..4 || flags and 0xC0 != 0) {
                // Unusual tag (v2.2, unsynchronised or extended header): leave the file alone.
                return mp3
            }
            var pos = 10
            val end = minOf(10 + size, mp3.size)
            while (pos + 10 <= end) {
                if (mp3[pos].toInt() == 0) break // padding
                val id = String(mp3, pos, 4, Charsets.ISO_8859_1)
                val fsize = if (version == 4) syncsafe(mp3, pos + 4) else int32(mp3, pos + 4)
                if (fsize < 0 || pos + 10 + fsize > end) break
                val frame = mp3.copyOfRange(pos, pos + 10 + fsize)
                if (!(id == "USLT" || (id == "TXXX" && isLyricsTxxx(frame)))) frames += frame
                pos += 10 + fsize
            }
        }
        if (!lyrics.isNullOrBlank()) frames += usltFrame(lyrics.replace("\r\n", "\n"), version)
        val body = ByteArrayOutputStream()
        frames.forEach { body.write(it) }
        body.write(ByteArray(1024)) // padding
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), version.toByte(), 0, 0))
        out.write(toSyncsafe(body.size()))
        out.write(body.toByteArray())
        out.write(mp3, audioStart, mp3.size - audioStart)
        return out.toByteArray()
    }

    private fun usltFrame(text: String, version: Int): ByteArray {
        val content = ByteArrayOutputStream()
        content.write(1) // UTF-16 with BOM
        content.write("eng".toByteArray(Charsets.ISO_8859_1))
        content.write(byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 0, 0)) // empty description
        content.write(byteArrayOf(0xFF.toByte(), 0xFE.toByte()))
        content.write(text.toByteArray(Charsets.UTF_16LE))
        val c = content.toByteArray()
        val header = ByteArrayOutputStream()
        header.write("USLT".toByteArray(Charsets.ISO_8859_1))
        header.write(if (version == 4) toSyncsafe(c.size) else int32Bytes(c.size))
        header.write(byteArrayOf(0, 0))
        header.write(c)
        return header.toByteArray()
    }

    private fun isLyricsTxxx(frame: ByteArray): Boolean {
        if (frame.size < 12) return false
        val enc = frame[10].toInt()
        val data = frame.copyOfRange(11, frame.size)
        val desc = when (enc) {
            1, 2 -> {
                var i = 0
                while (i + 1 < data.size && !(data[i].toInt() == 0 && data[i + 1].toInt() == 0)) i += 2
                val cs = if (enc == 2) Charsets.UTF_16BE else Charsets.UTF_16
                String(data, 0, i, cs)
            }
            else -> {
                val i = data.indexOf(0).let { if (it < 0) data.size else it }
                String(data, 0, i, if (enc == 3) Charsets.UTF_8 else Charsets.ISO_8859_1)
            }
        }
        return desc.trim().uppercase() in setOf("USLT", "LYRICS", "UNSYNCEDLYRICS")
    }

    private fun syncsafe(b: ByteArray, o: Int) =
        ((b[o].toInt() and 0x7F) shl 21) or ((b[o + 1].toInt() and 0x7F) shl 14) or ((b[o + 2].toInt() and 0x7F) shl 7) or (b[o + 3].toInt() and 0x7F)

    private fun int32(b: ByteArray, o: Int) =
        ((b[o].toInt() and 0xFF) shl 24) or ((b[o + 1].toInt() and 0xFF) shl 16) or ((b[o + 2].toInt() and 0xFF) shl 8) or (b[o + 3].toInt() and 0xFF)

    private fun toSyncsafe(n: Int) = byteArrayOf(((n shr 21) and 0x7F).toByte(), ((n shr 14) and 0x7F).toByte(), ((n shr 7) and 0x7F).toByte(), (n and 0x7F).toByte())

    private fun int32Bytes(n: Int) = byteArrayOf((n shr 24).toByte(), (n shr 16).toByte(), (n shr 8).toByte(), n.toByte())
}
