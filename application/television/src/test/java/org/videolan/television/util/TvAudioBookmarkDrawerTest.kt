package org.videolan.television.util

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.videolan.television.ui.nativeview.mediaPageSource

class TvAudioBookmarkDrawerTest {
    @Test
    fun audioUsesVideoDrawerChromeAndReturnsToTheActualEntrance() {
        val drawer = mediaPageSource("nativeview/TvAudioBookmarkDrawer.kt")
        assertTrue(drawer.contains("TvPlayerDrawer(activity"))
        assertTrue(drawer.contains("CinemaNativeRowsView(activity)"))
        assertTrue(drawer.contains("FOCUS_BLOCK_DESCENDANTS"))
        assertTrue(drawer.contains("add.doOnLayout { if (open) add.requestFocus() }"))
        assertTrue(drawer.contains("origin = entrance"))
        assertTrue(drawer.contains("origin?.requestCinemaNativeFocus()"))
        assertFalse(drawer.contains("ic_close_up"))

        val player = mediaPageSource("nativeview/AudioPlaybackUi.kt")
        for (origin in listOf("page.bookmark", "page.more")) {
            assertTrue(origin, player.contains("openBookmarks($origin)"))
        }
    }

    @Test
    fun bookmarkRowsUseNativeActionsWithCancelFocusedForDeletion() {
        val drawer = mediaPageSource("nativeview/TvAudioBookmarkDrawer.kt")
        for (action in listOf("bookmarks.addBookmark", "service.setTime(bookmark.time)", "RenameDialog.newInstance",
            "ConfirmDeleteDialog.newInstance", "bookmarks::delete", "icon = R.drawable.ic_bookmark")) {
            assertTrue(action, drawer.contains(action))
        }
        assertFalse("focusStroke" in drawer)
        val shared = generateSequence(File(".").canonicalFile) { it.parentFile }
            .map { it.resolve("application/vlc-android/src/org/videolan/vlc/gui/dialogs/ConfirmDeleteDialog.kt") }
            .first(File::isFile).readText()
        assertTrue(shared.contains("if (useTvModal) cancelButton else deleteAnimation"))
    }
}
