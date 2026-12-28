package org.videolan.television.ui.nativeview

import android.graphics.Bitmap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import io.mockk.mockk
import org.videolan.vlc.gui.view.TvEdgeDirection

class HomeGridTest {
    private val empty = HomeHeroHeader(
        HomeHeroCopy("Welcome", "Library", emptyList(), "Choose a source", 1, HomeHeroActions.Empty),
        artwork = null,
    )
    private val resume = empty.copy(copy = HomeHeroCopy(
        "Film", "12 min left", listOf("4K", "1:40:00"), "", 2, HomeHeroActions.WithDetails,
    ))

    @Test fun headerStaysAtPositionZeroWhenTheFirstMediaShelfArrives() {
        val sources = shelf("sources")
        val initial = homeGridItems(empty, listOf(sources))
        val refreshed = homeGridItems(resume, listOf(shelf("continue"), shelf("video"), shelf("music"), sources))

        assertTrue(HomeGridDiff.areItemsTheSame(initial[HomeHeroPosition], refreshed[HomeHeroPosition]))
        assertFalse(HomeGridDiff.areItemsTheSame(refreshed[HomeHeroPosition], refreshed[1]))
        assertTrue(HomeGridDiff.areItemsTheSame(initial[1], refreshed.last()))
        assertEquals(listOf("continue", "video", "music", "sources"), refreshed.drop(1).map { (it as HomeGridItem.Shelf).row.key })
    }

    @Test fun artworkAndCopyRefreshCarryIndependentPayloadsForTheSameHeader() {
        val first = HomeGridItem.Hero(empty)
        val copy = HomeGridItem.Hero(resume)
        val art = HomeGridItem.Hero(resume.copy(artwork = mockk<Bitmap>()))
        assertTrue(HomeGridDiff.areItemsTheSame(first, art))
        assertFalse(HomeGridDiff.areContentsTheSame(first, art))
        assertTrue(HomeGridDiff.areContentsTheSame(art, art.copy()))
        assertEquals(HomeHeroPayload(true, false), HomeGridDiff.getChangePayload(first, copy))
        assertEquals(HomeHeroPayload(false, true), HomeGridDiff.getChangePayload(copy, art))
        assertEquals(HomeHeroPayload(true, true), HomeGridDiff.getChangePayload(art, first))
    }

    @Test fun detailsAndAddUseTheSameFirstRowAsPlayEvenWithOnlyOneCard() {
        val first = shelf("continue")
        val rows = homeGridItems(resume, listOf(first, shelf("video"), shelf("music")))
        val down = TvEdgeDirection.Down
        val up = TvEdgeDirection.Up

        assertEquals(listOf(HomeHeroAction.Primary, HomeHeroAction.Info, HomeHeroAction.Add), resume.copy.actions.visible)
        assertEquals(HomeGridItem.Shelf(first), rows[requireNotNull(homeAdjacentPosition(HomeHeroPosition, rows.size, down))])
        assertEquals("continue-0", first.cards.single().key)
        assertEquals(2, homeAdjacentPosition(1, rows.size, down))
        assertEquals(3, homeAdjacentPosition(2, rows.size, down))
        assertEquals(HomeHeroPosition, homeAdjacentPosition(1, rows.size, up))
        assertNull(homeAdjacentPosition(HomeHeroPosition, rows.size, up))
        assertNull(homeAdjacentPosition(rows.lastIndex, rows.size, down))
    }

    @Test fun anEmptyShelfCannotBecomeTheFirstFocusTarget() {
        val sources = shelf("sources")
        val rows = homeGridItems(empty, listOf(shelf("continue").copy(cards = emptyList()), sources))
        assertEquals(HomeGridItem.Shelf(sources), rows[1])
    }

    @Test fun horizontalNavigationStopsAtVisibleEdgesAndFollowsLayoutDirection() {
        val actions = HomeHeroActions.WithDetails
        val left = TvEdgeDirection.Left
        val right = TvEdgeDirection.Right
        assertNull(actions.neighbor(HomeHeroAction.Primary, left, rtl = false))
        assertEquals(HomeHeroAction.Info, actions.neighbor(HomeHeroAction.Primary, right, rtl = false))
        assertEquals(HomeHeroAction.Add, actions.neighbor(HomeHeroAction.Info, right, rtl = false))
        assertNull(actions.neighbor(HomeHeroAction.Add, right, rtl = false))
        assertEquals(HomeHeroAction.Info, actions.neighbor(HomeHeroAction.Primary, left, rtl = true))
        assertNull(actions.neighbor(HomeHeroAction.Add, left, rtl = true))
        assertEquals(HomeHeroAction.Stream, HomeHeroActions.Empty.neighbor(HomeHeroAction.Primary, right, rtl = false))
        assertNull(HomeHeroActions.Empty.neighbor(HomeHeroAction.Stream, right, rtl = false))
    }

    @Test fun disappearingActionFallsBackToPrimaryWhileVisibleActionKeepsFocus() {
        assertEquals(HomeHeroAction.Primary, HomeHeroActions.Playable.retainedFocus(HomeHeroAction.Info))
        assertEquals(HomeHeroAction.Add, HomeHeroActions.Playable.retainedFocus(HomeHeroAction.Add))
        assertEquals(HomeHeroAction.Primary, HomeHeroActions.Empty.retainedFocus(HomeHeroAction.Add))
        assertEquals(HomeHeroAction.Primary, HomeHeroActions.WithDetails.retainedFocus(HomeHeroAction.Stream))
    }

    private fun shelf(key: String) =
        CinemaNativeShelf(key, key, listOf(CinemaShelfCard("$key-0", key, 177f, 0)), 99f) {}
}
