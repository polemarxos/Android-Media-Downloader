package com.polemarxos.musicdownloader

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import coil3.annotation.ExperimentalCoilApi
import coil3.asImage
import coil3.compose.AsyncImagePreviewHandler
import coil3.compose.LocalAsyncImagePreviewHandler
import com.github.takahirom.roborazzi.captureRoboImage
import com.polemarxos.musicdownloader.engine.DownloadItem
import com.polemarxos.musicdownloader.engine.DownloadStatus
import com.polemarxos.musicdownloader.engine.Downloads
import com.polemarxos.musicdownloader.engine.KnownSong
import com.polemarxos.musicdownloader.engine.LinkContent
import com.polemarxos.musicdownloader.engine.Player
import com.polemarxos.musicdownloader.engine.Track
import com.polemarxos.musicdownloader.ui.AppTheme
import com.polemarxos.musicdownloader.ui.MainScreen
import org.junit.FixMethodOrder
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders the real app screens (with sample songs) for the store listing:
 * `./gradlew testDebugUnitTest -Pscreenshots --tests '*StoreScreenshots*'` → store/screenshots/.
 * Pictures are generated gradients – no real album covers.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [30], qualifiers = "w360dp-h800dp-night-xxhdpi", application = Application::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class StoreScreenshots {
    @get:Rule val compose = createComposeRule()

    private val dir = System.getProperty("screenshots.dir") ?: "build/screenshots"

    private fun art(seed: Int): Bitmap {
        val hues = listOf(265f, 200f, 330f, 20f, 160f, 290f, 45f, 230f, 0f, 120f)
        val h = hues[seed % hues.size]
        val bmp = Bitmap.createBitmap(240, 240, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, 240f, 240f,
            Color.HSVToColor(floatArrayOf(h, 0.75f, 0.85f)), Color.HSVToColor(floatArrayOf((h + 50) % 360, 0.85f, 0.35f)), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, 240f, 240f, p)
        p.shader = null
        p.color = Color.argb(70, 255, 255, 255)
        c.drawCircle(60f + seed * 23 % 120, 80f + seed * 37 % 100, 70f, p)
        p.color = Color.argb(50, 0, 0, 0)
        c.drawCircle(170f - seed * 17 % 80, 170f, 55f, p)
        return bmp
    }

    @OptIn(ExperimentalCoilApi::class)
    private fun shoot(name: String, tab: Int, setup: (MainViewModel) -> Unit) {
        val app = ApplicationProvider.getApplicationContext<Application>()
        app.getSharedPreferences("settings", 0).edit().putBoolean("checkAppUpdates", false).commit()
        val vm = MainViewModel(app)
        setup(vm)
        val images = (0..9).associate { "art:$it" to art(it) }
        val handler = AsyncImagePreviewHandler { request -> (images[request.data.toString()] ?: art(0)).asImage() }
        val tabState = mutableIntStateOf(tab)
        compose.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true, LocalAsyncImagePreviewHandler provides handler) {
                AppTheme { MainScreen(vm, tabState) }
            }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("$dir/$name.png")
    }

    private fun yt(title: String, artist: String, album: String?, secs: Double, art: Int, music: Boolean = true) = Track(
        url = "https://music.youtube.com/watch?v=$title",
        title = title,
        uploader = listOfNotNull(artist, album).joinToString(" · "),
        durationSeconds = secs,
        thumbnail = "art:$art",
        known = if (music) KnownSong(artist.substringBefore(","), title, album) else null,
    )

    @Test fun a1_search() {
        val results = listOf(
            yt("Get Lucky", "Daft Punk, Pharrell Williams", "Random Access Memories", 369.0, 0),
            yt("One More Time", "Daft Punk", "Discovery", 320.0, 1),
            yt("Harder, Better, Faster, Stronger", "Daft Punk", "Discovery", 224.0, 2),
            yt("Instant Crush", "Daft Punk, Julian Casablancas", "Random Access Memories", 337.0, 3),
            yt("Daft Punk - Around The World (Official Music Video)", "Daft Punk", null, 240.0, 4, music = false),
            yt("Daft Punk - Something About Us (Official Video)", "Daft Punk", null, 232.0, 5, music = false),
            yt("Daft Punk - Alive 2007 (Full Album)", "Live Archive", null, 4573.0, 6, music = false),
        )
        Player.showPreview(Player.State(track = results[1], playing = true, positionMs = 72_000, durationMs = 320_000, hasNext = false))
        shoot("1", 0) { it.showPreview("daft punk", results) }
    }

    @Test fun a2_spotify() {
        val songs = listOf(
            "Mr. Blue Sky" to "Electric Light Orchestra", "Africa" to "TOTO", "Dreams" to "Fleetwood Mac",
            "Take On Me" to "a-ha", "September" to "Earth, Wind & Fire", "Don't Stop Me Now" to "Queen",
            "Here Comes The Sun" to "The Beatles", "Go Your Own Way" to "Fleetwood Mac", "Hotel California" to "Eagles",
        ).map { (t, a) ->
            Track("ytsearch1:$a - $t audio", t, a, 240.0, "art:7", KnownSong(a, t))
        }
        val link = LinkContent("Summer Road Trip", songs, isCollection = true, url = "https://open.spotify.com/playlist/37i9dQZF1DX1BzILRveYHb")
        Player.showPreview(Player.State())
        shoot("2", 0) { it.showPreview(link.url, songs, link) }
    }

    @Test fun a0_home() {
        Player.showPreview(Player.State())
        shoot("home", 0) { }
    }

    @Test fun a4_settings() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        app.getSharedPreferences("settings", 0).edit().putBoolean("checkAppUpdates", false).putString("videoCompression", "medium").commit()
        val vm = MainViewModel(app)
        compose.setContent { AppTheme { com.polemarxos.musicdownloader.ui.SettingsSheet(vm) { } } }
        compose.waitForIdle()
        com.github.takahirom.roborazzi.captureScreenRoboImage("$dir/settings.png")
    }

    @Test fun a3_downloads() {
        fun t(title: String, artist: String, art: Int) = Track("https://youtu.be/$title", title, artist, 230.0, "art:$art", KnownSong(artist, title))
        val items = listOf(
            DownloadItem("1", t("Midnight City", "M83", 8), status = DownloadStatus.Done, progress = 1f, detail = "Music/Music Downloader", fileUri = "content://1", fileName = "M83 - Midnight City.mp3"),
            DownloadItem("2", t("Electric Feel", "MGMT", 9), status = DownloadStatus.Done, progress = 1f, detail = "Music/Music Downloader", fileUri = "content://2", fileName = "MGMT - Electric Feel.mp3"),
            DownloadItem("3", t("Breezeblocks (Official Video)", "alt-J", 0), status = DownloadStatus.Done, progress = 1f, detail = "Movies/Music Downloader", fileUri = "content://3", video = true),
            DownloadItem("4", t("Get Lucky", "Daft Punk", 1), status = DownloadStatus.Done, progress = 1f, detail = "Music/Music Downloader", fileUri = "content://4"),
            DownloadItem("5", t("Feel It Still", "Portugal. The Man", 2), status = DownloadStatus.Running, progress = 1f, detail = "Finding album info & lyrics…"),
            DownloadItem("6", t("Take a Walk", "Passion Pit", 3), status = DownloadStatus.Running, progress = 0.64f, detail = "64% · 2.3MiB/s"),
            DownloadItem("7", t("Pumped Up Kicks", "Foster the People", 4), status = DownloadStatus.Queued),
            DownloadItem("8", t("Little Talks", "Of Monsters and Men", 5), status = DownloadStatus.Queued),
        )
        Downloads.restore(items)
        Player.showPreview(Player.State(track = items[1].track, local = true, playing = true, positionMs = 95_000, durationMs = 229_000, hasNext = true, hasPrevious = true))
        shoot("3", 1) { }
    }
}
