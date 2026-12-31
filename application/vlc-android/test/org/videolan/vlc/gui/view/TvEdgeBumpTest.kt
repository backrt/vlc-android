package org.videolan.vlc.gui.view

import android.app.Application
import android.graphics.Outline
import android.graphics.Rect
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ScrollView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.videolan.vlc.gui.tv.infuse.InfuseFocusAnimator

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE, application = Application::class)
class TvEdgeBumpTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val frame = FrameLayout(context)
    private val wrapper = FrameLayout(context)
    private val button = View(context)

    init {
        frame.addView(wrapper)
        wrapper.addView(button)
        frame.layout(0, 0, 300, 150)
        wrapper.layout(5, 2, 295, 148)
        wrapper.clipChildren = false
        wrapper.clipToPadding = false
        button.layout(5, 4, 285, 144)
    }

    @Test
    fun clampsBothDirectionsToTheTightestEdgeIncludingPendingScaleAndPadding() {
        frame.setPadding(4, 1, 6, 1)
        InfuseFocusAnimator.markDialogFrame(frame)
        InfuseFocusAnimator.applyPillLift(button, true)
        val x = TvEdgeBump.limits(button, horizontal = true)
        val y = TvEdgeBump.limits(button, horizontal = false)
        assertEquals(-1.5f, x.start, .001f)
        assertEquals(0f, x.endInclusive, .001f)
        assertEquals(-2.25f, y.start, .001f)
        assertEquals(.25f, y.endInclusive, .001f)
    }

    @Test
    fun reservesRoomForAnIndependentlyScaledCoverInsideAnInsetOutline() {
        val card = object : View(context), TvEdgeBump.ScaledItem {
            override val focusScale = 1.06f
        }
        wrapper.addView(card)
        card.layout(5, 4, 285, 144)
        val free = TvEdgeBump.limits(card, horizontal = true)
        assertEquals(-.6f, free.start, .001f)
        assertEquals(.6f, free.endInclusive, .001f)

        frame.clipToOutline = true
        frame.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(1, 0, 298, 150, 8f)
            }
        }
        val masked = TvEdgeBump.limits(card, horizontal = true)
        assertEquals(0f, masked.start, .001f)
        assertEquals(0f, masked.endInclusive, .001f)
    }

    @Test
    fun accountsForNestedOffsetsExplicitClipsAndScrolledContent() {
        frame.clipBounds = Rect(6, 2, 300, 150)
        wrapper.scrollTo(2, 3)
        assertEquals(-1f..11f, TvEdgeBump.limits(button, horizontal = true))
        assertEquals(0f..6f, TvEdgeBump.limits(button, horizontal = false))
        val scroll = ScrollView(context)
        scroll.addView(frame)
        scroll.layout(0, 0, 300, 146)
        frame.layout(0, 0, 300, 150)
        wrapper.layout(5, 2, 295, 148)
        button.layout(5, 4, 285, 144)
        scroll.clipChildren = false
        scroll.clipToPadding = false
        assertEquals(0f..2f, TvEdgeBump.limits(button, horizontal = false))
    }
}
