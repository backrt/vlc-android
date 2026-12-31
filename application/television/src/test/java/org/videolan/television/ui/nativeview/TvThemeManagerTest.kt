package org.videolan.television.ui.nativeview

import android.app.Activity
import android.app.Application
import android.view.ContextThemeWrapper
import androidx.core.graphics.ColorUtils
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.videolan.vlc.gui.tv.infuse.TvTheme
import org.videolan.vlc.gui.tv.infuse.TvThemeHost
import org.videolan.vlc.gui.tv.infuse.TvThemeManager
import org.videolan.vlc.gui.tv.infuse.TvThemePalette
import org.videolan.vlc.gui.tv.infuse.tvPalette

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE, application = Application::class)
class TvThemeManagerTest {
    class Playback : Activity(), TvThemeHost {
        override val tvPalette = TvThemePalette.DARK
    }

    private val prefs get() = TvThemeManager.preferences(RuntimeEnvironment.getApplication())

    @After fun clearTheme() { prefs.edit().remove(TvThemeManager.KEY).commit() }

    @Test fun defaultAndInvalidValuesUseCinemaAndSelectionSurvivesNewWindows() {
        assertEquals(TvTheme.DARK, TvThemeManager.read(prefs))
        prefs.edit().putString(TvThemeManager.KEY, "unknown").apply()
        assertEquals(TvTheme.DARK, TvThemeManager.read(prefs))
        TvThemeManager.setTheme(prefs, TvTheme.LIGHT)
        assertEquals("LIGHT", prefs.getString(TvThemeManager.KEY, null))
        val window = Robolectric.buildActivity(Activity::class.java).setup()
        assertSame(TvThemePalette.LIGHT, ContextThemeWrapper(window.get(), 0).tvPalette)
        window.pause().stop().destroy()
        TvThemeManager.setTheme(prefs, TvTheme.DARK)
        assertEquals("DARK", prefs.getString(TvThemeManager.KEY, null))
    }

    @Test fun playbackAndNestedDialogsStayDarkWithoutChangingSavedTheme() {
        TvThemeManager.setTheme(prefs, TvTheme.LIGHT)
        val window = Robolectric.buildActivity(Playback::class.java).setup()
        val dialog = ContextThemeWrapper(ContextThemeWrapper(window.get(), 0), 0)
        assertSame(TvThemePalette.DARK, dialog.tvPalette)
        assertSame(TvThemePalette.LIGHT, TvThemeManager.savedPalette(dialog))
        window.pause().stop().destroy()
    }

    @Test fun labelsAndRingsContrastAtBothGradientStops() {
        for (p in listOf(TvThemePalette.DARK, TvThemePalette.LIGHT)) {
            for (background in listOf(p.canvasTop, p.canvas)) {
                assertTrue(ColorUtils.calculateContrast(p.primary, background) >= 4.5)
                assertTrue(ColorUtils.calculateContrast(p.secondary, background) >= 4.5)
                assertTrue(ColorUtils.calculateContrast(p.focusOuter, background) >= 7.0)
            }
        }
        assertEquals(0xFFFFFFFF.toInt(), TvThemePalette.DARK.focusOuter)
        assertEquals(0x5CFFFFFF, TvThemePalette.DARK.focusInner)
        assertEquals(0xFF0F172A.toInt(), TvThemePalette.LIGHT.focusOuter)
        assertEquals(0x5C0F172A, TvThemePalette.LIGHT.focusInner)
    }
}
