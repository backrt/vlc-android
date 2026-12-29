package org.videolan.television.ui.nativeview

import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import org.videolan.television.metadata.ArtworkRole
import org.videolan.television.metadata.PosterImage
import org.videolan.television.metadata.PosterMedia
import org.videolan.television.metadata.PosterMetadata
import org.videolan.television.metadata.PosterMetadataSnapshot
import org.videolan.television.metadata.PosterSearchAttempt
import org.videolan.television.metadata.PosterSearchStatus

class PosterCardsTest {
    private val film = PosterMedia("file:///library/Movie.mkv")
    private val recording = PosterMedia("file:///library/screen_recording_01.mp4")
    private val match = PosterMetadataSnapshot(PosterMetadata(
        title = "匹配片名", year = 2021, rating = 8.1f,
        poster = PosterImage("https://images.example/poster.jpg", revision = "1"),
        backdrop = PosterImage("https://images.example/backdrop.jpg"),
    ), null, hasValidPoster = true)

    @Test fun validatedPortraitAndLandscapeHaveDistinctRolesAndGeometry() {
        val source = card("movie").copy(progress = .45f)
        val portrait = source.withVideoMetadata(VideoCardMetadata(match, 0), allowPortrait = true)
        val continuation = source.withVideoMetadata(VideoCardMetadata(match, 0), allowPortrait = false)
        val rejected = source.withVideoMetadata(VideoCardMetadata(match.copy(hasValidPoster = false), 0), allowPortrait = true)
        assertEquals(ArtworkRole.Poster, portrait.artworkRole)
        assertEquals(ArtworkRole.Backdrop, continuation.artworkRole)
        assertEquals(ArtworkRole.Backdrop, rejected.artworkRole)
        assertEquals(270, cinemaArtworkHeight(180, portrait.artworkRole, 101))
        assertEquals(101, cinemaArtworkHeight(180, continuation.artworkRole, 101))
        assertEquals(.45f, continuation.progress)
        assertEquals("匹配片名", portrait.title)
        assertEquals("2021", portrait.badge)
    }

    @Test fun pagingDefersExistingAspectChangesAndIdleCommitOnlyChangesTheMatch() = runTest {
        val projection = PosterTileMetadata()
        val base = listOf(CinemaGridItem(card("movie"), 4), CinemaGridItem(card("capture"), 5))
        val inputs = mapOf("movie" to film, "capture" to recording)
        val previous = projection.project(base, inputs, true) { VideoCardMetadata(null, 0, it.key) }
        val paged = base + CinemaGridItem(card("folder"), 6)
        fun resolve(media: PosterMedia) = VideoCardMetadata(match.takeIf { media == film }, 0, media.key)
        val scrolling = projection.project(paged, inputs, false, ::resolve)
        assertEquals(previous, scrolling.take(2))
        val idle = projection.project(paged, inputs, true, ::resolve)
        assertEquals(listOf("movie"), idle.zip(scrolling).filter { it.first != it.second }.map { it.first.card.key })
        assertEquals(scrolling.map { it.sourceIndex }, idle.map { it.sourceIndex })
    }

    @Test fun staleArtworkCannotBindAfterRecyclingOrChangingRole() {
        val base = card("movie")
        val old = base.withVideoMetadata(VideoCardMetadata(null, 0), true)
        val selected = base.withVideoMetadata(VideoCardMetadata(match, 0), true)
        assertFalse(old.isSameArtworkRequest(selected))
        assertFalse(selected.isSameArtworkRequest(selected.copy(key = "different")))
        assertTrue(selected.isSameArtworkRequest(selected.copy(title = "corrected")))
        val cleared = base.withVideoMetadata(VideoCardMetadata(match, 1), true)
        assertFalse(selected.isSameArtworkRequest(cleared))
    }

    @Test fun lockAndClearRetainTheOriginKeyAcrossReordering() {
        val original = listOf(card("capture"), card("movie"), card("other"))
        val origin = CinemaGridMemory(key = "movie", position = 1)
        val locked = original[1].withVideoMetadata(VideoCardMetadata(match, 0), true)
        val reordered = listOf(locked, original[0], original[2])
        assertEquals(0, origin.resolve(reordered.size) { reordered[it].key })
        val unlocked = original[1].withVideoMetadata(VideoCardMetadata(null, 0), true)
        val afterClear = listOf(original[0], original[2], unlocked)
        assertEquals(2, origin.resolve(afterClear.size) { afterClear[it].key })
    }

    @Test fun retryStatusDistinguishesWifiAuthenticationAndRateLimits() {
        val wifi = PosterSearchAttempt(PosterSearchStatus.WifiRequired)
        val unauthorized = PosterSearchAttempt(PosterSearchStatus.Unauthorized, 401)
        val limited = PosterSearchAttempt(PosterSearchStatus.RateLimited, 429)
        assertNull(posterSearchError(listOf(PosterSearchAttempt(PosterSearchStatus.Empty))))
        assertNotEquals(posterSearchError(listOf(unauthorized)), posterSearchError(listOf(limited)))
        assertEquals(posterSearchError(listOf(wifi)), posterSearchError(listOf(wifi, limited, unauthorized)))
    }

    private fun card(key: String) = CinemaShelfCard(key, key, 180f, 0, artKey = "art:$key")
}
