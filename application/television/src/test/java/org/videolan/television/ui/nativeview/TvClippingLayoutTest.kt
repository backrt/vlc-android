package org.videolan.television.ui.nativeview

import android.app.Activity
import android.app.Application
import android.net.Uri
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextClock
import androidx.core.view.descendants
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
import org.robolectric.shadows.ShadowDialog
import org.videolan.medialibrary.interfaces.Medialibrary
import org.videolan.medialibrary.media.Storage
import org.videolan.vlc.R
import org.videolan.vlc.gui.tv.glass.TvDialogBlurHelper
import org.videolan.vlc.gui.tv.infuse.InfuseFocusAnimator
import org.videolan.vlc.gui.view.EmptyLoadingState
import org.videolan.vlc.providers.BrowserProvider.FolderPreviewEntry

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE, application = Application::class)
@LooperMode(LooperMode.Mode.PAUSED)
class TvClippingLayoutTest {
    private fun assertViewport(view: ViewGroup, outline: ViewOutlineProvider = ViewOutlineProvider.BOUNDS) {
        assertTrue(view.clipChildren)
        assertFalse(view.clipToPadding)
        assertTrue(view.clipToOutline)
        assertSame(outline, view.outlineProvider)
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun fullWidthOptionsFitEvenDuringAnEdgeBump() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val option = activity.cinemaOption("Sort") {}
        val dialog = CinemaOptionsDialog.show(activity, "Menu", { true }) { _, menu -> menu.addCinemaOption(option) }
        try {
            val scroll = option.parent.parent as ScrollView
            val context = scroll.context
            scroll.layoutAt(context.dp(510), context.dp(120))
            assertTrue(option.requestFocus())
            val lift = (InfuseFocusAnimator.targetScale(option) - 1f) / 2
            val density = activity.resources.displayMetrics.density
            // Reserve the full 7dp horizontal bump, even when the menu reduces its travel.
            assertTrue(lift > 0f)
            assertTrue(option.width * lift + density * 7f < minOf(scroll.paddingLeft, scroll.paddingRight))
            assertTrue(option.height * lift + density * 6f < minOf(scroll.paddingTop, scroll.paddingBottom))
        } finally {
            dialog.dismiss()
        }
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun longDisplaySettingsMenuStopsBetweenHeadingAndCloseAtBothScrollLimits() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val origin = View(activity)
        activity.setContentView(origin)
        val sorts = listOf(Medialibrary.SORT_ALPHA, Medialibrary.SORT_FILENAME, Medialibrary.SORT_DURATION,
            Medialibrary.SORT_RELEASEDATE, Medialibrary.NbMedia, Medialibrary.SORT_INSERTIONDATE)
        val dialog = DisplaySettings.show(activity, origin, sorts, Medialibrary.SORT_ALPHA, false) { _, _ -> }
        try {
            val decor = dialog.window!!.decorView as ViewGroup
            val scroll = decor.descendants.filterIsInstance<ScrollView>().single()
            val panel = scroll.parent as LinearLayout
            val heading = panel.getChildAt(0)
            val close = panel.getChildAt(2)
            val menu = scroll.getChildAt(0) as LinearLayout
            val context = scroll.context
            panel.layoutAt(context.dp(510), context.dp(336))
            assertTrue(heading.bottom < scroll.top && scroll.bottom < close.top)
            assertTrue(scroll.canScrollVertically(1))
            assertTrue(minOf(scroll.paddingStart, scroll.paddingEnd) >= context.dp(10))
            assertTrue(minOf(scroll.paddingTop, scroll.paddingBottom) >= context.dp(8))
            assertFalse(menu.clipChildren)
            for (index in listOf(0, menu.childCount - 1, 0)) {
                val row = menu.getChildAt(index)
                assertTrue(row.requestFocus())
                scroll.scrollTo(0, if (index == 0) 0 else menu.height)
                assertViewport(scroll)
                val lift = (InfuseFocusAnimator.targetScale(row) - 1f) / 2
                val top = menu.top + row.top - scroll.scrollY
                assertTrue(top > row.height * lift)
                assertTrue(top + row.height * (1 + lift) < scroll.height)
                assertTrue(row.width * lift < scroll.paddingStart)
                assertTrue(close.requestFocus())
                assertViewport(scroll)
            }
        } finally {
            dialog.dismiss()
        }
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun mediaDetailsScrollBelowTheFixedClockAndBackButton() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val root = MediaDetailPage(activity).view
        root.layoutAt(activity.dp(960), activity.dp(540))
        val scroll = root.descendants.filterIsInstance<ScrollView>().single()
        val clock = root.descendants.filterIsInstance<TextClock>().single()
        val back = root.descendants.filterIsInstance<android.widget.TextView>().single {
            it.parent === root && it.text == activity.getText(org.videolan.television.R.string.tv_detail_back)
        }
        assertViewport(scroll)
        assertTrue(scroll.top > maxOf(back.bottom, clock.bottom))
        assertEquals(root.height, scroll.bottom)
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun displaySettingsAndThemeLeaveRoomForTheRingAndToggleInPlace() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val origin = View(activity)
        activity.setContentView(origin)
        fun checkMenu(column: LinearLayout) {
            val context = column.context
            column.layoutAt(context.dp(450), context.dp(250))
            for (i in 1 until column.childCount) {
                assertEquals(context.dp(12), column.getChildAt(i).top - column.getChildAt(i - 1).bottom)
            }
        }
        val changes = mutableListOf<Boolean>()
        val dialog = DisplaySettings.show(activity, origin, listOf(Medialibrary.SORT_ALPHA),
            Medialibrary.SORT_ALPHA, false, listOf(DisplaySettings.Toggle(R.string.display_in_grid, false) {
                changes.add(it)
            })) { _, _ -> }
        val decor = dialog.window!!.decorView as android.view.ViewGroup
        val menu = decor.descendants.filterIsInstance<LinearLayout>().single {
            it.showDividers == LinearLayout.SHOW_DIVIDER_MIDDLE && it.childCount == 3
        }
        checkMenu(menu)
        repeat(2) { menu.getChildAt(2).performClick() }
        assertEquals(listOf(true, false), changes)
        assertSame(dialog, ShadowDialog.getLatestDialog())
        assertEquals(0f, dialog.window!!.attributes.dimAmount, 0f)
        assertEquals(1, decor.descendants.count { it.javaClass.simpleName == "TvDialogBlurBackdrop" })
        dialog.dismiss()

        val theme = CinemaToolDialog(activity, "Theme")
        val light = theme.option("Light", true) {}
        theme.option("Dark", false) {}
        checkMenu(light.parent as LinearLayout)
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun shortNativeEditorActionsReserveTheSameWidthAndClearTheFocusRing() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val editor = CinemaToolDialog(activity, "TMDB API mirror")
        val context = editor.context
        editor.add(context.cinemaEditText())
        val cancel = editor.actions(confirm = "OK", cancel = "Cancel", onConfirm = {})
        val row = cancel.parent as LinearLayout
        row.layoutDirection = View.LAYOUT_DIRECTION_LTR
        val ok = row.getChildAt(1)
        row.layoutAt(context.dp(400), context.dp(72))
        assertTrue(cancel.width >= context.dp(96))
        assertTrue(ok.width >= context.dp(96))
        assertEquals(context.dp(14), ok.left - cancel.right)
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-xhdpi")
    fun previewAndBreadcrumbsAt960Dp() = assertBrowser(960, 540, expectOverflow = true)

    @Test
    @Config(qualifiers = "w1280dp-h720dp-hdpi")
    fun previewAndBreadcrumbsAt1280Dp() = assertBrowser(1280, 720, expectOverflow = false)

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun browserPreviewAndFirstRowReachEnabledToolbarActionsAndReturnToTheSelectedFile() {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = controller.get()
        val pane = BrowserPaneView(activity, CoroutineScope(Dispatchers.Main))
        activity.setContentView(pane)
        controller.windowFocusChanged(true)
        val folders = listOf("Alarms", "Music").map { Storage(Uri.parse("file:///storage/$it")) }
        pane.render(folders, EmptyLoadingState.NONE)
        val looper = shadowOf(Looper.getMainLooper())
        repeat(3) {
            pane.layoutAt(activity.dp(960), activity.dp(540))
            looper.idle()
        }
        val toolbar = pane.getChildAt(0) as LinearLayout
        val actions = toolbar.getChildAt(3) as LinearLayout
        val display = actions.getChildAt(3)
        val sort = actions.getChildAt(1)
        val playAll = actions.getChildAt(0)
        val first = checkNotNull(pane.findFocus())
        assertTrue(pane.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_UP)))
        pane.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_UP))
        assertSame(display, pane.findFocus())
        pane.press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertSame(first, pane.findFocus())

        assertTrue(pane.restoreRow(folders.last().uri.toString()))
        looper.idle()
        val second = checkNotNull(pane.findFocus())
        assertTrue(second !== first)
        pane.press(KeyEvent.KEYCODE_DPAD_RIGHT)
        pane.press(KeyEvent.KEYCODE_DPAD_LEFT)
        assertSame(second, pane.findFocus())
        playAll.visibility = View.VISIBLE
        for (expected in listOf(display, sort, playAll, toolbar.getChildAt(0))) {
            pane.press(KeyEvent.KEYCODE_DPAD_RIGHT)
            assertTrue(pane.findFocus() is BrowserInspectorView)
            pane.press(KeyEvent.KEYCODE_DPAD_UP)
            assertSame(expected, pane.findFocus())
            pane.press(KeyEvent.KEYCODE_DPAD_DOWN)
            assertSame(second, pane.findFocus())
            if (expected === sort) expected.isEnabled = false else expected.visibility = View.GONE
        }
    }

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
        assertViewport(preview, ViewOutlineProvider.BACKGROUND)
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
            val display = pane.descendants.filterIsInstance<android.widget.TextView>()
                .single { it.text == activity.getText(R.string.display_settings) }
            assertSame(display, pane.findFocus())
            looper.idleFor(500, TimeUnit.MILLISECONDS)
            preview.computeScroll()
            pane.press(KeyEvent.KEYCODE_DPAD_DOWN)
            assertSame(row, pane.findFocus())
            pane.press(KeyEvent.KEYCODE_DPAD_RIGHT)
            assertSame(preview, pane.findFocus())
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
        val actions = toolbar.getChildAt(3) as LinearLayout
        for (group in listOf(pane, toolbar, actions)) {
            assertFalse(group.clipChildren)
            assertFalse(group.clipToPadding)
        }
        val action = actions.getChildAt(1)
        assertEquals(activity.dp(8), actions.paddingStart)
        assertEquals(activity.dp(8), actions.paddingEnd)
        assertEquals(activity.dp(8), action.top)
        assertEquals(activity.dp(8), actions.height - action.bottom)
        val trail = toolbar.getChildAt(1) as HorizontalScrollView
        assertViewport(trail)
        val crumbs = trail.getChildAt(0) as LinearLayout
        val last = crumbs.getChildAt(crumbs.childCount - 1)
        assertTrue(last.width * .02f < minOf(trail.paddingLeft, trail.paddingRight))
        assertTrue(last.height * .02f + activity.dp(6) < minOf(trail.paddingTop, trail.paddingBottom))
        assertTrue(crumbs.height + trail.paddingTop + trail.paddingBottom <= trail.height)
    }

    @Test
    fun videoGroupCardsAndRowsRecomputeTheirWidthAfterSwitchingDisplayMode() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val grid = CinemaCatalogGridView(activity)
        val width = activity.dp(920)
        val items = List(5) {
            CinemaGridItem(CinemaShelfCard("video-$it", "Video", 180f, org.videolan.television.R.drawable.ic_video), it)
        }
        grid.sizeMediaPage(width, cards = true, wide = true)
        grid.update(items, CinemaVerticalSelection())
        grid.layoutAt(width, activity.dp(450))
        assertViewport(grid)
        assertEquals(activity.dp(14), grid.paddingStart)
        assertEquals(activity.dp(14), grid.paddingEnd)
        assertEquals(activity.dp(10), grid.paddingTop)
        val fourth = requireNotNull(grid.findViewHolderForAdapterPosition(3)).itemView
        val fifth = requireNotNull(grid.findViewHolderForAdapterPosition(4)).itemView
        assertTrue(fourth.right <= width - grid.paddingEnd)
        assertTrue(fifth.top > fourth.top)

        grid.sizeMediaPage(width, cards = false, wide = true)
        grid.layoutAt(width, activity.dp(450))
        assertEquals(activity.dp(18), grid.paddingStart)
        assertEquals(activity.dp(18), grid.paddingEnd)
        val row = requireNotNull(grid.findViewHolderForAdapterPosition(0)).itemView
        assertEquals(width - grid.paddingStart - grid.paddingEnd, row.width)
        grid.release()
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
