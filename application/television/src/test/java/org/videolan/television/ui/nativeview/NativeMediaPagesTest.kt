package org.videolan.television.ui.nativeview

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

internal fun mediaPageSource(path: String): String = generateSequence(File(".").canonicalFile) { it.parentFile }
    .flatMap { sequenceOf(it, it.resolve("application/television")) }
    .map { it.resolve("src/main/java/org/videolan/television/ui/$path") }
    .first(File::isFile).readText()

class NativeMediaPagesTest {
    @Test
    fun fourActivityEntryPointsMountNativeViews() {
        val activities = listOf("MediaInfoActivity", "VideoGroupFolderActivity", "AudioCategoryActivity", "AudioPlayerActivity")
        for (name in activities) {
            val source = mediaPageSource("$name.kt")
            assertTrue(name, "setContentView(" in source)
        }
    }

    @Test
    fun detailBackdropKeepsSixteenByNineAndMetadataSlotsCanBePopulatedIndependently() {
        assertEquals(405, detailBackdropHeight(720))
        assertEquals(0, detailBackdropHeight(0))
        val content = MediaDetailContent("Film", 2001, duration = "92:15", resolution = "4K UHD", synopsis = "Story")
        assertEquals("2001  ·  92:15  ·  4K UHD", content.facts)
        assertEquals("Story", content.synopsis)
    }

    @Test
    fun detailFocusLinksPrimaryActionsAndBothShelves() {
        val page = mediaPageSource("nativeview/MediaDetailPage.kt")
        assertTrue(page.contains("CinemaToolPage(activity, \"\", clock = true)"))
        assertTrue(page.contains("val grid = CinemaGridView(activity)"))
        assertTrue(page.contains("chapters.enter() || related.enter()"))
        assertTrue(page.contains("related.grid.moveUp = { chapters.enter() || focusPlay() }"))
        assertTrue(page.contains("origin::requestCinemaNativeFocus"))
    }

    @Test
    fun groupFocusRestoresTheSameItemAfterReorderOrTheNearestRemainingPosition() {
        val focus = CinemaGridMemory("kept", 2)
        val sorted = listOf("kept", "another", "last")
        assertEquals(0, focus.resolve(sorted.size, sorted::get))
        val remaining = listOf("another", "last")
        assertEquals(1, focus.resolve(remaining.size, remaining::get))
    }

    @Test
    fun groupPageUsesNativePagingSortingAndFocusRestoration() {
        val group = mediaPageSource("nativeview/VideoGroupPage.kt")
        for (entry in listOf("CinemaToolPage(", "CinemaCatalogGridView(", "grid.collectPaging(", "DisplaySettings.show(",
            "showCinemaItemOptions(", "selection::enter", "group_item", "forceAll = true")) {
            assertTrue(entry, group.contains(entry))
        }
    }
}
