package com.polemarxos.musicdownloader.engine

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.polemarxos.musicdownloader.MainActivity
import com.polemarxos.musicdownloader.R
import com.polemarxos.musicdownloader.Settings
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Runs the download queue in the background (two songs at a time) with a progress notification. */
class DownloadService : Service() {
    companion object {
        private const val CHANNEL = "downloads"
        private const val NOTIFY_PROGRESS = 1
        private const val NOTIFY_DONE = 2

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java))
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var queueJob: Job? = null
    private var notifyJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    @Volatile private var waitingForWifi = false
    private val doneCountA = java.util.concurrent.atomic.AtomicInteger()
    private val failCountA = java.util.concurrent.atomic.AtomicInteger()
    private val doneCount get() = doneCountA.get()
    private val failCount get() = failCountA.get()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = progressNotification()
        ServiceCompat.startForeground(
            this, NOTIFY_PROGRESS, notification,
            if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        )
        if (queueJob?.isActive != true) {
            doneCountA.set(0)
            failCountA.set(0)
            acquireWakeLock()
            queueJob = scope.launch { runQueue() }
        }
        if (notifyJob?.isActive != true) notifyJob = scope.launch { watchProgress() }
        return START_NOT_STICKY
    }

    private suspend fun runQueue() {
        while (Downloads.hasQueued()) {
            withContext(Dispatchers.IO) {
                coroutineScope { repeat(Settings(applicationContext).parallelDownloads) { launch { worker() } } }
            }
        }
        // Back on the main thread: nothing waits any more, so finish (start() is also handled on main → no race).
        finish()
    }

    private suspend fun worker() {
        val settings = Settings(applicationContext)
        while (true) {
            while (settings.wifiOnly && !Network.onWifi(applicationContext) && Downloads.hasQueued()) {
                waitingForWifi = true
                kotlinx.coroutines.delay(5000)
            }
            waitingForWifi = false
            val item = Downloads.claimNext() ?: return
            process(item, settings)
        }
    }

    private suspend fun process(item: DownloadItem, settings: Settings) {
            val work = File(cacheDir, "downloads/${item.id}")
            try {
                val files = Engine.download(item, settings, work) { p, line ->
                    val text = Downloads.describe(line, item.video)
                    Downloads.update(item.id) {
                        it.copy(progress = if (p >= 0) p / 100f else it.progress, detail = text ?: it.detail)
                    }
                }
                if (item.video && !item.chapters.isNullOrEmpty()) {
                    saveVideoChapters(item, files.first(), item.chapters, settings)
                    return
                }
                if (item.video) {
                    saveVideo(item, files.first(), settings)
                    return
                }
                val chapters = item.chapters
                if (!chapters.isNullOrEmpty()) {
                    saveChapters(item, files.first(), chapters, settings)
                    return
                }
                if (settings.trimSilence) {
                    Downloads.update(item.id) { it.copy(detail = "Trimming silence…") }
                    files.forEach { SilenceTrimmer.trim(applicationContext, it) }
                }
                var ready = files
                if (settings.albumInfo || settings.lyrics) {
                    Downloads.update(item.id) { it.copy(detail = "Finding album info & lyrics…") }
                    ready = files.map { Enricher.enrich(applicationContext, it, item.track, settings.albumInfo, settings.lyrics) }
                }
                Downloads.update(item.id) { it.copy(detail = "Saving…") }
                val saved = ready.map { MusicStore.save(applicationContext, it, item.folder) }
                Downloads.update(item.id) {
                    it.copy(
                        status = DownloadStatus.Done, progress = 1f, detail = MusicStore.folderLabel(item.folder),
                        fileUri = saved.first().uri.toString(), fileName = saved.first().name,
                    )
                }
                doneCountA.incrementAndGet()
            } catch (e: YoutubeDL.CanceledException) {
                Downloads.update(item.id) { it.copy(status = DownloadStatus.Cancelled, detail = "") }
            } catch (e: Throwable) {
                // destroyProcessById can also surface as a normal error: treat it as a cancel.
                val cancelled = Downloads.items.value.firstOrNull { it.id == item.id }?.status == DownloadStatus.Cancelled
                if (!cancelled) {
                    Downloads.update(item.id) {
                        it.copy(status = DownloadStatus.Failed, error = e.message ?: e.toString(), detail = "")
                    }
                    failCountA.incrementAndGet()
                }
            } finally {
                // Keep the half-downloaded file only when the download was interrupted (it continues later).
                val st = Downloads.items.value.firstOrNull { it.id == item.id }?.status
                if (st != DownloadStatus.Running && st != DownloadStatus.Queued) work.deleteRecursively()
            }
    }

    private fun saveVideo(item: DownloadItem, downloaded: File, settings: Settings) {
        var file = downloaded
        if (settings.videoCompression != "off") {
            Downloads.update(item.id) { it.copy(detail = "Compressing the video (this can take a while)…") }
            file = VideoCompressor.compress(applicationContext, file, settings.videoCompression, settings.compressionCodec)
        }
        Downloads.update(item.id) { it.copy(detail = "Saving…") }
        val saved = MusicStore.saveVideo(applicationContext, file, item.folder)
        Downloads.update(item.id) {
            it.copy(
                status = DownloadStatus.Done, progress = 1f, detail = MusicStore.videoFolderLabel(item.folder),
                fileUri = saved.uri.toString(), fileName = saved.name,
            )
        }
        doneCountA.incrementAndGet()
    }

    /** One video → one video per chosen chapter, in a folder named after the video. */
    private fun saveVideoChapters(item: DownloadItem, file: File, chapters: List<Chapter>, settings: Settings) {
        val album = item.track.known?.title ?: item.track.title
        Downloads.update(item.id) { it.copy(detail = "Cutting ${chapters.size} chapters…") }
        val parts = Chapters.splitVideo(applicationContext, file, chapters, album)
        val folder = item.folder ?: Links.safeName(album)
        val children = parts.mapIndexed { i, part ->
            val n = i + 1
            var f = part
            if (settings.videoCompression != "off") {
                Downloads.update(item.id) { it.copy(progress = n.toFloat() / parts.size, detail = "Chapter $n of ${parts.size}: compressing…") }
                f = VideoCompressor.compress(applicationContext, f, settings.videoCompression, settings.compressionCodec)
            }
            val saved = MusicStore.saveVideo(applicationContext, f, folder)
            doneCountA.incrementAndGet()
            DownloadItem(
                id = "${item.id}-$n", track = Chapters.trackFor(chapters[i], item.track, n, parts.size).copy(thumbnail = item.track.thumbnail),
                folder = folder, status = DownloadStatus.Done, progress = 1f, video = true,
                detail = MusicStore.videoFolderLabel(folder), fileUri = saved.uri.toString(), fileName = saved.name,
            )
        }
        Downloads.replace(item.id, children)
    }

    /** One video → one song per chapter, each trimmed, with its own album info, cover and lyrics. */
    private suspend fun saveChapters(item: DownloadItem, file: File, chapters: List<Chapter>, settings: Settings) {
        val album = item.track.known?.title ?: item.track.title
        Downloads.update(item.id) { it.copy(detail = "Splitting into ${chapters.size} songs…") }
        val parts = Chapters.split(applicationContext, file, chapters, album)
        val folder = item.folder ?: Links.safeName(album)
        val children = mutableListOf<DownloadItem>()
        parts.forEachIndexed { i, part ->
            val n = i + 1
            Downloads.update(item.id) { it.copy(progress = n.toFloat() / parts.size, detail = "Song $n of ${parts.size}: finding cover & lyrics…") }
            if (settings.trimSilence) SilenceTrimmer.trim(applicationContext, part)
            val chapterTrack = Chapters.trackFor(chapters[i], item.track, n, parts.size)
            val ready = if (settings.albumInfo || settings.lyrics)
                Enricher.enrich(applicationContext, part, chapterTrack, settings.albumInfo, settings.lyrics) else part
            val saved = MusicStore.save(applicationContext, ready, folder)
            children += DownloadItem(
                id = "${item.id}-$n", track = chapterTrack, folder = folder, status = DownloadStatus.Done, progress = 1f,
                detail = MusicStore.folderLabel(folder), fileUri = saved.uri.toString(), fileName = saved.name,
            )
            doneCountA.incrementAndGet()
        }
        Downloads.replace(item.id, children)
    }

    @OptIn(FlowPreview::class)
    private suspend fun watchProgress() {
        Downloads.items.sample(1000).collect {
            if (queueJob?.isActive == true && hasNotificationPermission()) {
                try {
                    NotificationManagerCompat.from(this).notify(NOTIFY_PROGRESS, progressNotification())
                } catch (_: SecurityException) {
                }
            }
        }
    }

    private fun finish() {
        if (doneCount + failCount > 0 && hasNotificationPermission()) {
            val text = buildString {
                append(if (doneCount == 1) "1 download saved" else "$doneCount downloads saved")
                if (failCount > 0) append(" · $failCount failed")
            }
            val n = NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_download)
                .setContentTitle("Downloads finished")
                .setContentText(text)
                .setContentIntent(openAppIntent())
                .setAutoCancel(true)
                .build()
            try {
                NotificationManagerCompat.from(this).notify(NOTIFY_DONE, n)
            } catch (_: SecurityException) {
            }
        }
        releaseWakeLock()
        notifyJob?.cancel()
        (application as com.polemarxos.musicdownloader.App).scope.launch { Library.refresh(applicationContext) }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun progressNotification(): Notification {
        val list = Downloads.items.value
        val running = list.filter { it.status == DownloadStatus.Running }
        val waiting = list.count { it.status == DownloadStatus.Queued }
        val left = running.size + waiting
        val current = running.firstOrNull()
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_download)
            .setContentTitle(if (left <= 1) "Downloading" else "Downloading · $left songs left")
            .setContentText(if (waitingForWifi && current == null) "Waiting for Wi-Fi…" else current?.track?.title ?: "Preparing…")
            .setProgress(100, ((current?.progress ?: 0f) * 100).toInt(), current == null)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(openAppIntent())
            .build()
    }

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        this, 0,
        Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_DOWNLOADS, true)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun hasNotificationPermission() =
        Build.VERSION.SDK_INT < 33 || NotificationManagerCompat.from(this).areNotificationsEnabled()

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val ch = NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        wakeLock = (getSystemService(POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MusicDownloader:downloads")
            .apply { acquire(3 * 60 * 60 * 1000L) }
    }

    private fun releaseWakeLock() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
    }

    override fun onDestroy() {
        Downloads.cancelAll()
        releaseWakeLock()
        scope.cancel()
        super.onDestroy()
    }
}
