package androidx.leanback.widget

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.videolan.television.ui.nativeview.configureCinemaHorizontalAlignment
import org.videolan.television.ui.nativeview.nativeSource

class CinemaHorizontalAlignmentTest {
    private val grid = mockk<HorizontalGridView>(relaxed = true)
    private val axis = WindowAlignment.Axis("horizontal")

    init {
        every { grid.windowAlignment = any() } answers { axis.windowAlignment = firstArg() }
        every { grid.windowAlignmentOffset = any() } answers { axis.windowAlignmentOffset = firstArg() }
        every { grid.windowAlignmentOffsetPercent = any() } answers { axis.windowAlignmentOffsetPercent = firstArg() }
        every { grid.setWindowAlignmentPreferKeyLineOverLowEdge(any()) } answers {
            axis.setPreferKeylineOverLowEdge(firstArg())
        }
        every { grid.setWindowAlignmentPreferKeyLineOverHighEdge(any()) } answers {
            axis.setPreferKeylineOverHighEdge(firstArg())
        }
        grid.configureCinemaHorizontalAlignment()
        axis.setSize(800)
        axis.setPadding(34, 34)
    }

    @Test
    fun configuresBothEdgesAndCentersWindowAndItems() {
        assertEquals(BaseGridView.WINDOW_ALIGN_BOTH_EDGE, axis.windowAlignment)
        assertEquals(0, axis.windowAlignmentOffset)
        assertEquals(50f, axis.windowAlignmentOffsetPercent, 0f)
        assertFalse(axis.isPreferKeylineOverLowEdge)
        assertFalse(axis.isPreferKeylineOverHighEdge)
        verify(exactly = 1) {
            grid.itemAlignmentOffset = 0
            grid.itemAlignmentOffsetPercent = 50f
            grid.isItemAlignmentOffsetWithPadding = false
            grid.focusScrollStrategy = BaseGridView.FOCUS_SCROLL_ALIGNED
            grid.clipToPadding = false
            grid.clipChildren = false
        }
    }

    @Test
    fun longRowStopsAtThePaddedEdgesAndCentersTheMiddleCards() {
        val centers = layoutRow(listOf(246, 246, 214, 214, 214, 214))

        assertEquals(34, centers.first() - 123 - axis.getScroll(centers.first()))
        for (center in centers.subList(1, 4)) {
            assertEquals(400, center - axis.getScroll(center))
        }
        assertEquals(766, centers.last() + 107 - axis.getScroll(centers.last()))
    }

    @Test
    fun shortRowStaysAtTheStartWhenAnyCardIsFocused() {
        val centers = layoutRow(listOf(246, 214, 120))

        for (center in centers) {
            assertEquals(0, axis.getScroll(center))
        }
    }

    @Test
    fun bothHorizontalGridsUseTheSharedConfiguration() {
        for (source in listOf(nativeSource("LeanbackCinemaShelf.kt"), nativeSource("EqualizerPresetRail.kt"))) {
            assertTrue("configureCinemaHorizontalAlignment()" in source)
            assertFalse("windowAlignmentOffset" in source)
            assertFalse("scrollToPositionWithOffset" in source)
        }
    }

    private fun layoutRow(widths: List<Int>): List<Int> {
        val starts = widths.runningFold(34) { start, width -> start + width + 16 }.dropLast(1)
        val centers = starts.zip(widths) { start, width -> start + width / 2 }
        axis.updateMinMax(starts.first(), starts.last() + widths.last(), centers.first(), centers.last())
        return centers
    }
}
