package org.videolan.television.ui.nativeview

import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.videolan.television.metadata.ArtworkRole
import org.videolan.television.metadata.PosterImage
import org.videolan.television.metadata.PosterMetadata
import org.videolan.television.metadata.PosterMetadataSnapshot

class CinemaShelfGeometryTest {
    private val recording = CinemaShelfCard("recording", "Recording", 177f, 0, wideArtwork = true)
    private val album = CinemaShelfCard("album", "Album", 120f, 0, detail = "Artist")
    private val source = CinemaShelfCard("source", "Source", 246f, 0, device = CinemaShelfDevice())

    @Test fun landscapeShelfMatchesContinueWatchingEvenWithAnOldPosterFallback() {
        val backdrop = recording.copy(key = "backdrop", artworkRole = ArtworkRole.Backdrop)
        assertEquals(100, backdrop.shelfSize(176, ::px).artwork)
        assertEquals(128, recording.shelfSize(176, ::px).height)
        assertEquals(134, cinemaShelfRowHeight(listOf(recording, backdrop), 176, ::px))
        assertEquals(134, cinemaShelfRowHeight(listOf(recording), 100, ::px))
    }

    @Test fun committedMetadataCanGrowAndShrinkTheSameShelf() {
        val metadata = PosterMetadata(title = "Film", poster = PosterImage("file:///film.poster.jpg"))
        val match = PosterMetadataSnapshot(metadata, null, hasValidPoster = true)
        val film = recording.copy(key = "film", title = "Film")
        val poster = film.withVideoMetadata(VideoCardMetadata(match, 0), allowPortrait = true).copy(width = 117f)
        val cleared = film.withVideoMetadata(VideoCardMetadata(null, 1), allowPortrait = true)
        val before = CinemaNativeShelf("video", "Videos", listOf(recording, film), 0f) {}
        val scraped = before.copy(cards = listOf(recording, poster))
        val after = scraped.copy(cards = listOf(recording, cleared))

        assertFalse(before.sameContent(scraped))
        assertFalse(scraped.sameContent(after))
        assertEquals(176, poster.shelfSize(0, ::px).artwork)
        assertEquals(134, cinemaShelfRowHeight(before.cards, 0, ::px))
        assertEquals(210, cinemaShelfRowHeight(scraped.cards, 0, ::px))
        assertEquals(134, cinemaShelfRowHeight(after.cards, 0, ::px))
        assertEquals(0, cinemaShelfRowHeight(emptyList(), 0, ::px))
    }

    @Test fun eachCoverReservesOnlyTheLabelsItDisplays() {
        val blank = album.copy(key = "blank", detail = " ")
        assertEquals(164, album.shelfSize(120, ::px).height)
        assertEquals(148, blank.shelfSize(120, ::px).height)
        assertEquals(170, cinemaShelfRowHeight(listOf(album, blank), 120, ::px))
        assertEquals(40, album.coverLabelHeight(coverBorder = true, ::px))
        assertEquals(24, blank.coverLabelHeight(coverBorder = true, ::px))
    }

    @Test fun coverLabelsAndDeviceTileEdgesHaveTheSameExternalHeadingClearance() {
        fun scaled(dp: Float) = (dp * 1.35f).roundToInt()
        val coverMargin = album.shelfSize(scaled(120f), ::scaled).bottomMargin
        val device = source.shelfSize(0, ::scaled)
        val outside = cinemaShelfBottomPadding(::scaled) + scaled(CinemaShelfRowSpacing) + scaled(CinemaShelfHeadingPadding)

        assertEquals(scaled(104f), device.height)
        assertEquals(scaled(22f), coverMargin + outside)
        assertEquals(scaled(22f), device.bottomMargin + outside)
        assertEquals(scaled(104f) + device.bottomMargin, cinemaShelfRowHeight(listOf(source), 0, ::scaled))
    }

    private fun px(dp: Float) = dp.roundToInt()
}
