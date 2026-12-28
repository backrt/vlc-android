package org.videolan.television.ui.nativeview

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EqualizerNativeTest {
    @Test
    fun preampAndOneBandCanBeEditedIndependently() {
        val initial = EqualizerGains(0f, List(10) { 0f })
        val edited = initial.change(-1, -25f, snap = true).change(9, 4f, snap = false)

        assertEquals(-20f, edited.preamp, 0f)
        assertEquals(10, edited.bands.size)
        assertEquals(List(9) { 0f } + 4f, edited.bands)
    }

    @Test
    fun snappingFallsOffWithDistanceAndClampsAdjacentBands() {
        val initial = EqualizerGains(2f, listOf(0f, 19f, 0f, 2f, 0f))
        val edited = initial.change(2, 18f, snap = true)

        assertEquals(2f, edited.preamp, 0f)
        assertEquals(listOf(2f, 20f, 18f, 11f, 2f), edited.bands)
    }

    @Test
    fun deletingTheActiveCustomPresetSelectsAVisibleNeighbor() {
        val visible = listOf(4L, 7L, 9L)
        assertEquals(9L, equalizerSuccessor(visible, 7L))
        assertEquals(7L, equalizerSuccessor(visible, 9L))
        assertNull(equalizerSuccessor(listOf(7L), 7L))
    }
}
