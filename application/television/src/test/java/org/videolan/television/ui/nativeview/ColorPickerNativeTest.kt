package org.videolan.television.ui.nativeview

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.View.MeasureSpec
import android.widget.TextClock
import android.widget.TextView
import androidx.core.view.descendants
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.videolan.television.R
import org.videolan.television.ui.COLOR_PICKER_DEFAULT_COLOR
import org.videolan.television.ui.COLOR_PICKER_KEY
import org.videolan.television.ui.COLOR_PICKER_SELECTED_COLOR
import org.videolan.television.ui.COLOR_PICKER_TITLE
import org.videolan.television.viewmodel.ColorPickerViewModel
import org.videolan.vlc.gui.tv.infuse.TvTheme
import org.videolan.vlc.gui.tv.infuse.TvThemeManager
import org.videolan.vlc.gui.tv.infuse.tvPalette

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE, application = Application::class, qualifiers = "w960dp-h540dp-land-xhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
class ColorPickerNativeTest {
    private val controller = Robolectric.buildActivity(Activity::class.java).setup()
    private val activity = controller.get()
    private val prefs = TvThemeManager.preferences(activity)
    private val original = TvThemeManager.read(prefs)

    @After fun close() {
        controller.pause().stop().destroy()
        TvThemeManager.setTheme(prefs, original)
    }

    private fun screen(
        role: SubtitleColorRole = SubtitleColorRole.TEXT,
        previous: Int = Color.WHITE,
        default: Int = Color.WHITE,
        restored: Int? = null,
    ): ColorPickerScreen {
        activity.intent = Intent().putExtra(COLOR_PICKER_KEY, role.key)
            .putExtra(COLOR_PICKER_TITLE, "Legacy title in the previous language")
            .putExtra(COLOR_PICKER_SELECTED_COLOR, previous)
            .putExtra(COLOR_PICKER_DEFAULT_COLOR, default)
        val picker = ColorPickerScreen(activity, ColorPickerViewModel(), restored)
        activity.setContentView(picker.view)
        controller.windowFocusChanged(true)
        size(picker.view, 960, 540)
        return picker
    }

    private fun size(view: View, width: Int, height: Int) {
        view.measure(MeasureSpec.makeMeasureSpec(activity.dp(width), MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(activity.dp(height), MeasureSpec.EXACTLY))
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
    }

    @Test fun bothThemesDisplayEightRecommendationsAndFourCompleteRowsOnFirstLayout() {
        for (theme in TvTheme.entries) {
            TvThemeManager.setTheme(prefs, theme)
            val picker = screen()
            assertEquals(Gravity.CENTER, picker.view.descendants.filterIsInstance<TextClock>().single().gravity)
            val cells = picker.palette.cells
            assertEquals(40, cells.size)
            assertEquals(listOf("#FFFFFF", "#FFD60A", "#F59E0B", "#FB7185", "#38BDF8", "#34D399", "#CBD5E1", "#0F172A"),
                cells.take(8).map { it.contentDescription })
            assertEquals(activity.tvPalette.accent, (picker.confirm.background as GradientDrawable).color!!.defaultColor)
            assertEquals(16f / 9, picker.preview.width.toFloat() / picker.preview.height, .01f)
            assertTrue(cells.all { it.width in activity.dp(46)..activity.dp(50) })
            for (height in listOf(540, 480)) {
                size(picker.view, 960, height)
                assertEquals(8, cells.map { it.left }.distinct().size)
                assertEquals(List(5) { 8 }, cells.groupBy { it.top }.values.map { it.size })
                assertTrue(cells.all { it.isShown && it.width == it.height && it.width >= activity.dp(38) &&
                    it.left > 0 && it.top > 0 && it.right < picker.palette.width && it.bottom < picker.palette.height })
                cells.chunked(8).forEach { row ->
                    row.zipWithNext().forEach { (a, b) -> assertEquals(activity.dp(12), b.left - a.right) }
                }
                assertTrue(picker.preview.width > 0 && picker.preview.bottom < picker.palette.height)
                assertEquals(picker.palette.height, (picker.confirm.parent as View).bottom)
            }
        }
    }

    @Test fun dpadMovesThroughThePaletteHeaderAndButtonsAndReturnsToTheLastSwatch() {
        val picker = screen()
        val cells = picker.palette.cells
        fun move(code: Int, expected: View) {
            val from = requireNotNull(picker.view.findFocus())
            assertTrue(from.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)))
            from.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
            assertSame(expected, picker.view.findFocus())
        }
        assertSame(cells[0], picker.view.findFocus())
        move(KeyEvent.KEYCODE_DPAD_UP, picker.view.back)
        move(KeyEvent.KEYCODE_DPAD_DOWN, cells[0])
        move(KeyEvent.KEYCODE_DPAD_RIGHT, cells[1])
        assertEquals(0xFFFFD60A.toInt(), picker.preview.ink.text)
        assertTrue(cells[1].isSelected)
        assertFalse(cells[0].isSelected)
        move(KeyEvent.KEYCODE_DPAD_DOWN, cells[9])
        move(KeyEvent.KEYCODE_DPAD_LEFT, cells[8])
        move(KeyEvent.KEYCODE_DPAD_UP, cells[0])
        assertTrue(cells[15].requestFocus())
        move(KeyEvent.KEYCODE_DPAD_RIGHT, picker.reset)
        move(KeyEvent.KEYCODE_DPAD_LEFT, cells[15])
        assertTrue(cells[35].requestFocus())
        move(KeyEvent.KEYCODE_DPAD_DOWN, picker.confirm)
        move(KeyEvent.KEYCODE_DPAD_LEFT, picker.cancel)
        move(KeyEvent.KEYCODE_DPAD_LEFT, picker.reset)
        move(KeyEvent.KEYCODE_DPAD_RIGHT, picker.cancel)
        move(KeyEvent.KEYCODE_DPAD_UP, cells[35])
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Test fun fourSettingsChangeOnlyTheirOwnSubtitleLayerAndActuallyRepaintTheSample() {
        val color = 0xFFFB7185.toInt()
        val expected = mapOf(
            SubtitleColorRole.TEXT to SubtitleInk(text = color),
            SubtitleColorRole.BACKGROUND to SubtitleInk(background = color),
            SubtitleColorRole.SHADOW to SubtitleInk(shadow = color),
            SubtitleColorRole.OUTLINE to SubtitleInk(outline = color),
        )
        for ((role, ink) in expected) {
            val picker = screen(role)
            assertTrue(picker.view.descendants.filterIsInstance<TextView>().any { it.text == activity.getText(role.title) })
            val preview = picker.preview
            fun render() = Bitmap.createBitmap(preview.width, preview.height, Bitmap.Config.ARGB_8888).apply {
                preview.draw(Canvas(this))
            }
            val previous = render()
            assertEquals(Color.TRANSPARENT, previous.getPixel(0, 0))
            assertEquals(Color.TRANSPARENT, previous.getPixel(previous.width - 1, previous.height - 1))
            picker.palette.cells[3].performClick()
            assertEquals(ink, preview.ink)
            assertFalse(previous.sameAs(render()))
            assertTrue(picker.view.descendants.filterIsInstance<TextView>().any { it.text == "#FB7185" })
        }
    }

    @Test fun offPaletteValuesSurviveRestorationAndTheDefaultIsReturnedWithoutQuantizingAlpha() {
        val picker = screen(previous = 0xFF123456.toInt(), default = 0x407EB6FF, restored = 0x80554433.toInt())
        assertSame(picker.confirm, picker.view.findFocus())
        assertEquals(0x80554433.toInt(), picker.preview.ink.text)
        assertTrue(picker.palette.cells.none { it.isSelected })
        picker.palette.cells[1].performClick()
        picker.reset.performClick()
        assertEquals(0x407EB6FF, picker.preview.ink.text)
        assertFalse(activity.isFinishing)
        picker.confirm.performClick()
        assertTrue(activity.isFinishing)
        assertEquals(Activity.RESULT_OK, shadowOf(activity).resultCode)
        assertEquals(0x407EB6FF, requireNotNull(shadowOf(activity).resultIntent).getIntExtra("color_picker_selected_color", 0))
    }

    @Test fun enteringFromTheButtonsReturnsToTheInitialOrRestoredSwatch() {
        val picker = screen(previous = Color.BLACK, default = 0xFF38BDF8.toInt())
        assertSame(picker.palette.cells.last(), picker.view.findFocus())
        assertTrue(picker.confirm.requestFocus())
        picker.confirm.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_UP))
        assertSame(picker.palette.cells.last(), picker.view.findFocus())
        assertTrue(picker.reset.requestFocus())
        picker.reset.performClick()
        picker.reset.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT))
        assertSame(picker.palette.cells[4], picker.view.findFocus())
        assertEquals(0xFF38BDF8.toInt(), picker.preview.ink.text)
    }

    @Test fun cancellingDiscardsThePreview() {
        val picker = screen()
        picker.palette.cells[9].performClick()
        picker.cancel.performClick()
        assertTrue(activity.isFinishing)
        assertEquals(Activity.RESULT_CANCELED, shadowOf(activity).resultCode)
        assertNull(shadowOf(activity).resultIntent)
    }
}
