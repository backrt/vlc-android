package org.videolan.vlc.gui.video

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.videolan.vlc.gui.dialogs.chapterFocusIndex

class TvPlayerPanelsTest {
    private val module = generateSequence(File(".").canonicalFile) { it.parentFile }
        .flatMap { sequenceOf(it, it.resolve("application/vlc-android")) }
        .first { it.resolve("src/org/videolan/vlc/gui/video").isDirectory }
    private val gui = module.resolve("src/org/videolan/vlc/gui")

    @Test
    fun queueRoutesTvToTheFocusedRecyclerAndKeepsPlaylistActions() {
        val overlay = gui.resolve("video/VideoPlayerOverlayDelegate.kt").readText()
        val tvQueue = overlay.substringAfter("private fun showTvQueue()").substringBefore("internal fun closeTvQueue")
        assertTrue(tvQueue.contains("TvPlayerDrawer"))
        assertTrue(tvQueue.contains("service.currentMediaPosition"))
        assertTrue(tvQueue.contains("focusDrawerItem(position)"))
        assertFalse(tvQueue.contains("playlistSearchText"))
        val adapter = gui.resolve("audio/PlaylistAdapter.kt").readText()
        assertTrue(adapter.contains("TvPlayerDrawerRow(parent.context)"))
        assertTrue(adapter.contains("currentIndex == position"))
        assertTrue(adapter.contains("v.setOnLongClickListener"))
        assertTrue(adapter.contains("player.onPopupMenu(v, position, getItemByPosition(position))"))
    }

    @Test
    fun chapterInitialFocusUsesTheCurrentIndexOrTheFirstChapter() {
        assertEquals(3, chapterFocusIndex(3, 12))
        assertEquals(0, chapterFocusIndex(-1, 12))
        assertEquals(0, chapterFocusIndex(12, 12))
        assertEquals(0, chapterFocusIndex(0, 0))
        val chapters = gui.resolve("dialogs/SelectChapterDialog.kt").readText()
        assertTrue(chapters.contains("bind(chapter.name, chapter.time, selected = position == current)"))
    }

    @Test
    fun videoBookmarkActionsAndBackStayInTheTvDrawer() {
        val bookmarks = gui.resolve("helpers/BookmarkListDelegate.kt").readText()
        assertTrue(bookmarks.indexOf("drawer.showActions") in 1 until bookmarks.indexOf("val menu = PopupMenu"))
        val drawer = gui.resolve("helpers/TvVideoBookmarkDrawer.kt").readText()
        assertTrue(listOf("R.string.add_bookmark", "R.string.play", "R.string.rename", "R.string.delete").all(drawer::contains))
        assertTrue(drawer.contains("requestDrawerFocus()"))
        val player = gui.resolve("video/VideoPlayerActivity.kt").readText()
        assertTrue(player.contains("overlayDelegate.dismissTvPlayerDrawer()"))
    }

    @Test
    fun tvPlaybackSettingsUseExistingPreferenceStoreWithIceBlueSwitches() {
        val prefs = gui.resolve("preferences/PreferencesVideoControls.kt").readText()
        assertTrue(prefs.contains("R.xml.preferences_video_controls"))
        assertTrue(prefs.contains("drawerRowChrome()"))
        val switch = xml("layout/tv_drawer_preference_switch.xml").documentElement
        assertEquals("@android:id/checkbox", switch.getAttribute("android:id"))
        assertEquals("@color/tv_drawer_switch_thumb", switch.getAttribute("app:thumbTint"))
        val thumb = xml("color/tv_drawer_switch_thumb.xml").getElementsByTagName("item")
        val checked = (0 until thumb.length).map { thumb.item(it) }.single {
            it.attributes.getNamedItem("android:state_checked")?.nodeValue == "true"
        }
        assertEquals("@color/tv_player_copper", checked.attributes.getNamedItem("android:color").nodeValue)
    }

    @Test
    fun tvStatsUseNonModalChartAndTwoPaletteSeries() {
        val stats = gui.resolve("video/VideoStatsDelegate.kt").readText()
        val tvPanel = stats.substringAfter("internal fun showTv").substringBefore("fun initPlotView")
        assertTrue(tvPanel.contains("playbackPanel()") && tvPanel.contains("host.addView(chart"))
        assertFalse(tvPanel.contains("requestFocus"))
        assertFalse(tvPanel.contains("TvPlayerDrawer"))
        assertTrue(tvPanel.contains("R.color.tv_player_copper, R.color.tv_player_text_muted"))
        assertTrue(stats.contains("internal fun describeTrack("))
        assertFalse(stats.contains("orange500"))
        assertFalse(module.resolve("res/layout/tv_player_stats_chart.xml").readText().contains("orange500"))
    }

    @Test
    fun chapterAndControlsKeepTheActivityOwnedApi28DialogWindow() {
        for (name in listOf("SelectChapterDialog", "VideoControlsSettingsDialog")) {
            val source = gui.resolve("dialogs/$name.kt").readText()
            assertTrue(name, source.contains("override val cinemaTvDialog = true"))
            assertTrue(name, source.contains("override val floatingTvPanel = true"))
            assertFalse(name, source.contains("override fun onCreateDialog"))
        }
        val base = gui.resolve("dialogs/VLCBottomSheetDialogFragment.kt").readText()
        assertTrue(base.contains("BottomSheetDialog(requireActivity(), R.style.Theme_CineVault_Tv_BottomSheet)"))
        assertTrue(module.resolve("res/values/tv_dialog_styles.xml").readText().contains("name=\"font_default\""))
    }

    private fun xml(path: String) = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        .parse(module.resolve("res/$path"))
}
