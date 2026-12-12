package com.polemarxos.musicdownloader.engine

import java.text.Normalizer

/** Decides whether two songs are the same, from titles, artists and file names. Pure Kotlin (unit tested). */
object Dupes {
    private val bracketJunk = Regex(
        """[(\[][^)\]]*(official|video|audio|lyric|visuali[sz]er|hd|hq|4k|remaster|explicit|clean|music video|mv|topic)[^)\]]*[)\]]""",
        RegexOption.IGNORE_CASE
    )
    private val feat = Regex("""[(\[]?\s*\b(feat|ft|featuring)\b\.?[^)\]\-]*[)\]]?""", RegexOption.IGNORE_CASE)
    private val trackNo = Regex("""^\s*\d{1,3}\s*[.\-_)]\s*""")
    private val audioExt = Regex("""\.(mp3|m4a|opus|ogg|webm|aac|flac|wav)$""", RegexOption.IGNORE_CASE)

    /** "Rick Astley - Never Gonna Give You Up (Official Video) [4K]" → "rick astley never gonna give you up". */
    fun normalize(text: String): String {
        var t = text.replace(' ', ' ')
        t = audioExt.replace(t, "")
        t = trackNo.replace(t, "")
        t = bracketJunk.replace(t, " ")
        t = feat.replace(t, " ")
        t = t.replace(Regex("""\s-\s*topic\b""", RegexOption.IGNORE_CASE), " ")
        t = Normalizer.normalize(t, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        t = t.lowercase().replace("&", " and ").replace(Regex("[^\\p{L}\\p{N}]+"), " ")
        return t.trim().replace(Regex("\\s+"), " ")
    }

    private fun keys(vararg parts: String?): Set<String> =
        parts.filterNotNull().map { normalize(it) }.filter { it.length >= 2 }.toSet()

    /** Ways a song could be named, for a song we are about to download. */
    fun keysFor(track: Track): Set<String> {
        val k = track.known
        if (k != null) return keys("${k.artist} - ${k.title}")
        val uploader = track.uploader.replace(Regex("""\s*-\s*Topic$|VEVO$""", RegexOption.IGNORE_CASE), "")
        return keys(track.title, if (uploader.isNotBlank()) "$uploader - ${track.title}" else null)
    }

    /** Ways a song in the music folder could be named (file name and tags). */
    fun keysFor(fileName: String, tagTitle: String?, tagArtist: String?): Set<String> =
        keys(fileName, tagTitle?.let { t -> if (!tagArtist.isNullOrBlank()) "$tagArtist - $t" else t })

    fun same(a: Set<String>, b: Set<String>) = a.any { it in b }
}
