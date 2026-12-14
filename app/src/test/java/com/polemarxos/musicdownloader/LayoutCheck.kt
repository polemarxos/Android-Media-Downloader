package com.polemarxos.musicdownloader

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.polemarxos.musicdownloader.engine.Chapter
import com.polemarxos.musicdownloader.engine.DownloadItem
import com.polemarxos.musicdownloader.engine.DownloadStatus
import com.polemarxos.musicdownloader.engine.Downloads
import com.polemarxos.musicdownloader.engine.Followed
import com.polemarxos.musicdownloader.engine.KnownSong
import com.polemarxos.musicdownloader.engine.LinkContent
import com.polemarxos.musicdownloader.engine.Player
import com.polemarxos.musicdownloader.engine.SongTags
import com.polemarxos.musicdownloader.engine.Track
import com.polemarxos.musicdownloader.ui.AppTheme
import com.polemarxos.musicdownloader.ui.MainScreen
import com.polemarxos.musicdownloader.ui.SettingsSheet
import com.polemarxos.musicdownloader.update.Updater
import com.polemarxos.musicdownloader.update.Versions
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders every screen and dialog on a small phone with large text (worst case for overlapping text):
 * `./gradlew testDebugUnitTest -Pscreenshots --tests '*LayoutCheck*'` → build/layout-check/.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w320dp-h640dp-night-xhdpi", application = Application::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class LayoutCheck {
    @get:Rule val compose = createComposeRule()
    private val dir = "build/layout-check"
    private val long = "A Very Long Song Title That Goes On And On (Official Music Video) [Remastered 2024]"

    @Before fun bigText() {
        RuntimeEnvironment.setFontScale(1.3f)
    }

    private fun vm(): MainViewModel {
        val app = ApplicationProvider.getApplicationContext<Application>()
        app.getSharedPreferences("settings", 0).edit().putBoolean("checkAppUpdates", false).commit()
        return MainViewModel(app)
    }

    private fun show(vm: MainViewModel, tab: Int) {
        compose.setContent {
            val tabState = androidx.compose.runtime.remember { mutableIntStateOf(tab) }
            CompositionLocalProvider(LocalInspectionMode provides true) { AppTheme { MainScreen(vm, tabState) } }
        }
        compose.waitForIdle()
    }

    private fun shot(name: String, screen: Boolean = false) {
        compose.waitForIdle()
        if (screen) captureScreenRoboImage("$dir/$name.png") else compose.onRoot().captureRoboImage("$dir/$name.png")
    }

    private val results = listOf(
        Track("u1", long, "Some Artist With A Long Name, Another Featured Artist · Album Name That Is Long", 3725.0, null,
            KnownSong("Some Artist", long, "Album")),
        Track("u2", "Short", "Artist", 200.0),
        Track("u3", "Second $long", "Channel Name", null),
    )

    @Test fun b01_home() {
        Player.showPreview(Player.State())
        show(vm(), 0); shot("01-home")
    }

    @Test fun b02_results_player() {
        Player.showPreview(Player.State(track = results[0], playing = true, positionMs = 3_600_000, durationMs = 3_725_000))
        val v = vm(); v.showPreview("a search with quite a few words in it", results)
        show(v, 0); shot("02-results-player")
        compose.onAllNodesWithText("Short")[0].performTouchInput { longClick() }
        shot("03-results-selection")
    }

    @Test fun b04b_videoLink() {
        Player.showPreview(Player.State())
        val t = Track("https://www.youtube.com/watch?v=2dPu30bg8vE", "SPACE KING 6 - Boy Hunt", "Flashgitz", 1753.0)
        val link = LinkContent(t.title, listOf(t), false, "https://youtu.be/2dPu30bg8vE")
        val v = vm(); v.showPreview(link.url, listOf(t), link)
        show(v, 0); shot("04b-video-link")
    }

    @Test fun b04_link() {
        Player.showPreview(Player.State(track = results[1], local = true, playing = false, positionMs = 1000, durationMs = 200_000, hasNext = true, hasPrevious = true))
        val link = LinkContent("My Very Long Spotify Playlist Name For The Summer Of Twenty Twenty Six", results, true,
            "https://open.spotify.com/playlist/37i9dQZF1DX1BzILRveYHb")
        val v = vm(); v.showPreview(link.url, results, link)
        show(v, 0); shot("04-link")
    }

    @Test fun b05_downloads() {
        Player.showPreview(Player.State())
        Downloads.restore(listOf(
            DownloadItem("1", results[0], status = DownloadStatus.Done, progress = 1f, detail = "Music/Media Downloader/My Very Long Playlist Folder Name", fileUri = "c://1"),
            DownloadItem("2", results[2], status = DownloadStatus.Failed, error = "ERROR: This video is not available in your country because the uploader has not made it available. " + long),
            DownloadItem("3", results[1], status = DownloadStatus.Running, progress = 0.4f, detail = "Song 3 of 12: finding cover & lyrics…"),
            DownloadItem("4", results[1], status = DownloadStatus.Queued, video = true),
            DownloadItem("5", results[1], status = DownloadStatus.Done, video = true, detail = "Movies/Media Downloader", fileUri = "c://5"),
            DownloadItem("6", results[1], status = DownloadStatus.Cancelled),
        ))
        val v = vm()
        show(v, 1); shot("05-downloads")
        compose.onAllNodesWithText("Short")[0].performTouchInput { longClick() }
        shot("06-downloads-selection")
    }

    @Test fun b07_playlists() {
        Player.showPreview(Player.State())
        Followed.follow("https://x/1", "A Very Long Followed Playlist Name That Does Not Fit On One Line", results)
        Followed.follow("https://x/2", "Short", emptyList())
        show(vm(), 2); shot("07-playlists")
    }

    @Test fun b08_settings() {
        val v = vm()
        compose.setContent { AppTheme { SettingsSheet(v) { } } }
        shot("08-settings", screen = true)
    }

    @Test fun b10_lyrics() {
        val t = Track("https://music.youtube.com/watch?v=abc", "Lose Yourself (From \"8 Mile\" Soundtrack)", "Eminem", 326.0)
        val lrc = (0 until 30).joinToString("\n") { i -> "[00:%02d.00] Line number $i of a long song with quite a few words in it".format(i * 2) }
        Player.showPreview(Player.State(track = t, positionMs = 13_000, durationMs = 326_000), com.polemarxos.musicdownloader.engine.Lyrics(null, lrc))
        compose.setContent { AppTheme { com.polemarxos.musicdownloader.ui.LyricsSheet(null, null) { } } }
        shot("10-lyrics", screen = true)
    }

    @Test fun b08c_about() {
        val v = vm()
        compose.setContent { AppTheme { SettingsSheet(v) { } } }
        compose.onNode(androidx.compose.ui.test.hasScrollToNodeAction())
            .performScrollToNode(androidx.compose.ui.test.hasText("Debug log"))
        shot("08c-about", screen = true)
    }

    @Test fun b08b_folder() {
        val v = vm()
        compose.setContent { AppTheme { com.polemarxos.musicdownloader.ui.FolderDialog(v) { } } }
        shot("08b-folder", screen = true)
    }

    @Test fun b09b_move() {
        Player.showPreview(Player.State())
        val v = vm()
        val u = Updater.Update("1.6.0", "notes", Versions.Asset("MediaDownloader-arm64-v8a.apk", "https://x", 70L shl 20), "https://x", moving = true)
        v.showPreviewDialogs(upd = UpdateState.Available(u))
        show(v, 0); shot("09b-moving", screen = true)
        v.showPreviewDialogs(upd = UpdateState.None)
        v.moveNotice = MainViewModel.MoveNotice.RemoveOldApp
        shot("09c-remove-old", screen = true)
        v.moveNotice = MainViewModel.MoveNotice.NewAppInstalled
        shot("09d-new-installed", screen = true)
    }

    @Test fun b09_dialogs() {
        Player.showPreview(Player.State())
        val v = vm()
        v.showPreviewDialogs(chapter = MainViewModel.ChapterQuestion(results[0], (1..12).map { Chapter(it * 300.0, it * 300.0 + 290, "$it. $long") }))
        show(v, 0); shot("09-chapters", screen = true)
        v.showPreviewDialogs(dup = MainViewModel.DuplicateQuestion(results[0], "My Very Long Playlist Folder Name/$long.mp3"))
        shot("10-duplicate", screen = true)
        v.showPreviewDialogs(tags = MainViewModel.TagEdit(Downloads.items.value.firstOrNull() ?: DownloadItem("x", results[0], fileName = "$long.mp3"),
            java.io.File("x.mp3"), SongTags(long, "Some Artist", "Album", "1999", "Pop", "3", "La la la\n".repeat(30)), busy = null))
        shot("11-tags", screen = true)
        v.showPreviewDialogs(upd = com.polemarxos.musicdownloader.UpdateState.Available(
            Updater.Update("9.9.9", "## What's new\n- " + (1..15).joinToString("\n- ") { "Change $it: $long" },
                Versions.Asset("MusicDownloader-arm64-v8a.apk", "u", 70_000_000), "p")))
        shot("12-update", screen = true)
    }
}
