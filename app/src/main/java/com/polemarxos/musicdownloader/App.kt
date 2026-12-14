package com.polemarxos.musicdownloader

import android.app.Application
import com.polemarxos.musicdownloader.engine.Downloads
import com.polemarxos.musicdownloader.engine.Engine
import com.polemarxos.musicdownloader.engine.History
import com.polemarxos.musicdownloader.engine.Library
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import com.polemarxos.musicdownloader.update.Updater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class App : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @OptIn(FlowPreview::class)
    override fun onCreate() {
        super.onCreate()
        // New package name: take over the old app's settings and lists before anything reads them.
        runCatching { com.polemarxos.musicdownloader.update.Migration.importFromOld(this) }
        val startSettings = Settings(this)
        com.polemarxos.musicdownloader.engine.MusicStore.base = startSettings.baseFolder
        com.polemarxos.musicdownloader.engine.MusicStore.folder = startSettings.folderName
        com.polemarxos.musicdownloader.engine.Followed.load(this)
        // The download list survives app restarts.
        val historyFile = java.io.File(filesDir, "downloads.json")
        runCatching { Downloads.restore(History.fromJson(historyFile.readText())) }
        scope.launch {
            Downloads.items.drop(1).debounce(1000).collect { items ->
                runCatching {
                    val tmp = java.io.File(filesDir, "downloads.json.tmp")
                    tmp.writeText(History.toJson(items))
                    tmp.renameTo(historyFile)
                }
            }
        }
        scope.launch {
            Library.refresh(this@App)
            // Once: add the songs already in the music folder that the list doesn't know
            // (1.0.0 didn't save the list, so it was empty after updating).
            val settings = Settings(this@App)
            if (!settings.libraryImported && Library.songs.value.isNotEmpty()) {
                Downloads.addFinished(Library.songs.value.map { it.toDownloadItem() })
                settings.libraryImported = true
            }
        }
        scope.launch {
            Updater.cleanUp(this@App)
            Engine.start(this@App)
            // YouTube changes often: check for a newer yt-dlp on every start (it downloads only when there is one).
            // Searches, playing and downloads wait for this check (at most 30 s) so they never use an outdated one.
            val settings = Settings(this@App)
            try {
                if (settings.updateEngine) {
                    val result = Engine.updateYtDlp(this@App)
                    if (!result.startsWith("Update failed")) settings.lastEngineUpdate = System.currentTimeMillis()
                }
            } finally {
                Engine.startupCheck.complete(Unit)
                // Load the engine once and keep it ready, so playing doesn't wait for it to start.
                com.polemarxos.musicdownloader.engine.WarmEngine.prestart(this@App)
            }
            if (settings.autoSync) com.polemarxos.musicdownloader.engine.Followed.syncAll(this@App)
        }
    }
}
