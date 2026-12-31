package org.videolan.television.ui.nativeview

import org.videolan.vlc.gui.tv.infuse.TvTheme
import org.videolan.vlc.gui.tv.infuse.TvThemeManager
import android.app.Application
import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.ScaleDrawable
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.fragment.app.FragmentActivity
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
import org.videolan.television.util.TvSettings
import org.videolan.vlc.gui.tv.infuse.InfuseTokens
import org.videolan.vlc.media.PlaylistManager
import org.videolan.vlc.viewmodels.PlaylistModel

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE, application = Application::class)
@LooperMode(LooperMode.Mode.PAUSED)
class TvPlaybackOverlaysTest {
    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun homeDockHasOneSurfaceAndSquareControls() = checkDock(42)

    @Test
    @Config(qualifiers = "w1280dp-h720dp-land-hdpi")
    fun detailDockKeepsTheSameSquaresWhenPinned() = checkDock(44)

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun lightDockPreservesCircularCoverAndThinTrack() = checkDock(42, light = true)

    private fun checkDock(height: Int, light: Boolean = false) {
        val controller = Robolectric.buildActivity(FragmentActivity::class.java).setup()
        val activity = controller.get()
        val prefs = TvThemeManager.preferences(activity)
        val previous = TvThemeManager.read(prefs)
        if (light) TvThemeManager.setTheme(prefs, TvTheme.LIGHT)
        val mini = TvMiniPlayerView(activity, PlaylistModel(), { false }, {})
        activity.setContentView(FrameLayout(activity).apply {
            addView(mini, FrameLayout.LayoutParams(-2, activity.dp(height), Gravity.BOTTOM or Gravity.END))
        })
        controller.windowFocusChanged(true)
        val track = mini.getChildAt(0) as LinearLayout
        val cover = track.getChildAt(0) as ImageView
        val title = (track.getChildAt(1) as LinearLayout).getChildAt(0) as TextView
        val more = mini.getChildAt(2) as ImageView
        val pinned = TvSettings.audioPlayerPinned.value
        val shown = PlaylistManager.showAudioPlayer.value
        try {
            PlaylistManager.showAudioPlayer.value = true
            for (pin in listOf(false, true)) {
                TvSettings.audioPlayerPinned.value = pin
                assertTrue(more.requestFocus())
                settle()
                assertEquals(if (pin) View.VISIBLE else View.GONE, mini.getChildAt(1).visibility)
                assertFalse(mini.clipChildren || mini.clipToPadding || track.clipChildren || track.clipToPadding)
                assertTrue(mini.background is GradientDrawable)
                assertEquals(0f, mini.elevation, 0f)
                assertEquals(2, (mini.background as GradientDrawable).colors!!.size)
                assertEquals(Color.TRANSPARENT, (track.background.current as GradientDrawable).color?.defaultColor)
                assertEquals(activity.dp(28), cover.width)
                assertEquals(cover.width, cover.height)
                assertEquals(ImageView.ScaleType.CENTER_CROP, cover.scaleType)
                assertTrue(cover.clipToOutline)
                val outline = Outline().also { cover.outlineProvider.getOutline(cover, it) }
                assertEquals(cover.width / 2f, outline.radius, 0f)
                assertEquals(mini.height / 2f, track.left + cover.left + cover.width / 2f, 1f)
                assertEquals(track.height / 2f, track.pivotX, .5f)
                val bar = (track.getChildAt(1) as LinearLayout).getChildAt(1) as ProgressBar
                assertEquals(activity.dp(2), bar.height)
                val layers = bar.progressDrawable as LayerDrawable
                val rail = layers.findDrawableByLayerId(android.R.id.background) as GradientDrawable
                val fill = layers.findDrawableByLayerId(android.R.id.progress) as ScaleDrawable
                val played = fill.drawable as GradientDrawable
                assertEquals(if (light) 0x240F172A else 0x33FFFFFF, rail.color!!.defaultColor)
                assertEquals(if (light) 0xFF0071E3.toInt() else 0xFF7EB5FF.toInt(), played.color!!.defaultColor)
                assertEquals(bar.height / 2f, rail.cornerRadius, .5f)
                assertEquals(rail.cornerRadius, played.cornerRadius, 0f)
                bar.progress = bar.max / 2
                assertEquals(bar.width / 2f, played.bounds.width().toFloat(), 1f)
                assertEquals(activity.dp(34), more.width)
                assertEquals(more.width, more.height)
                assertEquals(ImageView.ScaleType.CENTER_INSIDE, more.scaleType)
                assertEquals(1, setOf(more.paddingLeft, more.paddingRight, more.paddingTop, more.paddingBottom).size)
                assertEquals(1.025f, more.scaleX, .001f)
                assertEquals(more.scaleX, more.scaleY, 0f)
                assertTrue(more.width * (more.scaleX - 1f) / 2 < mini.width - more.right)
                assertTrue(mini.focusEntry())
                settle()
                assertEquals(if (light) 0xFF0F172A.toInt() else InfuseTokens.FOCUS_WHITE, title.currentTextColor)
                assertEquals(if (light) Color.WHITE else InfuseTokens.FOCUS_SURFACE, (track.background.current as GradientDrawable).color?.defaultColor)
                assertTrue(track.width * (track.scaleX - 1f) / 2 < track.left)
            }
        } finally {
            TvSettings.audioPlayerPinned.value = pinned
            PlaylistManager.showAudioPlayer.value = shown
            controller.pause().stop().destroy()
            TvThemeManager.setTheme(prefs, previous)
        }
    }

    private fun settle() = shadowOf(Looper.getMainLooper()).idleFor(300, TimeUnit.MILLISECONDS)
}
