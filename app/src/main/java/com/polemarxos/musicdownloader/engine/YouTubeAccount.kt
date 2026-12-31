package com.polemarxos.musicdownloader.engine

import android.content.Context
import android.net.Uri
import android.webkit.CookieManager
import java.io.File

/**
 * The user's own YouTube sign-in, for when YouTube asks to "confirm you're not a bot".
 *
 * YouTube's own answer to that check is signing in; yt-dlp then needs the sign-in cookies
 * (`--cookies`, see its FAQ "How do I pass cookies to yt-dlp"). They are kept only in the app's private
 * storage and passed to yt-dlp only when YouTube refused without them. A spare Google account is best:
 * YouTube may flag accounts used for downloading.
 */
object YouTubeAccount {
    private const val FILE = "youtube-cookies.txt"

    fun file(context: Context) = File(context.filesDir, FILE)

    fun isSignedIn(context: Context) = file(context).let { it.isFile && it.length() > 0 }

    /** The cookies file for yt-dlp, or null when not signed in. */
    fun cookiesPath(context: Context?): String? =
        context?.let { file(it) }?.takeIf { it.isFile && it.length() > 0 }?.absolutePath

    /** Signed in on YouTube in the sign-in screen: one of these cookies is only there after signing in. */
    fun webViewSignedIn(): Boolean {
        val c = CookieManager.getInstance().getCookie("https://www.youtube.com") ?: return false
        return listOf("SAPISID=", "__Secure-3PAPISID=", "LOGIN_INFO=").any { it in c }
    }

    /**
     * Saves the sign-in screen's YouTube cookies for yt-dlp, then clears them from the sign-in screen
     * (yt-dlp's FAQ: the session must not keep being used elsewhere, or YouTube replaces it).
     */
    fun saveFromWebView(context: Context): Boolean {
        val cm = CookieManager.getInstance()
        val yt = cm.getCookie("https://www.youtube.com").orEmpty()
        val google = cm.getCookie("https://www.google.com").orEmpty()
        val text = netscape(listOf(".youtube.com" to yt, ".google.com" to google))
        if (!text.contains("\t")) return false
        file(context).writeText(text)
        cm.removeAllCookies(null)
        cm.flush()
        return true
    }

    /** "a=1; b=2" for each domain → the Netscape cookies file yt-dlp reads. */
    fun netscape(domains: List<Pair<String, String>>, now: Long = System.currentTimeMillis()): String {
        val expires = now / 1000 + 365L * 24 * 3600
        val sb = StringBuilder("# Netscape HTTP Cookie File\n")
        for ((domain, header) in domains) {
            header.split(';').map { it.trim() }.filter { '=' in it }.forEach { pair ->
                val name = pair.substringBefore('=').trim()
                val value = pair.substringAfter('=').trim()
                if (name.isNotEmpty()) sb.append("$domain\tTRUE\t/\tTRUE\t$expires\t$name\t$value\n")
            }
        }
        return sb.toString()
    }

    /** A cookies.txt exported from a browser (Netscape format, with YouTube cookies). */
    fun import(context: Context, uri: Uri): Boolean {
        val text = context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: return false
        if (!looksValid(text)) return false
        file(context).writeText(text)
        return true
    }

    fun looksValid(text: String): Boolean =
        text.lineSequence().any { line -> !line.startsWith("#") && line.split('\t').size >= 7 && "youtube.com" in line }

    fun signOut(context: Context) {
        file(context).delete()
        runCatching { CookieManager.getInstance().apply { removeAllCookies(null); flush() } }
    }
}
