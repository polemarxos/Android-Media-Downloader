package com.polemarxos.musicdownloader

import android.app.Application
import com.polemarxos.musicdownloader.engine.Engine
import com.polemarxos.musicdownloader.update.Updater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class App : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        scope.launch {
            Updater.cleanUp(this@App)
            Engine.start(this@App)
            // YouTube changes often; a fresh yt-dlp (checked once a day) keeps downloads working.
            val settings = Settings(this@App)
            if (settings.updateEngine && System.currentTimeMillis() - settings.lastEngineUpdate > 24 * 3600_000L) {
                val result = Engine.updateYtDlp(this@App)
                if (!result.startsWith("Update failed")) settings.lastEngineUpdate = System.currentTimeMillis()
            }
        }
    }
}
