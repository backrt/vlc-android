package org.videolan.television.ui.compose.composable.lists

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.videolan.vlc.gui.view.TvEdgeDirection.Down
import org.videolan.vlc.gui.view.TvEdgeDirection.Left
import org.videolan.vlc.gui.view.TvEdgeDirection.Right
import org.videolan.vlc.gui.view.TvEdgeDirection.Up

class CinemaEdgeGeometryTest {
    @Test
    fun shelfBlocksItsEndsAndLetsTheParentHandleVerticalMovement() {
        assertEquals(CinemaGridEdge.Start, cinemaShelfEdge(0, 3, Left, rtl = false))
        assertEquals(CinemaGridEdge.End, cinemaShelfEdge(2, 3, Right, rtl = false))
        assertNull(cinemaShelfEdge(0, 3, Right, rtl = false))
        assertNull(cinemaShelfEdge(2, 3, Left, rtl = false))
        assertNull(cinemaShelfEdge(0, 3, Up, rtl = false))
        assertNull(cinemaShelfEdge(2, 3, Down, rtl = false))
    }

    @Test
    fun singleCardAndRtlShelvesResolvePhysicalDirections() {
        assertEquals(CinemaGridEdge.Start, cinemaShelfEdge(0, 1, Left, rtl = false))
        assertEquals(CinemaGridEdge.End, cinemaShelfEdge(0, 1, Right, rtl = false))
        assertEquals(CinemaGridEdge.Start, cinemaShelfEdge(0, 3, Right, rtl = true))
        assertEquals(CinemaGridEdge.End, cinemaShelfEdge(2, 3, Left, rtl = true))
    }

    @Test
    fun gridUsesTheEdgesOfEachRowIncludingAnIncompleteLastRow() {
        val positions = 0 until 8
        assertEquals(listOf(0, 3, 6), positions.filter { cinemaGridEdge(it, 8, 3, Left, false) == CinemaGridEdge.Start })
        assertEquals(listOf(2, 5, 7), positions.filter { cinemaGridEdge(it, 8, 3, Right, false) == CinemaGridEdge.End })
        assertEquals(CinemaGridEdge.End, cinemaGridEdge(6, 7, 3, Right, false))
    }

    @Test
    fun gridUsesFirstAndLastRowsForVerticalBoundaries() {
        val positions = 0 until 8
        assertEquals(listOf(0, 1, 2), positions.filter { cinemaGridEdge(it, 8, 3, Up, false) == CinemaGridEdge.Top })
        assertEquals(listOf(6, 7), positions.filter { cinemaGridEdge(it, 8, 3, Down, false) == CinemaGridEdge.Bottom })
        assertEquals(CinemaGridEdge.Top, cinemaGridEdge(0, 1, 1, Up, false))
        assertEquals(CinemaGridEdge.Bottom, cinemaGridEdge(0, 1, 1, Down, false))
    }

    @Test
    fun edgeBumpsOnlyWhenTheCrossRegionHandoffIsUnavailable() {
        for (edge in CinemaGridEdge.entries) {
            assertEquals(CinemaEdgeNavigation.Bump, cinemaEdgeNavigation(edge, crossRegion = false))
            assertEquals(CinemaEdgeNavigation.CrossRegion, cinemaEdgeNavigation(edge, crossRegion = true))
        }
        assertEquals(CinemaEdgeNavigation.WithinRegion, cinemaEdgeNavigation(null, crossRegion = false))
        assertEquals(CinemaEdgeNavigation.WithinRegion, cinemaEdgeNavigation(null, crossRegion = true))
    }

    @Test
    fun ignoresEmptyAdaptersInvalidSelectionsAndUnconfiguredColumns() {
        assertNull(cinemaShelfEdge(-1, 0, Right, false))
        assertNull(cinemaGridEdge(-1, 8, 3, Left, false))
        assertNull(cinemaGridEdge(8, 8, 3, Right, false))
        assertNull(cinemaGridEdge(0, 1, 0, Down, false))
    }
}
