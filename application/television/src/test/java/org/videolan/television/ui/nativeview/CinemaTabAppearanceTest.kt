package org.videolan.television.ui.nativeview

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CinemaTabAppearanceTest {
    private val primary = CinemaTabLevel.Primary
    private val secondary = CinemaTabLevel.Secondary

    @Test
    fun primaryFocusUsesWhitePillWithDarkTextAndNoUnderline() {
        val focused = CinemaTabAppearance(0xFF080A0F.toInt(), surface = CinemaTabSurface.FocusedPill)
        assertEquals(focused, primary.appearance(selected = true, focused = true))
        assertEquals(focused, primary.appearance(selected = false, focused = true))
    }

    @Test
    fun primarySelectionKeepsGlassAndAnInternalIcyBlueUnderline() {
        assertEquals(
            CinemaTabAppearance(0xFFF5F7FA.toInt(), 0xFF7EB6FF.toInt(), CinemaTabSurface.SelectedPill),
            primary.appearance(selected = true, focused = false),
        )
        assertEquals(CinemaTabAppearance(0xFFA4B0C2.toInt()), primary.appearance(selected = false, focused = false))
        assertTrue(primary.indicatorBottomInsetDp > 0f)
        assertTrue(primary.indicatorSideInsetFraction > 0f)
    }

    @Test
    fun unfocusedSecondaryTabsHaveNoSurfaceAndOnlySelectionPressesTheTrack() {
        assertEquals(CinemaTabAppearance(0xFF6C778A.toInt()), secondary.appearance(selected = false, focused = false))
        assertEquals(
            CinemaTabAppearance(0xFFF5F7FA.toInt(), 0xFF7EB6FF.toInt()), secondary.appearance(selected = true, focused = false),
        )
        assertEquals(2.5f, secondary.indicatorThicknessDp, 0f)
        assertEquals(0f, secondary.indicatorBottomInsetDp, 0f)
    }

    @Test
    fun secondaryFocusReplacesAnyUnderlineWithTranslucentIceAndWhiteText() {
        val focused = CinemaTabAppearance(0xFFFFFFFF.toInt(), surface = CinemaTabSurface.FocusedHighlight)
        assertEquals(focused, secondary.appearance(selected = false, focused = true))
        assertEquals(focused, secondary.appearance(selected = true, focused = true))
        assertEquals(0x267EB6FF, CinemaTabHeaderStyle.FocusFill)
        assertEquals(2, CinemaTabHeaderStyle.FocusStrokeDp)
    }

    @Test
    fun textAndSpacingHaveDistinctLevels() {
        assertEquals(16f, primary.textSizeSp, 0f)
        assertEquals(14f, secondary.textSizeSp, 0f)
        assertEquals(13f, CinemaTabHeaderStyle.ActionTextSizeSp, 0f)
        assertEquals(16, primary.paddingDp)
        assertEquals(8, primary.spacingDp)
        assertEquals(24, secondary.paddingDp * 2 + secondary.spacingDp)
        assertEquals(34, CinemaTabHeaderStyle.ActionHeightDp)
    }

    @Test
    fun theMainHeaderUsesBrandAndToolsWhileSecondaryTracksKeepTheirFilters() {
        val main = nativeSource("TvMainView.kt")
        assertFalse("CinemaTabRail(" in main)
        assertTrue("setImageResource(R.drawable.cinevault_mark)" in main)
        assertTrue("toolbarIcon(R.drawable.ic_search" in main)
        assertTrue("toolbarIcon(R.drawable.ic_settings" in main)
        assertTrue("TextClock(context)" in main)
        assertTrue("surfaces.whiteCircle()" in main)
        assertTrue("surfaces.ghostCircle(InfuseTokens.TOOL_SURFACE)" in main)

        val filters = nativeSource("FilterPaneView.kt")
        assertTrue("CinemaTabLevel.Secondary" in filters)
        assertTrue("addView(header, LinearLayout.LayoutParams(MATCH_PARENT" in filters)
        assertTrue("marginStart = context.dp(contentInsetDp)" in filters)
        assertTrue("marginEnd = context.dp(contentInsetDp)" in filters)
        val audio = nativeSource("AudioCategoryPage.kt")
        assertTrue("CinemaTabLevel.Secondary" in audio)
        assertTrue("CinemaTabHeader(activity, tabs, showTrack = false), LinearLayout.LayoutParams(MATCH_PARENT" in audio)

        val media = nativeSource("MediaPanes.kt")
        assertTrue("CinemaCatalogTopInsetDp, infuse = true" in media)
        assertTrue("sort.styleInfuseControl()" in media)
        val tabs = nativeSource("CinemaTabs.kt")
        assertTrue("styleInfuseControl(normalColor = Color.TRANSPARENT" in tabs)
        assertTrue("InfuseTokens.INK_DARK, InfuseTokens.TEXT_PRIMARY, InfuseTokens.TEXT_SECONDARY" in tabs)

        assertEquals(1f, CinemaTabHeaderStyle.TrackThicknessDp, 0f)
        assertEquals(0x17FFFFFF, CinemaTabHeaderStyle.TrackColor)
        assertTrue("canvas.drawRect(0f, height - thickness, width.toFloat(), height.toFloat(), track)" in nativeSource("CinemaTabHeader.kt"))
    }
}
