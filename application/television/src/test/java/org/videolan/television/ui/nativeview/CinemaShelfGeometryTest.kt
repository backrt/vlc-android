package org.videolan.television.ui.nativeview

import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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

    @Test fun focusedUpNextCoverClearsBothLabelsAndKeepsThemInsideTheRow() {
        val card = recording.copy(width = 316f, detail = "Continue watching", upNext = true)
        for (density in listOf(1f, 1.35f, 2f)) {
            fun scaled(dp: Float) = (dp * density).roundToInt()
            val size = card.shelfSize(0, ::scaled)
            val gap = scaled(cinemaCoverLabelGap(coverBorder = false, upNext = card.upNext))
            val lift = scaled(cinemaCoverLabelLift(card.upNext))
            val artworkExpansion = size.artwork * (CinemaCoverFocusScale - 1f) / 2f
            val focusedLabelBottom = size.artwork + card.coverLabelHeight(coverBorder = false, ::scaled) + lift

            assertEquals(scaled(14f), gap)
            assertEquals(scaled(8f), lift)
            assertTrue(gap > artworkExpansion)
            assertTrue(focusedLabelBottom <= size.height)
            assertEquals(scaled(CinemaShelfLabelClearance), size.rowHeight - focusedLabelBottom)
        }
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

    @Test fun viewAllTilesAlignWithTheirNeighboringArtworkAtTvDensities() {
        val videoWithSubtitle = recording.copy(detail = "Duration")
        val portrait = recording.copy(width = 146f, artworkRole = ArtworkRole.Poster)
        for (density in listOf(1f, 1.5f, 2f)) {
            fun scaled(dp: Float) = (dp * density).roundToInt()
            val fallback = scaled(120f)
            for (neighbor in listOf(recording, videoWithSubtitle, album, portrait)) {
                val category = if (neighbor == album) HomeLibraryCategory.Albums else HomeLibraryCategory.Movies
                val action = category.viewAllCard("Show all", neighbor)
                val media = neighbor.shelfSize(fallback, ::scaled)
                val tile = action.shelfSize(fallback, ::scaled)
                val row = cinemaShelfRowHeight(listOf(action, neighbor, portrait), fallback, ::scaled)
                assertEquals(media.width, tile.width)
                assertEquals(media.artwork, tile.height)
                assertEquals(row - media.rowHeight, row - tile.rowHeight)
                assertEquals(media.bottomMargin + media.height - media.artwork, tile.bottomMargin)
            }
        }
    }

    private fun px(dp: Float) = dp.roundToInt()
}
