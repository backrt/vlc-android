package org.videolan.vlc.gui.video

import android.app.Activity
import android.app.Application
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Looper
import android.widget.FrameLayout
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.videolan.vlc.R

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE, application = Application::class, qualifiers = "xhdpi")
class TvPlayerSeekBarTest {
    private class TimelineCanvas : Canvas() {
        val tracks = mutableListOf<RectF>()
        val circles = mutableListOf<RectF>()
        override fun drawRoundRect(rect: RectF, rx: Float, ry: Float, paint: Paint) {
            tracks.add(RectF(rect))
        }
        override fun drawOval(oval: RectF, paint: Paint) {
            if (paint.style != Paint.Style.STROKE) circles.add(RectF(oval))
        }
    }

    @Test
    fun customHudKeepsTheWholeHaloInsideBothEndsAndTheCoreCenteredOnTheRail() {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = controller.get()
        val bar = TvPlayerSeekBar(activity)
        activity.setContentView(FrameLayout(activity).apply {
            isFocusableInTouchMode = true
            addView(bar, FrameLayout.LayoutParams(600, 72))
            requestFocus()
        })
        controller.windowFocusChanged(true)
        assertEquals(true, bar.getTag(R.id.tv_focus_ring_disabled))
        shadowOf(Looper.getMainLooper()).idle()
        for ((time, center) in listOf(0L to 22f, 500L to 300f, 1000L to 578f)) {
            bar.update(time, 1000L, seekable = true, previewAvailable = false)
            for (pressed in listOf(false, true)) {
                bar.isPressed = pressed
                bar.draw(TimelineCanvas())
                shadowOf(Looper.getMainLooper()).idleFor(250, TimeUnit.MILLISECONDS)
                val frame = TimelineCanvas()
                bar.draw(frame)
                assertEquals(10f, frame.tracks.first().height(), 0f)
                assertEquals(if (pressed) 2 else 1, frame.circles.size)
                val core = frame.circles.last()
                // GradientDrawable insets the fill by half the one-pixel stroke on each side.
                assertEquals(27f, core.width(), 0f)
                assertEquals(center, core.centerX(), 0f)
                assertEquals(frame.tracks.first().centerY(), core.centerY(), 0f)
                if (pressed) {
                    val halo = frame.circles.first()
                    assertEquals(44f, halo.width(), 0f)
                    assertEquals(center, halo.centerX(), 0f)
                    assertTrue(halo.left >= 0 && halo.right <= bar.width && halo.top >= 0 && halo.bottom <= bar.height)
                }
            }
        }
        controller.pause().stop().destroy()
    }
}
