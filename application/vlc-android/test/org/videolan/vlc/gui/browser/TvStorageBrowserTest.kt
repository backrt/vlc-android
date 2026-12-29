package org.videolan.vlc.gui.browser

import android.view.KeyEvent
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.videolan.vlc.R
import org.videolan.vlc.gui.helpers.ThreeStatesCheckbox
import org.videolan.vlc.gui.helpers.tvStorageCheckboxTint

class TvStorageBrowserTest {
    @Test
    fun directionTowardTheCheckboxFollowsLayoutDirection() {
        assertTrue(isStorageFocusKey(KeyEvent.KEYCODE_DPAD_RIGHT, rtl = false, forward = true))
        assertTrue(isStorageFocusKey(KeyEvent.KEYCODE_DPAD_LEFT, rtl = true, forward = true))
        assertTrue(isStorageFocusKey(KeyEvent.KEYCODE_DPAD_LEFT, rtl = false, forward = false))
        assertFalse(isStorageFocusKey(KeyEvent.KEYCODE_DPAD_DOWN, rtl = false, forward = true))
    }

    @Test
    fun checkedAndPartialUseTheWaveOneAccent() {
        assertEquals(R.color.tv_player_copper, tvStorageCheckboxTint(ThreeStatesCheckbox.STATE_CHECKED))
        assertEquals(R.color.tv_player_copper, tvStorageCheckboxTint(ThreeStatesCheckbox.STATE_PARTIAL))
        assertEquals(R.color.tv_player_text_muted, tvStorageCheckboxTint(ThreeStatesCheckbox.STATE_UNCHECKED))
    }

    @Test
    fun tvNavigationRetainsTheOverscanInsetAndFocusTokens() {
        assertEquals(48, TvStorageSafeInset)
        val gui = generateSequence(File(".").canonicalFile) { it.parentFile }
            .map { it.resolve("application/vlc-android/src/org/videolan/vlc/gui") }
            .first(File::isDirectory)
        val host = gui.resolve("SecondaryActivity.kt").readText()
        val chrome = gui.resolve("browser/TvStorageBrowserChrome.kt").readText()
        val adapter = gui.resolve("browser/StorageBrowserAdapter.kt").readText()
        assertTrue("if (tvLibraryFolders)" in host && "Settings.showTvUi" in host)
        assertTrue("storagePx(TvStorageSafeInset)" in host)
        assertTrue("InfuseSurfaceDrawables(context).groupedRow()" in chrome)
        assertTrue("styleInfuseControl()" in chrome && "InfuseFocusAnimator.applyGroupedRowLift" in chrome)
        val binding = adapter.indexOf("row.binding.executePendingBindings()")
        assertTrue(binding >= 0 && adapter.indexOf("row.container.bindTvStorageRowSurface(row.title, row.text)") > binding)
    }

    @Test
    fun filePickerReusesStorageChromeAndRetainsThePhoneDialog() {
        val module = generateSequence(File(".").canonicalFile) { it.parentFile }
            .map { it.resolve("application/vlc-android") }
            .first(File::isDirectory)
        val browser = module.resolve("src/org/videolan/vlc/gui/browser")
        val host = browser.resolve("FilePickerActivity.kt").readText()
        val fragment = browser.resolve("FilePickerFragment.kt").readText()
        val rows = browser.resolve("FilePickerAdapter.kt").readText()
        val tv = module.resolve("res/layout/tv_file_picker_activity.xml").readText()
        val window = module.resolve("res/values/tv_file_picker_styles.xml").readText()
        assertTrue("storagePx(TvStorageSafeInset)" in host && "top = inset" in host)
        assertTrue("TvStorageNavigation" in host && "showFolderSelectionHint = false" in host)
        assertTrue("R.layout.file_picker_activity" in host && "Gravity.BOTTOM" in host)
        assertTrue("R.style.Theme_CineVault_Tv_FilePicker" in host)
        assertTrue("parent=\"Theme.CineVault.Tv\"" in window)
        assertTrue("name=\"android:windowIsTranslucent\">true" in window)
        assertTrue("popBackStack()" in host && "if (savedInstanceState == null)" in host)
        assertTrue("addItemDecoration(InfuseListDecoration())" in fragment && "container.bindTvStorageRowSurface" in rows)
        assertTrue("FOCUS_BLOCK_DESCENDANTS" in rows)
        assertTrue("@color/tv_player_onyx" in tv && "fragment_placeholder" in tv)
        assertFalse("onCloseClick" in tv)
        assertFalse(Regex("orange[0-9]+|#(?:df7c60|090709|181214)", RegexOption.IGNORE_CASE)
            .containsMatchIn(host + fragment + rows + tv))
    }
}
