package com.polemarxos.musicdownloader.engine

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Playlists the user follows: "Sync" downloads only the songs that are new since last time. */
object Followed {
    data class Playlist(
        val url: String,
        val title: String,
        /** Songs already seen (downloaded, or skipped on purpose). */
        val seen: Set<String>,
        val songCount: Int,
        val lastSync: Long,
        val lastNew: Int = 0,
        val syncing: Boolean = false,
        val error: String? = null,
    )

    private val _list = MutableStateFlow<List<Playlist>>(emptyList())
    val list: StateFlow<List<Playlist>> = _list
    private var file: File? = null

    /** A song's identity in a playlist (Spotify songs have no fixed link). */
    fun key(t: Track): String = t.known?.let { "s:" + Dupes.normalize("${it.artist} ${it.title}") } ?: t.url

    fun load(context: Context) {
        file = File(context.filesDir, "followed.json")
        _list.value = runCatching { fromJson(file!!.readText()) }.getOrDefault(emptyList())
    }

    private fun save() {
        val f = file ?: return
        runCatching { f.writeText(toJson(_list.value)) }
    }

    fun isFollowed(url: String) = _list.value.any { it.url == url }

    /** Follow a playlist; [tracks] are the songs it has now (downloaded now or skipped on purpose). */
    fun follow(url: String, title: String, tracks: List<Track>) {
        _list.update { l -> l.filterNot { it.url == url } + Playlist(url, title, tracks.map { key(it) }.toSet(), tracks.size, System.currentTimeMillis()) }
        save()
    }

    fun unfollow(url: String) {
        _list.update { l -> l.filterNot { it.url == url } }
        save()
    }

    private fun change(url: String, f: (Playlist) -> Playlist) = _list.update { l -> l.map { if (it.url == url) f(it) else it } }

    /** Reads the playlist again and downloads the new songs. Returns how many were new. */
    suspend fun sync(context: Context, url: String): Int = withContext(Dispatchers.IO) {
        val p = _list.value.firstOrNull { it.url == url } ?: return@withContext 0
        change(url) { it.copy(syncing = true, error = null) }
        try {
            val content = Engine.readLink(url)
            val new = newSongs(p, content.tracks).filter { Library.findCopy(it) == null }
            if (new.isNotEmpty()) Downloads.add(context, new, folder = p.title)
            change(url) {
                it.copy(
                    seen = it.seen + content.tracks.map { t -> key(t) }, songCount = content.tracks.size,
                    lastSync = System.currentTimeMillis(), lastNew = new.size, syncing = false,
                )
            }
            save()
            new.size
        } catch (e: Throwable) {
            change(url) { it.copy(syncing = false, error = e.message ?: e.toString()) }
            0
        }
    }

    suspend fun syncAll(context: Context): Int {
        var total = 0
        for (p in _list.value) total += sync(context, p.url)
        return total
    }

    fun newSongs(p: Playlist, tracks: List<Track>) = tracks.filter { key(it) !in p.seen }

    fun toJson(list: List<Playlist>): String = JSONArray().apply {
        list.forEach { p ->
            put(JSONObject().put("url", p.url).put("title", p.title).put("seen", JSONArray(p.seen.toList()))
                .put("songCount", p.songCount).put("lastSync", p.lastSync).put("lastNew", p.lastNew))
        }
    }.toString()

    fun fromJson(json: String): List<Playlist> {
        val a = JSONArray(json)
        return (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val seen = o.optJSONArray("seen")?.let { s -> (0 until s.length()).map { s.getString(it) }.toSet() } ?: emptySet()
            Playlist(o.getString("url"), o.optString("title"), seen, o.optInt("songCount"), o.optLong("lastSync"), o.optInt("lastNew"))
        }
    }
}
