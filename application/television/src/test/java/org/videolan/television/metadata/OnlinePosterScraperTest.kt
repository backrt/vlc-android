package org.videolan.television.metadata

import android.graphics.Bitmap
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import javax.imageio.ImageIO
import kotlinx.serialization.json.Json
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OnlinePosterScraperTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun tmdbMirrorsAndLocaleSeasonDetailKeepCredentialsOnApiOrigin() = runTest {
        val calls = mutableListOf<PosterHttpRequest>()
        val http = fake(calls) { request ->
            val url = request.url
            val en = url.queryParameter("language") == "en-US"
            when {
                url.host == "covers.example" -> Reply(302, location = "https://image-cdn.example/final.jpg")
                url.host == "image-cdn.example" -> picture(500, 750)
                url.encodedPath.endsWith("/search/tv") -> Reply(body = """{"results":[{"id":7,"name":"剧集","original_name":"Foundation","first_air_date":"2021-01-01"}]}""")
                url.encodedPath.endsWith("/season/1") -> Reply(body = if (en)
                    """{"id":1,"episodes":[{"episode_number":2,"name":"Episode","overview":"Episode overview","still_path":"/still.jpg"}]}"""
                    else """{"id":1,"episodes":[{"episode_number":2,"name":"第二集"}]}""")
                url.encodedPath.endsWith("/tv/7") -> Reply(body = if (en)
                    """{"id":7,"name":"Foundation","overview":"English series overview","genres":[{"name":"Drama"}],"poster_path":"/poster.jpg","backdrop_path":"/background.jpg"}"""
                    else """{"id":7,"name":"剧集","original_name":"Foundation","first_air_date":"2021-01-01","vote_average":8.1}""")
                else -> error("Unexpected request")
            }
        }
        val settings = PosterScraperSettings(tmdbApiBase = "https://api-mirror.example/proxy/",
            tmdbImageBase = "https://covers.example/custom/t/p/")
        val cache = cache(http, StandardTestDispatcher(testScheduler))
        val result = OnlinePosterScraper(http).match(identity.copy(isTv = true, season = 1, episode = 2, year = 2021),
            PosterScraperConfig(settings, TmdbCredentials(apiKey = "secret-api-key", origin = "https://api-mirror.example"))) {
            cache.inspect(it, ArtworkRole.Poster, true) == PosterImageQuality.Portrait
        }
        assertEquals("剧集", result.tmdb.title)
        assertEquals("第二集", result.tmdb.episodeTitle)
        assertEquals("Episode overview", result.tmdb.synopsis)
        assertEquals("https://covers.example/custom/t/p/w500/poster.jpg", result.tmdb.poster?.location)
        assertTrue(result.tmdb.backdrop?.location?.endsWith("/w1280/still.jpg") == true)
        assertEquals(PosterImageQuality.Portrait, cache.inspect(result.tmdb.poster!!, ArtworkRole.Poster, true))
        assertTrue(calls.any { it.url.host == "image-cdn.example" })
        calls.forEach {
            if (it.url.host == "api-mirror.example") {
                assertTrue(it.url.encodedPath.startsWith("/proxy/3/"))
                assertEquals("secret-api-key", it.url.queryParameter("api_key"))
            } else {
                assertNull(it.url.queryParameter("api_key"))
                assertTrue(it.headers.isEmpty())
            }
            assertTrue(it.wifiOnly)
        }
    }

    @Test fun changingHostOrPortNeverSendsStoredCredentialsUntilAuthorized() = runTest {
        val calls = mutableListOf<PosterHttpRequest>()
        val scraper = OnlinePosterScraper(fake(calls) { Reply(body = empty) })
        val oldCredentials = listOf(
            Json.decodeFromString<TmdbCredentials>("""{"apiKey":"old-key"}"""),
            Json.decodeFromString<TmdbCredentials>("""{"bearer":"old-token"}"""),
        )
        for (old in oldCredentials) {
            for (base in listOf("https://new-mirror.example/3", "https://api.themoviedb.org:8443/3")) {
                calls.clear()
                val config = PosterScraperConfig(PosterScraperSettings(tmdbApiBase = base), old)
                val result = scraper.search("Film", null, true, config)
                assertEquals(PosterSearchStatus.InvalidConfiguration, result.attempts[PosterSource.TMDB]?.status)
                assertTrue(calls.isEmpty())
            }
            calls.clear()
            val official = PosterScraperConfig(PosterScraperSettings(tmdbApiBase = "https://API.THEMOVIEDB.ORG:443/proxy"), old)
            scraper.search("Film", null, true, official)
            assertTrue(calls.isNotEmpty())
            calls.forEach {
                assertEquals(old.apiKey, it.url.queryParameter("api_key"))
                assertEquals(old.bearer?.let { token -> "Bearer $token" }, it.headers["Authorization"])
            }
        }
        calls.clear()
        val mirror = "https://new-mirror.example:8443/proxy"
        val authorized = TmdbCredentials(bearer = "new-token", origin = posterHttpsBase(mirror)!!.posterOrigin())
        scraper.search("Film", null, true, PosterScraperConfig(PosterScraperSettings(tmdbApiBase = mirror), authorized))
        assertTrue(calls.isNotEmpty())
        assertTrue(calls.all { it.url.port == 8443 && it.headers["Authorization"] == "Bearer new-token" })
    }

    @Test fun itunesCascadesPastConflictAndInvalidLargeImageFallsBackToOriginal() = runTest {
        val calls = mutableListOf<PosterHttpRequest>()
        val http = fake(calls) { request ->
            when (request.url.queryParameter("country")) {
                "tw" -> Reply(body = track(1, 1999))
                "hk" -> Reply(body = empty)
                "us" -> Reply(body = track(2, 2014))
                else -> if ("600x900bb" in request.url.encodedPath) picture(400, 400) else picture(100, 100)
            }
        }
        val cache = cache(http, StandardTestDispatcher(testScheduler))
        val result = OnlinePosterScraper(http).match(identity.copy(aliases = emptyList()), PosterScraperConfig()) {
            cache.inspect(it, ArtworkRole.Poster, true) == PosterImageQuality.Portrait
        }
        assertEquals(2014, result.itunes.year)
        assertEquals(listOf("tw", "hk", "us"), calls.mapNotNull { it.url.queryParameter("country") })
        assertEquals(listOf("600x900bb.jpg", "100x100bb.jpg"), calls.filter { it.url.host == "art.example" }
            .map { it.url.pathSegments.last() })
        assertEquals(PosterImageQuality.Usable, cache.inspect(result.itunes.poster!!, ArtworkRole.Poster, true))
        assertEquals(5, calls.size)
    }

    @Test fun verifiesLargeArtworkAndStopsAtTheFirstUsableStore() = runTest {
        val calls = mutableListOf<PosterHttpRequest>()
        val http = fake(calls) {
            if (it.url.host == "itunes.apple.com") Reply(body = track(1, 2014))
            else picture(600, 900)
        }
        val cache = cache(http, StandardTestDispatcher(testScheduler))
        val result = OnlinePosterScraper(http).match(identity.copy(aliases = emptyList()), PosterScraperConfig()) {
            cache.inspect(it, ArtworkRole.Poster, true) != PosterImageQuality.Missing
        }
        assertEquals(PosterImageQuality.Portrait, cache.inspect(result.itunes.poster!!, ArtworkRole.Poster, true))
        assertEquals(listOf("tw"), calls.mapNotNull { it.url.queryParameter("country") })
        assertEquals(2, calls.size)
        assertTrue(calls.last().url.encodedPath.endsWith("600x900bb.jpg"))
    }

    @Test fun rateLimitPreventsAnotherRequestToTheSameOriginDuringRetryWindow() = runTest {
        var now = 10_000L
        val calls = mutableListOf<PosterHttpRequest>()
        val scraper = OnlinePosterScraper(fake(calls) { Reply(429, retry = "85") }) { now }
        val config = PosterScraperConfig()
        assertEquals(85L, scraper.search("Film", null, false, config).attempts[PosterSource.ITUNES_TW]?.retryAfterSeconds)
        now += 2_000
        assertEquals(83L, scraper.search("Other", null, false, config).attempts[PosterSource.ITUNES_TW]?.retryAfterSeconds)
        assertEquals(1, calls.size)
        now += 85_000
        scraper.search("Third", null, false, config)
        assertEquals(2, calls.size)
    }

    @Test fun httpFailuresAndEmptyResultsRemainDistinctAndApiRedirectIsNeverFollowed() = runTest {
        val attempts = listOf(401 to PosterSearchStatus.Unauthorized, 403 to PosterSearchStatus.Unauthorized,
            429 to PosterSearchStatus.RateLimited, 200 to PosterSearchStatus.Empty, 302 to PosterSearchStatus.Unavailable)
        for ((code, expected) in attempts) {
            val calls = mutableListOf<PosterHttpRequest>()
            val http = fake(calls) { request ->
                if (request.url.host == "api.themoviedb.org") Reply(code, empty, "https://other.example/path", "85")
                else Reply(body = empty)
            }
            val result = OnlinePosterScraper(http).search("Film", 2014, false,
                PosterScraperConfig(credentials = TmdbCredentials(bearer = "private-token")))
            assertTrue(result.candidates.isEmpty())
            assertEquals(expected, result.attempts[PosterSource.TMDB]?.status)
            assertEquals(PosterSearchStatus.Empty, result.attempts[PosterSource.ITUNES_TW]?.status)
            if (code == 429) assertEquals(85L, result.attempts[PosterSource.TMDB]?.retryAfterSeconds)
            assertFalse(calls.any { it.url.host == "other.example" })
            assertTrue(calls.filter { it.url.host == "itunes.apple.com" }.all { it.headers.isEmpty() })
            assertEquals("Bearer private-token", calls.first().headers["Authorization"])
        }
    }

    @Test fun manualCandidatesIncludeYearConflictsAndWifiFailureStopsCascade() = runTest {
        val all = OnlinePosterScraper(fake(mutableListOf()) {
            Reply(body = track(1, if (it.url.queryParameter("country") == "tw") 1999 else 2014))
        }).search("Film", 2014, false, PosterScraperConfig())
        assertEquals(setOf(1999, 2014), all.candidates.map { it.metadata.year }.toSet())
        val restricted = OnlinePosterScraper(PosterHttpTransport { _, _ -> throw PosterNetworkRestricted() })
            .search("Film", null, false, PosterScraperConfig())
        assertEquals(mapOf(PosterSource.ITUNES_TW to PosterSearchAttempt(PosterSearchStatus.WifiRequired)),
            restricted.attempts)
    }

    @Test fun rejectsAmbiguousAutoMatchesAndRetriesOriginalWhenUpgradeReturnsHttpError() = runTest {
        val http = fake(mutableListOf()) {
            val url = it.url.toString()
            when {
                "itunes" in url -> Reply(body = """{"results":[${entry(1, 2014)},${entry(2, 2014)}]}""")
                "600x900" in url -> Reply(404)
                else -> picture(100, 100)
            }
        }
        val cache = cache(http, StandardTestDispatcher(testScheduler))
        val scraper = OnlinePosterScraper(http)
        assertNull(scraper.match(identity, PosterScraperConfig()) { true }.itunes.title)
        val art = scrubbedArt()
        assertEquals(PosterImageQuality.Usable, cache.inspect(art, ArtworkRole.Poster, true))
        cache.clear()
        assertTrue(temp.root.listFiles()!!.single().listFiles()!!.isEmpty())
    }

    private fun cache(http: PosterHttpTransport, dispatcher: kotlinx.coroutines.CoroutineDispatcher) =
        PosterArtworkCache(temp.newFolder(), http, { null }, object : PosterImageCodec {
            override fun bounds(file: File): Pair<Int, Int>? = ImageIO.createImageInputStream(file).use { input ->
                val readers = ImageIO.getImageReaders(input)
                if (!readers.hasNext()) return@use null
                val reader = readers.next()
                try {
                    reader.input = input
                    reader.getWidth(0) to reader.getHeight(0)
                } finally {
                    reader.dispose()
                }
            }
            override fun decode(file: File, targetPixels: Int): Bitmap? = error("Inspect uses bounds")
        }, dispatcher)

    private fun fake(calls: MutableList<PosterHttpRequest>, reply: (PosterHttpRequest) -> Reply) =
        PosterHttpTransport { request, consume: (InputStream) -> Unit ->
            calls += request
            val response = reply(request)
            if (response.code in 200..299) (response.image ?: response.body.encodeToByteArray()).inputStream().use(consume)
            PosterHttpResponse(response.code, response.location, response.retry)
        }

    private data class Reply(val code: Int = 200, val body: String = "", val location: String? = null,
        val retry: String? = null, val image: ByteArray? = null)

    private fun picture(width: Int, height: Int): Reply {
        val encoded = ByteArrayOutputStream()
        ImageIO.write(BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "png", encoded)
        return Reply(image = encoded.toByteArray())
    }
    private val identity = ParsedIdentity("Film", listOf("Foundation"), 2014, null, null, null, null, false)
    private val empty = """{"results":[]}"""
    private fun track(id: Int, year: Int) = """{"results":[${entry(id, year)}]}"""
    private fun entry(id: Int, year: Int) = """{"trackId":$id,"trackName":"Film","releaseDate":"$year-01-01","primaryGenreName":"Drama","longDescription":"Plot","artworkUrl100":"https://art.example/100x100bb.jpg"}"""
    private fun scrubbedArt() = PosterImage("https://art.example/600x900bb.jpg", "https://art.example/100x100bb.jpg")
}
