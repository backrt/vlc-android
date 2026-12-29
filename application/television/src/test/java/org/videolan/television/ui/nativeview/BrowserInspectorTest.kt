package org.videolan.television.ui.nativeview

import android.view.KeyEvent
import io.mockk.mockk
import java.io.File
import org.junit.Assert.assertEquals
import org.videolan.vlc.gui.tv.infuse.InfuseRowAppearance
import org.videolan.vlc.gui.tv.infuse.InfuseTokens
import org.videolan.vlc.gui.tv.infuse.showInfuseDivider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.television.viewmodel.FileBrowserViewModel

class BrowserInspectorTest {
    @Test
    fun splitReservesThirtySixPercentForThePreview() {
        assertEquals(.64f, BrowserListWeight, 0f)
        assertEquals(54f, browserRowHeight(448f), 0f)
        assertEquals(42f, browserRowHeight(300f), 0f)
        assertEquals(74f, browserRowHeight(720f), 0f)
    }

    @Test
    fun browserRowsLiftFromTheSharedPanelAndSuppressBothAdjacentDividers() {
        assertEquals(0, InfuseRowAppearance.surface(false, false))
        assertEquals(0xFFFFFFFF.toInt(), InfuseRowAppearance.surface(true, false))
        assertEquals(InfuseTokens.INK_DARK, InfuseRowAppearance.primary(true))
        assertEquals(1.018f, InfuseRowAppearance.scale(false), 0f)
        assertTrue(showInfuseDivider(true, false, false))
        assertFalse(showInfuseDivider(true, true, false))
        assertFalse(showInfuseDivider(true, false, true))
        assertTrue("addItemDecoration(InfuseListDecoration())" in nativeSource("BrowserPaneView.kt"))
        assertTrue("InfuseFocusAnimator.applyRowLift(lift" in nativeSource("CinemaShelfCardView.kt"))
    }

    @Test
    fun playAllOnlyIncludesPlayableFiles() {
        assertTrue(MediaWrapper.TYPE_AUDIO.isBrowserPlayable())
        assertTrue(MediaWrapper.TYPE_VIDEO.isBrowserPlayable())
        assertFalse(MediaWrapper.TYPE_DIR.isBrowserPlayable())
        assertFalse(MediaWrapper.TYPE_PLAYLIST.isBrowserPlayable())
    }

    @Test
    fun inspectorFollowsFocusAndFallsBackAfterTheItemIsRemoved() {
        val rows = mapOf("movies" to "Movies", "music" to "Music", "video" to "Video")
        assertEquals("Video", resolveBrowserInspection(rows, "video", "music", "Movies"))
        assertEquals("Music", resolveBrowserInspection(rows - "video", "video", "music", "Movies"))
        assertEquals("Movies", resolveBrowserInspection(rows, null, "removed", "Movies"))
        assertNull(resolveBrowserInspection(emptyMap<String, String>(), "video", "music", null))
    }

    @Test
    fun metadataOnlyFormatsValuesTheMediaActuallyProvides() {
        assertEquals("MKV", browserFileFormat("Film.final.mkv"))
        assertEquals("SRT", browserFileFormat("Film.zh.srt"))
        assertNull(browserFileFormat("README"))
        assertNull(browserFileFormat("film.mkv?query"))
        assertEquals(listOf("2:44:00", "3840×2160", "18.6 GB"), browserMediaFacts(9_840_000, 3840, 2160, "18.6 GB"))
        assertTrue(browserMediaFacts(0, 1920, 0, null).isEmpty())
        assertFalse(MediaWrapper.TYPE_SUBTITLE.canOpenBrowserFile())
        assertTrue(MediaWrapper.TYPE_PLAYLIST.canOpenBrowserFile())
    }

    @Test
    fun breadcrumbBackKeepsTheOriginalFolderAndRestoresItsChildFocus() {
        val browser = FileBrowserViewModel(mockk())
        val storage = mockk<MediaLibraryItem>()
        val movies = mockk<MediaLibraryItem>()
        val extras = mockk<MediaLibraryItem>()
        browser.setCurrentPathEntry(storage)
        browser.setCurrentPathEntry(movies, "movies")
        browser.setCurrentPathEntry(extras, "extras")
        assertEquals(listOf(storage, movies, extras), browser.breadcrumbTrail())
        assertTrue(browser.backToBreadcrumb(0))
        assertEquals(listOf(storage), browser.breadcrumbTrail())
        assertEquals("movies", browser.focusToRestore.value)
        assertFalse(browser.popBackStack())
    }

    @Test
    fun browserUsesNativeSplitAndMenuKey() {
        val ui = File("application/television/src/main/java/org/videolan/television/ui")
        val root = generateSequence(File(".").canonicalFile) { it.parentFile }
            .map { it.resolve(ui.path) }.first(File::isDirectory)
        val activity = root.resolve("BrowserActivity.kt").readText()
        val browser = root.resolve("nativeview/BrowserPaneView.kt").readText()
        val grid = root.resolve("nativeview/LeanbackVerticalGrid.kt").readText()
        assertTrue("setContentView(pane)" in activity)
        assertTrue("if (!pane.leavePreview()) goBack()" in activity)
        assertTrue("context.dp(48)" in browser)
        assertTrue("BrowserListWeight" in browser && "BrowserInspectorView" in browser)
        assertTrue("grid.configure(1," in browser && "VerticalGridView(context)" in grid)
        assertTrue("menuKeysEnabled && key.isCinemaOptionsKey()" in grid)
        assertTrue(KeyEvent.KEYCODE_MENU.isCinemaOptionsKey())
    }

    @Test
    fun fullWidthOptionsFitEvenDuringAnEdgeBump() {
        val sources = nativeSource("ItemOptions.kt")
        val padding = Regex("setPaddingRelative\\(context.dp\\((\\d+)\\), context.dp\\((\\d+)\\)")
            .find(sources)!!.groupValues.drop(1).map(String::toInt)
        val distanceScale = Regex("direction.horizontal\\) ([.\\d]+)f").find(sources)!!.groupValues[1].toFloat()
        val horizontalLift = (510 - 2 * padding[0]) * (InfuseRowAppearance.scale(false) - 1f) / 2
        val verticalLift = 40 * (InfuseRowAppearance.scale(false) - 1f) / 2
        assertTrue(horizontalLift + 7f * distanceScale < padding[0])
        assertTrue(verticalLift + 6f < padding[1])
    }
}
