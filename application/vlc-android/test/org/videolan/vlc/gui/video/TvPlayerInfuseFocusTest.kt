package org.videolan.vlc.gui.video

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Resources
import android.net.Uri
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.videolan.vlc.R
import org.videolan.vlc.gui.tv.infuse.InfuseRowAppearance
import kotlin.math.roundToInt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE, application = Application::class)
class TvPlayerInfuseFocusTest {
    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun repeatedUpFromInfoStaysOnEachSelectedTabAboveTheOsd() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val rewind = View(activity).apply { isFocusable = true }
        val panel = TvPlayerInfusePanel(panelContext(activity))
        val root = FrameLayout(activity).apply {
            addView(rewind, FrameLayout.LayoutParams(120, 80))
            addView(panel, FrameLayout.LayoutParams(1752, 460).apply { topMargin = 540 })
        }
        activity.setContentView(root)
        val rail = panel.getChildAt(0) as LinearLayout
        fun press(key: Int, repeats: Int = 0) {
            for (repeat in 0..repeats) {
                assertTrue(root.dispatchKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, key, repeat)))
            }
            assertTrue(root.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key)))
        }

        assertTrue(rewind.requestFocus())
        panel.open(TvInfuseEntry.Down, TvPlaybackDetails(trackDetails = List(12) { "Track $it" }), loading = false)
        root.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, 1920, 1080)
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertTrue(panel.getChildAt(1).hasFocus())
        press(KeyEvent.KEYCODE_DPAD_UP)
        for (tab in TvInfuseSection.entries) {
            if (tab != TvInfuseSection.Info) press(KeyEvent.KEYCODE_DPAD_RIGHT)
            val segment = rail.getChildAt(tab.ordinal)
            assertSame(segment, root.findFocus())
            repeat(5) {
                press(KeyEvent.KEYCODE_DPAD_UP, repeats = 2)
                assertTrue(panel.isOpen)
                assertTrue(segment.isSelected)
                assertSame(segment, segment.focusSearch(View.FOCUS_UP))
                assertSame(segment, root.findFocus())
            }
        }
    }

    @Test
    fun tabAndShiftTabCycleThroughTabsAndFocusableContent() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val panel = TvPlayerInfusePanel(panelContext(activity))
        activity.setContentView(panel)
        val rail = panel.getChildAt(0) as LinearLayout
        val scroll = panel.getChildAt(1) as ScrollView
        fun tab(backward: Boolean = false) {
            val modifiers = if (backward) KeyEvent.META_SHIFT_ON else 0
            for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
                assertTrue(panel.dispatchKeyEvent(KeyEvent(0, 0, action, KeyEvent.KEYCODE_TAB, 0, modifiers)))
            }
        }

        for (entry in listOf(TvInfuseEntry.Down, TvInfuseEntry.Audio, TvInfuseEntry.Subtitles, TvInfuseEntry.Speed)) {
            panel.open(entry, TvPlaybackDetails(), loading = false)
            val segment = rail.getChildAt(entry.section.ordinal)
            assertSame(segment, panel.findFocus())
            val content = scroll.getFocusables(View.FOCUS_FORWARD).filter { it !== scroll && it.isEnabled }
            assertTrue(content.isNotEmpty())
            assertSame(content.first(), segment.focusSearch(View.FOCUS_DOWN))
            assertSame(segment, content.first().focusSearch(View.FOCUS_UP))
            assertSame(content.first(), segment.focusSearch(View.FOCUS_FORWARD))
            assertSame(content.last(), segment.focusSearch(View.FOCUS_BACKWARD))
            for (control in content) {
                tab()
                assertSame(control, panel.findFocus())
            }
            tab()
            assertSame(segment, panel.findFocus())
            for (control in content.asReversed()) {
                tab(backward = true)
                assertSame(control, panel.findFocus())
            }
            tab(backward = true)
            assertSame(segment, panel.findFocus())
        }
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-xhdpi")
    fun fullWidthRowsHaveRoomAt960dp() = assertFullWidthRowsFit(960)

    @Test
    @Config(qualifiers = "w1280dp-h720dp-hdpi")
    fun fullWidthRowsHaveRoomAt1280dp() = assertFullWidthRowsFit(1280)

    private fun assertFullWidthRowsFit(screenWidth: Int) {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val context = panelContext(activity)
        val density = context.resources.displayMetrics.density
        val panel = TvPlayerInfusePanel(context)
        activity.setContentView(panel)
        panel.open(TvInfuseEntry.Down, TvPlaybackDetails(), loading = false)
        val width = ((screenWidth - 84) * density).roundToInt()
        val height = (230 * density).roundToInt()
        panel.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        panel.layout(0, 0, width, height)
        val scroll = panel.getChildAt(1) as ScrollView
        val content = scroll.getChildAt(0) as LinearLayout
        val stats = content.getChildAt(0)
        val overflow = stats.width * (InfuseRowAppearance.scale(false) - 1f) / 2f
        assertEquals(content.width, stats.width)
        assertTrue(overflow > 0f)
        assertTrue(overflow < content.left)
        assertTrue(overflow < scroll.width - content.right)
        assertTrue(scroll.paddingTop >= 6 * density && scroll.paddingBottom >= 6 * density)
        assertTrue(scroll.clipToOutline)
    }

    @Test
    fun streamAddressIsRedactedInThePanelTextAndAccessibilityDescription() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val panel = TvPlayerInfusePanel(panelContext(activity))
        activity.setContentView(panel)
        val raw = Uri.parse("https://alex:s%40cret@[2001:db8::1]:8443/live/index.m3u8?token=secret#session")
        val expected = "https://[2001:db8::1]:8443/live/index.m3u8"
        panel.open(TvInfuseEntry.Down, TvPlaybackDetails(location = raw), loading = true)
        val content = (panel.getChildAt(1) as ScrollView).getChildAt(0) as LinearLayout
        val path = content.getChildAt(2) as TextView
        assertEquals(expected, path.text.toString())
        assertEquals("${R.string.tv_infuse_media_path} · $expected", path.contentDescription.toString())
        assertEquals("rtsp://example.org/movie", TvPlaybackDetails(
            location = Uri.parse("rtsp://example.org/movie?token=abc#cue")).path)
    }

    private fun panelContext(activity: Activity): Context = object : ContextWrapper(activity) {
        private val strings = object : Resources(
            activity.assets, activity.resources.displayMetrics, activity.resources.configuration,
        ) {
            override fun getText(id: Int): CharSequence = id.toString()
        }
        override fun getResources() = strings
    }
}
