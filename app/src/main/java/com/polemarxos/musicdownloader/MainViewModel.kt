package com.polemarxos.musicdownloader

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import android.app.PendingIntent
import android.net.Uri
import com.polemarxos.musicdownloader.engine.DownloadItem
import com.polemarxos.musicdownloader.engine.DownloadStatus
import com.polemarxos.musicdownloader.engine.Downloads
import com.polemarxos.musicdownloader.engine.Library
import com.polemarxos.musicdownloader.engine.Player
import com.polemarxos.musicdownloader.engine.Engine
import com.polemarxos.musicdownloader.engine.LinkContent
import com.polemarxos.musicdownloader.engine.Links
import com.polemarxos.musicdownloader.engine.Source
import com.polemarxos.musicdownloader.engine.Track
import com.polemarxos.musicdownloader.update.Updater
import com.polemarxos.musicdownloader.engine.Followed
import com.polemarxos.musicdownloader.engine.KnownSong
import com.polemarxos.musicdownloader.engine.MusicStore
import com.polemarxos.musicdownloader.engine.Online
import com.polemarxos.musicdownloader.engine.SongName
import com.polemarxos.musicdownloader.engine.SongTags
import com.polemarxos.musicdownloader.engine.Tags
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File

sealed interface UpdateState {
    data object None : UpdateState
    data object Checking : UpdateState
    data class Available(val update: Updater.Update) : UpdateState
    data class Downloading(val update: Updater.Update, val progress: Float) : UpdateState
    data class Ready(val update: Updater.Update, val file: File) : UpdateState
    data class Failed(val update: Updater.Update?, val message: String) : UpdateState
}

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val settings = Settings(app)

    var query by mutableStateOf("")
    var results by mutableStateOf<List<Track>>(emptyList())
        private set
    var canLoadMore by mutableStateOf(false)
        private set
    var loadingMore by mutableStateOf(false)
        private set

    var history by mutableStateOf(settings.searchHistory)
        private set
    var suggestions by mutableStateOf<List<String>>(emptyList())
        private set
    private var suggestJob: Job? = null
    var searching by mutableStateOf(false)
        private set
    var searchedFor by mutableStateOf<String?>(null)
        private set
    var readingLink by mutableStateOf(false)
        private set
    /** The pasted link that the results list shows (playlist, album or song), or null for a search. */
    var linkContent by mutableStateOf<LinkContent?>(null)
        private set

    /** "This video has chapters – split it?" */
    /** The chapter list of a song or video ([video] = what the user asked to download, null = only viewing). */
    data class ChapterQuestion(val track: Track, val chapters: List<com.polemarxos.musicdownloader.engine.Chapter>, val video: Boolean? = null)
    var chapterQuestion by mutableStateOf<ChapterQuestion?>(null)
        private set

    /** Songs whose chapters are being checked before downloading (shows a spinner). */
    var checking by mutableStateOf(emptySet<String>())
        private set

    private var prefetchJob: Job? = null

    /** Looks up the first songs in the background so tapping them plays right away. */
    private fun prefetch(tracks: List<Track>) {
        prefetchJob?.cancel()
        prefetchJob = viewModelScope.launch {
            Engine.prefetch(tracks.take(10)) { willWatch(it) }
        }
    }

    /** Tapping [t] opens the video player (otherwise the music player). */
    private fun willWatch(t: Track) = videoTap == "watch" && isVideoTrack(t)


    /** A one-time message for the snackbar. */
    var message by mutableStateOf<String?>(null)

    var format by mutableStateOf(settings.format)
        private set
    var checkAppUpdates by mutableStateOf(settings.checkAppUpdates)
        private set
    var updateEngine by mutableStateOf(settings.updateEngine)
        private set
    var engineStatus by mutableStateOf<String?>(null)
        private set
    var engineUpdating by mutableStateOf(false)
        private set

    var trimSilence by mutableStateOf(settings.trimSilence)
        private set
    var albumInfo by mutableStateOf(settings.albumInfo)
        private set
    var lyricsSetting by mutableStateOf(settings.lyrics)
        private set
    var wifiOnly by mutableStateOf(settings.wifiOnly)
        private set
    var baseFolder by mutableStateOf(settings.baseFolder)
        private set
    var folderName by mutableStateOf(settings.folderName)
        private set
    var autoSync by mutableStateOf(settings.autoSync)
        private set

    /** The tag editor for a downloaded song. */
    data class TagEdit(
        val item: DownloadItem,
        val file: File?,
        val tags: SongTags,
        val newCover: String? = null,
        val busy: String? = "Reading tags…",
    )
    var tagEdit by mutableStateOf<TagEdit?>(null)
        private set

    /** "You already have this song" question before downloading. */
    data class DuplicateQuestion(val track: Track, val existing: String)
    var duplicate by mutableStateOf<DuplicateQuestion?>(null)
        private set

    /** Android's "allow deleting these files?" question, for files this app didn't save itself. */
    var deleteRequest by mutableStateOf<PendingIntent?>(null)

    var showDuplicates by mutableStateOf(false)

    var update by mutableStateOf<UpdateState>(UpdateState.None)
        private set
    /** True when the update came from "Check for updates" (so "up to date" is reported too). */
    private var manualCheck = false

    private var searchJob: Job? = null
    private var updateJob: Job? = null

    val isLink get() = Links.isLink(query)

    /** Moving to the new package name: which question to show (null = none). */
    enum class MoveNotice { NewAppInstalled, RemoveOldApp }
    var moveNotice by mutableStateOf<MoveNotice?>(null)
    private val legacy = com.polemarxos.musicdownloader.update.Migration.isLegacy(app)

    init {
        refreshMoveNotice()
        // The old-package copy always looks for the new app; the new app as set in Settings.
        if (moveNotice == null && (legacy || settings.checkAppUpdates)) checkForUpdates(manual = false)
    }

    private fun refreshMoveNotice() {
        val other = com.polemarxos.musicdownloader.update.Migration.otherCopy(getApplication())
        moveNotice = when {
            other == null -> null
            legacy -> MoveNotice.NewAppInstalled
            else -> MoveNotice.RemoveOldApp
        }
    }

    /** Opens the new app (from the old copy). */
    fun openNewApp() {
        val ctx = getApplication<Application>()
        com.polemarxos.musicdownloader.update.Migration.openIntent(ctx, com.polemarxos.musicdownloader.update.Migration.NEW_PACKAGE)
            ?.let { ctx.startActivity(it) }
    }

    /** Asks Android to remove the old copy (the user confirms). */
    fun removeOldCopy() {
        val ctx = getApplication<Application>()
        runCatching { ctx.startActivity(com.polemarxos.musicdownloader.update.Migration.uninstallIntent(com.polemarxos.musicdownloader.update.Migration.OLD_PACKAGE)) }
            .onFailure { message = "Couldn't open the uninstall screen: remove the old Media Downloader in Android's app settings" }
    }

    fun dismissMoveNotice() { moveNotice = null }


    fun submit() {
        if (query.isBlank()) return
        if (isLink) openLink() else search()
    }

    fun clearQuery() {
        if (linkContent != null) { linkContent = null; results = emptyList(); searchedFor = null }
        query = ""
        searchJob?.cancel()
        searching = false
    }

    /** Text shared from another app (YouTube, Spotify, browser…). */
    fun handleShared(text: String) {
        val url = Links.extractUrl(text) ?: text.trim()
        query = url
        if (Links.isLink(url)) openLink()
    }

    /** Called while typing: suggestions from YouTube (recent searches are filtered in the UI). */
    fun onQueryChange(text: String) {
        query = text
        suggestJob?.cancel()
        if (text.isBlank() || Links.isLink(text)) { suggestions = emptyList(); return }
        suggestJob = viewModelScope.launch {
            delay(250)
            suggestions = withContext(Dispatchers.IO) { runCatching { Online.suggestions(text.trim()) }.getOrDefault(emptyList()) }
        }
    }

    fun searchFor(text: String) {
        query = text
        suggestions = emptyList()
        search()
    }

    fun removeFromHistory(text: String) {
        history = history - text
        settings.searchHistory = history
    }

    fun clearHistory() {
        history = emptyList()
        settings.searchHistory = history
    }

    /** Search filter: "all", "songs" (YouTube Music) or "videos" (YouTube). */
    var searchFilter by mutableStateOf(settings.searchFilter)
        private set

    /** Everything the search found (songs and videos); [results] is what the filter shows. */
    private var allResults: List<Track> = emptyList()
    private var searchState = Engine.SearchState()

    /** A YouTube Music song (the rest are YouTube videos). */
    fun isSong(t: Track) = t.url.contains("music.youtube.com")

    private fun applyFilter() {
        results = when (searchFilter) {
            "songs" -> allResults.filter { isSong(it) }
            "videos" -> allResults.filterNot { isSong(it) }
            else -> allResults
        }
        prefetch(results) // the list on screen changed: get its first ones ready
    }

    fun changeFilter(f: String) {
        searchFilter = f
        settings.searchFilter = f
        if (linkContent == null) applyFilter()
    }

    fun search() {
        val q = query.trim()
        if (q.isEmpty()) return
        suggestJob?.cancel()
        suggestions = emptyList()
        history = (listOf(q) + history.filterNot { it.equals(q, ignoreCase = true) }).take(20)
        settings.searchHistory = history
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            searching = true
            try {
                val page = Engine.searchAll(q)
                linkContent = null
                allResults = page.tracks
                applyFilter()
                prefetch(results)
                canLoadMore = page.more
                searchState = page.state
                searchedFor = q
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                message = "Search failed: ${e.message}"
            } finally {
                searching = false
            }
        }
    }

    fun loadMore() {
        val q = searchedFor ?: return
        if (loadingMore || !canLoadMore) return
        viewModelScope.launch {
            loadingMore = true
            try {
                val page = Engine.searchAll(q, searchState, allResults)
                allResults = allResults + page.tracks
                applyFilter()
                canLoadMore = page.more && page.tracks.isNotEmpty()
                searchState = page.state
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                message = "Could not load more: ${e.message}"
            } finally {
                loadingMore = false
            }
        }
    }

    fun openLink() {
        val url = Links.extractUrl(query) ?: return
        if (readingLink) return
        viewModelScope.launch {
            readingLink = true
            try {
                val content = Engine.readLink(url)
                if (content.tracks.isEmpty()) {
                    message = "Nothing to play or download in this link"
                } else {
                    linkContent = content
                    results = content.tracks
                    searchedFor = null
                    canLoadMore = false
                    prefetch(content.tracks)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                message = "Could not read the link: ${e.message}"
            } finally {
                readingLink = false
            }
        }
    }

    /** The results came from this link (and the box still shows it). */
    val showingLink: Boolean
        get() = linkContent != null && Links.extractUrl(query)?.let { it == linkContent?.url } == true

    /** For the store screenshots only. */
    @androidx.annotation.VisibleForTesting
    internal fun showPreview(query: String, results: List<Track>, link: LinkContent? = null) {
        this.query = query
        this.results = results
        linkContent = link
        if (link == null) { allResults = results; applyFilter() }
        searchedFor = if (link == null) query else null
    }

    /** For layout checks only: show dialogs with sample content. */
    @androidx.annotation.VisibleForTesting
    internal fun showPreviewDialogs(chapter: ChapterQuestion? = null, dup: DuplicateQuestion? = null, tags: TagEdit? = null, upd: UpdateState? = null) {
        chapterQuestion = chapter
        duplicate = dup
        tagEdit = tags
        if (upd != null) update = upd
    }

    fun closeLink() {
        linkContent = null
        results = emptyList()
        query = ""
    }

    /** Downloads several songs; ones already in the music folder or in the list are skipped. */
    fun downloadMany(tracks: List<Track>, video: Boolean) {
        val active = Downloads.items.value.filter { it.status != DownloadStatus.Failed && it.status != DownloadStatus.Cancelled && it.video == video }
            .map { it.track.url }.toSet()
        val (skip, take) = tracks.partition { it.url in active || (!video && Library.findCopy(it) != null) }
        val folder = linkContent?.takeIf { it.isCollection && showingLink }?.title
        if (take.isNotEmpty()) Downloads.add(getApplication(), take, folder, video = video)
        val what = if (video) "video" else "song"
        message = buildString {
            append(if (take.size == 1) "Downloading 1 $what" else "Downloading ${take.size} ${what}s")
            if (skip.isNotEmpty()) append(" · ${skip.size} already in your music, skipped")
        }
    }

    /** Follow the open playlist: Sync then downloads every song you don't have yet, now and later. */
    fun followLink() {
        val c = linkContent ?: return
        val have = c.tracks.filter { t -> Library.findCopy(t) != null || Downloads.items.value.any { it.track.url == t.url } }
        Followed.follow(c.url, c.title, have)
        message = "Following “${c.title}” – Sync it in Playlists"
    }

    /** Download icon: warns first when the song is already in the music folder or in the list. */
    /** Download button: [video] = null means "use the setting / ask". */
    fun download(track: Track, video: Boolean) {
        if (video) {
            // Spotify songs are found by a YouTube search for "… audio": for the video, look for the music video instead.
            val t = if (track.url.startsWith("ytsearch1:") && track.url.endsWith(" audio"))
                track.copy(url = track.url.removeSuffix(" audio") + " official video") else track
            downloadChecked(t, video = true)
            return
        }
        val inList = Downloads.items.value.lastOrNull {
            it.track.url == track.url && it.status != DownloadStatus.Failed && it.status != DownloadStatus.Cancelled
        }
        val copy = Library.findCopy(track)
        when {
            inList != null && inList.status != DownloadStatus.Done && !inList.video ->
                message = "“${track.title}” is already downloading"
            copy != null -> duplicate = DuplicateQuestion(track, (if (copy.folder.isNotEmpty()) copy.folder + "/" else "") + copy.name)
            inList != null -> duplicate = DuplicateQuestion(track, inList.fileName ?: track.title)
            else -> downloadChecked(track)
        }
    }

    fun downloadAnyway() {
        val d = duplicate ?: return
        duplicate = null
        downloadChecked(d.track)
    }

    /** Long videos may have chapters (albums, mixes): ask whether to split them into songs. */
    private fun downloadChecked(track: Track, video: Boolean = false) {
        val d = track.durationSeconds
        val mayHaveChapters = settings.chapterMode != "never" &&
            (track.known == null || video) && !track.url.startsWith("ytsearch") && (d == null || d >= 6 * 60)
        val whole = { Downloads.add(getApplication(), listOf(track), video = video); if (video) message = "Downloading the video" }
        if (!mayHaveChapters) { whole(); return }
        val cached = Engine.cachedInfo(track.url)
        if (cached != null) { askOrDownload(track, cached.chapters, video); return }
        viewModelScope.launch {
            checking = checking + track.url
            val chapters = runCatching { Engine.info(track.url).chapters }.getOrDefault(emptyList())
            checking = checking - track.url
            askOrDownload(track, chapters, video)
        }
    }

    private fun askOrDownload(track: Track, chapters: List<com.polemarxos.musicdownloader.engine.Chapter>, video: Boolean) {
        val worth = com.polemarxos.musicdownloader.engine.Chapters.worthSplitting(chapters)
        when {
            worth && settings.chapterMode == "split" -> downloadChapters(track, chapters, video)
            worth -> chapterQuestion = ChapterQuestion(track, chapters, video)
            else -> {
                Downloads.add(getApplication(), listOf(track), video = video)
                if (video) message = "Downloading the video"
            }
        }
    }

    /** Shows the chapters of a song or video (looked up if needed). */
    fun openChapters(track: Track) {
        Engine.cachedInfo(track.url)?.let {
            if (it.chapters.isEmpty()) message = "No chapters in this one" else chapterQuestion = ChapterQuestion(track, it.chapters)
            return
        }
        viewModelScope.launch {
            checking = checking + track.url
            val chapters = runCatching { Engine.info(track.url).chapters }.getOrDefault(emptyList())
            checking = checking - track.url
            if (chapters.isEmpty()) message = "No chapters in this one" else chapterQuestion = ChapterQuestion(track, chapters)
        }
    }

    /** Downloads only these chapters, each as its own song or video. */
    fun downloadChapters(track: Track, chapters: List<com.polemarxos.musicdownloader.engine.Chapter>, video: Boolean) {
        chapterQuestion = null
        if (chapters.isEmpty()) return
        Downloads.add(getApplication(), listOf(track), chapters = chapters, video = video)
        val what = if (video) "video" else "song"
        message = "Downloading ${chapters.size} chapter${if (chapters.size == 1) "" else "s"} as separate ${what}s"
    }

    /** Downloads the whole thing as one file. */
    fun downloadWhole(track: Track, video: Boolean) {
        chapterQuestion = null
        Downloads.add(getApplication(), listOf(track), video = video)
        message = if (video) "Downloading the video as one file" else "Downloading as one file"
    }

    /** Plays a song or video from the start of a chapter. */
    fun playChapter(track: Track, chapter: com.polemarxos.musicdownloader.engine.Chapter) {
        Player.play(getApplication(), track, (chapter.start * 1000).toLong())
    }

    fun dismissChapters() {
        chapterQuestion = null
    }

    fun dismissDuplicate() {
        duplicate = null
    }

    /** Tapping a song plays it (tap again to pause). */
    fun play(track: Track) = Player.play(getApplication(), track)

    /** What the full-screen video player shows: a downloaded file or a video streamed from the web. */
    sealed interface VideoSource {
        data class File(val uri: Uri, val title: String) : VideoSource
        data class Web(val track: Track) : VideoSource
    }
    var videoToPlay by mutableStateOf<VideoSource?>(null)

    var videoTap by mutableStateOf(settings.videoTap); private set
    fun changeVideoTap(v: String) { videoTap = v; settings.videoTap = v }

    /** A video (not a YouTube Music song, a Spotify song or an audio-only site). */
    fun isVideoTrack(t: Track): Boolean {
        if (isSong(t) || t.url.startsWith("ytsearch") || t.known != null) return false
        val audioSites = listOf("soundcloud.com", "bandcamp.com", "mixcloud.com", "audiomack.com")
        return audioSites.none { t.url.contains(it) }
    }

    /** Tapping a result: videos open the video player, songs play in the music player. */
    fun tap(t: Track) {
        // The song you tapped comes first: stop the background look-ups (their yt-dlp too) until it is ready.
        prefetchJob?.cancel()
        if (willWatch(t)) watch(t) else play(t)
        val rest = results
        prefetchJob = viewModelScope.launch {
            runCatching { Engine.warm(t, willWatch(t)) } // joins the look-up of the player, doesn't start a second one
            Engine.prefetch(rest.take(8)) { willWatch(it) }
        }
    }

    fun watch(t: Track) {
        Player.pause()
        videoToPlay = VideoSource.Web(t)
    }

    /** Plays a downloaded song, then the next ones in the Downloads list (videos open in the video player). */
    fun playDownload(d: DownloadItem) {
        if (d.video) {
            val uri = d.fileUri ?: return
            Player.pause()
            videoToPlay = VideoSource.File(Uri.parse(uri), d.track.title)
            return
        }
        val list = Downloads.items.value.asReversed().filter { it.status == DownloadStatus.Done && it.fileUri != null && !it.video }
        val start = list.indexOfFirst { it.id == d.id }.coerceAtLeast(0)
        Player.playFiles(getApplication(), list.map { Uri.parse(it.fileUri) to it.track }, start)
    }

    // ---- followed playlists ----

    private fun newSongsMessage(n: Int) = if (n == 0) "No new songs" else if (n == 1) "1 new song" else "$n new songs"

    fun syncPlaylist(url: String) {
        viewModelScope.launch { message = newSongsMessage(Followed.sync(getApplication(), url)) }
    }

    fun syncAll() {
        viewModelScope.launch { message = newSongsMessage(Followed.syncAll(getApplication())) }
    }

    fun unfollow(url: String) = Followed.unfollow(url)

    // ---- tag editor ----

    fun openTagEditor(d: DownloadItem) {
        val uri = d.fileUri ?: return
        tagEdit = TagEdit(d, null, SongTags())
        viewModelScope.launch {
            try {
                val (file, tags) = withContext(Dispatchers.IO) {
                    val f = Tags.copyToCache(getApplication(), Uri.parse(uri), d.fileName ?: "song.mp3")
                    f to Tags.read(getApplication(), f)
                }
                if (tagEdit?.item?.id == d.id) tagEdit = TagEdit(d, file, tags, busy = null)
            } catch (e: Throwable) {
                tagEdit = null
                message = "Can't open this file: ${e.message}"
            }
        }
    }

    /** Fills the editor with album info, cover and lyrics found online. */
    fun findTagsOnline(current: SongTags) {
        val e = tagEdit ?: return
        tagEdit = e.copy(tags = current, busy = "Searching online…")
        viewModelScope.launch {
            val guess = Online.guess(e.item.track)
            val name = SongName(current.artist?.ifBlank { null } ?: guess.artist, current.title?.ifBlank { null } ?: guess.title)
            val dur = e.item.track.durationSeconds
            val (info, words) = withContext(Dispatchers.IO) {
                val i = runCatching { Online.albumInfo(name, dur) }.getOrNull()
                val l = runCatching { Online.lyrics(if (i != null) SongName(i.artist, i.title) else name, dur) }.getOrNull()
                i to l
            }
            val t = current.copy(
                title = info?.title ?: current.title, artist = info?.artist ?: current.artist,
                album = info?.album ?: current.album, year = info?.year ?: current.year,
                genre = info?.genre ?: current.genre, track = info?.trackNumber?.toString() ?: current.track,
                lyrics = words?.text ?: current.lyrics,
            )
            tagEdit = tagEdit?.copy(tags = t, newCover = info?.coverUrl ?: tagEdit?.newCover, busy = null)
            message = when {
                info == null && words == null -> "Nothing found online"
                info == null -> "Found lyrics, but no album info"
                words == null -> "Found album info, but no lyrics"
                else -> "Found album info and lyrics – tap Save"
            }
        }
    }

    fun saveTags(tags: SongTags) {
        val e = tagEdit ?: return
        val file = e.file ?: return
        val uri = e.item.fileUri ?: return
        tagEdit = e.copy(tags = tags, busy = "Saving…")
        Player.closeIfLocal()
        viewModelScope.launch {
            val clean = tags.copy(
                title = tags.title?.trim(), artist = tags.artist?.trim(), album = tags.album?.trim(),
                year = tags.year?.trim(), genre = tags.genre?.trim(), track = tags.track?.trim(),
                lyrics = tags.lyrics?.trim()?.ifEmpty { null },
            )
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    var cover: File? = null
                    if (e.newCover != null) {
                        val c = File(file.parentFile, "cover.jpg")
                        if (Online.download(e.newCover, c)) cover = c
                    }
                    if (!Tags.write(getApplication(), file, clean, cover)) error("ffmpeg could not write the tags")
                    Tags.writeBack(getApplication(), Uri.parse(uri), file)
                    true
                }.getOrElse { err -> message = "Could not save: ${err.message}"; false }
            }
            if (ok) {
                val a = clean.artist.orEmpty()
                val t = clean.title.orEmpty()
                if (a.isNotEmpty() && t.isNotEmpty()) {
                    Downloads.update(e.item.id) { it.copy(track = it.track.copy(known = KnownSong(a, t, clean.album))) }
                }
                Library.refresh(getApplication())
                message = "Tags saved"
                tagEdit = null
            } else {
                tagEdit = tagEdit?.copy(busy = null)
            }
        }
    }

    fun closeTagEditor() {
        tagEdit = null
    }

    /** Removes entries from the download list and, if wanted, their files from the phone. */
    fun deleteDownloads(ids: Set<String>, deleteFiles: Boolean) {
        val chosen = Downloads.items.value.filter { it.id in ids }
        Downloads.removeAll(ids)
        if (!deleteFiles) return
        val uris = chosen.mapNotNull { it.fileUri }.map { Uri.parse(it) }
        removeFiles(uris, chosen.size)
    }

    /** Deletes songs from the music folder (duplicate finder). */
    fun deleteSongs(uris: List<Uri>) {
        val keep = uris.map { it.toString() }.toSet()
        Downloads.removeAll(Downloads.items.value.filter { it.fileUri in keep }.map { it.id }.toSet())
        removeFiles(uris, uris.size)
    }

    private fun removeFiles(uris: List<Uri>, count: Int) {
        if (uris.isEmpty()) return
        Player.closeIfLocal()
        viewModelScope.launch {
            val ask = Library.delete(getApplication(), uris)
            if (ask != null) deleteRequest = ask
            else message = if (count == 1) "Deleted 1 song" else "Deleted $count songs"
        }
    }

    fun afterDeleteRequest(done: Boolean) {
        deleteRequest = null
        viewModelScope.launch { Library.refresh(getApplication()) }
        message = if (done) "Deleted" else "The files were not deleted"
    }

    fun refreshLibrary() {
        viewModelScope.launch { Library.refresh(getApplication()) }
    }

    // ---- settings ----

    fun changeFormat(f: String) {
        format = f; settings.format = f
    }

    var audioQuality by mutableStateOf(settings.audioQuality); private set
    var chapterMode by mutableStateOf(settings.chapterMode); private set
    var videoMaxHeight by mutableStateOf(settings.videoMaxHeight); private set
    var videoCompatible by mutableStateOf(settings.videoCompatible); private set
    var videoCompression by mutableStateOf(settings.videoCompression); private set
    var compressionCodec by mutableStateOf(settings.compressionCodec); private set
    var downloadType by mutableStateOf(settings.downloadType); private set
    var parallelDownloads by mutableStateOf(settings.parallelDownloads); private set

    var themeMode by mutableStateOf(settings.themeMode); private set
    var accent by mutableStateOf(settings.accent); private set
    var subtitles by mutableStateOf(settings.subtitles); private set
    var autoSubtitles by mutableStateOf(settings.autoSubtitles); private set

    fun changeThemeMode(v: String) { themeMode = v; settings.themeMode = v }
    fun changeAccent(v: String) { accent = v; settings.accent = v }
    fun changeSubtitles(v: String) { subtitles = v; settings.subtitles = v }
    fun changeAutoSubtitles(v: Boolean) { autoSubtitles = v; settings.autoSubtitles = v }

    fun changeAudioQuality(v: String) { audioQuality = v; settings.audioQuality = v }
    fun changeChapterMode(v: String) { chapterMode = v; settings.chapterMode = v }
    fun changeVideoMaxHeight(v: Int) { videoMaxHeight = v; settings.videoMaxHeight = v }
    fun changeVideoCompatible(v: Boolean) { videoCompatible = v; settings.videoCompatible = v }
    fun changeVideoCompression(v: String) { videoCompression = v; settings.videoCompression = v }
    fun changeCompressionCodec(v: String) { compressionCodec = v; settings.compressionCodec = v }
    fun changeDownloadType(v: String) { downloadType = v; settings.downloadType = v }
    fun changeParallelDownloads(v: Int) { parallelDownloads = v; settings.parallelDownloads = v }

    fun changeAlbumInfo(v: Boolean) { albumInfo = v; settings.albumInfo = v }
    fun changeLyrics(v: Boolean) { lyricsSetting = v; settings.lyrics = v }
    fun changeWifiOnly(v: Boolean) { wifiOnly = v; settings.wifiOnly = v }
    fun changeAutoSync(v: Boolean) { autoSync = v; settings.autoSync = v }

    fun changeFolder(base: String, name: String) {
        val clean = Links.safeName(name.ifBlank { MusicStore.DEFAULT_FOLDER })
        baseFolder = base; folderName = clean
        settings.baseFolder = base; settings.folderName = clean
        MusicStore.base = base
        MusicStore.folder = clean
        refreshLibrary()
    }

    fun changeTrimSilence(v: Boolean) {
        trimSilence = v; settings.trimSilence = v
    }

    fun changeCheckAppUpdates(v: Boolean) {
        checkAppUpdates = v; settings.checkAppUpdates = v
    }

    fun changeUpdateEngine(v: Boolean) {
        updateEngine = v; settings.updateEngine = v
    }

    fun updateEngineNow() {
        if (engineUpdating) return
        viewModelScope.launch {
            engineUpdating = true
            engineStatus = "Updating…"
            val r = Engine.updateYtDlp(getApplication())
            if (!r.startsWith("Update failed")) settings.lastEngineUpdate = System.currentTimeMillis()
            engineStatus = r
            engineUpdating = false
        }
    }

    // ---- app updates ----

    fun checkForUpdates(manual: Boolean) {
        if (update is UpdateState.Downloading || update is UpdateState.Checking) return
        manualCheck = manual
        viewModelScope.launch {
            update = UpdateState.Checking
            update = try {
                val u = Updater.check(legacy)
                when {
                    u == null -> {
                        if (manual) message = "You have the newest version (${Updater.currentVersion})"
                        UpdateState.None
                    }
                    !manual && !u.moving && u.version == settings.skippedVersion -> UpdateState.None
                    else -> UpdateState.Available(u)
                }
            } catch (e: Throwable) {
                if (manual) message = "Could not check for updates: ${e.message}"
                UpdateState.None
            }
        }
    }

    fun startUpdate() {
        val u = when (val s = update) {
            is UpdateState.Available -> s.update
            is UpdateState.Failed -> s.update
            else -> null
        } ?: return
        updateJob = viewModelScope.launch {
            update = UpdateState.Downloading(u, 0f)
            update = try {
                val file = Updater.download(getApplication(), u) { p -> update = UpdateState.Downloading(u, p) }
                UpdateState.Ready(u, file)
            } catch (e: CancellationException) {
                UpdateState.None
            } catch (e: Throwable) {
                UpdateState.Failed(u, e.message ?: e.toString())
            }
            val s = update
            if (s is UpdateState.Ready && Updater.canInstall(getApplication())) Updater.install(getApplication(), s.file)
        }
    }

    private var waitingForInstallPermission = false

    fun install() {
        val s = update as? UpdateState.Ready ?: return
        if (Updater.canInstall(getApplication())) {
            Updater.install(getApplication(), s.file)
        } else {
            waitingForInstallPermission = true
            Updater.openInstallPermissionSettings(getApplication())
        }
    }

    /** Back from the "Install unknown apps" setting: install right away if it was allowed. */
    fun onResume() {
        // Back from installing the new app or removing the old one.
        if (moveNotice != null || com.polemarxos.musicdownloader.update.Migration.otherCopy(getApplication()) == null) refreshMoveNotice()
        if (waitingForInstallPermission && Updater.canInstall(getApplication())) {
            waitingForInstallPermission = false
            install()
        }
    }

    fun skipUpdate() {
        (update as? UpdateState.Available)?.let { settings.skippedVersion = it.update.version }
        dismissUpdate()
    }

    fun dismissUpdate() {
        updateJob?.cancel()
        update = UpdateState.None
    }
}
