package org.videolan.television.ui.nativeview

import android.app.Activity
import android.app.Application
import android.graphics.Rect
import android.os.Looper
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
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
import org.videolan.vlc.gui.tv.infuse.TvFocusRingController

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE, application = Application::class, qualifiers = "w960dp-h540dp-land-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
class TvPressFeedbackTest {
    private val owner = Robolectric.buildActivity(Activity::class.java).setup()
    private val activity = owner.get()
    private val window = activity.window
    private val original = window.callback
    private val card = FrameLayout(activity).apply { isFocusableInTouchMode = true }
    private val cover = View(activity)
    private var clicks = 0

    init {
        card.setOnClickListener { clicks++ }
        card.addView(cover, FrameLayout.LayoutParams(160, 90))
        TvFocusRingController.target(card, cover, 14f)
        val root = FrameLayout(activity)
        root.addView(card, FrameLayout.LayoutParams(160, 128).apply { leftMargin = 64; topMargin = 64 })
        activity.setContentView(root)
        TvFocusRingController.install(window)
        TvFocusRingController.install(window)
        owner.windowFocusChanged(true)
        assertTrue(card.requestFocus())
        idle(48)
        cover.scaleX = 1.06f
        cover.scaleY = 1.06f
    }

    private fun idle(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS)

    private fun key(code: Int, action: Int, repeat: Int = 0) =
        requireNotNull(window.callback).dispatchKeyEvent(KeyEvent(0L, 0L, action, code, repeat))

    @Test
    fun allConfirmKeysCompressOnlyTheCoverAndPreserveExistingListeners() {
        val events = mutableListOf<Int>()
        card.setOnKeyListener { _, _, event -> events.add(event.action); false }
        for (code in listOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER)) {
            assertTrue(key(code, KeyEvent.ACTION_DOWN))
            idle(112)
            assertEquals(1f, card.scaleX, 0f)
            assertEquals(1.06f * .96f, cover.scaleX, .001f)
            assertEquals(cover.scaleX, cover.scaleY, 0f)
            assertTrue(key(code, KeyEvent.ACTION_UP))
            idle(176)
            assertEquals(1.06f, cover.scaleX, .001f)
        }
        assertEquals(3, clicks)
        assertEquals(listOf(0, 1, 0, 1, 0, 1), events)
        TvFocusRingController.uninstall(window)
        assertSame(original, window.callback)
    }

    @Test
    fun consumedKeysStillAnimateOnceAndComposeWithAnUnfinishedLift() {
        var count = 0
        card.setOnKeyListener { _, _, _ -> count++; true }
        cover.scaleX = 1f
        cover.scaleY = 1f
        InfuseFocusAnimator.applyCardLift(cover, true)
        idle(48)
        assertTrue(key(KeyEvent.KEYCODE_ENTER, KeyEvent.ACTION_DOWN))
        idle(48)
        assertTrue(key(KeyEvent.KEYCODE_ENTER, KeyEvent.ACTION_DOWN, 1))
        idle(160)
        assertEquals(1.06f * .96f, cover.scaleX, .001f)
        assertTrue(key(KeyEvent.KEYCODE_ENTER, KeyEvent.ACTION_UP))
        idle(176)
        assertEquals(1.06f, cover.scaleX, .001f)
        assertEquals(3, count)
        assertEquals(0, clicks)
    }

    @Test
    fun sameFrameTapDispatchesImmediatelyAndMovingFocusWhileHeldReleasesTheOldCard() {
        // Robolectric may drain the entire animation in a single idle call. Inspect actual
        // pre-draw frames so an invisible tap or a missing rebound still fails this test.
        var smallest = cover.scaleX
        val frames = android.view.ViewTreeObserver.OnPreDrawListener {
            smallest = minOf(smallest, cover.scaleX)
            true
        }
        cover.viewTreeObserver.addOnPreDrawListener(frames)
        key(KeyEvent.KEYCODE_ENTER, KeyEvent.ACTION_DOWN)
        key(KeyEvent.KEYCODE_ENTER, KeyEvent.ACTION_UP)
        assertEquals(1, clicks)
        idle(192)
        cover.viewTreeObserver.removeOnPreDrawListener(frames)
        assertEquals(1.06f * .96f, smallest, .006f)
        assertEquals(1.06f, cover.scaleX, .001f)

        val next = View(activity).apply { isFocusableInTouchMode = true }
        (card.parent as FrameLayout).addView(next, FrameLayout.LayoutParams(80, 48))
        key(KeyEvent.KEYCODE_ENTER, KeyEvent.ACTION_DOWN)
        idle(112)
        assertEquals(1.06f * .96f, cover.scaleX, .001f)
        assertTrue(next.requestFocus())
        idle(32)
        assertEquals(1.06f, cover.scaleX, .001f)
        assertEquals(1f, next.scaleX, 0f)
        key(KeyEvent.KEYCODE_ENTER, KeyEvent.ACTION_UP)
        assertEquals(1, clicks)
    }

    @Test
    fun touchCancelWindowFocusLossAndUninstallAlwaysRestoreTheScale() {
        val bounds = Rect()
        assertTrue(card.getGlobalVisibleRect(bounds))
        val events = mutableListOf<Int>()
        card.setOnTouchListener { _, event -> events.add(event.actionMasked); true }
        fun touch(action: Int) {
            val event = MotionEvent.obtain(0L, 0L, action, bounds.exactCenterX(), bounds.exactCenterY(), 0)
            try {
                assertTrue(requireNotNull(window.callback).dispatchTouchEvent(event))
            } finally {
                event.recycle()
            }
        }
        touch(MotionEvent.ACTION_DOWN)
        idle(112)
        assertEquals(1.06f * .96f, cover.scaleX, .001f)
        touch(MotionEvent.ACTION_CANCEL)
        idle(176)
        assertEquals(1.06f, cover.scaleX, .001f)
        assertEquals(listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_CANCEL), events)
        key(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.ACTION_DOWN)
        idle(112)
        assertEquals(1.06f * .96f, cover.scaleX, .001f)
        requireNotNull(window.callback).onWindowFocusChanged(false)
        assertEquals(1.06f, cover.scaleX, .001f)
        requireNotNull(window.callback).onWindowFocusChanged(true)
        key(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.ACTION_DOWN)
        idle(112)
        TvFocusRingController.uninstall(window)
        assertEquals(1.06f, cover.scaleX, .001f)
        assertSame(original, window.callback)
        assertEquals(0, clicks)
    }
}
