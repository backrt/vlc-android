package org.videolan.television.ui.nativeview

import android.app.Activity
import android.app.Application
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.descendants
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.videolan.vlc.gui.tv.infuse.TvTheme
import org.videolan.vlc.gui.tv.infuse.TvThemeManager
import org.videolan.vlc.gui.tv.infuse.TvThemePalette
import org.videolan.vlc.gui.tv.infuse.tvPalette

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE, application = Application::class)
@LooperMode(LooperMode.Mode.PAUSED)
class TvDisabledRowsTest {
    private val host = Robolectric.buildActivity(Activity::class.java).setup()
    private val activity = host.get()
    private val prefs = TvThemeManager.preferences(activity)

    @After fun reset() {
        host.pause().stop().destroy()
        prefs.edit().remove(TvThemeManager.KEY).commit()
    }

    @Test fun lightQueueRowsLoseTheirBlueTrackAndRegainTheWhiteCard() = checkQueueRow(TvTheme.LIGHT)

    @Test fun darkQueueRowsLoseTheirBlueTrackAndRegainTheGlassCard() = checkQueueRow(TvTheme.DARK)

    private fun checkQueueRow(theme: TvTheme) {
        TvThemeManager.setTheme(prefs, theme)
        val palette = activity.tvPalette
        val row = CinemaNativeRowView(activity, infuse = true).apply {
            layoutParams = FrameLayout.LayoutParams(540, 76)
        }
        var clicks = 0
        val item = CinemaNativeRow("video", "Video play queue history", "Save the queue", checked = true)
        fun bind(model: CinemaNativeRow) = row.bind(model, 540, 76, { clicks++ }, null) {}
        bind(item)
        val title = row.descendants.filterIsInstance<TextView>().single { it.text == item.title }
        val summary = row.descendants.filterIsInstance<TextView>().single { it.text == item.subtitle }
        val toggle = row.descendants.filterIsInstance<CinemaSwitchView>().single()
        val enabledFill = row.fill()
        val enabledTitle = title.currentTextColor
        val enabledSummary = summary.currentTextColor
        val enabledSwitch = toggle.colors()
        assertEquals(palette.accent, enabledSwitch.first)
        assertNotEquals(palette.disabledSurface, enabledFill)
        assertNotEquals(palette.disabledPrimary, enabledTitle)
        assertNotEquals(palette.disabledSecondary, enabledSummary)
        if (palette.isLight) assertEquals(0xFFFFFFFF.toInt(), enabledFill)

        for (checked in listOf(true, false)) {
            bind(item.copy(enabled = false, checked = checked, highlighted = true))
            assertFalse(row.isFocusable)
            assertFalse(row.performClick())
            assertEquals(palette.disabledSurface, row.fill())
            assertEquals(palette.disabledPrimary, title.currentTextColor)
            assertEquals(palette.disabledSecondary, summary.currentTextColor)
            assertDisabledSwitch(toggle, palette)
        }
        bind(item.copy(key = "audio"))
        assertTrue(row.isFocusable)
        assertTrue(row.performClick())
        assertEquals(1, clicks)
        assertEquals(enabledFill, row.fill())
        assertEquals(enabledTitle, title.currentTextColor)
        assertEquals(enabledSummary, summary.currentTextColor)
        assertEquals(enabledSwitch, toggle.colors())
    }

    @Test fun audioMenuAndEqualizerKeepDisabledChildrenVisibleAndRestoreTheirSwitches() {
        for (theme in listOf(TvTheme.LIGHT, TvTheme.DARK)) {
            TvThemeManager.setTheme(prefs, theme)
            val palette = activity.tvPalette
            for (infuse in listOf(false, true)) {
                var clicks = 0
                val row = CinemaToggleRow(activity, "Markers", infuse) { clicks++ }
                row.bind(true)
                val column = LinearLayout(activity)
                if (infuse) column.addView(row) else column.addCinemaOption(row)
                activity.setContentView(column)
                val toggle = row.descendants.filterIsInstance<CinemaSwitchView>().single()
                val title = row.descendants.filterIsInstance<TextView>().single()
                val original = row.fill()
                row.isEnabled = false
                row.performClick()
                assertEquals(0, clicks)
                assertEquals(View.VISIBLE, row.visibility)
                assertEquals(palette.disabledPrimary, title.currentTextColor)
                assertEquals(palette.disabledSurface, row.fill())
                assertDisabledSwitch(toggle, palette)
                row.isEnabled = true
                row.performClick()
                assertEquals(1, clicks)
                assertEquals(original, row.fill())
                assertEquals(palette.primary, title.currentTextColor)
                assertEquals(palette.accent, toggle.colors().first)
            }
        }
    }

    private fun View.fill() = (background.current as GradientDrawable).color!!.defaultColor

    private fun assertDisabledSwitch(toggle: CinemaSwitchView, palette: TvThemePalette) {
        assertFalse(toggle.isEnabled)
        assertEquals(1f, toggle.alpha, 0f)
        assertEquals(palette.disabledTrack to palette.disabledThumb, toggle.colors())
        assertNotEquals(palette.accent, palette.disabledTrack)
    }

    private fun CinemaSwitchView.colors(): Pair<Int, Int> {
        layout(0, 0, context.dp(48), context.dp(28))
        var track = 0
        var thumb = 0
        draw(object : Canvas() {
            override fun drawRoundRect(rect: RectF, rx: Float, ry: Float, paint: Paint) { track = paint.color }
            override fun drawCircle(cx: Float, cy: Float, radius: Float, paint: Paint) { thumb = paint.color }
        })
        return track to thumb
    }
}
