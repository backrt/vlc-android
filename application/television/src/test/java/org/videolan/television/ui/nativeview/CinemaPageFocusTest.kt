package org.videolan.television.ui.nativeview

import android.view.View
import android.view.ViewGroup
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CinemaPageFocusTest {
    @Test
    fun isolatesHiddenPageFocusAndAccessibilityAndRestoresBothOnRevisit() {
        assertEquals(
            CinemaPageVisibility(View.GONE, ViewGroup.FOCUS_BLOCK_DESCENDANTS, View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS),
            cinemaPageVisibility(active = false),
        )
        assertEquals(
            CinemaPageVisibility(View.VISIBLE, ViewGroup.FOCUS_AFTER_DESCENDANTS, View.IMPORTANT_FOR_ACCESSIBILITY_AUTO),
            cinemaPageVisibility(active = true),
        )
    }

    @Test
    fun hidingACachedPageStopsScrollingAndCancelsFocusWithoutClearingItsAdapter() {
        val pane = nativeSource("CinemaPane.kt")
        assertTrue("if (!active) stopCinemaPageMotion()" in pane)
        assertTrue("if (this is RecyclerView) stopScroll()" in pane)
        assertTrue("if (this is CinemaVerticalView<*>) cancelFocusRequest()" in pane)
        assertFalse("adapter = null" in pane)
        assertTrue("active?.back()" in nativeSource("TvMainView.kt"))
    }
}

internal fun nativeSource(file: String) = generateSequence(File(".").canonicalFile) { it.parentFile }
    .map { it.resolve("application/television/src/main/java/org/videolan/television/ui/nativeview/$file") }
    .first(File::isFile).readText()
