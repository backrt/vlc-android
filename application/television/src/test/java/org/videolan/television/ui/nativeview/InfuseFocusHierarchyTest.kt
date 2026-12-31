package org.videolan.television.ui.nativeview

import android.app.Activity
import android.app.Application
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.RelativeLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.widget.NestedScrollView
import androidx.leanback.widget.HorizontalGridView
import androidx.leanback.widget.VerticalGridView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import androidx.viewpager.widget.ViewPager
import androidx.viewpager2.widget.ViewPager2
import java.lang.ref.WeakReference
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.videolan.resources.R
import org.videolan.vlc.gui.tv.infuse.InfuseFocusAnimator
import org.videolan.vlc.gui.tv.infuse.InfuseTokens
import org.videolan.vlc.gui.tv.infuse.styleInfuseControl

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE, application = Application::class)
@LooperMode(LooperMode.Mode.PAUSED)
class InfuseFocusHierarchyTest {
    private val activity = Robolectric.buildActivity(Activity::class.java).setup().get()

    @Test
    fun coverRingTracksOnlyScaledArtworkAndCatalogRingSkipsSectionHeadings() {
        val item = CinemaShelfCard("one", "Film", 140f, android.R.drawable.ic_media_play, detail = "2026", sectionTitle = "Watch next")
        val artHeight = activity.dp(155)
        val cover = CinemaCoverView(activity, infuse = true)
        cover.bind(item, artHeight)
        cover.measureAndLayout(140, 220)
        cover.applyFocus(true, animate = false)
        val art = cover.ringTarget()
        assertSame((cover.getChildAt(0) as LinearLayout).getChildAt(0), art)
        assertEquals(artHeight, art.height)
        assertTrue(art.height < cover.height)
        assertEquals(CinemaCoverFocusScale, art.scaleX, .001f)
        assertEquals(1f, cover.scaleX, 0f)
        assertEquals(14f * activity.resources.displayMetrics.density, cover.getTag(R.id.tv_focus_ring_corner_radius))

        val row = CinemaCatalogRowView(activity)
        row.bind(item, activity.dp(36))
        row.measureAndLayout(400, 88)
        row.applyFocus(true, animate = false)
        assertEquals(activity.dp(28), row.ringTarget().top)
        assertEquals(InfuseTokens.ROW_SCALE, row.ringTarget().scaleX, .001f)
        val favorite = InfuseFavoriteTileView(activity)
        assertEquals(16f * activity.resources.displayMetrics.density, favorite.getTag(R.id.tv_focus_ring_corner_radius))
    }

    @Test
    fun colorPickerTracksTheInsetSwatchWithoutOverwritingItsColor() {
        val size = activity.dp(42)
        val row = CinemaNativeRowView(activity).apply {
            layoutParams = FrameLayout.LayoutParams(size, size)
        }
        val container = FrameLayout(activity).apply { addView(row) }
        activity.setContentView(container)
        val color = 0xFF00A560.toInt()
        row.bind(CinemaNativeRow("hue", "Green", swatch = color), size, size, {}, null) {}
        container.measureAndLayout(120, 120)
        assertTrue(row.requestFocus())
        val swatch = row.ringTarget()
        assertEquals(activity.dp(4), swatch.left)
        assertEquals(size - 2 * activity.dp(4), swatch.width)
        assertEquals(7f * activity.resources.displayMetrics.density, row.getTag(R.id.tv_focus_ring_corner_radius))
        assertEquals(color, (swatch.background as GradientDrawable).color?.defaultColor)
        assertEquals(1.06f, row.scaleX, .001f)
    }

    @Test
    fun primaryAndSecondaryTabsKeepWhiteTextOverTranslucentDarkGlass() {
        for (level in CinemaTabLevel.entries) for (infuse in listOf(false, true)) {
            val rail = CinemaTabRail(activity, listOf("Movies", "Music"), level, infuse)
            activity.setContentView(rail)
            rail.select(0)
            for (index in 0..1) {
                val tab = rail.getChildAt(index) as TextView
                assertTrue(tab.requestFocus())
                val surface = tab.background.current as GradientDrawable
                val fill = requireNotNull(surface.color).defaultColor
                assertEquals(Color.WHITE, tab.currentTextColor)
                assertEquals(InfuseTokens.FOCUS_SURFACE, fill)
                assertTrue(Color.alpha(fill) in 1..254)
                assertTrue(maxOf(Color.red(fill), Color.green(fill), Color.blue(fill)) < 128)
            }
        }
    }

    private fun View.ringTarget() =
        requireNotNull((getTag(R.id.tv_focus_ring_target_view) as WeakReference<*>).get() as? View)

    private fun View.measureAndLayout(widthDp: Int, heightDp: Int) {
        measure(View.MeasureSpec.makeMeasureSpec(activity.dp(widthDp), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(activity.dp(heightDp), View.MeasureSpec.EXACTLY))
        layout(0, 0, measuredWidth, measuredHeight)
    }

    @Test
    fun bindingAndFirstFocusOpenTheWholeWrapperChainWithoutStackingListeners() {
        val relative = RelativeLayout(activity)
        val frame = FrameLayout(activity)
        val linear = LinearLayout(activity)
        val constraint = ConstraintLayout(activity)
        val control = View(activity).apply { isFocusable = true }
        val events = mutableListOf<Boolean>()
        control.setOnFocusChangeListener { _, focused -> events.add(focused) }
        linear.addView(control)
        control.styleInfuseControl()
        assertFalse(linear.clipChildren || linear.clipToPadding)
        val listener = control.onFocusChangeListener
        control.styleInfuseControl()
        control.styleInfuseControl(scale = 1.02f)
        assertSame(listener, control.onFocusChangeListener)
        relative.addView(frame)
        frame.addView(constraint)
        constraint.addView(linear)
        assertTrue(relative.clipChildren)
        assertTrue(control.requestFocus())
        shadowOf(Looper.getMainLooper()).idleFor(300, TimeUnit.MILLISECONDS)
        for (wrapper in listOf(relative, frame, constraint, linear)) {
            assertFalse(wrapper.clipChildren)
            assertFalse(wrapper.clipToPadding)
        }
        assertEquals(1.02f, InfuseFocusAnimator.targetScale(control), .0001f)
        val other = View(activity).apply { isFocusable = true }
        relative.addView(other)
        assertTrue(other.requestFocus())
        assertEquals(listOf(true, false), events)
    }

    @Test
    fun bindingPreservesScrollViewportsMasksAndDialogFrames() {
        val pager = ViewPager2(activity)
        val boundaries = listOf(
            ScrollView(activity), HorizontalScrollView(activity), NestedScrollView(activity),
            RecyclerView(activity).apply { layoutManager = LinearLayoutManager(activity) },
            VerticalGridView(activity), HorizontalGridView(activity),
            SwipeRefreshLayout(activity), ViewPager(activity), pager.getChildAt(0) as RecyclerView,
            FrameLayout(activity).apply { clipToOutline = true },
            FrameLayout(activity).apply { clipBounds = Rect(2, 1, 200, 300) },
            FrameLayout(activity).apply { InfuseFocusAnimator.markDialogFrame(this) },
            FrameLayout(activity).apply { id = android.R.id.content },
        )
        for (boundary in boundaries) {
            val outside = FrameLayout(activity)
            outside.addView(boundary.parent as? ViewGroup ?: boundary)
            val row = LinearLayout(activity)
            boundary.addView(row)
            val cell = View(activity)
            row.addView(cell)
            boundary.clipChildren = true
            boundary.clipToPadding = true
            InfuseFocusAnimator.applyGroupedRowLift(cell, true)
            assertFalse(row.clipChildren || row.clipToPadding)
            assertTrue(boundary.javaClass.name, boundary.clipChildren && boundary.clipToPadding)
            assertTrue(outside.clipChildren && outside.clipToPadding)
        }
    }

    @Test
    fun aCardKeepsItsOwnArtworkMaskAndTheDecorStillClips() {
        val decor = activity.window.decorView as ViewGroup
        val before = decor.clipChildren to decor.clipToPadding
        val frame = FrameLayout(activity)
        val card = FrameLayout(activity).apply { clipToOutline = true }
        frame.addView(card)
        activity.setContentView(frame)
        InfuseFocusAnimator.applyCardLift(card, true)
        assertTrue(card.clipToOutline)
        assertFalse(frame.clipChildren || frame.clipToPadding)
        assertEquals(before, decor.clipChildren to decor.clipToPadding)
    }
}
