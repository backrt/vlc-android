package org.videolan.television.ui.nativeview

import android.app.Activity
import android.app.Application
import android.net.Uri
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.RobolectricTestRunner
import org.videolan.medialibrary.media.Storage
import org.videolan.vlc.gui.tv.glass.TvDialogBlurHelper
import org.videolan.vlc.gui.view.EmptyLoadingState
import org.videolan.vlc.providers.BrowserProvider.FolderPreviewEntry

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE, application = Application::class)
@LooperMode(LooperMode.Mode.PAUSED)
class TvClippingLayoutTest {
    @Test
    @Config(qualifiers = "w960dp-h540dp-xhdpi")
    fun previewAndBreadcrumbsAt960Dp() = assertBrowser(960, 540, expectOverflow = true)

    @Test
    @Config(qualifiers = "w1280dp-h720dp-hdpi")
    fun previewAndBreadcrumbsAt1280Dp() = assertBrowser(1280, 720, expectOverflow = false)

    private fun assertBrowser(screenWidth: Int, screenHeight: Int, expectOverflow: Boolean) {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = controller.get()
        val pane = BrowserPaneView(activity, CoroutineScope(Dispatchers.Main))
        activity.setContentView(pane)
        controller.windowFocusChanged(true)
        val name = "Folder title with several words for the preview ".repeat(3).trim()
        val folder = Storage(Uri.parse("smb://example.test/${("nested-folder/".repeat(11))}${Uri.encode(name)}"))
        val original = Storage(Uri.parse("smb://example.test/original"))
        pane.previewFolder = { (1..4).map { FolderPreviewEntry("Preview entry $it", false) } }
        pane.render(listOf(original, folder), EmptyLoadingState.NONE)
        val looper = shadowOf(Looper.getMainLooper())
        repeat(3) {
            pane.layoutAt(activity.dp(screenWidth), activity.dp(screenHeight))
            looper.idle()
        }
        assertTrue(pane.restoreRow(folder.uri.toString()))
        looper.idle()
        val row = requireNotNull(pane.findFocus())
        val body = pane.getChildAt(1) as LinearLayout
        val preview = body.getChildAt(1) as BrowserInspectorView
        val content = preview.getChildAt(0)
        assertEquals(expectOverflow, content.height > preview.height)
        pane.press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertSame(preview, pane.findFocus())
        if (expectOverflow) {
            pane.press(KeyEvent.KEYCODE_DPAD_DOWN)
            looper.idleFor(500, TimeUnit.MILLISECONDS)
            preview.computeScroll()
            assertEquals(content.bottom, preview.scrollY + preview.height)
            pane.press(KeyEvent.KEYCODE_DPAD_UP)
            looper.idleFor(500, TimeUnit.MILLISECONDS)
            preview.computeScroll()
            assertEquals(0, preview.scrollY)
        }
        pane.press(KeyEvent.KEYCODE_DPAD_LEFT)
        assertSame(row, pane.findFocus())
        pane.press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertTrue(pane.leavePreview()) // BrowserActivity calls this before navigating Back.
        assertSame(row, pane.findFocus())
        assertFalse(pane.leavePreview())

        pane.openFolder(listOf(original, folder), folder.uri.toString())
        pane.layoutAt(activity.dp(screenWidth), activity.dp(screenHeight))
        val toolbar = pane.getChildAt(0) as LinearLayout
        val trail = toolbar.getChildAt(1) as HorizontalScrollView
        val crumbs = trail.getChildAt(0) as LinearLayout
        val last = crumbs.getChildAt(crumbs.childCount - 1)
        assertTrue(last.width * .02f < minOf(trail.paddingLeft, trail.paddingRight))
        assertTrue(last.height * .02f + activity.dp(6) < minOf(trail.paddingTop, trail.paddingBottom))
        assertTrue(crumbs.height + trail.paddingTop + trail.paddingBottom <= trail.height)
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-xhdpi")
    fun posterResultsShrinkWhenTheImeReopensAt960Dp() = assertPosterResize(960, 540)

    @Test
    @Config(qualifiers = "w1280dp-h720dp-hdpi")
    fun posterResultsShrinkWhenTheImeReopensAt1280Dp() = assertPosterResize(1280, 720)

    private fun assertPosterResize(screenWidth: Int, screenHeight: Int) {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val title = activity.cinemaText("Match poster", 23f)
        val query = activity.cinemaEditText()
        val actions = activity.cinemaButton("Search") {}
        val status = View(activity).apply { visibility = View.GONE }
        val results = ScrollView(activity).apply {
            addView(View(activity).apply { minimumHeight = activity.dp(500) })
        }
        val body = PosterMatchLayout(activity, title, query, actions, status, results)
        val panel = FrameLayout(activity).apply {
            val inset = activity.dp(20)
            setPadding(inset, inset, inset, inset)
            addView(body, FrameLayout.LayoutParams(-1, -2))
        }
        val modal = TvDialogBlurHelper.modalFrame(activity, panel, 740)
        modal.layoutAt(activity.dp(screenWidth), activity.dp(screenHeight))
        val fullResultsHeight = results.height
        modal.layoutAt(activity.dp(screenWidth), activity.dp(340))
        assertEquals(0, title.top)
        assertTrue(title.height > 0 && title.bottom <= query.top)
        assertTrue(query.height >= activity.dp(46) && query.bottom <= actions.top)
        assertTrue(actions.height >= activity.dp(40) && actions.bottom <= results.top)
        assertTrue(results.height in 1 until fullResultsHeight)
        assertEquals(body.height, results.bottom)
        assertTrue(results.canScrollVertically(1))
        modal.layoutAt(activity.dp(screenWidth), activity.dp(screenHeight))
        assertEquals(fullResultsHeight, results.height)
    }

    private fun View.layoutAt(width: Int, height: Int) {
        measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        layout(0, 0, width, height)
    }

    private fun View.press(key: Int) {
        assertTrue(dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key)))
        assertTrue(dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key)))
    }
}
