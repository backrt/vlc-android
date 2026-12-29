package org.videolan.television.ui.nativeview

import android.content.Context
import android.util.DisplayMetrics
import androidx.leanback.widget.BaseGridView
import androidx.leanback.widget.VerticalGridView
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CinemaVerticalAlignmentTest {
    @Test
    fun verticalGridCentersItsItemsAndKeepsBothPaddedEdges() {
        val context = mockk<Context>(relaxed = true)
        val metrics = mockk<DisplayMetrics>().apply { density = 2f }
        every { context.resources.displayMetrics } returns metrics
        val grid = mockk<VerticalGridView>(relaxed = true)
        every { grid.context } returns context
        every { grid.paddingStart } returns 12
        every { grid.paddingTop } returns 16
        every { grid.paddingEnd } returns 14

        grid.configureCinemaVerticalAlignment()

        verify(exactly = 1) {
            grid.windowAlignment = BaseGridView.WINDOW_ALIGN_BOTH_EDGE
            grid.windowAlignmentOffset = 0
            grid.windowAlignmentOffsetPercent = 50f
            grid.itemAlignmentOffset = 0
            grid.itemAlignmentOffsetPercent = 50f
            grid.isItemAlignmentOffsetWithPadding = false
            grid.setWindowAlignmentPreferKeyLineOverLowEdge(false)
            grid.setWindowAlignmentPreferKeyLineOverHighEdge(false)
            grid.focusScrollStrategy = BaseGridView.FOCUS_SCROLL_ALIGNED
            grid.clipToPadding = false
            grid.clipChildren = false
            grid.setPaddingRelative(12, 16, 14, 72)
        }
    }

    @Test
    fun homeShelvesCatalogAndOtherVerticalGridsUseTheSharedAlignment() {
        val home = nativeSource("HomeGridView.kt")
        val grids = nativeSource("LeanbackVerticalGrid.kt")
        val shelves = nativeSource("LeanbackVerticalShelves.kt")
        val rows = nativeSource("CinemaNativeRows.kt")
        val posterDialog = nativeSource("TvPosterMatchDialog.kt")
        val playerOptions = nativeSource("../player/TvPlayerOptionsLayout.kt")

        assertTrue("configureCinemaVerticalAlignment()" in home)
        assertTrue("configureCinemaVerticalAlignment()" in grids.substringAfter("abstract class CinemaVerticalView"))
        assertTrue("CinemaCatalogGridView(context: Context) : CinemaVerticalView" in grids)
        assertTrue("CinemaShelvesView(context: Context) : CinemaVerticalView" in shelves)
        assertTrue(") : CinemaVerticalView<CinemaNativeRow>" in rows.substringAfter("class CinemaNativeRowsView"))
        assertTrue(": CinemaVerticalView<PosterCandidate>" in posterDialog)
        assertTrue("configureCinemaVerticalAlignment()" in playerOptions)
        for (source in listOf(home, grids, shelves, rows, posterDialog, playerOptions)) {
            assertFalse("WINDOW_ALIGN_LOW_EDGE" in source)
            assertFalse("scrollToPositionWithOffset" in source)
            assertFalse("alignToTop" in source)
        }
    }
}
