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
import kotlinx.coroutines.CancellationException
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
    var source by mutableStateOf(settings.source)
        private set
    var results by mutableStateOf<List<Track>>(emptyList())
        private set
    var searching by mutableStateOf(false)
        private set
    var searchedFor by mutableStateOf<String?>(null)
        private set
    var readingLink by mutableStateOf(false)
        private set
    var collection by mutableStateOf<LinkContent?>(null)
        private set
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

    init {
        if (settings.checkAppUpdates) checkForUpdates(manual = false)
    }

    fun changeSource(s: Source) {
        source = s
        settings.source = s
        if (searchedFor != null && !isLink && query.isNotBlank()) search()
    }

    fun submit() {
        if (query.isBlank()) return
        if (isLink) openLink() else search()
    }

    fun clearQuery() {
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

    fun search() {
        val q = query.trim()
        if (q.isEmpty()) return
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            searching = true
            try {
                results = Engine.search(q, source)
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

    fun openLink() {
        val url = Links.extractUrl(query) ?: return
        if (readingLink) return
        viewModelScope.launch {
            readingLink = true
            try {
                val content = Engine.readLink(url)
                when {
                    content.tracks.isEmpty() -> message = "Nothing to download in this link"
                    !content.isCollection && content.tracks.size == 1 -> {
                        Downloads.add(getApplication(), content.tracks)
                        message = "Downloading “${content.tracks[0].title}”"
                        query = ""
                    }
                    else -> collection = content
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

    fun downloadCollection(tracks: List<Track>) {
        val c = collection ?: return
        collection = null
        if (tracks.isEmpty()) return
        Downloads.add(getApplication(), tracks, folder = c.title)
        message = if (tracks.size == 1) "Downloading 1 song" else "Downloading ${tracks.size} songs"
        query = ""
    }

    fun dismissCollection() {
        collection = null
    }

    /** Download icon: warns first when the song is already in the music folder or in the list. */
    fun download(track: Track) {
        val inList = Downloads.items.value.lastOrNull {
            it.track.url == track.url && it.status != DownloadStatus.Failed && it.status != DownloadStatus.Cancelled
        }
        val copy = Library.findCopy(track)
        when {
            inList != null && inList.status != DownloadStatus.Done ->
                message = "“${track.title}” is already downloading"
            copy != null -> duplicate = DuplicateQuestion(track, (if (copy.folder.isNotEmpty()) copy.folder + "/" else "") + copy.name)
            inList != null -> duplicate = DuplicateQuestion(track, inList.fileName ?: track.title)
            else -> Downloads.add(getApplication(), listOf(track))
        }
    }

    fun downloadAnyway() {
        val d = duplicate ?: return
        duplicate = null
        Downloads.add(getApplication(), listOf(d.track))
    }

    fun dismissDuplicate() {
        duplicate = null
    }

    /** Tapping a song plays it (tap again to pause). */
    fun play(track: Track) = Player.play(getApplication(), track)

    fun playDownload(d: DownloadItem) {
        val uri = d.fileUri ?: return
        Player.playFile(getApplication(), Uri.parse(uri), d.track)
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
                val u = Updater.check()
                when {
                    u == null -> {
                        if (manual) message = "You have the newest version (${Updater.currentVersion})"
                        UpdateState.None
                    }
                    !manual && u.version == settings.skippedVersion -> UpdateState.None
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
