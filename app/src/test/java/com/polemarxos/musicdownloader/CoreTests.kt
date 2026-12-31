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

class DupesTest {
    @Test fun normalize() {
        assertEquals("rick astley never gonna give you up",
            com.polemarxos.musicdownloader.engine.Dupes.normalize("Rick Astley - Never Gonna Give You Up (Official Video) [4K Remaster].mp3"))
        assertEquals("beyonce halo", com.polemarxos.musicdownloader.engine.Dupes.normalize("03. Beyoncé - Halo"))
        assertEquals("song", com.polemarxos.musicdownloader.engine.Dupes.normalize("Song (feat. Someone)"))
    }

    @Test fun matchesAcrossSources() {
        val D = com.polemarxos.musicdownloader.engine.Dupes
        val file = D.keysFor("Rick Astley - Never Gonna Give You Up (Official Video).mp3", "Rick Astley - Never Gonna Give You Up (Official Video)", "Rick Astley")
        // YouTube result with only the song name as title, uploader = artist
        assertTrue(D.same(D.keysFor(Track("u", "Never Gonna Give You Up", "Rick Astley")), file))
        // Spotify song
        assertTrue(D.same(D.keysFor(Track("ytsearch1:x", "Never Gonna Give You Up", known = KnownSong("Rick Astley", "Never Gonna Give You Up"))), file))
        // Topic channel
        assertTrue(D.same(D.keysFor(Track("u", "Never Gonna Give You Up", "Rick Astley - Topic")), file))
        // A different song by the same artist
        assertFalse(D.same(D.keysFor(Track("u", "Together Forever", "Rick Astley")), file))
        // Live version is a different song
        assertFalse(D.same(D.keysFor(Track("u", "Never Gonna Give You Up (Live)", "Rick Astley")), file))
    }
}

class SilenceTest {
    private fun res(name: String) = File(javaClass.classLoader!!.getResource(name)!!.toURI()).readText()

    @Test fun cutsBothEnds() {
        // real ffmpeg output: 2 s silence, 4 s tone, 3 s silence
        val cut = com.polemarxos.musicdownloader.engine.SilenceTrimmer.plan(res("silencedetect.txt"))!!
        assertEquals(1.9, cut.start, 0.01)
        assertEquals(6.1, cut.end, 0.01)
    }

    @Test fun nothingToCut() {
        assertNull(com.polemarxos.musicdownloader.engine.SilenceTrimmer.plan(res("silencedetect_none.txt")))
    }

    @Test fun onlyTrailingSilence() {
        val out = "  Duration: 00:03:00.00, start: 0\nsilence_start: 170.5\n"
        val cut = com.polemarxos.musicdownloader.engine.SilenceTrimmer.plan(out)!!
        assertEquals(0.0, cut.start, 0.001)
        assertEquals(170.6, cut.end, 0.01)
    }

    @Test fun pauseInTheMiddleIsKept() {
        val out = "  Duration: 00:03:00.00\nsilence_start: 60\nsilence_end: 62 | silence_duration: 2\n"
        assertNull(com.polemarxos.musicdownloader.engine.SilenceTrimmer.plan(out))
    }

    @Test fun cutKeepsCover() {
        val a = com.polemarxos.musicdownloader.engine.SilenceTrimmer.cutArgs("in.mp3", "out.mp3",
            com.polemarxos.musicdownloader.engine.SilenceTrimmer.Cut(1.9, 6.1))
        assertTrue(a.containsAll(listOf("-map", "0:a", "1:v?", "copy", "attached_pic")))
        assertEquals("1.900", a[a.indexOf("-ss") + 1])
    }
}

class HistoryTest {
    @Test fun roundTrip() {
        val H = com.polemarxos.musicdownloader.engine.History
        val items = listOf(
            com.polemarxos.musicdownloader.engine.DownloadItem("1", Track("u1", "A", "B", 12.5, "t", KnownSong("x", "y", "z")), "Folder",
                com.polemarxos.musicdownloader.engine.DownloadStatus.Done, 1f, "Music/Media Downloader", null, "content://m/1", "A.mp3"),
            com.polemarxos.musicdownloader.engine.DownloadItem("2", Track("u2", "C"), status = com.polemarxos.musicdownloader.engine.DownloadStatus.Running),
        )
        val back = H.fromJson(H.toJson(items))
        assertEquals(items[0], back[0])
        assertEquals(com.polemarxos.musicdownloader.engine.DownloadStatus.Queued, back[1].status)
        assertTrue(H.fromJson("not json").isEmpty())
    }
}

class StreamTest {
    @Test fun parse() {
        val s = Parsers.parseStream("""{"url":"https://rr1.googlevideo.com/x","protocol":"https","http_headers":{"User-Agent":"UA","Accept":"*/*"}}""")
        assertEquals("https://rr1.googlevideo.com/x", s.url)
        assertEquals("UA", s.headers["User-Agent"])
        assertFalse(s.isHls)
        assertTrue(Parsers.parseStream("""{"url":"https://cf-hls-media.sndcdn.com/playlist.m3u8","protocol":"m3u8_native"}""").isHls)
    }
}

class Id3LyricsTest {
    private fun res(name: String) = File(javaClass.classLoader!!.getResource(name)!!.toURI())

    @Test fun writesUsltAndKeepsTags() {
        // tagged.mp3: made by ffmpeg with title/artist/cover and lyrics in a TXXX:USLT field
        val src = res("tagged.mp3").readBytes()
        val out = com.polemarxos.musicdownloader.engine.Id3Lyrics.withLyrics(src, "Γραμμή ένα\nLine two")
        File(System.getProperty("java.io.tmpdir"), "id3test.mp3").writeBytes(out) // checked with mutagen by hand
        val s = String(out, Charsets.ISO_8859_1)
        assertTrue(s.contains("USLT"))
        assertTrue(s.contains("TIT2") && s.contains("APIC"))
        assertFalse(s.substring(0, 200).contains("TXXX"))
        // audio unchanged at the end
        assertEquals(src.takeLast(1000), out.takeLast(1000))
        // writing again replaces, not adds
        val again = com.polemarxos.musicdownloader.engine.Id3Lyrics.withLyrics(out, "x")
        assertEquals(1, Regex("USLT").findAll(String(again, Charsets.ISO_8859_1)).count())
    }
}

class OnlineTest {
    private fun res(name: String) = File(javaClass.classLoader!!.getResource(name)!!.toURI()).readText()
    private val O = com.polemarxos.musicdownloader.engine.Online
    private fun name(a: String, t: String) = com.polemarxos.musicdownloader.engine.SongName(a, t)

    @Test fun guessesArtistAndTitle() {
        assertEquals(name("Rick Astley", "Never Gonna Give You Up"),
            O.guess(Track("u", "Rick Astley - Never Gonna Give You Up (Official Video) [4K Remaster]", "Rick Astley")))
        assertEquals(name("Rick Astley", "Never Gonna Give You Up"), O.guess(Track("u", "Never Gonna Give You Up", "RickAstleyVEVO")))
        assertEquals(name("Daft Punk", "Get Lucky"), O.guess(Track("u", "Get Lucky (feat. Pharrell Williams)", "Daft Punk - Topic")))
        assertEquals(name("Queen", "Bohemian Rhapsody"), O.guess(Track("x", "y", known = KnownSong("Queen", "Bohemian Rhapsody"))))
        assertEquals("McFly", O.cleanArtist("McFly"))
    }

    @Test fun picksOriginalAlbum() {
        val rick = O.pickItunes(res("itunes.json"), name("Rick Astley", "Never Gonna Give You Up"), 213.0)!!
        assertEquals("Whenever You Need Somebody", rick.album)
        assertEquals("1987", rick.year)
        assertTrue(rick.coverUrl!!.contains("1200x1200bb"))
        val queen = O.pickItunes(res("itunes_queen.json"), name("Queen", "Bohemian Rhapsody"), 355.0)!!
        assertEquals("A Night At The Opera", queen.album)
        assertNull(O.pickItunes(res("itunes.json"), name("Rick Astley", "Together Forever"), 200.0))
    }

    @Test fun lyrics() {
        val l = O.parseLrclib(res("lrclib_get.json"))!!
        assertTrue(l.plain!!.startsWith("We're no strangers to love"))
        assertNotNull(l.synced)
        val lines = O.parseLrc(l.synced!!)
        assertTrue(lines.size > 20)
        assertTrue(lines.zipWithNext().all { (a, b) -> a.first <= b.first })
        assertEquals(listOf(62_500L to "Hi", 64_000L to "x", 65_000L to "x"), O.parseLrc("[01:02.50] Hi\n[01:04][01:05.0]x\nno tag"))
        assertNotNull(O.pickLrclib(res("lrclib_search.json"), name("Rick Astley", "Never Gonna Give You Up"), 213.0))
        assertNull(O.pickLrclib(res("lrclib_search.json"), name("Rick Astley", "Never Gonna Give You Up"), 300.0))
    }

    @Test fun suggestions() {
        val s = O.parseSuggestions(res("suggest.json"))
        assertEquals("never gonna give you up", s.first())
        assertTrue(O.parseSuggestions("garbage").isEmpty())
    }
}

class YtMusicTest {
    @Test fun parsesSongs() {
        val json = File(javaClass.classLoader!!.getResource("ytmusic.json")!!.toURI()).readText()
        val page = com.polemarxos.musicdownloader.engine.YtMusic.parse(json)
        assertEquals("TOKEN123", page.continuation)
        assertEquals(2, page.tracks.size)
        val a = page.tracks[0]
        assertEquals("https://music.youtube.com/watch?v=lYBUbBu4W08", a.url)
        assertEquals(KnownSong("Rick Astley", "Never Gonna Give You Up", "Whenever You Need Somebody"), a.known)
        assertEquals(214.0, a.durationSeconds!!, 0.1)
        assertEquals("https://lh3.googleusercontent.com/a=w120-h120", a.thumbnail)
        val b = page.tracks[1]
        assertEquals("Rick Astley", b.known!!.artist)
        assertEquals(3805.0, b.durationSeconds!!, 0.1)
        assertEquals("https://i.ytimg.com/vi/yPYZpwSpKmA/hqdefault.jpg", b.thumbnail)
    }
}

class FollowedTest {
    @Test fun newSongsAndJson() {
        val F = com.polemarxos.musicdownloader.engine.Followed
        val a = Track("https://youtu.be/a", "A")
        val b = Track("ytsearch1:x", "B", known = KnownSong("Art", "B"))
        val p = com.polemarxos.musicdownloader.engine.Followed.Playlist("url", "List", setOf(F.key(a)), 1, 5L)
        assertEquals(listOf(b), F.newSongs(p, listOf(a, b)))
        // Spotify song found again by name, even though its search link could differ
        assertEquals("s:art b", F.key(b))
        val back = F.fromJson(F.toJson(listOf(p)))
        assertEquals(p, back.single())
    }
}

class TagsTest {
    private val T = com.polemarxos.musicdownloader.engine.Tags

    @Test fun parseProbe() {
        val mp3 = """{"format":{"tags":{"title":"T","artist":"A","album":"Al","date":"1987-05-01","track":"3/12","genre":"Pop","lyrics-eng":"La la"}}}"""
        assertEquals(com.polemarxos.musicdownloader.engine.SongTags("T", "A", "Al", "1987", "Pop", "3", "La la"), T.parseProbe(mp3))
        val opus = """{"streams":[{"tags":{"TITLE":"T","ARTIST":"A","LYRICS":"x"}}],"format":{}}"""
        val o = T.parseProbe(opus)
        assertEquals("T", o.title); assertEquals("x", o.lyrics)
    }

    @Test fun writeArgs() {
        val tags = com.polemarxos.musicdownloader.engine.SongTags(title = "T: x", artist = "A", lyrics = "L")
        val mp3 = T.writeArgs("in.mp3", "out.mp3", tags, "c.jpg")
        assertTrue(mp3.containsAll(listOf("-i", "c.jpg", "1:v", "title=T: x", "-id3v2_version")))
        assertFalse(mp3.any { it.startsWith("lyrics=") }) // mp3 lyrics are written as a USLT frame instead
        val opus = T.writeArgs("in.opus", "out.opus", tags, "c.jpg")
        assertFalse(opus.contains("c.jpg"))
        assertTrue(opus.contains("-metadata:s:a:0") && opus.contains("lyrics=L") && opus.contains("0:v?"))
    }
}

class ChaptersTest {
    private val C = com.polemarxos.musicdownloader.engine.Chapters
    private fun ch(s: Double, e: Double, t: String) = com.polemarxos.musicdownloader.engine.Chapter(s, e, t)

    @Test fun parseInfoWithChapters() {
        val json = """{"title":"Full Album","duration":600,"url":"https://x/a.m4a","protocol":"https","http_headers":{"User-Agent":"UA"},
            "chapters":[{"start_time":0,"end_time":200,"title":"01. Intro"},{"start_time":200,"end_time":600,"title":"Song Two"}]}"""
        // a search ("ytsearch1:") prints one JSON line per video, with other text around it
        val i = Parsers.parseInfo("[youtube] something\n" + json.replace("\n", "") + "\n")
        assertEquals(2, i.chapters.size)
        assertEquals("https://x/a.m4a", i.stream.url)
        assertEquals(600.0, i.durationSeconds!!, 0.1)
        assertTrue(Parsers.parseInfo("""{"url":"https://x"}""").chapters.isEmpty())
    }

    @Test fun cleanTitles() {
        assertEquals("Intro", C.cleanTitle("01. Intro"))
        assertEquals("Song", C.cleanTitle("3) Song"))
        assertEquals("Song", C.cleanTitle("0:00 Song"))
        assertEquals("Song", C.cleanTitle("[03:20] - Song"))
        assertEquals("1999", C.cleanTitle("1999"))
        assertEquals("Artist - Song", C.cleanTitle("12 - Artist - Song"))
    }

    @Test fun worthSplitting() {
        assertTrue(C.worthSplitting(listOf(ch(0.0, 200.0, "a"), ch(200.0, 400.0, "b"))))
        assertFalse(C.worthSplitting(listOf(ch(0.0, 200.0, "a"))))
        // "Intro / Outro" markers of a few seconds are not songs
        assertFalse(C.worthSplitting(listOf(ch(0.0, 10.0, "Intro"), ch(10.0, 300.0, "Song"), ch(300.0, 305.0, "Outro"))))
    }

    @Test fun chapterTrack() {
        val video = Track("https://youtu.be/x", "Band - Full Album", "Band - Topic", 600.0, "thumb")
        val t = C.trackFor(ch(0.0, 200.0, "01. First Song"), video, 1, 2)
        assertEquals("Band - First Song", t.title)
        assertEquals(200.0, t.durationSeconds!!, 0.1)
        assertEquals("thumb", t.thumbnail)
        assertEquals("Other - Song", C.trackFor(ch(0.0, 200.0, "Other - Song"), video, 2, 2).title)
    }

    @Test fun cutArgs() {
        val a = C.cutArgs("in.mp3", "out.mp3", ch(7.0, 14.0, "Two"), "Two", "Album", 2, 3)
        assertEquals("7.000", a[a.indexOf("-ss") + 1])
        assertTrue(a.containsAll(listOf("title=Two", "album=Album", "track=2/3", "1:v?", "attached_pic")))
        assertTrue(C.cutArgs("in.opus", "out.opus", ch(0.0, 1.0, "x"), "x", "A", 1, 1).contains("-metadata:s:a:0"))
    }

    @Test fun splitDownloadsKeepChapterTimes() {
        val a = YtDlpArgs.build(Track("u", "t"), "mp3", "/w", split = true)
        assertFalse(a.contains("--sponsorblock-remove"))
        assertTrue(YtDlpArgs.build(Track("u", "t"), "mp3", "/w").contains("--sponsorblock-remove"))
    }

    @Test fun historyKeepsChapters() {
        val H = com.polemarxos.musicdownloader.engine.History
        val item = com.polemarxos.musicdownloader.engine.DownloadItem("1", Track("u", "T"), chapters = listOf(ch(0.0, 100.0, "A"), ch(100.0, 200.0, "B")))
        assertEquals(item.chapters, H.fromJson(H.toJson(listOf(item))).single().chapters)
    }
}

class VideoTest {
    @Test fun videoArgs() {
        val a = YtDlpArgs.buildVideo(Track("u", "T"), "/w", 1080, compatible = true)
        assertEquals("res:1080,vcodec:h264,acodec:m4a", a[a.indexOf("-S") + 1])
        assertTrue(a.containsAll(listOf("bv*+ba/b", "--merge-output-format", "mp4", "--embed-thumbnail")))
        assertFalse(a.contains("-x"))
        assertFalse(YtDlpArgs.buildVideo(Track("u", "T"), "/w", null, compatible = false).contains("-S"))
        val k = YtDlpArgs.buildVideo(Track("u", "T", known = KnownSong("A", "B")), "/w", 720, true)
        assertEquals("/w/A - B.%(ext)s", k[k.indexOf("-o") + 1])
    }

    @Test fun audioQuality() {
        val a = YtDlpArgs.build(Track("u", "t"), "mp3", "/w", quality = "192K")
        assertEquals("192K", a[a.indexOf("--audio-quality") + 1])
        val b = YtDlpArgs.build(Track("u", "t"), "mp3", "/w", quality = "weird")
        assertEquals("0", b[b.indexOf("--audio-quality") + 1])
    }

    @Test fun compressionArgs() {
        val C = com.polemarxos.musicdownloader.engine.VideoCompressor
        assertNull(C.args("in.mp4", "out.mp4", "off", false))
        val h264 = C.args("in.mp4", "out.mp4", "medium", false)!!
        assertTrue(h264.containsAll(listOf("libx264", "27", "0:V:0", "yuv420p", "+faststart")))
        val h265 = C.args("in.mp4", "out.mp4", "strong", true)!!
        assertTrue(h265.containsAll(listOf("libx265", "34", "hvc1")))
    }

    @Test fun historyKeepsVideoFlag() {
        val H = com.polemarxos.musicdownloader.engine.History
        val item = com.polemarxos.musicdownloader.engine.DownloadItem("1", Track("u", "T"), video = true)
        assertTrue(H.fromJson(H.toJson(listOf(item))).single().video)
    }
}

class SubtitlesTest {
    @Test fun subtitleArgs() {
        assertEquals("el,el-orig,el-[A-Za-z]+,en,en-orig,en-[A-Za-z]+", YtDlpArgs.subLangs("el, en"))
        val a = YtDlpArgs.buildVideo(Track("u", "T"), "/w", 720, true, subtitles = "en", autoSubtitles = true)
        assertTrue(a.containsAll(listOf("--write-subs", "--embed-subs", "--write-auto-subs")))
        assertEquals("en,en-orig,en-[A-Za-z]+", a[a.indexOf("--sub-langs") + 1])
        assertFalse(YtDlpArgs.buildVideo(Track("u", "T"), "/w", 720, true).contains("--write-subs"))
        val c = com.polemarxos.musicdownloader.engine.VideoCompressor.args("i.mp4", "o.mp4", "light", false)!!
        assertTrue(c.containsAll(listOf("0:s?", "mov_text")))
    }
}

class WatchTest {
    @Test fun videoStream() {
        val two = """{"title":"T","duration":200,"chapters":[{"start_time":0,"end_time":100,"title":"A"},{"start_time":100,"end_time":200,"title":"B"}],
            "requested_formats":[{"url":"https://v/video","vcodec":"avc1","acodec":"none","protocol":"https","http_headers":{"User-Agent":"UA"}},
            {"url":"https://v/audio","vcodec":"none","acodec":"mp4a","protocol":"https"}]}""".replace("\n", "")
        val v = Parsers.parseVideoStream(two)
        assertEquals("https://v/video", v.videoUrl)
        assertEquals("https://v/audio", v.audioUrl)
        assertEquals("UA", v.headers["User-Agent"])
        val info = Parsers.videoAsInfo(two, v)
        assertEquals("https://v/audio", info.stream.url)
        assertEquals(2, info.chapters.size)
        val one = Parsers.parseVideoStream("""{"url":"https://v/both","protocol":"https"}""")
        assertNull(one.audioUrl)
        assertEquals("https://v/both", one.videoUrl)
    }
}

class LinkThumbTest {
    @Test fun youtubeUsesHqDefault() {
        val c = Parsers.parseYtDlpJson("""{"id":"2dPu30bg8vE","title":"SPACE KING 6","extractor_key":"Youtube","webpage_url":"https://www.youtube.com/watch?v=2dPu30bg8vE","thumbnail":"https://i.ytimg.com/vi_webp/2dPu30bg8vE/maxresdefault.webp","duration":1753}""")
        assertEquals(false, c.isCollection)
        assertEquals("https://i.ytimg.com/vi/2dPu30bg8vE/hqdefault.jpg", c.tracks[0].thumbnail)
    }
    @Test fun otherSitesKeepTheirThumbnail() {
        val c = Parsers.parseYtDlpJson("""{"id":"123","title":"T","extractor_key":"Soundcloud","webpage_url":"https://soundcloud.com/a/b","thumbnail":"https://i1.sndcdn.com/x.jpg"}""")
        assertEquals("https://i1.sndcdn.com/x.jpg", c.tracks[0].thumbnail)
    }
}

class MoveTest {
    private fun a(n: String) = com.polemarxos.musicdownloader.update.Versions.Asset(n, "https://x/$n", 1)
    @Test fun newAppFilesFirst() {
        val assets = listOf(a("MusicDownloader.apk"), a("MusicDownloader-arm64-v8a.apk"), a("MediaDownloader.apk"), a("MediaDownloader-arm64-v8a.apk"))
        assertEquals("MediaDownloader-arm64-v8a.apk", com.polemarxos.musicdownloader.update.Versions.pickApk(assets, listOf("arm64-v8a"))!!.name)
        assertEquals("MediaDownloader.apk", com.polemarxos.musicdownloader.update.Versions.pickApk(assets, listOf("x86"))!!.name)
    }
    @Test fun olderReleasesStillWork() {
        val assets = listOf(a("MusicDownloader.apk"), a("MusicDownloader-arm64-v8a.apk"))
        assertEquals("MusicDownloader-arm64-v8a.apk", com.polemarxos.musicdownloader.update.Versions.pickApk(assets, listOf("arm64-v8a"))!!.name)
    }
}

class QuickLookupTest {
    @Test fun youtubeLinks() {
        assertTrue(Links.isYouTube("https://www.youtube.com/watch?v=abc"))
        assertTrue(Links.isYouTube("https://music.youtube.com/watch?v=abc"))
        assertTrue(Links.isYouTube("https://youtu.be/2dPu30bg8vE"))
        assertTrue(Links.isYouTube("https://m.youtube.com/shorts/x"))
        assertFalse(Links.isYouTube("https://soundcloud.com/a/b"))
        assertFalse(Links.isYouTube("ytsearch1:artist - title audio"))
        assertFalse(Links.isYouTube("https://notyoutube.com/watch"))
    }
}

class DirectTest {
    private val sample = """
    'mweb': {
        'INNERTUBE_CONTEXT': {
            'client': {
                'clientName': 'MWEB',
                'clientVersion': '2.20260708.05.00',
            },
        },
        'INNERTUBE_CONTEXT_CLIENT_NAME': 2,
        'REQUIRE_JS_PLAYER': True,
    },
    'visionos': {
        'INNERTUBE_CONTEXT': {
            'client': {
                'clientName': 'VISIONOS',
                'clientVersion': '1.02',
                'deviceMake': 'Apple',
                'deviceModel': 'RealityDevice17,1',
                'userAgent': 'Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15',
                'osName': 'visionOS',
                'osVersion': '26.5.23O471',
            },
        },
        'INNERTUBE_CONTEXT_CLIENT_NAME': 101,
        'REQUIRE_JS_PLAYER': False,
    },
"""

    @Test fun readsClientFromYtDlpSource() {
        val d = com.polemarxos.musicdownloader.engine.YtDirect
        val c = d.parseClient(sample, "visionos")!!
        assertEquals("1.02", c.version)
        assertEquals(101, c.nameId)
        assertEquals("VISIONOS", c.fields["clientName"])
        assertEquals("RealityDevice17,1", c.fields["deviceModel"])
        assertTrue(c.userAgent.startsWith("Mozilla/5.0 (Macintosh"))
        assertNull("needs the player code", d.parseClient(sample, "mweb"))
        assertNull(d.parseClient(sample, "nope"))
        assertEquals(listOf("visionos"), d.jslessClients("    _DEFAULT_JSLESS_CLIENTS = ('visionos',)\n"))
        assertEquals(listOf("a", "b_c"), d.jslessClients("_DEFAULT_JSLESS_CLIENTS = ('a', 'b_c')"))
    }

    /** With YTDLP_DIR=<yt-dlp source folder>: checks the parser against the real, current yt-dlp. */
    @Test fun realYtDlpSource() {
        val dir = System.getenv("YTDLP_DIR") ?: return
        val d = com.polemarxos.musicdownloader.engine.YtDirect
        val names = d.jslessClients(java.io.File(dir, "extractor/youtube/_video.py").readText())
        assertTrue(names.isNotEmpty())
        val src = java.io.File(dir, "extractor/youtube/_base.py").readText()
        for (n in names) assertNotNull(n, d.parseClient(src, n))
        println("jsless clients: $names -> ${names.map { d.parseClient(src, it) }}")
    }

    @Test fun videoIds() {
        val d = com.polemarxos.musicdownloader.engine.YtDirect
        assertEquals("2dPu30bg8vE", d.videoId("https://youtu.be/2dPu30bg8vE"))
        assertEquals("abcdefghijk", d.videoId("https://music.youtube.com/watch?v=abcdefghijk&si=x"))
        assertEquals("abcdefghijk", d.videoId("https://www.youtube.com/shorts/abcdefghijk"))
        assertNull(d.videoId("ytsearch1:artist - title audio"))
    }

    @Test fun picksStreams() {
        val json = """{"playabilityStatus":{"status":"OK"},"videoDetails":{"title":"T","lengthSeconds":"200"},
          "streamingData":{"formats":[{"url":"https://v/18","mimeType":"video/mp4; codecs=\"avc1.42001E, mp4a.40.2\"","bitrate":500000,"height":360}],
          "adaptiveFormats":[
            {"url":"https://v/137","mimeType":"video/mp4; codecs=\"avc1.640028\"","bitrate":4000000,"height":1080},
            {"url":"https://v/136","mimeType":"video/mp4; codecs=\"avc1.4d401f\"","bitrate":2000000,"height":720},
            {"url":"https://v/247","mimeType":"video/webm; codecs=\"vp9\"","bitrate":1500000,"height":720},
            {"signatureCipher":"s=x","mimeType":"audio/mp4; codecs=\"mp4a.40.2\"","bitrate":999999},
            {"url":"https://v/140","mimeType":"audio/mp4; codecs=\"mp4a.40.2\"","bitrate":130000},
            {"url":"https://v/251","mimeType":"audio/webm; codecs=\"opus\"","bitrate":160000}]}}"""
        val p = com.polemarxos.musicdownloader.engine.YtDirect.parsePlayer(json, "UA")!!
        assertEquals("https://v/140", p.audio()!!.url)
        assertEquals("https://v/136", p.video()!!.url)
        assertEquals(200.0, p.durationSeconds!!, 0.1)
        assertEquals("UA", p.headers["User-Agent"])
        assertNull(com.polemarxos.musicdownloader.engine.YtDirect.parsePlayer("""{"playabilityStatus":{"status":"LOGIN_REQUIRED"}}""", "UA"))
    }
}

/** With LIVE_YT=1: the app's own instant look-up against real YouTube (not run in CI). */
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [30])
class LiveDirectTest {
    @Test fun instantLookUp() {
        if (System.getenv("LIVE_YT") == null) return
        val d = com.polemarxos.musicdownloader.engine.YtDirect
        for (id in listOf("dQw4w9WgXcQ")) {
            val t0 = System.nanoTime()
            val p = d.player(id)
            val ms = (System.nanoTime() - t0) / 1_000_000
            assertNotNull("no answer for $id", p)
            val a = p!!.audio()!!
            val v = p.video()!!
            println("LIVE $id in $ms ms: '${p.title}' audio=${a.mime.take(30)} video=${v.height}p ${v.mime.take(30)}")
            // the links must really give media
            val r = okhttp3.Request.Builder().url(a.url).header("User-Agent", p.headers["User-Agent"]!!).header("Range", "bytes=0-99999").build()
            com.polemarxos.musicdownloader.engine.Engine.http.newCall(r).execute().use { resp ->
                println("LIVE audio link: HTTP ${resp.code}, ${resp.body!!.bytes().size} bytes")
                assertTrue(resp.code == 206 || resp.code == 200)
            }
        }
    }
}

class TimedLyricsTest {
    private val lrc = "[00:01.00] One\n[00:05.50] Two\n[00:09.20] Three\n"
    @Test fun lyricsFromTag() {
        val timed = com.polemarxos.musicdownloader.engine.Lyrics.fromTag(lrc)!!
        assertEquals(lrc.trim(), timed.synced)
        assertEquals("One\nTwo\nThree", timed.plain)
        val plain = com.polemarxos.musicdownloader.engine.Lyrics.fromTag("Just words\nno times")!!
        assertNull(plain.synced)
        assertNull(com.polemarxos.musicdownloader.engine.Lyrics.fromTag("  "))
    }
    @Test fun fileGetsTimedLyrics() {
        assertEquals(lrc, com.polemarxos.musicdownloader.engine.Lyrics("One\nTwo\nThree", lrc).forFile)
        assertEquals("Words", com.polemarxos.musicdownloader.engine.Lyrics("Words", null).forFile)
        assertEquals("Words", com.polemarxos.musicdownloader.engine.Lyrics("Words", "not timed").forFile)
    }
}

class YouTubeAccountTest {
    @Test fun cookiesFileForYtDlp() {
        val a = com.polemarxos.musicdownloader.engine.YouTubeAccount
        val text = a.netscape(listOf(".youtube.com" to "SAPISID=abc/def; LOGIN_INFO=x=y; empty=", ".google.com" to ""), now = 1_000_000_000_000)
        val lines = text.lines().filter { it.isNotBlank() && !it.startsWith("#") }
        assertEquals(3, lines.size)
        assertEquals(listOf(".youtube.com", "TRUE", "/", "TRUE", "1031536000", "SAPISID", "abc/def"), lines[0].split('\t'))
        assertEquals("x=y", lines[1].split('\t')[6])
        assertTrue(text.startsWith("# Netscape HTTP Cookie File"))
        assertTrue(a.looksValid(text))
        assertFalse(a.looksValid("# Netscape HTTP Cookie File\n.example.com\tTRUE\t/\tTRUE\t1\ta\tb\n"))
    }
}
