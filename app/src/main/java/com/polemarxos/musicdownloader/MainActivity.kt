package com.polemarxos.musicdownloader

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.mutableIntStateOf
import androidx.core.content.ContextCompat
import com.polemarxos.musicdownloader.ui.AppTheme
import com.polemarxos.musicdownloader.ui.MainScreen

class MainActivity : ComponentActivity() {
    companion object {
        const val EXTRA_OPEN_DOWNLOADS = "open_downloads"
    }

    private val vm: MainViewModel by viewModels()
    private val tab = mutableIntStateOf(0)
    private val askPermissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { vm.refreshLibrary() }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val dark = when (vm.themeMode) { "light" -> false; "dark" -> true; else -> androidx.compose.foundation.isSystemInDarkTheme() }
            androidx.compose.runtime.LaunchedEffect(dark) {
                val t = android.graphics.Color.TRANSPARENT
                enableEdgeToEdge(
                    if (dark) androidx.activity.SystemBarStyle.dark(t) else androidx.activity.SystemBarStyle.light(t, t),
                    if (dark) androidx.activity.SystemBarStyle.dark(t) else androidx.activity.SystemBarStyle.light(t, t),
                )
            }
            AppTheme(vm.themeMode, vm.accent) { MainScreen(vm, tab) }
        }
        requestPermissionsIfNeeded()
        if (savedInstanceState == null) {
            handleIntent(intent)
            // Downloads that were interrupted (app closed, phone restarted) continue.
            if (com.polemarxos.musicdownloader.engine.Downloads.hasQueued()) {
                runCatching { com.polemarxos.musicdownloader.engine.DownloadService.start(this) }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        intent ?: return
        if (intent.getBooleanExtra(EXTRA_OPEN_DOWNLOADS, false)) tab.intValue = 1
        if (intent.action == Intent.ACTION_SEND) {
            val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
            tab.intValue = 0
            vm.handleShared(text)
        }
    }

    private fun requestPermissionsIfNeeded() {
        val wanted = buildList {
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.READ_MEDIA_AUDIO)
            else add(Manifest.permission.READ_EXTERNAL_STORAGE)
            if (Build.VERSION.SDK_INT < 29) add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (wanted.isNotEmpty()) askPermissions.launch(wanted.toTypedArray())
    }
}
