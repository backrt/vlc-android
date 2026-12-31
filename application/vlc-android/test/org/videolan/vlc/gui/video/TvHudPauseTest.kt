package org.videolan.vlc.gui.video

import android.app.Application
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.media.AudioManager
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.addCallback
import androidx.appcompat.widget.ViewStubCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.MutableLiveData
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.util.ReflectionHelpers
import org.videolan.libvlc.MediaPlayer
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.resources.AppContextProvider
import org.videolan.tools.Settings
import org.videolan.vlc.PlaybackService
import org.videolan.vlc.R
import org.videolan.vlc.gui.tv.infuse.TvFlyingFocusOverlay
import org.videolan.vlc.gui.tv.infuse.TvFocusRingController
import org.videolan.vlc.media.Progress

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class, qualifiers = "en-rUS-w960dp-h540dp-land-mdpi")
@LooperMode(LooperMode.Mode.PAUSED)
class TvHudPauseTest {
    // Drive LiveData independently of AppCompat's saved state and the native player startup.
    class HudPlayer : VideoPlayerActivity() {
        private val hudLifecycle: LifecycleRegistry? = LifecycleRegistry(this)
        override val lifecycle: Lifecycle get() = hudLifecycle ?: super.lifecycle
    }

    private val controller = Robolectric.buildActivity(HudPlayer::class.java)
    private val player = controller.get()
    private val overlay = player.overlayDelegate
    private val service = mockk<PlaybackService>(relaxed = true)
    private val looper = shadowOf(Looper.getMainLooper())
    private val progress = MutableLiveData(Progress())
    private val originalDelay = Settings.videoHudDelay
    private val hasTimeout get() = player.handler.hasMessages(VideoPlayerActivity.FADE_OUT)
    private val root get() = overlay.playerUiContainer.getChildAt(0)
    private val play get() = root.findViewById<View>(R.id.tv_hud_play)
    private val emblem get() = root.findViewById<View>(R.id.tv_hud_center_play_emblem)
    private val veil get() = root.findViewById<View>(R.id.tv_hud_pause_dim_veil)
    private val badge get() = root.findViewById<TextView>(R.id.tv_hud_paused_badge)
    private val endTime get() = root.findViewById<View>(R.id.tv_hud_end_time)

    @Before fun attachPlayer() {
        // Use the player's real key dispatch, Handler and ViewStub without starting native playback.
        AppContextProvider.init(RuntimeEnvironment.getApplication())
        Settings.videoHudDelay = 2
        player.setTheme(R.style.Theme_VLC_Player_Tv)
        player.isTv = true
        player.displayManager = mockk {
            every { isPrimary } returns true
            every { isOnRenderer } returns false
        }
        player.settings = player.getSharedPreferences("pause", 0)
        ReflectionHelpers.setField(player, "audiomanager", player.getSystemService(AudioManager::class.java))
        player.service = service
        every { service.isInPiPMode } returns MutableLiveData(false)
        every { service.playlistManager.abRepeatOn } returns MutableLiveData(false)
        every { service.playlistManager.videoStatsOn } returns MutableLiveData(false)
        every { service.playlistManager.player.progress } returns progress
        every { service.currentMediaWrapper } returns mockk<MediaWrapper>(relaxed = true) {
            every { title } returns "Movie"
            every { width } returns 1920
            every { height } returns 1080
            every { uri } returns null
        }
        every { service.currentVideoTrack } returns null
        every { service.mediaplayer.media } returns null
        every { service.titles } returns null
        every { service.isPlaying } returns true
        every { service.isPausable } returns true
        every { service.isSeekable } returns true
        every { service.rate } returns 1f
        every { service.length } returns 30_000L
        overlay.playlistContainer = View(player).apply { visibility = View.GONE }
        overlay.playerUiContainer = FrameLayout(player).apply {
            addView(ViewStubCompat(player, null).apply {
                id = R.id.player_tv_hud_stub
                layoutResource = R.layout.player_tv_hud
            })
        }
        player.setContentView(overlay.playerUiContainer)
        player.onBackPressedDispatcher.addCallback { assertTrue(overlay.handleTvHudBack()) }
        (player.lifecycle as LifecycleRegistry).currentState = Lifecycle.State.RESUMED
        controller.visible().windowFocusChanged(true)
        TvFocusRingController.install(player.window)
        looper.idle()
    }

    @After fun tearDown() {
        Settings.videoHudDelay = originalDelay
        AppContextProvider.setLocale("")
        if (overlay.isTvHudVisible) overlay.hideOverlay(fromUser = true)
        (player.lifecycle as LifecycleRegistry).currentState = Lifecycle.State.DESTROYED
    }

    private fun press(code: Int) {
        assertTrue(player.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code)))
        assertTrue(player.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code)))
    }

    private fun playbackEvent(paused: Boolean) {
        every { service.isPlaying } returns !paused
        every { service.isPaused } returns paused
        player.onMediaPlayerEvent(object : MediaPlayer.Event(if (paused) Paused else Playing) {})
    }

    private fun assertPlayFocused() {
        assertTrue("HUD window should be active", play.hasWindowFocus())
        assertTrue("Playback controls should be available", overlay.canFocusTvControls())
        assertSame(play, root.findFocus())
    }

    private fun assertPauseVisible(visible: Boolean) {
        for (view in listOf(veil, emblem, badge)) {
            assertEquals(if (visible) View.VISIBLE else View.GONE, view.visibility)
            assertFalse(view.isFocusable)
        }
    }

    @Test fun hiddenHudPausesImmediatelyAndBackSurvivesALateCallback() {
        assertFalse(overlay.isTvHudVisible)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        verify(exactly = 1) { service.pause() }
        assertTrue(overlay.isTvHudVisible)
        assertTrue(service.isPlaying) // Native state has not caught up yet.
        assertFalse(hasTimeout)
        assertPauseVisible(true)
        assertPlayFocused()
        looper.idleFor(350, TimeUnit.MILLISECONDS)
        assertEquals(1f, emblem.alpha, 0f)
        assertEquals(root.width, emblem.left + emblem.right)
        assertEquals(root.height, emblem.top + emblem.bottom)
        assertTrue(root.findViewById<View>(R.id.tv_hud_clock).isShown)
        assertFalse(endTime.isShown)
        val decor = player.window.decorView as ViewGroup
        val ring = decor.getChildAt(decor.childCount - 1) as TvFlyingFocusOverlay
        var strokes = 0
        val canvas = object : Canvas() {
            override fun drawRoundRect(rect: RectF, rx: Float, ry: Float, paint: Paint) { strokes++ }
        }
        ring.viewTreeObserver.dispatchOnPreDraw()
        ring.draw(canvas)
        assertTrue(strokes > 0)
        press(KeyEvent.KEYCODE_BACK)
        assertPauseVisible(false)
        assertFalse(root.hasFocus())
        strokes = 0
        ring.draw(canvas)
        assertEquals(0, strokes)
        playbackEvent(paused = true)
        assertFalse(overlay.isTvHudVisible)
        press(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
        verify(exactly = 1) { service.play() }
        playbackEvent(paused = false)
        assertFalse(overlay.isTvHudVisible)
        assertFalse(hasTimeout)
    }

    @Test fun mediaKeyCancelsPendingFadesAndOnlyPlayingRearmsTheTimeout() {
        overlay.showOverlay()
        assertTrue(hasTimeout)
        assertTrue(endTime.isShown)
        press(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
        assertFalse(hasTimeout)
        overlay.scheduleTvHudTimeout(10)
        progress.value = Progress()
        assertFalse(hasTimeout)
        assertPauseVisible(true)
        player.handler.sendEmptyMessageDelayed(VideoPlayerActivity.FADE_OUT, 10L)
        playbackEvent(paused = true)
        assertFalse(hasTimeout)
        overlay.onHudFadeOut()
        looper.idleFor(4, TimeUnit.SECONDS)
        assertTrue(overlay.isTvHudVisible)
        assertPlayFocused()
        play.performClick()
        verify(exactly = 1) { service.play() }
        assertFalse(hasTimeout)
        val media = requireNotNull(service.currentMediaWrapper)
        every { media.hasFlag(MediaWrapper.MEDIA_PAUSED) } returns true
        playbackEvent(paused = false)
        assertPauseVisible(false)
        assertTrue(endTime.isShown)
        assertTrue(hasTimeout)
        looper.idleFor(2, TimeUnit.SECONDS)
        assertFalse(overlay.isTvHudVisible)
    }

    @Test fun externalPauseShowsHudAndThePanelOwnsFocusUntilClosed() {
        playbackEvent(paused = true)
        assertPauseVisible(true)
        assertPlayFocused()
        overlay.openTvInfusePanel(TvInfuseEntry.Menu, play)
        assertPauseVisible(false)
        assertTrue(root.findViewById<View>(R.id.tv_infuse_panel).hasFocus())
        assertFalse(hasTimeout)
        press(KeyEvent.KEYCODE_BACK)
        assertPauseVisible(true)
        assertFalse(hasTimeout)
        overlay.openTvInfusePanel(TvInfuseEntry.Menu, play)
        playbackEvent(paused = false)
        assertFalse(hasTimeout)
        assertTrue(overlay.closeTvInfusePanel())
        assertTrue(hasTimeout)
        assertPauseVisible(false)
    }

    @Test fun pausedHudSurvivesLocaleReinflationAndHiddenOkResumes() {
        press(KeyEvent.KEYCODE_ENTER)
        for ((locale, label) in listOf("zh_CN" to "已暂停", "zh_TW" to "已暫停", "en_US" to "PAUSED")) {
            AppContextProvider.setLocale(locale)
            ReflectionHelpers.callInstanceMethod<Unit>(player, "onAppLocaleChanged")
            assertPauseVisible(true)
            assertEquals(label, badge.text.toString())
            assertFalse(hasTimeout)
            assertPlayFocused()
        }
        press(KeyEvent.KEYCODE_BACK)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        verify(exactly = 1) { service.play() }
        verify(exactly = 1) { service.pause() }
        assertFalse(overlay.isTvHudVisible)
    }

    @Test fun pauseDoesNotRevealControlsWhenLockedOrExiting() {
        player.isLocked = true
        playbackEvent(paused = true)
        assertFalse(overlay.isTvHudVisible)
        player.isLocked = false
        player.finish()
        playbackEvent(paused = true)
        assertFalse(overlay.isTvHudVisible)
    }
}
