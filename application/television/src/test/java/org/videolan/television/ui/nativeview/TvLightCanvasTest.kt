package org.videolan.television.ui.nativeview

import android.app.Activity
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Looper
import android.view.View
import android.widget.FrameLayout
import androidx.core.graphics.ColorUtils
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.videolan.vlc.gui.tv.glass.TvAmbientBackdropView
import org.videolan.vlc.gui.tv.infuse.InfuseSurfaceDrawables
import org.videolan.vlc.gui.tv.infuse.TvTheme
import org.videolan.vlc.gui.tv.infuse.TvThemeManager
import org.videolan.vlc.gui.tv.infuse.TvThemePalette
import org.videolan.vlc.gui.tv.infuse.styleInfuseControl
import org.videolan.vlc.gui.tv.infuse.styleInfusePanel
import org.videolan.vlc.gui.tv.infuse.tvPalette

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE, application = Application::class)
@LooperMode(LooperMode.Mode.PAUSED)
class TvLightCanvasTest {
    private val host = Robolectric.buildActivity(Activity::class.java).setup()
    private val activity = host.get()
    private val prefs = TvThemeManager.preferences(activity)
    private val stops = intArrayOf(Color.WHITE, 0xFFF7F9FC.toInt())

    @Before fun setLightTheme() = TvThemeManager.setTheme(prefs, TvTheme.LIGHT)

    @After fun reset() {
        host.pause().stop().destroy()
        prefs.edit().remove(TvThemeManager.KEY).commit()
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun bothAmbientStylesFadeCoversUnderAWhiteVeilAndReturnToTheCleanCanvas() {
        assertArrayEquals(stops, InfuseSurfaceDrawables(activity).canvas().colors)
        stops.forEach { assertTrue(ColorUtils.calculateLuminance(it) > .94) }
        val palette = activity.tvPalette
        for (color in listOf(palette.ambientTop, palette.ambientMiddle, palette.ambientBottom,
            palette.frostedTop, palette.frostedMiddle, palette.frostedBottom)) {
            assertTrue(Color.alpha(color) in 235..254)
            val darkest = ColorUtils.compositeColors(color, Color.BLACK)
            assertTrue(ColorUtils.calculateLuminance(darkest) > .83)
        }
        val black = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLACK) }
        val looper = shadowOf(Looper.getMainLooper())
        for (style in TvAmbientBackdropView.Style.entries) {
            val page = FrameLayout(activity)
            activity.setContentView(page)
            val backdrop = TvAmbientBackdropView.install(activity, style)
            CinemaAmbientFocus(backdrop)
            backdrop.layoutParams = FrameLayout.LayoutParams(64, 64)
            looper.idleFor(40, TimeUnit.MILLISECONDS)
            val ambient = requireNotNull(page.cinemaAmbient())
            assertArrayEquals(stops, (backdrop.background as GradientDrawable).colors)
            val frame = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(frame)
            fun sample(): Int {
                backdrop.draw(canvas)
                // Even a solid black cover may only tint the white page, including mid-fade.
                for (pos in listOf(0, 32, 63)) {
                    val pixel = frame.getPixel(pos, pos)
                    assertEquals(255, Color.alpha(pixel))
                    assertTrue("$style at $pos: ${Integer.toHexString(pixel)}", Color.red(pixel) >= 234)
                }
                return Color.red(frame.getPixel(32, 32))
            }
            val baseline = sample()
            assertEquals(255, Color.red(frame.getPixel(0, 0)))
            assertEquals(247, Color.red(frame.getPixel(63, 63)))
            ambient.setFallback(black)
            // The worker and paused UI clock progress independently.
            for (attempt in 1..100) {
                looper.idleFor(32, TimeUnit.MILLISECONDS)
                if (sample() < baseline) break
                Thread.sleep(5)
            }
            looper.idleFor(300, TimeUnit.MILLISECONDS)
            assertTrue("No artwork tint for $style", sample() < baseline)
            ambient.setFallback(null)
            repeat(12) {
                looper.idleFor(32, TimeUnit.MILLISECONDS)
                sample()
            }
            assertEquals(baseline, sample())
        }
    }

    @Test fun groupedListsNeverPaintAnIndependentCardOverTheGroup() {
        for (theme in TvTheme.entries) {
            TvThemeManager.setTheme(prefs, theme)
            val row = CinemaNativeRowView(activity, infuse = true, grouped = true).apply {
                layoutParams = FrameLayout.LayoutParams(420, 58)
                bind(CinemaNativeRow("track", "Track"), 420, 58, {}, null) {}
            }
            assertEquals(Color.TRANSPARENT, (row.background.current as GradientDrawable).color!!.defaultColor)
            assertEquals(0f, row.elevation, 0f)
        }
    }

    @Test fun cardsRowsAndToolbarButtonsUseOpaqueWhiteSurfacesWithoutRestingShadows() {
        val palette = TvThemePalette.LIGHT
        assertEquals(0x180F172A, palette.border)
        assertEquals(Color.WHITE, palette.dialogSurface)
        val surfaces = InfuseSurfaceDrawables(activity)
        assertEquals(Color.WHITE, surfaces.ghostCircle().color!!.defaultColor)
        val card = FrameLayout(activity).apply { styleInfusePanel() }
        val button = View(activity).apply { styleInfuseControl() }
        val row = CinemaNativeRowView(activity, infuse = true).apply {
            layoutParams = FrameLayout.LayoutParams(420, 68)
            bind(CinemaNativeRow("test", "Setting", checked = true), 420, 68, {}, null) {}
        }
        for (view in listOf(card, button, row)) {
            assertEquals(Color.WHITE, (view.background.current as GradientDrawable).color!!.defaultColor)
            assertEquals(0f, view.elevation, 0f)
        }
        row.bind(CinemaNativeRow("header", "Section", heading = true), 420, 68, null, null) {}
        assertNull(row.background)
        assertEquals(0f, row.elevation, 0f)
    }
}
