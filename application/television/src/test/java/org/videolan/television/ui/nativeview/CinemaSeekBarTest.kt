package org.videolan.television.ui.nativeview

import android.app.Activity
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.StateListDrawable
import android.view.View
import android.widget.SeekBar
import androidx.core.graphics.ColorUtils
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.videolan.vlc.gui.tv.infuse.TvTheme
import org.videolan.vlc.gui.tv.infuse.TvThemeManager
import org.videolan.vlc.gui.tv.infuse.tvPalette

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "xhdpi", manifest = Config.NONE, application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CinemaSeekBarTest {
    private val host = Robolectric.buildActivity(Activity::class.java).setup()
    private val activity = host.get()
    private val prefs = TvThemeManager.preferences(activity)

    @After fun reset() {
        host.pause().stop().destroy()
        prefs.edit().remove(TvThemeManager.KEY).commit()
    }

    private fun slider(theme: TvTheme): SeekBar {
        TvThemeManager.setTheme(prefs, theme)
        return activity.cinemaSeekBar().apply {
            max = 100
            progress = 50
            measure(View.MeasureSpec.makeMeasureSpec(activity.dp(320), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.UNSPECIFIED)
            layout(0, 0, measuredWidth, measuredHeight)
        }
    }

    private fun SeekBar.render() = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
        draw(Canvas(it))
    }

    @Test fun bothRailsDrawAsSixDpCapsulesCenteredInsideTheTouchTarget() {
        for (theme in TvTheme.entries) {
            val bar = slider(theme)
            val frame = bar.render()
            val y = bar.height / 2
            val fill = if (theme == TvTheme.LIGHT) 0xFF0071E3.toInt() else 0xFF3B82F6.toInt()
            val rail = if (theme == TvTheme.LIGHT) 0xFFDCE3EE.toInt() else 0xFF2A3342.toInt()
            assertTrue(bar.height >= activity.dp(44))
            assertTrue(ColorUtils.calculateContrast(rail, activity.tvPalette.dialogSurface) > 1.2)
            for ((x, color) in listOf(bar.width / 4 to fill, 3 * bar.width / 4 to rail)) {
                for (row in 0 until frame.height) {
                    val inside = row in (y - activity.dp(3)) until (y + activity.dp(3))
                    assertEquals("theme=$theme x=$x y=$row", if (inside) color else Color.TRANSPARENT,
                        frame.getPixel(x, row))
                }
            }
            assertEquals(Color.TRANSPARENT, frame.getPixel(bar.paddingLeft, y - activity.dp(3)))
        }
    }

    @Test fun focusChangesTheWhiteThumbRingWithoutMovingOrClippingItsEndpoints() {
        for (theme in TvTheme.entries) {
            val bar = slider(theme)
            assertFalse(bar.splitTrack)
            assertNull(bar.foreground)
            assertTrue(bar.thumb is StateListDrawable)
            assertEquals(activity.dp(24), bar.thumb.intrinsicWidth)
            assertEquals(activity.dp(12), bar.thumbOffset)
            val x = bar.width / 2
            val y = bar.height / 2
            val idle = bar.render()
            assertEquals(Color.WHITE, idle.getPixel(x, y))
            assertEquals(if (theme == TvTheme.LIGHT) 0xFFCBD5E1.toInt() else 0xFF94A3B8.toInt(),
                idle.getPixel(x, y - activity.dp(10)))
            assertEquals(Color.TRANSPARENT, idle.getPixel(x, y - activity.dp(12)))
            assertTrue(bar.isFocusable)
            bar.isFocusableInTouchMode = true
            assertTrue(bar.requestFocus())
            val ring = if (theme == TvTheme.LIGHT) 0xFF0071E3.toInt() else 0xFF60A5FA.toInt()
            for (progress in listOf(0, 50, 100)) {
                bar.progress = progress
                val center = bar.paddingLeft + (bar.width - bar.paddingLeft - bar.paddingRight) * progress / 100
                val focused = bar.render()
                assertEquals(Color.WHITE, focused.getPixel(center, y))
                assertEquals(ring, focused.getPixel(center, y - activity.dp(11)))
                assertEquals(ring, focused.getPixel(center - activity.dp(11), y))
                assertEquals(ring, focused.getPixel(center + activity.dp(11), y))
            }
        }
    }
}
