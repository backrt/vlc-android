package org.videolan.television.ui.nativeview

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.videolan.vlc.gui.view.TvEdgeDirection

class CinemaVerticalFocusTest {
    @Test
    fun restoresStableKeyWhenItemsMoveOrTheColumnCountChanges() {
        val memory = CinemaGridMemory("movie-2", 1)
        val refreshed = listOf("movie-2", "movie-3", "movie-1")
        assertEquals(0, memory.resolve(refreshed.size, refreshed::get))
    }

    @Test
    fun clampsSavedIndexAfterTheSelectedItemIsRemoved() {
        val memory = CinemaGridMemory("removed", 6)
        val refreshed = listOf("movie-1", "movie-2")
        assertEquals(1, memory.resolve(refreshed.size, refreshed::get))
    }

    @Test
    fun keepsKeyMemoryThroughAnEmptyRefresh() {
        val memory = CinemaGridMemory("movie-2", 1)
        assertEquals(-1, memory.resolve(0) { error("Empty panes have no focusable item") })
        val refreshed = listOf("movie-1", "movie-3", "movie-2")
        assertEquals(2, memory.resolve(refreshed.size, refreshed::get))
    }

    @Test
    fun exitsToHeaderFromAnyFirstRowColumnAndNeverWrapsTheLastRow() {
        assertEquals(CinemaGridEdge.Top, edge(2, 8, 3, TvEdgeDirection.Up))
        assertNull(edge(3, 8, 3, TvEdgeDirection.Up))
        assertNull(edge(5, 8, 3, TvEdgeDirection.Down))
        assertEquals(CinemaGridEdge.Bottom, edge(6, 8, 3, TvEdgeDirection.Down))
        assertEquals(CinemaGridEdge.Bottom, edge(7, 8, 3, TvEdgeDirection.Down))
    }

    @Test
    fun delegatesRightOnlyAtAnActualTrailingColumnIncludingAPartialRow() {
        val right = TvEdgeDirection.Right
        assertNull(edge(1, 8, 3, right))
        assertEquals(CinemaGridEdge.End, edge(2, 8, 3, right))
        assertEquals(CinemaGridEdge.End, edge(7, 8, 3, right))
        assertEquals(CinemaGridEdge.End, edge(4, 8, 1, right))
        assertNull(edge(-1, 0, 1, right))
    }

    @Test
    fun respectsLayoutDirectionForSideHandoffs() {
        assertEquals(CinemaGridEdge.Start, edge(0, 6, 3, TvEdgeDirection.Right, rtl = true))
        assertEquals(CinemaGridEdge.End, edge(2, 6, 3, TvEdgeDirection.Left, rtl = true))
    }

    @Test
    fun delayedEntryRequiresTheSameOwnerAndAFocusedWindow() {
        val tab = Any()
        assertTrue(stillOwnsCinemaRequest(tab, tab, insideGrid = false))
        assertFalse(stillOwnsCinemaRequest(tab, null, insideGrid = false))
        assertTrue(stillOwnsCinemaRequest(null, null, insideGrid = false))
        assertTrue(stillOwnsCinemaRequest(tab, Any(), insideGrid = true))
        assertFalse(stillOwnsCinemaRequest(tab, Any(), insideGrid = false))
        assertFalse(stillOwnsCinemaRequest(tab, tab, insideGrid = true, windowFocused = false))
    }

    @Test
    fun delayedFirstItemEntryFollowsInsertionAndRemoval() {
        val beforePlayback = listOf(null, "video")
        val afterPlayback = listOf("continue", "video")
        val originalTarget = beforePlayback.indexOfFirst { it != null }
        val refreshedTarget = pendingCinemaVerticalPosition(true, originalTarget) { afterPlayback.indexOfFirst { it != null } }
        assertEquals("continue", afterPlayback[refreshedTarget])
        val afterRemoval = pendingCinemaVerticalPosition(true, refreshedTarget) { beforePlayback.indexOfFirst { it != null } }
        assertEquals("video", beforePlayback[afterRemoval])
        assertEquals(originalTarget, pendingCinemaVerticalPosition(false, originalTarget) { error("Keep the requested row") })
    }

    @Test
    fun topOfTheFirstShelfReturnsUpAndAFocusedBoundaryNeverWraps() {
        assertEquals(CinemaGridEdge.Top, cinemaGridEdge(0, 3, 1, TvEdgeDirection.Up, false))
        assertEquals(CinemaGridEdge.Bottom, cinemaGridEdge(2, 3, 1, TvEdgeDirection.Down, false))
    }

    private fun edge(position: Int, size: Int, columns: Int, direction: TvEdgeDirection, rtl: Boolean = false) =
        cinemaGridEdge(position, size, columns, direction, rtl)
}
