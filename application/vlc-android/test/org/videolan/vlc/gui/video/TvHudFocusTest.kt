package org.videolan.vlc.gui.video

import android.app.Activity
import android.app.Application
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import io.mockk.every
import io.mockk.mockk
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
import org.robolectric.annotation.LooperMode
import org.robolectric.util.ReflectionHelpers
import org.videolan.vlc.R
import org.videolan.vlc.gui.tv.glass.TvDialogBlurHelper
import org.videolan.vlc.gui.tv.infuse.TvFlyingFocusOverlay
import org.videolan.vlc.gui.tv.infuse.TvFocusRingController
import org.videolan.vlc.gui.tv.infuse.styleInfuseControl
import org.videolan.vlc.gui.tvUiInflater
import org.videolan.vlc.gui.view.TvPlayerDrawer
import org.videolan.vlc.gui.view.requestDrawerFocus

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class, qualifiers = "w960dp-h540dp-land-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
class TvHudFocusTest {
    // Forward only the player's HUD Back branch. The next press must reach the host.
    class HudHost : Activity() {
        var overlay: VideoPlayerOverlayDelegate? = null

        @Suppress("OVERRIDE_DEPRECATION", "DEPRECATION")
        override fun onBackPressed() {
            val delegate = overlay
            if (delegate?.isTvHudVisible == true) delegate.hideOverlay(fromUser = true)
            else super.onBackPressed()
        }
    }

    private val controller = Robolectric.buildActivity(HudHost::class.java).setup()
    private val activity = controller.get()
    private val host = FrameLayout(activity)
    private val outside = View(activity)
    private val hud = activity.tvUiInflater().inflate(R.layout.player_tv_hud, host, false)
    private val bottom = hud.findViewById<ViewGroup>(R.id.tv_hud_bottom)
    private val play = hud.findViewById<View>(R.id.tv_hud_play)
    private val seek = hud.findViewById<View>(R.id.tv_hud_seek)
    private val options = hud.findViewById<View>(R.id.tv_hud_options)
    private val panel = hud.findViewById<TvPlayerInfusePanel>(R.id.tv_infuse_panel)
    private var drawer: TvPlayerDrawer? = null
    private val focus = TvHudFocus(activity.window, play, bottom) { !panel.isOpen && drawer?.isShown != true }
    private val looper = shadowOf(Looper.getMainLooper())
    private val player by lazy { mockk<VideoPlayerActivity>(relaxUnitFun = true) }
    private val overlay by lazy { VideoPlayerOverlayDelegate(player) }
    private lateinit var ring: TvFlyingFocusOverlay

    init {
        host.addView(outside)
        host.addView(hud)
        activity.setContentView(host)
        controller.windowFocusChanged(true)
        shadowOf(Looper.getMainLooper()).idle()
    }

    @After fun destroy() { controller.pause().stop().destroy() }

    private fun showHud() {
        hud.visibility = View.VISIBLE
        focus.setActive(true)
    }

    private fun hideHud() {
        hud.visibility = View.GONE
        focus.setActive(false)
    }

    private fun focusOutside() {
        outside.isFocusableInTouchMode = true
        assertTrue(outside.requestFocus())
    }

    private fun installPlayerOverlay(locked: Boolean = false) {
        val handler = Handler(Looper.getMainLooper()) { message ->
            if (message.what == VideoPlayerActivity.FADE_OUT) overlay.onHudFadeOut()
            true
        }
        every { player.handler } returns handler
        every { player.window } returns activity.window
        every { player.overlayDelegate } returns overlay
        every { player.isTv } returns true
        every { player.isLocked } returns locked
        every { player.isNavMenu } returns true // Skip unrelated system bar updates.
        every { player.isLocalTvHudPlayback } returns false
        every { player.getSystemService(Context.ACCESSIBILITY_SERVICE) } returns null
        every { player.service } returns null
        activity.overlay = overlay
        // Start with an opaque, fully presented control before testing handoff motion.
        Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        TvFocusRingController.install(activity.window)
        val decor = activity.window.decorView as ViewGroup
        ring = decor.getChildAt(decor.childCount - 1) as TvFlyingFocusOverlay
    }

    private fun showPlayerHud(): TvPlayerHudDelegate {
        installPlayerOverlay()
        showHud()
        // Supply an already inflated HUD and a real Activity for the video backdrop,
        // bypassing the playback service and ViewStub normally used to create them.
        TvDialogBlurHelper.attach(activity, hud as ConstraintLayout, video = true)
        val delegate = TvPlayerHudDelegate(player, hud)
        ReflectionHelpers.setField(overlay, "tvHud", delegate)
        assertTrue(play.requestDrawerFocus())
        looper.idleFor(320, TimeUnit.MILLISECONDS)
        assertEquals(play.width * play.scaleX, strokes()[2].width(), .001f)
        Settings.Global.putFloat(activity.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        return delegate
    }

    private fun strokes(preDraw: Boolean = true): List<RectF> {
        if (preDraw) ring.viewTreeObserver.dispatchOnPreDraw()
        val bounds = mutableListOf<RectF>()
        ring.draw(object : Canvas() {
            override fun drawRoundRect(rect: RectF, rx: Float, ry: Float, paint: Paint) {
                bounds.add(RectF(rect))
            }
        })
        return bounds
    }

    // A single idleFor can run a whole ViewPropertyAnimator. Observe the actual
    // pre-draws after layout and after the overlay has sampled each frame.
    private fun flightFrames(changeFocus: () -> Unit): List<RectF> {
        val frames = mutableListOf<RectF>()
        val observer = ViewTreeObserver.OnPreDrawListener {
            strokes(preDraw = false).getOrNull(2)?.let(frames::add)
            true
        }
        ring.viewTreeObserver.addOnPreDrawListener(observer)
        try {
            changeFocus()
            looper.idleFor(340, TimeUnit.MILLISECONDS)
        } finally {
            ring.viewTreeObserver.removeOnPreDrawListener(observer)
        }
        return frames
    }

    @Test fun backHidesTheRingOnTheFirstFrameAndTheNextBackReachesTheHost() {
        showPlayerHud()
        fun back() {
            val callback = requireNotNull(activity.window.callback)
            callback.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
            callback.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))
        }
        back()
        assertFalse(activity.isFinishing)
        assertEquals(View.GONE, hud.visibility)
        assertFalse(hud.hasFocus())
        assertTrue(strokes(preDraw = false).isEmpty())
        assertTrue(strokes().isEmpty())
        back()
        assertTrue(activity.isFinishing)
        assertTrue(strokes().isEmpty())
    }

    @Test fun autoHideNeverDrawsTheOldRingDuringTheHandoff() {
        showPlayerHud()
        overlay.scheduleTvHudTimeout(50)
        looper.idleFor(49, TimeUnit.MILLISECONDS)
        assertEquals(4, strokes().size)
        looper.idleFor(1, TimeUnit.MILLISECONDS)
        assertEquals(View.GONE, hud.visibility)
        var previous = 0L
        for (ms in listOf(0L, 100L, 219L, 220L)) {
            looper.idleFor(ms - previous, TimeUnit.MILLISECONDS)
            assertTrue("Unexpected stroke at ${ms}ms", strokes().isEmpty())
            previous = ms
        }
    }

    @Test fun autoHideAlsoClearsTheStandaloneUnlockButton() {
        installPlayerOverlay(locked = true)
        val unlock = activity.tvUiInflater().inflate(R.layout.tv_player_unlock, host, false) as TextView
        every { player.findViewById<TextView>(R.id.tv_player_unlock) } returns unlock
        host.addView(unlock)
        unlock.visibility = View.VISIBLE
        assertTrue(unlock.requestDrawerFocus())
        looper.idleFor(200, TimeUnit.MILLISECONDS)
        assertEquals(4, strokes().size)
        overlay.onHudFadeOut()
        assertEquals(View.GONE, unlock.visibility)
        assertTrue(strokes(preDraw = false).isEmpty())
        looper.idleFor(100, TimeUnit.MILLISECONDS)
        assertTrue(strokes().isEmpty())
    }

    @Test fun queueTakingFocusAfter200msStillFliesFromTheLastPresentedHudRectangle() {
        showPlayerHud()
        val queue = TvPlayerDrawer(activity, "Queue") {}
        val item = View(activity)
        queue.body.addView(item, ViewGroup.LayoutParams(-1, 60))
        val origin = strokes()
        overlay.hideOverlay(fromUser = true)
        assertTrue(strokes().isEmpty())
        queue.mount(host)
        looper.idleFor(200, TimeUnit.MILLISECONDS)
        assertTrue(strokes().isEmpty())
        val flight = flightFrames {
            item.isFocusable = true
            assertTrue(item.requestDrawerFocus())
            assertEquals(origin, strokes())
        }
        val end = strokes()[2].centerX()
        assertTrue(flight.any { origin[2].centerX() < it.centerX() && it.centerX() < end })
        assertSame(item, activity.window.currentFocus)
        queue.unmount()
    }

    @Test fun openingAndClosingTheFourTabPanelKeepsBothFlights() {
        val delegate = showPlayerHud()
        val atPlay = strokes()[2]
        val opening = flightFrames { delegate.openPanel(TvInfuseEntry.Menu, play) }
        assertTrue(panel.hasFocus())
        val atTab = strokes()[2]
        assertEquals(atPlay, opening.first())
        assertTrue(opening.any { atTab.centerY() < it.centerY() && it.centerY() < atPlay.centerY() })
        val closing = flightFrames { assertTrue(overlay.closeTvInfusePanel()) }
        assertSame(play, activity.window.currentFocus)
        assertEquals(atTab, closing.first())
        assertTrue(closing.any { atTab.centerY() < it.centerY() && it.centerY() < atPlay.centerY() })
        assertEquals(atPlay, strokes()[2])
    }

    @Test fun firstShowAndShowAfterHidingDefaultToPlay() {
        assertEquals(View.GONE, hud.visibility)
        assertNull(activity.window.currentFocus)
        showHud()
        focus.ensureFocus()
        assertSame(play, activity.window.currentFocus)
        shadowOf(Looper.getMainLooper()).idle()
        assertSame(play, activity.window.currentFocus)
        assertTrue(play.width > 0 && play.width == play.height)

        assertTrue(options.requestDrawerFocus())
        hideHud()
        focus.ensureFocus()
        assertFalse(hud.hasFocus())
        showHud()
        focus.ensureFocus()
        assertSame(play, activity.window.currentFocus)
    }

    @Test fun playReceivesACircularFocusRingAfterReshow() {
        play.styleInfuseControl()
        TvFocusRingController.install(activity.window)
        val decor = activity.window.decorView as ViewGroup
        val ring = decor.getChildAt(decor.childCount - 1) as TvFlyingFocusOverlay
        showHud()
        assertTrue(options.requestDrawerFocus())
        val looper = shadowOf(Looper.getMainLooper())
        looper.idle()
        hideHud()
        looper.idle()
        showHud()
        focus.ensureFocus()
        looper.idleFor(350, TimeUnit.MILLISECONDS)
        assertSame(play, activity.window.currentFocus)
        decor.viewTreeObserver.dispatchOnPreDraw()
        var drewCircle = false
        ring.draw(object : Canvas() {
            override fun drawRoundRect(rect: RectF, rx: Float, ry: Float, paint: Paint) {
                if (paint.style != Paint.Style.STROKE || paint.alpha != 255) return
                assertEquals(rect.width(), rect.height(), .01f)
                assertEquals(rect.width() / 2f, rx, .01f)
                assertEquals(rx, ry, .01f)
                drewCircle = true
            }
        })
        assertTrue(drewCircle)
    }

    @Test fun outsideOrDisabledFocusFallsBackOnlyWhenPlayIsAvailable() {
        focusOutside()
        showHud()
        play.isEnabled = false
        focus.ensureFocus()
        assertSame(outside, activity.window.currentFocus)
        play.isEnabled = true
        focus.ensureFocus()
        assertSame(play, activity.window.currentFocus)
        assertTrue(options.requestDrawerFocus())
        options.isEnabled = false
        focus.ensureFocus()
        assertSame(play, activity.window.currentFocus)
    }

    @Test fun onlyRetriesAFailedRequestAfterLayoutWhenStillNeeded() {
        focusOutside()
        showHud()
        bottom.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        focus.ensureFocus()
        assertSame(outside, activity.window.currentFocus)
        bottom.descendantFocusability = ViewGroup.FOCUS_BEFORE_DESCENDANTS
        shadowOf(Looper.getMainLooper()).idle()
        assertSame(play, activity.window.currentFocus)
    }

    @Test fun explicitSeekOrButtonFocusSurvivesRefreshAndPendingLayout() {
        showHud()
        focus.ensureFocus()
        assertTrue(seek.requestDrawerFocus())
        shadowOf(Looper.getMainLooper()).idle()
        focus.ensureFocus()
        assertSame(seek, activity.window.currentFocus)
        assertTrue(options.requestDrawerFocus())
        focus.ensureFocus()
        assertSame(options, activity.window.currentFocus)
    }

    @Test fun panelOpeningBeforeLayoutKeepsFocusUntilClosed() {
        showHud()
        focus.ensureFocus()
        panel.open(TvInfuseEntry.Menu, TvPlaybackDetails(), loading = true)
        assertTrue(panel.hasFocus())
        focus.ensureFocus()
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(panel.hasFocus())
        panel.close(animateClose = true)
        focus.ensureFocus()
        assertSame(play, activity.window.currentFocus)
    }

    @Test fun drawerKeepsFocusThroughHudExitAndPlayResumesOnReveal() {
        val queue = TvPlayerDrawer(activity, "Queue") {}
        val item = View(activity).apply { isFocusable = true }
        queue.body.addView(item, ViewGroup.LayoutParams(-1, 60))
        showHud()
        focus.ensureFocus()
        drawer = queue
        queue.mount(host)
        assertTrue(item.requestDrawerFocus())
        focus.ensureFocus()
        shadowOf(Looper.getMainLooper()).idle()
        assertSame(item, activity.window.currentFocus)
        hideHud()
        assertSame(item, activity.window.currentFocus)
        queue.unmount()
        drawer = null
        showHud()
        focus.ensureFocus()
        assertSame(play, activity.window.currentFocus)
    }

    @Test fun dialogWindowBlocksFocusUntilPlayerRegainsWindowFocus() {
        focusOutside()
        controller.windowFocusChanged(false)
        showHud()
        focus.ensureFocus()
        assertSame(outside, activity.window.currentFocus)
        controller.windowFocusChanged(true)
        focus.ensureFocus()
        assertSame(play, activity.window.currentFocus)
    }

    @Test fun legacyUpperRowIsProtectedAndCannotKeepFocusDuringExit() {
        val upper = FrameLayout(activity)
        val action = View(activity).apply { isFocusable = true }
        upper.addView(action)
        host.addView(upper)
        showHud()
        val legacy = TvHudFocus(activity.window, play, bottom, upper) { true }
        assertTrue(action.requestDrawerFocus())
        legacy.ensureFocus()
        assertSame(action, activity.window.currentFocus)
        legacy.setActive(false)
        assertFalse(upper.hasFocus() || bottom.hasFocus())
        assertFalse(seek.requestDrawerFocus())
        legacy.setActive(true)
        legacy.ensureFocus()
        assertSame(play, activity.window.currentFocus)
    }
}
