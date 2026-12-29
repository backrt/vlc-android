package org.videolan.television.ui.nativeview

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.videolan.television.ui.TvRoute

class MainTabContentSpacingTest {
    @Test
    fun homeAndLibrarySectionsKeepTheContentBaseline() {
        val sections = listOf(TvRoute.AllLibrary, TvRoute.Video, TvRoute.Audio, TvRoute.Browse, TvRoute.Streams)
        assertEquals(24, TvRoute.Home.contentTopGapDp())
        assertEquals(34, MainTabContentGapDp)
        sections.forEach { assertEquals(it.name, MainTabContentGapDp, it.contentTopGapDp()) }
    }

    @Test
    fun thePageHostOwnsTheLeadingGapForEveryPrimaryPane() {
        val main = nativeSource("TvMainView.kt")
        assertTrue("topMargin = navTop + navHeight" in main)
        assertTrue("topMargin = context.dp(route.contentTopGapDp())" in main)

        val filterHeader = nativeSource("FilterPaneView.kt").substringAfter("addView(header,").substringBefore("addView(content,")
        assertFalse("topMargin" in filterHeader)
        val home = nativeSource("HomeGridView.kt")
        assertTrue(": VerticalGridView(context)" in home)
        assertTrue("InfuseTokens.SCREEN_MARGIN_H" in home)
        assertFalse("HomeHero" in home)
        assertTrue("setPaddingRelative(context.dp(35), 0," in main.substringAfter("private class EmbeddedStreamPane"))
    }
}
