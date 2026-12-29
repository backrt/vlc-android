package org.videolan.television.ui.nativeview

import android.view.View
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.videolan.television.ui.TvRoute
import org.videolan.television.ui.TvSection
import org.videolan.vlc.gui.tv.infuse.InfuseTokens.TilePreset
import org.videolan.vlc.gui.view.TvEdgeDirection

class HomeGridTest {
    @Test fun upNextKeepsResumeItemsFirstAndFillsFromRecentWithoutDuplicates() {
        val merged = mergeUpNext(listOf("b", "b", "a"), listOf("d", "a", "c", "b", "e"), 4) { it }
        assertEquals(listOf("b", "a", "d", "c"), merged)
        assertEquals(listOf("recent"), mergeUpNext(emptyList(), listOf("recent"), 4) { it })
        assertEquals(listOf("b"), mergeUpNext(listOf("b"), listOf("a"), 1) { it })
    }

    @Test fun homeRowsIncludeUpNextAndFavoritesWhileAllLibraryBeginsWithMedia() {
        val upNext = shelf(HomeUpNext)
        val favorites = shelf(HomeFavorites)
        val library = listOf(shelf(HomeRecent), shelf("video"), shelf("music"))
        assertEquals(listOf(HomeUpNext, HomeFavorites, HomeRecent, "video", "music"),
            TvRoute.Home.homeShelves(upNext, favorites, library).map(HomeShelf::key))
        assertEquals(listOf(HomeRecent, "video", "music"),
            TvRoute.AllLibrary.homeShelves(upNext, favorites, library).map(HomeShelf::key))
    }

    @Test fun favoritesOwnTheFiveColoredSectionsAndFirstEmptyLibraryFocus() {
        assertEquals(listOf(TvSection.ALL_LIBRARY, TvSection.MOVIES, TvSection.SOURCES, TvSection.MUSIC, TvSection.STREAM),
            homeFavoriteTiles.map { it.section })
        assertEquals(listOf(TilePreset.LIBRARY, TilePreset.MOVIES, TilePreset.FILES, TilePreset.MUSIC, TilePreset.STREAM),
            homeFavoriteTiles.map { it.preset })
        assertTrue(homeFavoriteTiles.all { it.icon != 0 && it.title != 0 })
        val favorites = shelf(HomeFavorites).copy(hint = "Open Files & NAS")
        val rows = TvRoute.Home.homeShelves(null, favorites, emptyList())
        assertEquals(HomeFavorites, rows.single().key)
        assertEquals("Open Files & NAS", rows.single().hint)
    }

    @Test fun populatedHomeKeepsStableShelfKeysWhenUpNextAppears() {
        val favorites = shelf(HomeFavorites)
        val full = TvRoute.Home.homeShelves(shelf(HomeUpNext), favorites, listOf(shelf(HomeRecent), shelf("video"), shelf("music")))
        assertEquals(listOf(HomeUpNext, HomeFavorites, HomeRecent, "video", "music"), full.map(HomeShelf::key))
        assertTrue(HomeGridDiff.areItemsTheSame(favorites, full[1]))
        assertFalse(HomeGridDiff.areItemsTheSame(favorites, full[0]))
    }

    @Test fun coldStartRealignsToTheNewFirstCardOnlyBeforeDirectionInput() {
        val topRow = mockk<View> {
            every { top } returns 8
            every { bottom } returns 494
        }
        val target = homeColdStartFocusTarget(HomeFavorites, HomeUpNext, hasUserNavigated = false)
        assertEquals(HomeFocusTarget(HomeUpNext, firstCard = true, coldStart = true), target)
        assertTrue(homeRowNeedsAlignment(topRow, viewportHeight = 896, coldStart = requireNotNull(target).coldStart))
        assertFalse(homeRowNeedsAlignment(topRow, viewportHeight = 896, coldStart = false))
        assertNull(homeColdStartFocusTarget(HomeFavorites, HomeUpNext, hasUserNavigated = true))
        assertNull(homeColdStartFocusTarget(HomeUpNext, HomeUpNext, hasUserNavigated = false))
        assertNull(homeColdStartFocusTarget(null, HomeFavorites, hasUserNavigated = false))
    }

    @Test fun headerFollowsTheFocusedCardAndFallsBackWhenThatCardDisappears() {
        val first = HomeFocusInfo("Resume", 2025, 22_000L, listOf("1080P", "H.264"))
        val second = HomeFocusInfo("Recent", 2024, null, listOf("4K"))
        val row = shelf(HomeUpNext, "a", "b").copy(headers = mapOf("a" to first, "b" to second))
        assertEquals(first, row.headerFor(""))
        assertEquals(second, row.headerFor("b"))
        assertEquals(first, row.headerFor("removed"))
        assertFalse(HomeGridDiff.areContentsTheSame(row, row.copy(headers = mapOf("a" to first))))
        assertNull(shelf(HomeFavorites).headerFor("a"))
    }

    @Test fun firstRowHandoffAndVerticalNeighboursDoNotWrap() {
        assertNull(homeAdjacentPosition(0, 3, TvEdgeDirection.Up))
        assertEquals(1, homeAdjacentPosition(0, 3, TvEdgeDirection.Down))
        assertEquals(0, homeAdjacentPosition(1, 3, TvEdgeDirection.Up))
        assertNull(homeAdjacentPosition(2, 3, TvEdgeDirection.Down))
        assertNull(homeAdjacentPosition(1, 3, TvEdgeDirection.Right))
    }

    @Test fun focusDownFromFavoritesEntersTheFirstRecentCard() {
        val rows = listOf(HomeUpNext, HomeFavorites, HomeRecent, "videos", "albums")
        assertEquals(HomeFocusTarget(HomeRecent, firstCard = true), homeVerticalFocusTarget(rows, 1, View.FOCUS_DOWN))
        assertEquals(HomeFocusTarget("videos", firstCard = true),
            homeVerticalFocusTarget(rows - HomeRecent, 1, View.FOCUS_DOWN))
        rows.zipWithNext().forEachIndexed { index, (above, below) ->
            assertEquals(below, homeVerticalFocusTarget(rows, index, View.FOCUS_DOWN)?.row)
            assertEquals(above, homeVerticalFocusTarget(rows, index + 1, View.FOCUS_UP)?.row)
        }
        assertNull(homeVerticalFocusTarget(rows, 0, View.FOCUS_UP))
        assertNull(homeVerticalFocusTarget(rows, rows.lastIndex, View.FOCUS_DOWN))
    }

    @Test fun downAlignsAnAttachedRecentRowClippedAtTheViewportBottom() {
        val recent = mockk<View> {
            every { top } returns 647
            every { bottom } returns 946
        }
        val rows = listOf(HomeUpNext, HomeFavorites, HomeRecent)
        val target = requireNotNull(homeVerticalFocusTarget(rows, 1, View.FOCUS_DOWN))
        assertEquals(HomeRecent, target.row)
        assertTrue(target.firstCard)
        assertTrue(homeRowNeedsAlignment(recent, viewportHeight = 896, coldStart = target.coldStart))
    }

    private fun shelf(key: String, vararg cards: String) = HomeShelf(CinemaNativeShelf(
        key, key, cards.ifEmpty { arrayOf(key) }.map { CinemaShelfCard(it, it, 177f, 0) }, 99f,
    ) {})
}
