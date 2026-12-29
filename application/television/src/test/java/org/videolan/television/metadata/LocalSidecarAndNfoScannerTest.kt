package org.videolan.television.metadata

import java.io.File
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalSidecarAndNfoScannerTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun mixedMoviesKeepTheirOwnPostersAndBackdropsAcrossOneListing() = runTest {
        val dir = temp.newFolder()
        val a = dir.put("A.mkv")
        val b = dir.put("B.mkv")
        listOf("A-poster.webp", "A-fanart.png", "B-custom.jpg", "B-custom-backdrop.png",
            "poster.JPG", "folder.jpeg", "cover.png", "fanart.jpg", "backdrop.webp", "background.jpeg").forEach { dir.put(it) }
        dir.put("B.nfo", "<movie><thumb>B-custom.jpg</thumb><fanart><thumb>B-custom-backdrop.png</thumb></fanart></movie>")
        var listings = 0
        val files = object : LocalSidecarFiles() {
            override fun list(directory: SidecarEntry): List<SidecarEntry>? {
                listings++
                return super.list(directory)
            }
        }
        val scanner = LocalSidecarAndNfoScanner(files, StandardTestDispatcher(testScheduler))
        val resultA = scanner.scan(a, true)
        val resultB = scanner.scan(b, true)
        assertEquals(1, listings)
        assertEquals(listOf("A-poster.webp"), resultA.posterOptions.map { File(it.location).name })
        assertEquals(listOf("A-fanart.png"), resultA.backdropOptions.map { File(it.location).name })
        assertEquals(listOf("B-custom.jpg"), resultB.posterOptions.map { File(it.location).name })
        assertEquals(listOf("B-custom-backdrop.png"), resultB.backdropOptions.map { File(it.location).name })
    }

    @Test fun singleMovieNfoImagesPrecedeFolderArtwork() = runTest {
        val dir = temp.newFolder()
        val movie = dir.put("A.mkv")
        listOf("specified.png", "art.jpg", "poster.jpg", "fanart.jpg").forEach { dir.put(it) }
        dir.put("A.nfo", "<movie><thumb>specified.png</thumb><fanart><thumb>art.jpg</thumb></fanart></movie>")
        val result = LocalSidecarAndNfoScanner(dispatcher = StandardTestDispatcher(testScheduler)).scan(movie, true)
        assertEquals(listOf("specified.png", "poster.jpg"), result.posterOptions.map { File(it.location).name })
        assertEquals(listOf("art.jpg", "fanart.jpg"), result.backdropOptions.map { File(it.location).name })
    }

    @Test fun stemNfoWinsAndOnlySingleMovieUsesFolderNfo() = runTest {
        val single = temp.newFolder("single")
        val film = single.put("A.mkv")
        single.put("A.nfo", "<movie><title>本地标题</title><rating>7.5</rating></movie>")
        single.put("movie.nfo", """<movie><title>Folder title</title><year>2014</year>
            <originaltitle>Original</originaltitle><genre>Drama</genre><plot>Synopsis</plot>
            <uniqueid type="imdb">tt1234567</uniqueid><uniqueid type="tmdb">42</uniqueid></movie>""")
        var clock = 1L
        val scanner = LocalSidecarAndNfoScanner(dispatcher = StandardTestDispatcher(testScheduler), clock = { clock })
        val one = scanner.scan(film, true).metadata
        assertEquals(PosterMetadata("本地标题", "Original", 2014, 7.5f, listOf("Drama"), "Synopsis", "tt1234567", 42), one)
        single.put("B.mp4")
        clock++
        val many = scanner.scan(film, true, newerThan = clock).metadata
        assertEquals("本地标题", many.title)
        assertNull(many.year)
        assertNull(many.tmdbId)
    }

    @Test fun episodeAndParentTvshowMergeSeriesIdentityAndEpisodeDetails() = runTest {
        val series = temp.newFolder("Series")
        val season = File(series, "Season 1").apply { mkdir() }
        val episode = season.put("S01E02.mkv")
        season.put("S01E02.nfo", """<episodedetails><title>Episode title</title>
            <season>1</season><episode>2</episode><plot>Episode plot</plot><id>tt11111</id></episodedetails>""")
        series.put("tvshow.nfo", """<tvshow><title>剧集</title><premiered>2021-12-11</premiered>
            <uniqueid type="tmdb">789</uniqueid><ratings><rating max="5"><value>4</value></rating></ratings>
            </tvshow>""")
        series.put("poster.jpg")
        val result = LocalSidecarAndNfoScanner(dispatcher = StandardTestDispatcher(testScheduler)).scan(episode, true)
        assertEquals("剧集", result.metadata.title)
        assertEquals("Episode title", result.metadata.episodeTitle)
        assertEquals("Episode plot", result.metadata.synopsis)
        assertEquals(789, result.metadata.tmdbId)
        assertEquals(8f, result.metadata.rating)
        assertEquals(2, result.metadata.episode)
        assertEquals(File(series, "poster.jpg").path, result.posterOptions.single().location)
    }

    @Test fun entityDeclarationsMalformedXmlAndOversizedStreamsAreRejected() {
        val values = listOf(
            "<movie><title>broken</movie>",
            """<!DOCTYPE movie [<!ENTITY secret SYSTEM "file:///etc/passwd">]>
                <movie><title>&secret;</title></movie>""",
            """<!DOCTYPE movie SYSTEM "https://invalid.example/evil"><movie><title>Bad</title></movie>""",
            "<movie><plot>" + "x".repeat(KodiNfoReader.MAX_SIZE) + "</plot></movie>",
        )
        values.forEach { assertNull(KodiNfoReader.read(it.byteInputStream())) }
    }

    @Test fun sidecarPathsCannotEscapeOrUseSymlinks() = runTest {
        val dir = temp.newFolder("film")
        val film = dir.put("A.mkv")
        val outside = temp.newFile("escape.png")
        val art = File(dir, "art").apply { mkdir() }
        art.put("valid.webp")
        java.nio.file.Files.createSymbolicLink(File(dir, "leak.png").toPath(), outside.toPath())
        dir.put("A.nfo", """<movie><thumb>../escape.png</thumb><thumb>%2e%2e/escape.png</thumb>
            <thumb>/escape.png</thumb><thumb>leak.png</thumb><thumb>https://invalid.example/p.png</thumb>
            <thumb>art/valid.webp</thumb><fanart><thumb>art/valid.webp</thumb></fanart></movie>""")
        val result = LocalSidecarAndNfoScanner(dispatcher = StandardTestDispatcher(testScheduler)).scan(film, true)
        assertEquals(File(art, "valid.webp").path, result.posterOptions.single().location)
        assertEquals(result.posterOptions, result.backdropOptions)
    }

    private fun File.put(name: String, text: String = "") = PosterMedia(File(this, name).apply {
        writeText(text)
    }.path)
}
