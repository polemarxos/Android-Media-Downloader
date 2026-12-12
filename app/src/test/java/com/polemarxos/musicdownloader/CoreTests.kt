package com.polemarxos.musicdownloader

import com.polemarxos.musicdownloader.engine.Downloads
import com.polemarxos.musicdownloader.engine.KnownSong
import com.polemarxos.musicdownloader.engine.Links
import com.polemarxos.musicdownloader.engine.Parsers
import com.polemarxos.musicdownloader.engine.Track
import com.polemarxos.musicdownloader.engine.YtDlpArgs
import com.polemarxos.musicdownloader.update.Versions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LinksTest {
    @Test fun extractsUrlFromSharedText() {
        assertEquals(
            "https://youtu.be/dQw4w9WgXcQ?si=abc",
            Links.extractUrl("Check this out: https://youtu.be/dQw4w9WgXcQ?si=abc.")
        )
        assertNull(Links.extractUrl("never gonna give you up"))
        assertTrue(Links.isLink("  https://soundcloud.com/a/b  "))
    }

    @Test fun recognisesSpotifyLinks() {
        assertEquals("playlist" to "37i9dQZF1DXcBWIGoYBM5M",
            Links.spotify("https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M?si=x"))
        assertEquals("track" to "4uLU6hMCjMI75M1A2tKUQC",
            Links.spotify("https://open.spotify.com/intl-de/track/4uLU6hMCjMI75M1A2tKUQC"))
        assertEquals("album" to "4aawyAB9vmqN3uQ7FjRGTy", Links.spotify("spotify:album:4aawyAB9vmqN3uQ7FjRGTy"))
        assertEquals("https://open.spotify.com/track/4uLU6hMCjMI75M1A2tKUQC",
            Links.extractUrl("spotify:track:4uLU6hMCjMI75M1A2tKUQC"))
        assertNull(Links.spotify("https://www.youtube.com/watch?v=x"))
    }

    @Test fun cleansSpotifyTitlesForYouTubeSearch() {
        assertEquals("VOGUE", Links.cleanTitle("VOGUE (feat. Tame Impala & FKA Twigs)"))
        assertEquals("Here Comes The Sun", Links.cleanTitle("Here Comes The Sun - Remastered 2009"))
        assertEquals("Song (Live)", Links.cleanTitle("Song (Live)"))
        assertEquals("ytsearch1:Don Toliver - VOGUE audio",
            Links.youtubeQueryFor("Don Toliver, Tame Impala", "VOGUE (feat. Tame Impala & FKA Twigs)"))
    }

    @Test fun safeNames() {
        assertEquals("AC_DC - Back In Black", Links.safeName("AC/DC - Back In Black"))
        assertEquals("Unknown", Links.safeName("..."))
        assertEquals(120, Links.safeName("x".repeat(300)).length)
    }

    @Test fun durations() {
        assertEquals("3:33", Links.formatDuration(213.0))
        assertEquals("1:02:03", Links.formatDuration(3723.0))
        assertEquals("", Links.formatDuration(null))
    }
}

class ParsersTest {
    private fun res(name: String) = File(javaClass.classLoader!!.getResource(name)!!.toURI()).readText()

    @Test fun youtubeSearch() {
        val c = Parsers.parseYtDlpJson(res("ytsearch.json"))
        assertEquals(2, c.tracks.size)
        val t = c.tracks[0]
        assertEquals("https://www.youtube.com/watch?v=dQw4w9WgXcQ", t.url)
        assertEquals("Rick Astley", t.uploader)
        assertEquals(213.0, t.durationSeconds!!, 0.01)
        assertEquals("https://i.ytimg.com/vi/dQw4w9WgXcQ/hq720.jpg?a", t.thumbnail)
        assertNull(c.tracks[1].durationSeconds)
    }

    @Test fun soundcloudSearchUsesWebpageUrl() {
        val t = Parsers.parseYtDlpJson(res("scsearch.json")).tracks.single()
        assertEquals("https://soundcloud.com/daftpunkofficialmusic/get-lucky", t.url)
        assertEquals("Get Lucky", t.title)
        assertEquals("Daft Punk", t.uploader)
        assertEquals("https://i1.sndcdn.com/artworks-x-t500x500.jpg", t.thumbnail)
    }

    @Test fun singleVideo() {
        val c = Parsers.parseYtDlpJson("""{"id":"x","title":"One","webpage_url":"https://www.youtube.com/watch?v=x","duration":10}""")
        assertFalse(c.isCollection)
        assertEquals("One", c.title)
        assertEquals("https://www.youtube.com/watch?v=x", c.tracks.single().url)
    }

    @Test fun spotifyTrack() {
        val c = Parsers.parseSpotifyEmbed(res("spotify_track.html"))
        assertFalse(c.isCollection)
        val t = c.tracks.single()
        assertEquals(KnownSong("Rick Astley", "Never Gonna Give You Up"), t.known)
        assertEquals("ytsearch1:Rick Astley - Never Gonna Give You Up audio", t.url)
    }

    @Test fun spotifyAlbumAndPlaylist() {
        val album = Parsers.parseSpotifyEmbed(res("spotify_album.html"))
        assertTrue(album.isCollection)
        assertEquals("Global Warming", album.title)
        assertTrue(album.tracks.size >= 10)
        assertEquals("Global Warming", album.tracks[0].known!!.album)
        assertEquals("Pitbull", album.tracks[0].known!!.artist)

        val pl = Parsers.parseSpotifyEmbed(res("spotify_playlist.html"))
        assertTrue(pl.tracks.size >= 20)
        assertTrue(pl.tracks.all { it.url.startsWith("ytsearch1:") && it.known != null && it.known!!.album == null })
    }
}

class YtDlpArgsTest {
    @Test fun normalSongMp3() {
        val a = YtDlpArgs.build(Track("https://youtu.be/x", "T"), "mp3", "/w")
        assertTrue(a.containsAll(listOf("-x", "--audio-format", "mp3", "--embed-thumbnail", "--no-playlist")))
        assertEquals("/w/%(title).150B.%(ext)s", a[a.indexOf("-o") + 1])
    }

    @Test fun opusHasNoCover() {
        val a = YtDlpArgs.build(Track("u", "T"), "opus", "/w")
        assertFalse(a.contains("--embed-thumbnail"))
    }

    @Test fun knownSongIsNamedAndTagged() {
        val t = Track("ytsearch1:x", "t", known = KnownSong("AC/DC", "100% Hits: Vol 1", "Best"))
        val a = YtDlpArgs.build(t, "m4a", "/w")
        assertEquals("/w/AC_DC - 100%% Hits_ Vol 1.%(ext)s", a[a.indexOf("-o") + 1])
        val pm = a.withIndex().filter { it.value == "--parse-metadata" }.map { a[it.index + 1] }
        assertEquals(listOf("#AC/DC:#(?P<artist>.+)", "#100%% Hits\\: Vol 1:#(?P<title>.+)", "#Best:#(?P<album>.+)"), pm)
    }

    @Test fun shortError() {
        assertEquals("Video unavailable", YtDlpArgs.shortError("WARNING: x\nERROR: [youtube] abc: Video unavailable\n"))
        assertEquals("Download failed", YtDlpArgs.shortError(null))
    }

    @Test fun progressText() {
        assertEquals("45% · 1.20MiB/s", Downloads.describe("[download]  45.3% of 3.45MiB at 1.20MiB/s ETA 00:02"))
        assertEquals("Converting…", Downloads.describe("[ExtractAudio] Destination: a.mp3"))
        assertNull(Downloads.describe("random"))
    }
}

class VersionsTest {
    @Test fun compare() {
        assertTrue(Versions.isNewer("v1.10.0", "1.9.9"))
        assertTrue(Versions.isNewer("1.0.1", "1.0"))
        assertFalse(Versions.isNewer("1.0.0", "1.0.0"))
        assertFalse(Versions.isNewer("0.9", "1.0.0"))
    }

    private val release = """{"tag_name":"v1.2.0","html_url":"https://github.com/x/releases/v1.2.0","body":"## What's new\n- Faster\n\n### Which file?\nPick arm64","assets":[
        {"name":"MusicDownloader.apk","browser_download_url":"https://x/u.apk","size":100},
        {"name":"MusicDownloader-arm64-v8a.apk","browser_download_url":"https://x/a64.apk","size":60},
        {"name":"MusicDownloader-armeabi-v7a.apk","browser_download_url":"https://x/a32.apk","size":55}]}"""

    @Test fun picksApkForPhone() {
        val r = Versions.parseRelease(release)
        assertEquals("1.2.0", r.version)
        assertEquals("https://x/a64.apk", Versions.pickApk(r.assets, listOf("arm64-v8a", "armeabi-v7a"))!!.url)
        assertEquals("https://x/a32.apk", Versions.pickApk(r.assets, listOf("armeabi-v7a", "armeabi"))!!.url)
        assertEquals("https://x/u.apk", Versions.pickApk(r.assets, listOf("x86"))!!.url)
        assertNull(Versions.pickApk(emptyList(), listOf("x86")))
        assertEquals("## What's new\n- Faster", Versions.shortNotes(r.notes))
        assertNotNull(r.pageUrl)
    }
}

class ReleaseNotesTest {
    /** Every version needs a changelog entry: it becomes the release text and the update dialog's list. */
    @Test fun changelogMatchesVersion() {
        val gradle = File("build.gradle.kts").readText()
        val version = Regex("""val appVersion = "([0-9.]+)"""").find(gradle)!!.groupValues[1]
        val top = Regex("""(?m)^## ([0-9.]+)""").find(File("../CHANGES.md").readText())!!.groupValues[1]
        assertEquals(version, top)
    }
}
