package org.videolan.television.ui.compose.composable.lists

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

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
        assertEquals(CinemaGridEdge.Top, edge(2, 8, 3, KeyEvent.KEYCODE_DPAD_UP))
        assertNull(edge(3, 8, 3, KeyEvent.KEYCODE_DPAD_UP))
        assertNull(edge(5, 8, 3, KeyEvent.KEYCODE_DPAD_DOWN))
        assertEquals(CinemaGridEdge.Bottom, edge(6, 8, 3, KeyEvent.KEYCODE_DPAD_DOWN))
        assertEquals(CinemaGridEdge.Bottom, edge(7, 8, 3, KeyEvent.KEYCODE_DPAD_DOWN))
    }

    @Test
    fun delegatesRightOnlyAtAnActualTrailingColumnIncludingAPartialRow() {
        val right = KeyEvent.KEYCODE_DPAD_RIGHT
        assertNull(edge(1, 8, 3, right))
        assertEquals(CinemaGridEdge.End, edge(2, 8, 3, right))
        assertEquals(CinemaGridEdge.End, edge(7, 8, 3, right))
        assertEquals(CinemaGridEdge.End, edge(4, 8, 1, right))
        assertNull(edge(-1, 0, 1, right))
    }

    @Test
    fun respectsLayoutDirectionForSideHandoffs() {
        assertEquals(CinemaGridEdge.Start, edge(0, 6, 3, KeyEvent.KEYCODE_DPAD_RIGHT, rtl = true))
        assertEquals(CinemaGridEdge.End, edge(2, 6, 3, KeyEvent.KEYCODE_DPAD_LEFT, rtl = true))
    }

    @Test
    fun delayedEntryCanFallBackWhileItsOriginalControlStillOwnsFocus() {
        val tab = Any()
        assertTrue(stillOwnsCinemaRequest(tab, tab, insideGrid = false))
        assertTrue(stillOwnsCinemaRequest(tab, null, insideGrid = false))
        assertTrue(stillOwnsCinemaRequest(tab, Any(), insideGrid = true))
        assertFalse(stillOwnsCinemaRequest(tab, Any(), insideGrid = false))
    }

    private fun edge(position: Int, size: Int, columns: Int, key: Int, rtl: Boolean = false) =
        cinemaGridEdge(position, size, columns, key, rtl)
}
