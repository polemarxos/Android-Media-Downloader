package com.polemarxos.musicdownloader

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.polemarxos.musicdownloader.engine.Downloads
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

    fun download(track: Track) {
        Downloads.add(getApplication(), listOf(track))
    }

    // ---- settings ----

    fun changeFormat(f: String) {
        format = f; settings.format = f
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
