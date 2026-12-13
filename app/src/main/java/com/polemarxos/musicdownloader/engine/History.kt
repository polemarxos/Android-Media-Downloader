package com.polemarxos.musicdownloader.engine

import org.json.JSONArray
import org.json.JSONObject

/** Saves the download list between app starts (JSON). Pure Kotlin + org.json (unit tested). */
object History {
    fun toJson(items: List<DownloadItem>): String {
        val arr = JSONArray()
        for (d in items) {
            // Songs that were still waiting or running when the app closed come back as "cancelled" (retry possible).
            val status = if (d.status == DownloadStatus.Queued || d.status == DownloadStatus.Running) DownloadStatus.Cancelled else d.status
            val t = d.track
            arr.put(JSONObject().apply {
                put("id", d.id)
                put("url", t.url)
                put("title", t.title)
                put("uploader", t.uploader)
                t.durationSeconds?.let { put("duration", it) }
                t.thumbnail?.let { put("thumbnail", it) }
                t.known?.let { k ->
                    put("knownArtist", k.artist); put("knownTitle", k.title); k.album?.let { put("knownAlbum", it) }
                }
                d.folder?.let { put("folder", it) }
                put("status", status.name)
                d.error?.let { put("error", it) }
                d.fileUri?.let { put("fileUri", it) }
                d.fileName?.let { put("fileName", it) }
                if (status == DownloadStatus.Done) put("detail", d.detail)
                if (d.video) put("video", true)
                d.chapters?.let { cs ->
                    put("chapters", JSONArray().apply {
                        cs.forEach { c -> put(JSONObject().put("start", c.start).put("end", c.end).put("title", c.title)) }
                    })
                }
            })
        }
        return arr.toString()
    }

    fun fromJson(json: String): List<DownloadItem> {
        val arr = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val known = if (o.has("knownArtist")) KnownSong(o.getString("knownArtist"), o.getString("knownTitle"), o.optStringOrNull("knownAlbum")) else null
            val track = Track(
                url = o.optString("url"),
                title = o.optString("title"),
                uploader = o.optString("uploader"),
                durationSeconds = if (o.has("duration")) o.getDouble("duration") else null,
                thumbnail = o.optStringOrNull("thumbnail"),
                known = known,
            )
            DownloadItem(
                id = o.optString("id"),
                track = track,
                folder = o.optStringOrNull("folder"),
                status = runCatching { DownloadStatus.valueOf(o.getString("status")) }.getOrDefault(DownloadStatus.Cancelled),
                progress = if (o.optString("status") == "Done") 1f else 0f,
                detail = o.optString("detail"),
                error = o.optStringOrNull("error"),
                fileUri = o.optStringOrNull("fileUri"),
                fileName = o.optStringOrNull("fileName"),
                video = o.optBoolean("video", false),
                chapters = o.optJSONArray("chapters")?.let { a ->
                    (0 until a.length()).mapNotNull { j ->
                        a.optJSONObject(j)?.let { c -> Chapter(c.getDouble("start"), c.getDouble("end"), c.getString("title")) }
                    }
                },
            )
        }
    }

    private fun JSONObject.optStringOrNull(k: String): String? = if (has(k) && !isNull(k)) getString(k) else null
}
