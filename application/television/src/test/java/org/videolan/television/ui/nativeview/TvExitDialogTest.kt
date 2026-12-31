package org.videolan.television.ui.nativeview

import android.app.Activity
import android.app.Application
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.VectorDrawable
import android.os.Looper
import android.provider.Settings
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.children
import androidx.core.view.descendants
import com.google.android.material.button.MaterialButton
import java.util.concurrent.TimeUnit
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
import org.robolectric.shadows.ShadowDialog
import org.videolan.television.R
import org.videolan.television.ui.TvRoute
import org.videolan.television.ui.TvSection
import org.videolan.vlc.gui.TvModalDialog
import org.videolan.vlc.gui.tv.infuse.TvFlyingFocusOverlay
import org.videolan.vlc.gui.tv.infuse.TvFocusRingController
import org.videolan.vlc.gui.tv.infuse.TvTheme
import org.videolan.vlc.gui.tv.infuse.TvThemeManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "w960dp-h540dp-land-xhdpi", manifest = Config.NONE, application = Application::class)
@LooperMode(LooperMode.Mode.PAUSED)
class TvExitDialogTest {
    private val controller = Robolectric.buildActivity(Activity::class.java).setup()
    private val activity = controller.get()
    private val looper = shadowOf(Looper.getMainLooper())
    private val prefs = TvThemeManager.preferences(activity)
    private val toolbar = View(activity).apply { isFocusable = true }
    private val grid = HomeGridView(activity, CinemaShelvesMemory(), toolbar::requestFocus, { false }, false)
    private var route = TvRoute.Home
    private var overlay = false
    private var exits = 0
    private val back = TvMainBackHandler(activity, { route }, { current ->
        overlay || current.handleSectionBack(false, null) { route = it }
    }, grid::restoreShelf, onExit = {
        assertFalse(ShadowDialog.getLatestDialog().isShowing)
        exits++
        activity.finish()
    })

    init {
        activity.setContentView(FrameLayout(activity).apply {
            addView(toolbar, FrameLayout.LayoutParams(80, 80))
            addView(grid, FrameLayout.LayoutParams(-1, -1).apply { topMargin = activity.dp(60) })
        })
        controller.windowFocusChanged(true)
        val cards = homeFavoriteTiles.map {
            CinemaShelfCard(it.section.name, it.section.name, 214f, it.icon, tilePreset = it.preset)
        }
        grid.submit(listOf(HomeShelf(CinemaNativeShelf(HomeFavorites, "Favorites", cards, 0f) {})), ready = true)
        grid.restoreTile(TvSection.MOVIES.name)
        settle()
    }

    @After fun clearTheme() { prefs.edit().remove(TvThemeManager.KEY).commit() }

    @Test
    fun homeWaitsForReleaseAndRapidOrRepeatedBackCannotStackDialogs() {
        assertFalse(back.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_UP)))
        assertTrue(back.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)))
        assertTrue(back.dispatchKeyEvent(KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK, 1)))
        assertNull(ShadowDialog.getLatestDialog())
        assertTrue(back.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK)))
        val dialog = shownDialog()
        dialog.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))
        pressBack()
        back.handleBack()
        assertSame(dialog, shownDialog())
        assertEquals(1, ShadowDialog.getShownDialogs().size)
        assertSame(dialog.exitButton, dialog.currentFocus)
        assertFalse(activity.isFinishing)
    }

    @Test
    fun backFromEachSectionNeverOpensExitAndAnInterruptedPressCannotReplayOnHome() {
        for (section in TvSection.entries) {
            route = section.route
            pressBack()
            assertEquals(TvRoute.Home, route)
            assertNull(ShadowDialog.getLatestDialog())
        }
        route = TvRoute.AllLibrary
        assertTrue(back.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)))
        route = TvRoute.Home
        assertTrue(back.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK)))
        assertNull(ShadowDialog.getLatestDialog())
        assertFalse(activity.isFinishing)
    }

    @Test
    fun cancelledBackOrAnotherOverlayCannotOpenExit() {
        assertTrue(back.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)))
        val up = KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK)
        assertTrue(back.dispatchKeyEvent(KeyEvent.changeFlags(up, KeyEvent.FLAG_CANCELED)))
        overlay = true
        pressBack()
        overlay = false
        controller.windowFocusChanged(false)
        pressBack()
        assertNull(ShadowDialog.getLatestDialog())
        assertFalse(activity.isFinishing)
    }

    @Test
    fun navigationDismissesExitWithoutRestoringFocusIntoAnotherPage() {
        val dialog = openDialog()
        route = TvRoute.Video
        back.dismiss()
        assertTrue(toolbar.requestFocus())
        settle()
        assertFalse(dialog.isShowing)
        assertSame(toolbar, activity.window.decorView.findFocus())
        assertFalse(activity.isFinishing)
    }

    @Test
    fun cancelWaitsForWindowFocusAndRestoresTheExactHomeTile() {
        val tile = grid.findFocus()
        assertTrue(tile is CinemaShelfCardView)
        val dialog = openDialog()
        controller.windowFocusChanged(false)
        assertTrue(toolbar.requestFocus())
        assertTrue(dialog.cancelButton.performClick())
        looper.idle()
        assertFalse(dialog.isShowing)
        assertSame(toolbar, activity.window.decorView.findFocus())
        controller.windowFocusChanged(true)
        settle()
        assertSame(tile, activity.window.decorView.findFocus())
        assertEquals(0, exits)
        assertFalse(activity.isFinishing)
    }

    @Test
    fun dialogBackRestoresTheToolbarEvenWhenExitHadFocus() {
        assertTrue(toolbar.requestFocus())
        val dialog = openDialog()
        assertSame(dialog.exitButton, dialog.currentFocus)
        assertTrue(grid.restoreShelf())
        assertTrue(grid.hasFocus())
        assertTrue(dialog.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)))
        assertTrue(dialog.isShowing)
        assertTrue(dialog.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK)))
        controller.windowFocusChanged(true)
        settle()
        assertFalse(dialog.isShowing)
        assertSame(toolbar, activity.window.decorView.findFocus())
        assertEquals(0, exits)
        assertFalse(activity.isFinishing)
    }

    @Test
    fun aRemovedControlFallsBackToTheRememberedHomeTile() {
        val tile = grid.findFocus()
        assertTrue(toolbar.requestFocus())
        val dialog = openDialog()
        (toolbar.parent as FrameLayout).removeView(toolbar)
        assertTrue(dialog.cancelButton.performClick())
        controller.windowFocusChanged(true)
        settle()
        assertTrue(tile is CinemaShelfCardView)
        assertSame(tile, grid.findFocus())
    }

    @Test
    fun centerOnDefaultActionDismissesBeforeExitingOnce() {
        val dialog = openDialog()
        assertSame(dialog.exitButton, dialog.currentFocus)
        assertTrue(dialog.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER)))
        assertTrue(dialog.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER)))
        settle()
        assertFalse(dialog.isShowing)
        assertEquals(1, exits)
        assertTrue(activity.isFinishing)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun lightAndDarkCardsHaveIdenticalGeometryAndLocalizedEnglishCopy() {
        val layouts = TvTheme.entries.map { theme ->
            TvThemeManager.setTheme(prefs, theme)
            val dialog = openDialog()
            dialog.assertText("VLC COMMUNITY", "Exit VLC Community?", "Return to the TV home screen.", "Cancel", "Exit")
            dialog.assertGeometry(960, 540)
            dialog.assertColors(theme == TvTheme.LIGHT)
            val bounds = dialog.card.descendants.map { it.javaClass to Rect(it.left, it.top, it.right, it.bottom) }.toList()
            back.dismiss()
            controller.windowFocusChanged(true)
            settle()
            bounds
        }
        assertEquals(layouts.first(), layouts.last())
    }

    @Test
    @Config(qualifiers = "zh-rCN-w960dp-h540dp-land-xhdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun simplifiedChineseFitsAt960By540() {
        val dialog = openDialog()
        dialog.assertText("VLC 社区版", "退出 VLC 社区版？", "将退出应用并返回电视桌面。", "取消", "退出")
        dialog.assertGeometry(960, 540)
    }

    @Test
    @Config(qualifiers = "zh-rTW-w1280dp-h720dp-land-hdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun traditionalChineseFitsAt1280By720() {
        val dialog = openDialog()
        dialog.assertText("VLC 社區版", "退出 VLC 社區版？", "將退出應用並返回電視桌面。", "取消", "退出")
        dialog.assertGeometry(1280, 720)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun cardAndDividerGrowTogetherWhenCopyWraps() {
        val dialog = openDialog()
        val card = dialog.card
        val compactHeight = card.height
        dialog.titleView.text = List(4) { dialog.titleView.text }.joinToString("\n")
        settle()
        assertTrue(card.height > compactHeight)
        assertEquals(dialog.copyColumn.height, card.height - card.paddingTop - card.paddingBottom)
        assertEquals(dialog.copyColumn.height, card.getChildAt(1).height)
    }

    private val TvModalDialog.actions get() = exitButton.parent as LinearLayout
    private val TvModalDialog.card get() = actions.parent as LinearLayout
    private val TvModalDialog.copyColumn get() = card.getChildAt(0) as LinearLayout
    private val TvModalDialog.brandRow get() = copyColumn.getChildAt(0) as LinearLayout
    private val TvModalDialog.eyebrow get() = brandRow.getChildAt(1) as TextView
    private val TvModalDialog.titleView get() = requireNotNull(findViewById<TextView>(android.R.id.title))
    private val TvModalDialog.messageView get() = requireNotNull(findViewById<TextView>(android.R.id.message))

    private fun TvModalDialog.assertText(brand: String, title: String, message: String, cancel: String, exit: String) {
        assertEquals(brand, eyebrow.text.toString())
        assertEquals(title, titleView.text.toString())
        assertEquals(message, messageView.text.toString())
        assertEquals(cancel, cancelButton.text.toString())
        assertEquals(exit, exitButton.text.toString())
    }

    private fun TvModalDialog.assertGeometry(width: Int, height: Int) {
        val frame = card.parent as FrameLayout
        val w = activity.dp(width)
        val h = activity.dp(height)
        frame.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        frame.layout(0, 0, w, h)
        val context = card.context
        assertEquals(w, frame.getChildAt(0).width)
        assertEquals(h, frame.getChildAt(0).height)
        assertEquals(context.dp(544), card.width)
        assertEquals(context.dp(196), card.height)
        assertEquals(card.left, w - card.right)
        assertEquals(card.top, h - card.bottom)
        assertEquals(LinearLayout.HORIZONTAL, card.orientation)
        assertEquals(3, card.childCount)
        val divider = card.getChildAt(1)
        assertEquals(context.dp(1), divider.width)
        assertEquals(context.dp(124), divider.height)
        assertEquals(context.dp(16), divider.left - copyColumn.right)
        assertEquals(context.dp(24), actions.left - divider.right)
        val innerWidth = card.width - card.paddingLeft - card.paddingRight
        assertTrue(actions.width.toFloat() / innerWidth in 0.40f..0.42f)
        assertSame(actions, card.getChildAt(2))
        for (child in card.children) assertTrue(kotlin.math.abs(card.height - child.top - child.bottom) <= 1)
        for (parent in listOf(frame, card, actions)) {
            assertFalse(parent.clipChildren)
            assertFalse(parent.clipToPadding)
        }
        assertEquals(context.dp(32), card.paddingLeft)
        assertEquals(context.dp(32), card.paddingRight)
        assertEquals(context.dp(36), card.paddingTop)
        assertEquals(context.dp(36), card.paddingBottom)
        assertEquals(LinearLayout.VERTICAL, copyColumn.orientation)
        assertEquals(LinearLayout.HORIZONTAL, brandRow.orientation)
        assertSame(titleView, copyColumn.getChildAt(1))
        assertSame(messageView, copyColumn.getChildAt(2))
        assertEquals(context.dp(14), titleView.top - brandRow.bottom)
        assertEquals(context.dp(8), messageView.top - titleView.bottom)
        assertTrue(titleView.typeface.isBold)
        assertTrue(eyebrow.letterSpacing > 0f)
        for (label in listOf(eyebrow, titleView, messageView, exitButton, cancelButton)) {
            assertEquals(label.text.toString(), 1, label.lineCount)
            assertEquals(0, label.layout.getEllipsisCount(0))
            assertEquals(label.text.length, label.layout.getLineEnd(0))
        }
        assertEquals(LinearLayout.VERTICAL, actions.orientation)
        assertSame(exitButton, actions.getChildAt(0))
        assertSame(cancelButton, actions.getChildAt(1))
        assertSame(exitButton, currentFocus)
        assertEquals(exitButton.width, cancelButton.width)
        assertEquals(context.dp(12), cancelButton.top - exitButton.bottom)
        for (button in listOf(exitButton, cancelButton)) {
            assertEquals(context.dp(48), button.height)
            assertEquals(button.height / 2f, (button.background.current as GradientDrawable).cornerRadius, .01f)
            assertTrue(TvFocusRingController.isInstalled(button))
        }
    }

    private fun TvModalDialog.assertColors(light: Boolean) {
        val primary = if (light) 0xFF0F172A.toInt() else 0xFFF5F7FA.toInt()
        val muted = if (light) 0xFF64748B.toInt() else 0xFF94A3B8.toInt()
        val red = if (light) 0xFFDC2626.toInt() else 0xFFF87171.toInt()
        val surface = card.background as GradientDrawable
        assertEquals(if (light) Color.WHITE else 0xFF141B29.toInt(), surface.color!!.defaultColor)
        assertEquals(card.context.dp(24).toFloat(), surface.cornerRadius, .01f)
        assertEquals(card.context.dp(1), shadowOf(surface).strokeWidth)
        assertEquals(if (light) 0xFFE2E8F0.toInt() else 0x2EFFFFFF, shadowOf(surface).strokeColor)
        assertEquals(if (light) 0xFFE8EDF3.toInt() else 0xFF262F3F.toInt(), (card.getChildAt(1).background as ColorDrawable).color)
        val mark = brandRow.getChildAt(0) as ImageView
        assertNull(mark.background)
        assertFalse(mark.isFocusable)
        assertTrue(mark.drawable is VectorDrawable)
        assertEquals(R.drawable.tv_home_mark, shadowOf(mark.drawable).createdFromResId)
        assertEquals(mark.context.dp(20), mark.height)
        assertEquals(primary, mark.imageTintList!!.defaultColor)
        assertEquals(primary, titleView.currentTextColor)
        assertEquals(muted, eyebrow.currentTextColor)
        assertEquals(muted, messageView.currentTextColor)
        val exit = exitButton as MaterialButton
        assertEquals(MaterialButton.ICON_GRAVITY_TEXT_START, exit.iconGravity)
        assertEquals(exit.context.dp(18), exit.iconSize)
        assertTrue(exit.icon is VectorDrawable)
        assertEquals(R.drawable.tv_exit_door, shadowOf(requireNotNull(exit.icon)).createdFromResId)
        assertEquals(red, exit.iconTint!!.defaultColor)
        assertEquals(red, exit.currentTextColor)
        assertEquals(primary, cancelButton.currentTextColor)
        assertEquals(if (light) Color.WHITE else 0xFF354052.toInt(), (exit.background.current as GradientDrawable).color!!.defaultColor)
        assertEquals(if (light) 0xFFF1F5F9.toInt() else 0xFF1E2634.toInt(),
            (cancelButton.background.current as GradientDrawable).color!!.defaultColor)
    }

    @Test
    fun upAndDownFlyTheHollowRingWithinTheCardInBothThemes() {
        Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        for (theme in TvTheme.entries) {
            TvThemeManager.setTheme(prefs, theme)
            val dialog = openDialog()
            val decor = requireNotNull(dialog.window).decorView as ViewGroup
            val overlay = decor.children.filterIsInstance<TvFlyingFocusOverlay>().single()
            decor.dispatchWindowFocusChanged(true)
            settle()
            val area = Rect()
            assertTrue(dialog.card.getGlobalVisibleRect(area))
            area.left += dialog.card.getChildAt(1).right
            area.inset(activity.dp(4), activity.dp(4))
            val ink = if (theme == TvTheme.LIGHT) 0xFF0F172A.toInt() else Color.WHITE
            fun ringY(): Float {
                val tracks = mutableListOf<RectF>()
                overlay.draw(object : Canvas() {
                    override fun drawRoundRect(rect: RectF, rx: Float, ry: Float, paint: Paint) {
                        assertEquals(Paint.Style.STROKE, paint.style)
                        assertEquals(ink, paint.color or Color.BLACK)
                        val half = paint.strokeWidth / 2
                        val bounds = RectF(rect).apply { inset(-half, -half) }
                        assertTrue("Ring $bounds outside $area", RectF(area).contains(bounds))
                        tracks.add(bounds)
                    }
                })
                assertEquals(4, tracks.size)
                return tracks.last().centerY()
            }
            decor.viewTreeObserver.dispatchOnPreDraw()
            val start = ringY()
            val step = dialog.cancelButton.top - dialog.exitButton.top
            for ((direction, button) in listOf(View.FOCUS_DOWN to dialog.cancelButton, View.FOCUS_UP to dialog.exitButton)) {
                // ViewRootImpl performs this focus search after an unhandled direction key.
                assertSame(button, dialog.currentFocus!!.focusSearch(direction))
                // A paused looper can drain the entire lift in one idle. Inspect actual pre-draws.
                val frames = mutableListOf<Float>()
                val recorder = ViewTreeObserver.OnPreDrawListener { frames.add(ringY()); true }
                decor.viewTreeObserver.addOnPreDrawListener(recorder)
                assertTrue(button.requestFocus(direction))
                decor.viewTreeObserver.dispatchOnPreDraw()
                settle()
                decor.viewTreeObserver.dispatchOnPreDraw()
                decor.viewTreeObserver.removeOnPreDrawListener(recorder)
                assertTrue("start=$start step=$step frames=$frames", frames.any { it > start && it < start + step })
                assertEquals(if (direction == View.FOCUS_DOWN) start + step else start, ringY(), .01f)
                assertEquals(1.025f, button.scaleX, .001f)
                assertEquals(1.025f, button.scaleY, .001f)
            }
            back.dismiss()
            controller.windowFocusChanged(true)
            settle()
        }
    }

    private val TvModalDialog.cancelButton get() = requireNotNull(findViewById<Button>(android.R.id.button2))
    private val TvModalDialog.exitButton get() = requireNotNull(findViewById<Button>(android.R.id.button1))

    private fun pressBack() {
        assertTrue(back.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)))
        assertTrue(back.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK)))
    }

    private fun openDialog(): TvModalDialog {
        pressBack()
        settle()
        return shownDialog()
    }

    private fun shownDialog() = (ShadowDialog.getLatestDialog() as TvModalDialog).also { assertTrue(it.isShowing) }

    private fun settle() = looper.idleFor(300, TimeUnit.MILLISECONDS)
}
