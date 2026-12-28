package org.videolan.television.ui.nativeview

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.videolan.television.ui.TvRoute

class MainTabContentSpacingTest {
    @Test
    fun allFivePrimaryTabsStartAtTheSecondaryHeaderBaseline() {
        val tabs = listOf(TvRoute.Home, TvRoute.Video, TvRoute.Audio, TvRoute.Browse, TvRoute.Streams)
        assertEquals(tabs, TvRoute.topLevel)
        assertEquals(34, MainTabContentGapDp)
        tabs.forEach { assertEquals(it.name, MainTabContentGapDp, it.contentTopGapDp()) }
    }

    @Test
    fun thePageHostOwnsTheLeadingGapForEveryPrimaryPane() {
        val main = nativeSource("TvMainView.kt")
        assertTrue("topMargin = navTop + navHeight" in main)
        assertTrue("topMargin = context.dp(route.contentTopGapDp())" in main)

        val filterHeader = nativeSource("FilterPaneView.kt").substringAfter("addView(header,").substringBefore("addView(content,")
        assertFalse("topMargin" in filterHeader)
        assertFalse("setPadding" in nativeSource("HomeGridView.kt"))
        assertTrue("addView(controls, LayoutParams(0, WRAP_CONTENT, Gravity.TOP or Gravity.START))" in nativeSource("HomeHeroHeaderView.kt"))
        assertTrue("setPaddingRelative(context.dp(35), 0," in main.substringAfter("private class EmbeddedStreamPane"))
    }
}
