package com.polemarxos.musicdownloader.engine

enum class Source(val label: String, val searchPrefix: String) {
    YouTube("YouTube", "ytsearch"),
    YouTubeMusic("YT Music", ""),
    SoundCloud("SoundCloud", "scsearch"),
}

/** One search result or one entry of a playlist / album link. */
data class Track(
    val url: String,
    val title: String,
    val uploader: String = "",
    val durationSeconds: Double? = null,
    val thumbnail: String? = null,
    /** For Spotify songs: the real artist and title, used for the file name and tags. */
    val known: KnownSong? = null,
)

/** A chapter of a long video (e.g. one song of a full album video). Times in seconds. */
data class Chapter(val start: Double, val end: Double, val title: String)

data class KnownSong(val artist: String, val title: String, val album: String? = null)

/** What a pasted link turned out to be. */
data class LinkContent(
    val title: String,
    val tracks: List<Track>,
    /** True for playlists and albums: the songs go into a sub folder named after [title]. */
    val isCollection: Boolean,
    /** The link it was read from (for following a playlist). */
    val url: String = "",
)

enum class DownloadStatus { Queued, Running, Done, Failed, Cancelled }

data class DownloadItem(
    val id: String,
    val track: Track,
    val folder: String? = null,
    val status: DownloadStatus = DownloadStatus.Queued,
    val progress: Float = 0f,
    val detail: String = "",
    val error: String? = null,
    val fileUri: String? = null,
    val fileName: String? = null,
    /** Split the video into one song per chapter. */
    val chapters: List<Chapter>? = null,
    /** Download the video (MP4) instead of the music. */
    val video: Boolean = false,
)
