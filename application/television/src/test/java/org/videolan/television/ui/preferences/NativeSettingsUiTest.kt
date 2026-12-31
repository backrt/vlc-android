package org.videolan.television.ui.preferences

import android.content.Context
import android.text.InputType
import io.mockk.every
import io.mockk.mockk
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.videolan.vlc.gui.tv.infuse.InfuseRowAppearance
import org.videolan.vlc.gui.tv.infuse.InfuseTokens
import org.videolan.television.ui.nativeview.nativeSource

class NativeSettingsUiTest {
    @Test
    fun sidebarAndGroupedRowsUseSubtleUnfocusedSelection() {
        assertEquals(0, InfuseRowAppearance.surface(false, false, sidebar = true))
        assertEquals(0x1AFFFFFF, InfuseRowAppearance.surface(false, true, sidebar = true))
        assertEquals(0, InfuseRowAppearance.surface(false, true))
        assertEquals(InfuseTokens.FOCUS_SURFACE, InfuseRowAppearance.surface(true, true, sidebar = true))
        assertEquals(InfuseTokens.FOCUS_SURFACE, InfuseRowAppearance.surface(true, false))
        assertEquals(InfuseTokens.FOCUS_WHITE, InfuseRowAppearance.primary(true))
        assertEquals(InfuseTokens.FOCUS_WHITE, InfuseRowAppearance.secondary(true))
        assertEquals(12f, InfuseRowAppearance.corner(true), 0f)
        assertEquals(14f, InfuseRowAppearance.corner(false), 0f)
        assertEquals(1.018f, InfuseRowAppearance.scale(true), 0f)
        assertEquals(1.01f, InfuseRowAppearance.scale(false), 0f)
    }

    @Test
    fun settingsCategoriesDetailAndSearchUseTheSharedVerticalGrid() {
        val settings = nativeSource("../preferences/SettingsScreen.kt")

        assertTrue("val sidebar = CinemaNativeRowsView(activity, infuse = true)" in settings)
        for (pane in listOf("detail", "results")) {
            assertTrue("val $pane = CinemaNativeRowsView(activity, infuse = true, grouped = false)" in settings)
        }
        assertFalse("windowAlignment" in settings)
    }

    @Test
    fun categoryRoundTripFollowsTheRememberedKeyAfterRowsMove() {
        val memory = SettingsCategoryMemory()
        memory.selection(10).select("audio_output", 2)
        memory.selection(20).select("network_cache", 0)
        val moved = listOf("heading", "digital_output", "normalization", "audio_output")

        val restored = SettingsCategoryMemory.restore(memory.save())

        assertEquals(3, restored.selection(10).memory.resolve(moved.size, moved::get))
        assertEquals("network_cache", restored.selection(20).memory.key)
    }

    @Test
    fun nativeRowUsesCurrentChoiceAndSliderProgressAndPreservesDisabledState() {
        val context = mockk<Context>()
        every { context.getString(any()) } returns "Title"
        val provider = mockk<SettingsProvider>(relaxed = true)
        val item = SettingItem.Options("choice", 1, entries = listOf("Auto", "Manual"), entryValues = listOf("0", "1"))
        every { provider.getStringValue(item) } returns "1"
        val slider = SettingItem.Slider("gain", 1, min = 0, max = 255, valueDisplay = SliderValueDisplay.PERCENT)
        every { provider.getIntValue(slider) } returns 128

        val row = context.nativeSettingsRow(item, provider)
        val sliderRow = context.nativeSettingsRow(slider, provider)

        assertEquals("Manual", row.subtitle)
        assertFalse(row.enabled)
        assertNull(row.checked)
        assertEquals("50%", sliderRow.value)
        assertEquals(50, sliderRow.progress)
    }

    @Test
    fun settingsEditorsUseTheHostWindowAndRestoreTheRememberedRow() {
        val application = generateSequence(File(".").canonicalFile) { it.parentFile }
            .map { it.resolve("application") }.first { it.resolve("television").isDirectory }
        val ui = application.resolve("television/src/main/java/org/videolan/television/ui")
        val modal = ui.resolve("nativeview/CinemaToolDialog.kt").readText()
        val settings = ui.resolve("preferences/SettingsScreen.kt").readText()
        val editors = ui.resolve("preferences/NativeSettingEditors.kt").readText()
        val host = application.resolve("vlc-android/src/org/videolan/vlc/gui/TvModalDialog.kt").readText()

        assertTrue(modal.contains("TvModalDialog(activity, widthDp)"))
        assertTrue(modal.contains("column.addView(view, LinearLayout.LayoutParams"))
        assertTrue(host.contains("AppCompatDialog(activity, R.style.Theme_CineVault_Tv_Modal)"))
        assertTrue(settings.contains("restoreEditorFocus(item.key)"))
        assertTrue(settings.contains("provider.activateSetting(activity, item)"))
        assertFalse(editors.contains("CinemaToggleRow("))
    }

    @Test
    fun editorUsesSignedDecimalKeyboardAndActualSliderValue() {
        assertEquals(InputType.TYPE_CLASS_NUMBER, InputKind.NUMBER.androidInputType)
        assertEquals(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED or InputType.TYPE_NUMBER_FLAG_DECIMAL,
            InputKind.SIGNED_DECIMAL.androidInputType)
        val slider = SettingItem.Slider("offset", 1, min = -10, max = 10)
        assertEquals("-3", settingsSliderLabel(slider, -3))
    }
}
