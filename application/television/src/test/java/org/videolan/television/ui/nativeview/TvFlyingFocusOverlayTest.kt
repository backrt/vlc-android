package org.videolan.television.ui.nativeview

import android.app.Activity
import android.app.Application
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.animation.AnimationUtils
import android.widget.FrameLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.videolan.vlc.gui.tv.infuse.InfuseSurfaceDrawables
import org.videolan.vlc.gui.tv.infuse.InfuseTokens
import org.videolan.vlc.gui.tv.infuse.TvFlyingFocusOverlay
import org.videolan.vlc.gui.tv.infuse.TvFocusRingController
import org.videolan.vlc.gui.tv.infuse.TvTheme
import org.videolan.vlc.gui.tv.infuse.TvThemeManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE, application = Application::class, qualifiers = "w960dp-h540dp-land-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
class TvFlyingFocusOverlayTest {
    private val controller = Robolectric.buildActivity(Activity::class.java).setup()
    private val activity = controller.get()
    private val root = FrameLayout(activity)
    private val decor = activity.window.decorView as ViewGroup
    private val looper = shadowOf(Looper.getMainLooper())
    private val overlay: TvFlyingFocusOverlay

    init {
        Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        activity.setContentView(root)
        TvFocusRingController.install(activity.window)
        TvFocusRingController.install(activity.window)
        controller.windowFocusChanged(true)
        looper.idle()
        overlay = decor.getChildAt(decor.childCount - 1) as TvFlyingFocusOverlay
    }

    private data class Stroke(val bounds: RectF, val radius: Float, val width: Float, val alpha: Int, val color: Int, val radiusY: Float)

    private class Recorder : Canvas() {
        val strokes = mutableListOf<Stroke>()
        override fun drawRoundRect(rect: RectF, rx: Float, ry: Float, paint: Paint) {
            assertEquals(Paint.Style.STROKE, paint.style)
            strokes.add(Stroke(RectF(rect), rx, paint.strokeWidth, paint.alpha, paint.color, ry))
        }

        override fun drawRoundRect(left: Float, top: Float, right: Float, bottom: Float, rx: Float, ry: Float, paint: Paint) {
            drawRoundRect(RectF(left, top, right, bottom), rx, ry, paint)
        }
    }

    private fun strokes(): List<Stroke> {
        decor.viewTreeObserver.dispatchOnPreDraw()
        return Recorder().also(overlay::draw).strokes
    }

    private fun focus(view: View, width: Int = 140, height: Int = 48) {
        view.isFocusableInTouchMode = true
        root.addView(view, FrameLayout.LayoutParams(width, height).apply {
            if (width > 0) { leftMargin = 100; topMargin = 80 }
        })
        assertTrue(view.requestFocus())
        looper.idleFor(32, TimeUnit.MILLISECONDS)
    }

    private var downAt = 0L

    private fun direction(code: Int, repeat: Int = 0, action: Int = KeyEvent.ACTION_DOWN) {
        val now = SystemClock.uptimeMillis()
        if (action == KeyEvent.ACTION_DOWN && repeat == 0) downAt = now
        requireNotNull(activity.window.callback).dispatchKeyEvent(KeyEvent(downAt, now, action, code, repeat))
    }

    private fun rows(count: Int) = List(count) { i ->
        View(activity).apply {
            translationY = i * 60f
            setOnKeyListener { _, _, _ -> true }
        }.also { focus(it) }
    }

    @Test
    fun exactlyOneNonInteractiveOverlayDrawsTheTwoTracksAndTwoExternalHalos() {
        assertEquals(1, (0 until decor.childCount).count { decor.getChildAt(it) is TvFlyingFocusOverlay })
        assertFalse(overlay.isFocusable || overlay.isClickable || overlay.clipChildren || overlay.clipToPadding)
        assertTrue(overlay.translationZ > 0)
        val button = TextView(activity).apply {
            background = InfuseSurfaceDrawables(context).control()
            setTextColor(InfuseSurfaceDrawables.controlText())
        }
        focus(button)
        assertEquals(Color.WHITE, button.currentTextColor)
        assertEquals(InfuseTokens.FOCUS_SURFACE, (button.background.current as GradientDrawable).color?.defaultColor)
        val strokes = strokes()
        assertEquals(listOf(13, 32, 92, 255), strokes.map { it.alpha })
        val inner = strokes[2]
        assertEquals(1f, inner.width)
        assertEquals(24f, inner.radius)
        assertEquals(140f, inner.bounds.width())
        assertEquals(48f, inner.bounds.height())
        assertTrue(strokes.all { it.color or Color.BLACK == Color.WHITE })
        val edge = strokes.last()
        assertEquals(4f, edge.width)
        assertEquals(28.5f, edge.radius)
        assertEquals(149f, edge.bounds.width())
        assertEquals(57f, edge.bounds.height())
        assertEquals(2.5f, inner.bounds.left - edge.bounds.left - edge.width / 2)
        assertEquals(edge.bounds.left + edge.radius, inner.bounds.left + inner.radius)
        strokes.take(2).forEach {
            assertEquals(edge.bounds.left - edge.width / 2, it.bounds.left + it.width / 2)
        }
        assertFalse(button.defaultFocusHighlightEnabled)
    }

    @Test
    fun onePreDrawFollowsScrollParentTransformsAndArtworkWithoutTitleSpace() {
        val item = FrameLayout(activity)
        val art = View(activity)
        item.addView(art, FrameLayout.LayoutParams(100, 120))
        TvFocusRingController.target(item, art, 14f)
        focus(item, 100, 170)
        val before = strokes().last()
        assertEquals(129f, before.bounds.height())
        root.scrollTo(17, 11)
        item.translationX = .5f
        item.pivotX = 0f
        item.pivotY = 0f
        art.pivotX = 0f
        art.pivotY = 0f
        item.scaleX = 1.1f
        item.scaleY = 1.1f
        art.scaleX = 1.06f
        art.scaleY = 1.06f
        val after = strokes().last()
        assertEquals(before.bounds.left - 16.5f, after.bounds.left, .001f)
        assertEquals(before.bounds.top - 11f, after.bounds.top, .001f)
        assertEquals(100f * 1.1f * 1.06f + 9f, after.bounds.width(), .001f)
        assertEquals(120f * 1.1f * 1.06f + 9f, after.bounds.height(), .001f)
        assertEquals(14f * 1.1f * 1.06f + 4.5f, after.radius, .001f)
        item.alpha = 0f
        assertTrue(strokes().isEmpty())
        item.alpha = 1f
        item.removeView(art)
        assertTrue(strokes().isEmpty())
    }

    @Test
    fun smallCirclesNestedPillsAndCardOverridesHaveDistinctCorners() {
        val button = View(activity).apply { background = InfuseSurfaceDrawables(context).focusCircle() }
        focus(button, 40, 40)
        assertEquals(3.25f, strokes().last().width)
        assertEquals(23.625f, strokes().last().radius)
        assertEquals(2f, strokes().let { it[2].bounds.left - it.last().bounds.left - it.last().width * .5f })
        val pill = View(activity).apply {
            background = LayerDrawable(arrayOf(InsetDrawable(InfuseSurfaceDrawables(context).control(), 0)))
        }
        focus(pill)
        assertEquals(28.5f, strokes().last().radius)
        TvFocusRingController.radius(pill, 11f)
        assertEquals(15.5f, strokes().last().radius)
    }

    @Test
    fun favoriteUsesItsBackgroundAndRealPivotScaleAndLeavesNoCornersOutside() {
        val tile = View(activity).apply {
            background = InfuseSurfaceDrawables(context).favoriteTileBackground(InfuseTokens.TilePreset.MOVIES)
        }
        focus(tile, 218, 114)
        tile.scaleX = 1.06f
        tile.scaleY = 1.06f
        tile.translationX = .375f
        root.scaleX = 1.1f
        root.scaleY = .95f
        val tracks = strokes().takeLast(2)
        val inner = tracks.first()
        val outer = tracks.last()
        assertEquals(218f * 1.06f * 1.1f, inner.bounds.width(), .001f)
        assertEquals(114f * 1.06f * .95f, inner.bounds.height(), .001f)
        assertEquals(16f * 1.06f * 1.1f, inner.radius, .001f)
        assertEquals(16f * 1.06f * .95f, inner.radiusY, .001f)
        assertEquals(2.5f, inner.bounds.left - outer.bounds.left - outer.width * .5f, .001f)
        assertEquals(inner.bounds.left + inner.radius, outer.bounds.left + outer.radius, .001f)
        assertEquals(inner.bounds.bottom - inner.radiusY, outer.bounds.bottom - outer.radiusY, .001f)
    }

    @Test
    fun whiteThemeOnlyReversesTheInkOfTheSameFourStrokes() {
        val preferences = TvThemeManager.preferences(activity)
        focus(View(activity).apply { background = InfuseSurfaceDrawables(context).control() })
        val dark = strokes()
        TvThemeManager.setTheme(preferences, TvTheme.LIGHT)
        try {
            focus(View(activity).apply { background = InfuseSurfaceDrawables(context).control() })
            val tracks = strokes()
            assertEquals(listOf(13, 32, 92, 255), tracks.map { it.alpha })
            assertEquals(dark.map { it.copy(color = 0) }, tracks.map { it.copy(color = 0) })
            assertTrue(tracks.all { it.color or Color.BLACK == 0xFF0F172A.toInt() })
            assertEquals(2.5f, tracks[2].bounds.left - tracks[3].bounds.left - tracks[3].width * .5f)
        } finally {
            TvThemeManager.setTheme(preferences, TvTheme.DARK)
        }
    }

    @Test
    fun quickIndependentTapsStayVisiblePast100msAndScrollOffsetsTheFlightWithoutEndingIt() {
        val rows = rows(3)
        assertTrue(rows[0].requestFocus())
        val first = strokes()[2].bounds
        Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        direction(KeyEvent.KEYCODE_DPAD_DOWN)
        assertTrue(rows[1].requestFocus())
        direction(KeyEvent.KEYCODE_DPAD_DOWN, action = KeyEvent.ACTION_UP)
        strokes()
        looper.idleFor(45, TimeUnit.MILLISECONDS)
        val flying = strokes()[2].bounds
        assertTrue(flying.height() <= 1.06f * first.height() + .001f)
        assertTrue(flying.top < first.top + 60f)
        direction(KeyEvent.KEYCODE_DPAD_DOWN)
        assertTrue(rows[2].requestFocus())
        direction(KeyEvent.KEYCODE_DPAD_DOWN, action = KeyEvent.ACTION_UP)
        assertEquals(flying, strokes()[2].bounds)
        root.scrollTo(0, 21)
        assertEquals(flying.centerY() - 21f, strokes()[2].bounds.centerY(), .001f)
        val destination = first.centerY() + 120f - 21f
        looper.idleFor(112, TimeUnit.MILLISECONDS)
        val midway = strokes()[2].bounds
        assertTrue(midway.centerY() > flying.centerY() && midway.centerY() < destination)
        looper.idleFor(32, TimeUnit.MILLISECONDS)
        assertEquals(destination, strokes()[2].bounds.centerY(), .001f)
    }

    @Test
    fun scrollingUnderADifferentPaneDoesNotDragTheToolbarOrigin() {
        val toolbar = View(activity)
        focus(toolbar)
        val pane = FrameLayout(activity)
        val card = View(activity).apply { isFocusableInTouchMode = true }
        pane.addView(card, FrameLayout.LayoutParams(140, 48).apply { topMargin = 140; leftMargin = 100 })
        root.addView(pane, FrameLayout.LayoutParams(480, 260).apply { topMargin = 150 })
        looper.idleFor(32, TimeUnit.MILLISECONDS)
        assertTrue(toolbar.requestFocus())
        val start = strokes()[2].bounds
        Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        assertTrue(card.requestFocus())
        assertEquals(start, strokes()[2].bounds)
        pane.scrollTo(0, 56)
        assertEquals(start, strokes()[2].bounds)
        looper.idleFor(64, TimeUnit.MILLISECONDS)
        val moving = strokes()[2].bounds
        val targetY = start.centerY() + 150f + 140f - 80f - 56f
        assertTrue(moving.centerY() > start.centerY() && moving.centerY() < targetY)
        looper.idleFor(180, TimeUnit.MILLISECONDS)
        assertEquals(targetY, strokes()[2].bounds.centerY(), .001f)
    }

    @Test
    fun windowRepeatEventsFollowEachRowWithoutStretchingOrLosingScrollOffsets() {
        val rows = rows(6)
        assertTrue(rows.first().requestFocus())
        val first = strokes()[2].bounds
        Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        for (index in 1..rows.lastIndex) {
            direction(KeyEvent.KEYCODE_DPAD_DOWN, repeat = index - 1)
            assertTrue(rows[index].requestFocus())
            val start = strokes()[2].bounds
            root.scrollBy(0, 8)
            assertEquals(start.centerY() - 8f, strokes()[2].bounds.centerY(), .001f)
            looper.idleFor(45, TimeUnit.MILLISECONDS)
            val frame = strokes()[2].bounds
            assertTrue(frame.height() <= first.height() * 1.08f)
            assertTrue(frame.width() <= first.width() * 1.08f)
            val lag = first.centerY() + index * 60f - root.scrollY - frame.centerY()
            if (index > 1) assertTrue("remaining distance = $lag", lag in 1f..15f)
        }
        direction(KeyEvent.KEYCODE_DPAD_DOWN, action = KeyEvent.ACTION_UP)
        looper.idleFor(48, TimeUnit.MILLISECONDS)
        assertEquals(first.centerY() + 300f - root.scrollY, strokes()[2].bounds.centerY(), .001f)
    }

    @Test
    fun settlingRecyclerKeepsTheFullSinglePressFlightRelativeToItsMovingRow() {
        val list = RecyclerView(activity).apply {
            layoutManager = LinearLayoutManager(activity)
            adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
                override fun getItemCount() = 482
                override fun onCreateViewHolder(parent: ViewGroup, type: Int) =
                    object : RecyclerView.ViewHolder(View(activity).apply {
                        isFocusableInTouchMode = true
                        layoutParams = RecyclerView.LayoutParams(320, 48)
                    }) {}
                override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) = Unit
            }
        }
        root.addView(list, FrameLayout.LayoutParams(320, 240))
        looper.idleFor(32, TimeUnit.MILLISECONDS)
        assertTrue(list.getChildAt(0).requestFocus())
        val origin = strokes()[2].bounds.centerY()
        Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        looper.idleFor(160, TimeUnit.MILLISECONDS)
        val row = list.getChildAt(3)
        direction(KeyEvent.KEYCODE_DPAD_DOWN)
        assertTrue(row.requestFocus())
        list.smoothScrollBy(0, 96)
        assertEquals(RecyclerView.SCROLL_STATE_SETTLING, list.scrollState)
        // A single Robolectric idle can drain the entire smooth scroll. Sample actual frames
        // after the overlay has updated, measuring the remaining travel relative to the live row.
        val start = AnimationUtils.currentAnimationTimeMillis()
        val frames = mutableListOf<Pair<Long, Float>>()
        val recorder = ViewTreeObserver.OnPreDrawListener {
            if (row.top < 144 && list.scrollState == RecyclerView.SCROLL_STATE_SETTLING) {
                val ring = Recorder().also(overlay::draw).strokes[2].bounds
                frames += AnimationUtils.currentAnimationTimeMillis() - start to (origin + row.top - ring.centerY())
            }
            true
        }
        decor.viewTreeObserver.addOnPreDrawListener(recorder)
        assertEquals(origin, strokes()[2].bounds.centerY(), .001f)
        looper.idleFor(320, TimeUnit.MILLISECONDS)
        decor.viewTreeObserver.removeOnPreDrawListener(recorder)
        assertTrue(frames.any { (ms, gap) -> ms in 16L..80L && gap in 15f..140f })
        assertTrue(frames.any { (ms, gap) -> ms in 120L..155L && gap > 0f && gap < 10f })
        assertTrue(frames.any { (ms, gap) -> ms in 160L..220L && gap == 0f })
        assertTrue(row.top < 3 * 48)
        assertEquals(origin + row.top, strokes()[2].bounds.centerY(), .001f)
    }

    @Test
    fun confirmPulseBrightensTheHaloAndTracksThePressedArtworkThroughRelease() {
        val button = View(activity).apply {
            isClickable = true
            background = InfuseSurfaceDrawables(context).control()
        }
        focus(button)
        val idle = strokes()
        Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        val callback = activity.window.callback
        callback.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER))
        looper.idleFor(48, TimeUnit.MILLISECONDS)
        val pressed = strokes()
        assertTrue(pressed[0].alpha > idle[0].alpha && pressed[1].alpha > idle[1].alpha)
        assertTrue(button.scaleX < 1f)
        assertEquals(button.width * button.scaleX, pressed[2].bounds.width(), .001f)
        assertEquals(2.5f, pressed[2].bounds.left - pressed[3].bounds.left - pressed[3].width / 2, .001f)
        callback.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER))
        looper.idleFor(200, TimeUnit.MILLISECONDS)
        assertEquals(idle, strokes())
    }

    @Test
    fun videoContainersSurfacesSeekBarsAndOptedOutViewsNeverReceiveARing() {
        focus(FrameLayout(activity), -1, -1)
        assertTrue(strokes().isEmpty())
        for (view in listOf(SurfaceView(activity), TextureView(activity), SeekBar(activity),
            View(activity).apply { TvFocusRingController.disable(this) })) {
            focus(view)
            assertTrue(view.javaClass.name, strokes().isEmpty())
        }
    }

    @Test
    fun interruptedFlightUsesThePresentedRectangleEvenIfTheOldViewDetaches() {
        val left = View(activity)
        val right = View(activity).apply { translationX = 300f }
        focus(left)
        focus(right)
        assertTrue(left.requestFocus())
        val start = strokes().last()
        Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        looper.idleFor(160, TimeUnit.MILLISECONDS)
        assertTrue(right.requestFocus())
        assertEquals(start, strokes().last())
        looper.idleFor(64, TimeUnit.MILLISECONDS)
        val midway = strokes().last()
        assertTrue(midway.bounds.left > start.bounds.left && midway.bounds.left < start.bounds.left + 300f)
        assertTrue(left.requestFocus())
        assertEquals(midway.bounds.left, strokes().last().bounds.left, .001f)
        root.removeView(left)
        assertTrue(right.requestFocus())
        assertEquals(midway, strokes().last())
        looper.idleFor(240, TimeUnit.MILLISECONDS)
        assertEquals(start.bounds.centerX() + 300f, strokes().last().bounds.centerX(), .001f)
        assertEquals(255, strokes().last().alpha)
    }

    @Test
    fun gonePaneAnd200msWithoutFocusResumeFromTheLastDrawnCorners() {
        val left = View(activity).apply { TvFocusRingController.radius(this, 7f) }
        val right = View(activity).apply { translationX = 380f }
        focus(left)
        val start = strokes().last()
        Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        left.visibility = View.GONE
        left.clearFocus()
        strokes()
        looper.idleFor(200, TimeUnit.MILLISECONDS)
        root.addView(right, FrameLayout.LayoutParams(140, 48).apply { leftMargin = 100; topMargin = 80 })
        right.isFocusableInTouchMode = true
        right.layout(100, 80, 240, 128)
        assertTrue(right.requestFocus())
        assertEquals(start, strokes().last())
        looper.idleFor(80, TimeUnit.MILLISECONDS)
        val midway = strokes().last()
        assertTrue(midway.bounds.left > start.bounds.left && midway.bounds.left < start.bounds.left + 380f)
        assertEquals(255, midway.alpha)
    }

    @Test
    fun suppressingAnAlreadyHeldRingStopsDrawingNowWithoutRestartingItsClock() {
        val item = View(activity)
        focus(item)
        val start = strokes()
        assertEquals(4, start.size)
        item.isFocusable = false
        item.clearFocus()
        assertEquals(start, strokes())
        looper.idleFor(100, TimeUnit.MILLISECONDS)
        assertEquals(start, strokes())

        shadowOf(overlay).clearWasInvalidated()
        TvFocusRingController.suppressHandoffDrawing(root)
        assertTrue(shadowOf(overlay).wasInvalidated())
        assertTrue(Recorder().also(overlay::draw).strokes.isEmpty())
        assertTrue(strokes().isEmpty())
        looper.idleFor(119, TimeUnit.MILLISECONDS)
        assertTrue(strokes().isEmpty())
        looper.idleFor(1, TimeUnit.MILLISECONDS)
        Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        item.translationX = 320f
        item.isFocusableInTouchMode = true
        assertTrue(item.requestFocus())
        val enter = strokes().last()
        assertEquals(0, enter.alpha)
        assertEquals(start.last().bounds.centerX() + 320f, enter.bounds.centerX(), .001f)
    }

    @Test
    fun suppressionIsScopedToTheHidingSubtreeAndEndsWhenAnotherTargetTakesOver() {
        val hud = FrameLayout(activity)
        val control = View(activity).apply { isFocusableInTouchMode = true }
        hud.addView(control, FrameLayout.LayoutParams(110, 40))
        root.addView(hud, FrameLayout.LayoutParams(200, 100))
        val drawer = View(activity).apply { translationX = 480f }
        focus(drawer)
        val drawn = strokes()
        assertEquals(4, drawn.size)
        TvFocusRingController.suppressHandoffDrawing(hud)
        assertEquals(drawn, Recorder().also(overlay::draw).strokes)

        // A newly focused HUD may disappear before its first pre-draw.
        assertTrue(control.requestFocus())
        drawer.isFocusable = false
        TvFocusRingController.suppressHandoffDrawing(hud)
        hud.visibility = View.GONE
        assertTrue(strokes().isEmpty())
        drawer.isFocusableInTouchMode = true
        assertTrue(drawer.requestFocus())
        assertEquals(drawn, strokes())
        drawer.visibility = View.GONE
        drawer.clearFocus()
        TvFocusRingController.suppressHandoffDrawing(hud)
        assertEquals(drawn, strokes())
        looper.idleFor(219, TimeUnit.MILLISECONDS)
        assertEquals(drawn, strokes())
        looper.idleFor(1, TimeUnit.MILLISECONDS)
        assertTrue(strokes().isEmpty())
    }

    @Test
    fun losingWindowFocusDiscardsASuppressedOriginBeforeTheDeadline() {
        val item = View(activity)
        focus(item)
        val start = strokes().last()
        TvFocusRingController.suppressHandoffDrawing(item)
        item.visibility = View.GONE
        assertTrue(strokes().isEmpty())
        controller.windowFocusChanged(false)
        Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        item.translationX = 280f
        item.visibility = View.VISIBLE
        assertTrue(item.requestFocus())
        controller.windowFocusChanged(true)
        val restored = strokes().last()
        assertTrue(restored.alpha < 255)
        assertEquals(start.bounds.centerX() + 280f, restored.bounds.centerX(), .001f)
    }

    @Test
    fun expiredFocusGapAndWindowLossBothRequireANewEntrance() {
        val item = View(activity)
        focus(item)
        val start = strokes().last()
        Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        item.isFocusable = false
        item.clearFocus()
        strokes()
        looper.idleFor(250, TimeUnit.MILLISECONDS)
        assertTrue(strokes().isEmpty())
        item.translationX = 180f
        item.isFocusableInTouchMode = true
        assertTrue(item.requestFocus())
        val enter = strokes().last()
        assertEquals(0, enter.alpha)
        assertEquals(start.bounds.centerX() + 180f, enter.bounds.centerX(), .001f)
        looper.idleFor(160, TimeUnit.MILLISECONDS)
        assertEquals(255, strokes().last().alpha)
        controller.windowFocusChanged(false)
        assertTrue(strokes().isEmpty())
        item.translationX = 280f
        controller.windowFocusChanged(true)
        val restored = strokes().last()
        assertTrue(restored.alpha < 255)
        assertEquals(start.bounds.centerX() + 280f, restored.bounds.centerX(), .001f)
    }

    @Test
    fun cardFallbackIsSuppressedEvenWhenTheManagedWindowLosesFocus() {
        val card = FrameLayout(activity).apply { foreground = InfuseSurfaceDrawables(context).cardFocusOutline() }
        focus(card)
        card.foreground.setBounds(0, 0, card.width, card.height)
        fun localStrokes() = Recorder().also { card.foreground.draw(it) }.strokes
        assertTrue(localStrokes().isEmpty())
        controller.windowFocusChanged(false)
        assertTrue(localStrokes().isEmpty())
        controller.windowFocusChanged(true)
        TvFocusRingController.uninstall(activity.window)
        assertEquals(4f, localStrokes().single().width)
        TvFocusRingController.install(activity.window)
        assertTrue(localStrokes().isEmpty())
    }

    @Test
    fun windowFocusLossHidesImmediatelyAndUninstallReleasesTheOverlay() {
        val view = View(activity)
        focus(view)
        assertEquals(4, strokes().size)
        controller.windowFocusChanged(false)
        assertTrue(Recorder().also(overlay::draw).strokes.isEmpty())
        assertTrue(strokes().isEmpty())
        assertTrue(TvFocusRingController.isInstalled(view))
        controller.windowFocusChanged(true)
        assertEquals(4, strokes().size)
        TvFocusRingController.uninstall(activity.window)
        assertFalse(TvFocusRingController.isInstalled(view))
        assertFalse(overlay.isAttachedToWindow)
        assertTrue(strokes().isEmpty())
    }

    @Test
    fun dialogFragmentsInstallInTheirOwnWindowAndUnbindOnDismiss() {
        val owner = Robolectric.buildActivity(FragmentActivity::class.java).setup().get()
        TvFocusRingController.observeDialogs(owner)
        val dialog = DialogFragment()
        dialog.showNow(owner.supportFragmentManager, "ring")
        val window = requireNotNull(dialog.requireDialog().window)
        assertTrue(TvFocusRingController.isInstalled(window.decorView))
        val ring = (window.decorView as ViewGroup).let { it.getChildAt(it.childCount - 1) }
        assertTrue(ring is TvFlyingFocusOverlay)
        dialog.dismissNow()
        looper.idle()
        assertFalse(ring.isAttachedToWindow)
        TvFocusRingController.stopObservingDialogs(owner)
        val second = DialogFragment()
        second.showNow(owner.supportFragmentManager, "without")
        assertFalse(TvFocusRingController.isInstalled(requireNotNull(second.requireDialog().window).decorView))
        second.dismissNow()
    }
}
