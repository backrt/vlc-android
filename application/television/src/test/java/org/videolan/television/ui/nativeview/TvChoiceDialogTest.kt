package org.videolan.television.ui.nativeview

import android.app.Activity
import android.app.Application
import android.graphics.Rect
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.descendants
import androidx.core.widget.NestedScrollView
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.videolan.vlc.gui.tv.infuse.InfuseFocusAnimator
import org.videolan.vlc.gui.tv.infuse.TvTheme
import org.videolan.vlc.gui.tv.infuse.TvThemeManager
import org.videolan.vlc.gui.tv.infuse.tvPalette

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "w960dp-h540dp-land-xhdpi", manifest = Config.NONE, application = Application::class)
@LooperMode(LooperMode.Mode.PAUSED)
class TvChoiceDialogTest {
    private val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    private val prefs = TvThemeManager.preferences(activity)

    @After fun clearTheme() { prefs.edit().remove(TvThemeManager.KEY).commit() }

    @Test
    fun languagePinsTitleAndCancelAtBothScrollLimitsInBothThemes() = checkLongList(multiple = false)

    @Test
    fun multiChoiceAlsoPinsSubtitleAndBothActionsInBothThemes() = checkLongList(multiple = true)

    private fun checkLongList(multiple: Boolean) {
        var previousLayout: List<Rect>? = null
        for (theme in TvTheme.entries) {
            TvThemeManager.setTheme(prefs, theme)
            val dialog = CinemaToolDialog(activity, "Language")
            val subtitle = if (multiple) dialog.context.cinemaText("Choose languages").also { dialog.add(it) } else null
            val rows = List(76) { index ->
                if (multiple) dialog.checkBox("Language $index", false) {}
                else dialog.option("Language $index", index == 0) {}
            }
            val cancel = if (multiple) dialog.actions {} else dialog.actions()
            dialog.show(rows.first())
            try {
                shadowOf(Looper.getMainLooper()).idle()
                val group = rows.first().parent as LinearLayout
                val scroll = group.parent as NestedScrollView
                val column = scroll.parent as LinearLayout
                val heading = column.getChildAt(0) as TextView
                val footer = cancel.parent as LinearLayout
                val panel = column.parent as View
                assertTrue(panel.height < (panel.parent as View).height)
                assertEquals("Language", heading.text.toString())
                assertEquals(dialog.context.tvPalette.primary, heading.currentTextColor)
                assertSame(column, footer.parent)
                assertEquals(if (multiple) 2 else 1, footer.childCount)
                assertEquals(1, (panel.rootView as ViewGroup).descendants.count { it is NestedScrollView })
                assertFalse(group.clipChildren)
                assertTrue(scroll.canScrollVertically(1))
                val fixed = listOfNotNull(heading, subtitle, scroll, footer)
                val bounds = fixed.map { it.windowBounds() }
                previousLayout?.let { assertEquals(it, bounds) }
                previousLayout = bounds
                fun assertPosition(row: View) {
                    assertTrue(row.isFocused)
                    assertRingFits(scroll, group, row)
                    assertTrue(scroll.clipChildren && scroll.clipToOutline)
                    assertFalse(scroll.clipToPadding)
                    assertSame(ViewOutlineProvider.BOUNDS, scroll.outlineProvider)
                    assertEquals(bounds, fixed.map { it.windowBounds() })
                    assertTrue(fixed.all { it.isShown && it.height > 0 })
                    assertTrue(scroll.top >= (subtitle ?: heading).bottom)
                    assertTrue(footer.top > scroll.bottom && footer.bottom <= column.height)
                    assertTrue(cancel.windowBounds().top >= scroll.windowBounds().bottom)
                }
                assertPosition(rows.first())
                assertTrue(rows[71].requestFocus())
                assertTrue(scroll.scrollY > 0)
                assertPosition(rows[71])
                for (row in rows.drop(72)) {
                    assertTrue(scroll.arrowScroll(View.FOCUS_DOWN))
                    assertPosition(row)
                }
                assertEquals(group.bottom + scroll.paddingBottom, scroll.scrollY + scroll.height)
                assertFalse(scroll.arrowScroll(View.FOCUS_DOWN))
                assertSame(footer, rows.last().focusSearch(View.FOCUS_DOWN).parent)
                assertTrue(rows.first().requestFocus())
                assertEquals(0, scroll.scrollY)
                assertPosition(rows.first())
            } finally {
                dialog.dismiss()
            }
        }
    }

    @Test
    fun twoThemeOptionsWrapContentWithoutFillingTheWindow() {
        for (theme in TvTheme.entries) {
            TvThemeManager.setTheme(prefs, theme)
            val dialog = CinemaToolDialog(activity, "Theme")
            val light = dialog.option("Light", theme == TvTheme.LIGHT) {}
            val dark = dialog.option("Dark", theme == TvTheme.DARK) {}
            val cancel = dialog.actions()
            dialog.show(if (light.isSelected) light else dark)
            try {
                shadowOf(Looper.getMainLooper()).idle()
                val group = light.parent as LinearLayout
                val scroll = group.parent as NestedScrollView
                val column = scroll.parent as LinearLayout
                val panel = column.parent as View
                assertTrue(light.height > 0 && dark.height > 0)
                assertEquals(group.height + scroll.paddingTop + scroll.paddingBottom, scroll.height)
                assertFalse(scroll.canScrollVertically(1) || scroll.canScrollVertically(-1))
                assertEquals((cancel.parent as View).bottom, column.height)
                assertEquals(panel.paddingTop + column.height + panel.paddingBottom, panel.height)
                assertTrue(panel.height < (panel.parent as View).height * .65f)
            } finally {
                dialog.dismiss()
            }
        }
    }

    private fun assertRingFits(scroll: NestedScrollView, group: LinearLayout, row: View) {
        val lift = (InfuseFocusAnimator.targetScale(row) - 1f) / 2
        assertTrue(lift > 0)
        val ring = row.context.dp(2.5f + 4f) // Gap and full stroke outside the scaled row.
        val left = group.left + row.left
        val top = group.top + row.top - scroll.scrollY
        assertTrue(row.width * lift + ring < minOf(left, scroll.width - left - row.width))
        assertTrue(row.height * lift + ring < minOf(top, scroll.height - top - row.height))
    }

    private fun View.windowBounds(): Rect {
        val (x, y) = IntArray(2).also { getLocationInWindow(it) }
        return Rect(x, y, x + width, y + height)
    }
}
