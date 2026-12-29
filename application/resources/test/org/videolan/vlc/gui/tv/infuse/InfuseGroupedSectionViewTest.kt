package org.videolan.vlc.gui.tv.infuse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class InfuseGroupedSectionViewTest {
    @Test
    fun hidesOnlyTheDividersAdjacentToTheFocusedRow() {
        fun dividers(focused: Int) = (1..4).map {
            showInfuseDivider(hasPrevious = true, previousFocused = it - 1 == focused, nextFocused = it == focused)
        }
        assertEquals(listOf(true, true, true, true), dividers(-1))
        assertEquals(listOf(true, false, false, true), dividers(2))
        assertEquals(listOf(false, true, true, true), dividers(0))
        assertEquals(listOf(true, true, true, false), dividers(4))
    }

    @Test
    fun hasNoDividerBeforeTheFirstVisibleRow() {
        assertFalse(showInfuseDivider(false, false, false))
        assertFalse(showInfuseDivider(false, false, true))
    }
}
