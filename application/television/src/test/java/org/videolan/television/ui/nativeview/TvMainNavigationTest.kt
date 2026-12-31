package org.videolan.television.ui.nativeview

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.videolan.television.R
import org.videolan.television.ui.AudioDestination
import org.videolan.television.ui.MainDestination
import org.videolan.television.ui.TvRoute
import org.videolan.television.ui.TvSection
import org.videolan.television.ui.initialTvRoute
import org.videolan.television.ui.tvIntentRoute
import org.videolan.vlc.R as VlcR

class TvMainNavigationTest {
    @Test
    fun emptyLaunchStartsAtHomeAndExplicitRoutesAndActivityRecreationStillWork() {
        val cold = initialTvRoute(restoredKey = null, requestedRoute = tvIntentRoute(null, 0))
        assertEquals(TvRoute.Home, cold)
        assertFalse(cold.showsHomeButton)
        assertEquals(TvRoute.Home, initialTvRoute("unknown", null))
        assertEquals(TvRoute.Video, initialTvRoute(null, TvRoute.Video))
        assertEquals(TvRoute.AllLibrary, initialTvRoute("all_library", null))
    }

    @Test
    fun theBrandStartsAtTheShelfInsetAndOnlyTheBackButtonAddsASectionGap() {
        val main = nativeSource("TvMainView.kt")
        assertTrue("heading.bind(route)" in main)
        assertTrue("setPaddingRelative(context.dp(InfuseTokens.SCREEN_MARGIN_H)" in main)
        assertTrue("addView(homeButton, LinearLayout.LayoutParams(WRAP_CONTENT, actionSize).apply { marginEnd = gap })" in main)
        assertTrue("addView(heading, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))" in main)
        assertTrue("R.string.tv_section_back_home" in main)
        assertTrue("addView(search," in main && "addView(settingsArea," in main && "addView(clock," in main)
    }

    @Test
    fun allLibraryShelvesOpenTheirExistingPagedCategoriesWithMatchingIcons() {
        val categories = mapOf(
            "video" to (MainDestination.Video() to R.drawable.ic_infuse_tile_movies),
            "music" to (MainDestination.Audio(AudioDestination.Albums) to R.drawable.ic_infuse_tile_music),
            "artists" to (MainDestination.Audio(AudioDestination.Artists) to R.drawable.ic_infuse_tile_music),
            "songs" to (MainDestination.Audio(AudioDestination.Tracks) to R.drawable.ic_infuse_tile_music),
        )
        categories.forEach { (key, expected) ->
            assertNull(TvRoute.Home.homeLibraryCategory(key))
            val category = TvRoute.AllLibrary.homeLibraryCategory(key)!!
            assertEquals(expected.first, category.destination)
            assertEquals(expected.second, category.icon)
        }
        assertNull(TvRoute.AllLibrary.homeLibraryCategory(HomeRecent))
    }

    @Test
    fun libraryShortcutBackHandlesOnlyOneReleaseAndReturnsToHome() {
        var route = initialTvRoute(null, null)
        val shortcut = homeFavoriteTiles.single { it.section == TvSection.ALL_LIBRARY }
        assertFalse(route.showsHomeButton)
        route = shortcut.section.route
        assertTrue(route.showsHomeButton)
        assertTrue(route.homeLibraryCategory("video") != null)

        val key = TvMainBackKey()
        key.down(route, repeatCount = 0)
        key.down(route, repeatCount = 1)
        assertTrue(key.shouldHandleUp(route, cancelled = false))
        assertTrue(route.handleSectionBack(paneHandledBack = false, libraryCategory = null) { route = it })
        assertEquals(TvRoute.Home, route)
        assertFalse(route.showsHomeButton)
        assertNull(route.homeLibraryCategory("video"))
        assertFalse(key.shouldHandleUp(route, cancelled = false))
        key.down(route, repeatCount = 0)
        key.cancel()
        assertFalse(key.shouldHandleUp(route, cancelled = false))
    }

    @Test
    fun libraryBackHandlesCancellationAndDoesNotReplayAfterAnotherRouteOpens() {
        val key = TvMainBackKey()
        key.down(TvRoute.AllLibrary, repeatCount = 0)
        assertFalse(key.shouldHandleUp(TvRoute.AllLibrary, cancelled = true))
        key.down(TvRoute.AllLibrary, repeatCount = 0)
        assertFalse(key.shouldHandleUp(TvRoute.Home, cancelled = false))
    }

    @Test
    fun allFiveSectionsAndLegacyShortcutsReturnToHome() {
        val routes = listOf(TvRoute.AllLibrary, TvRoute.Video, TvRoute.Audio, TvRoute.Browse, TvRoute.Streams)
        assertEquals(routes, TvSection.entries.map(TvSection::route))
        for (route in routes + listOf(TvRoute.Playlists, TvRoute.More)) {
            var target: TvRoute? = null
            assertTrue(route.handleSectionBack(paneHandledBack = false, libraryCategory = null) { target = it })
            assertEquals(TvRoute.Home, target)
            assertTrue(route.handleSectionBack(paneHandledBack = true, libraryCategory = null) {
                error("The current pane already handled Back")
            })
        }
        assertFalse(TvRoute.Home.handleSectionBack(paneHandledBack = false, libraryCategory = null) {
            error("Home has no parent section")
        })
        var target: TvRoute? = null
        assertTrue(TvRoute.Video.handleSectionBack(paneHandledBack = false, libraryCategory = TvRoute.Video) { target = it })
        assertEquals(TvRoute.AllLibrary, target)
    }

    @Test
    fun externalIntentsHonorExplicitSectionsAndLegacyTargetIds() {
        TvSection.entries.forEach { assertEquals(it.route, tvIntentRoute(it.name, VlcR.id.nav_audio)) }
        assertEquals(TvRoute.AllLibrary, tvIntentRoute("all_library", 0))
        assertEquals(TvRoute.Video, tvIntentRoute(null, VlcR.id.nav_video))
        assertEquals(TvRoute.Audio, tvIntentRoute(null, VlcR.id.nav_audio))
        assertEquals(TvRoute.Browse, tvIntentRoute(null, VlcR.id.nav_directories))
        assertEquals(TvRoute.Playlists, tvIntentRoute(null, VlcR.id.nav_playlists))
        assertEquals(TvRoute.More, tvIntentRoute(null, VlcR.id.nav_more))
        assertNull(tvIntentRoute("unknown", 0))
        assertNull(tvIntentRoute(null, 0))
    }

    @Test
    fun homeRestorationPrefersTheShortcutThenPaneMemory() {
        fun visited(shortcut: Boolean): List<String> {
            val calls = mutableListOf<String>()
            assertTrue(restoreTvHomeFocus(
                {
                    calls.add("shortcut")
                    shortcut
                },
                {
                    calls.add("pane")
                    true
                },
            ))
            return calls
        }
        assertEquals(listOf("shortcut"), visited(shortcut = true))
        assertEquals(listOf("shortcut", "pane"), visited(shortcut = false))
    }

    @Test
    fun homePagesShareTheModelAndStopRowsWhenLeavingOrPausing() {
        val main = nativeSource("TvMainView.kt")
        val home = nativeSource("HomePaneView.kt")
        assertTrue("provider[HomeViewModel::class.java]" in main)
        assertTrue(main.indexOf("old?.leave()") < main.indexOf("(next as? HomePaneView)?.enter()"))
        assertTrue("if (!active || rowsJob != null" in home)
        assertTrue("combine(model.libraryState, showcase, model.metadataVersion" in home)
        assertTrue("stopRows()" in home.substringAfter("override fun onPause").substringBefore("override fun focusEntry"))
        assertTrue("stopRows()" in home.substringAfter("override fun leave").substringBefore("override fun release"))
    }

    @Test
    fun theToolbarConnectsHomeContentInBothDirections() {
        val main = nativeSource("TvMainView.kt")
        val home = nativeSource("HomeGridView.kt")
        assertTrue("handleCinemaEdge(CinemaGridEdge.Top, direction, onTop)" in home)
        assertTrue("val up = ::focusToolbar" in main)
        assertTrue("preferredTool.requestCinemaNativeFocus()" in main)
        assertTrue("TvEdgeDirection.Down ->" in main && "active?.focusEntry() == true" in main)
        assertTrue("homeButton.visibility = if (home) GONE else VISIBLE" in main)
    }
}
