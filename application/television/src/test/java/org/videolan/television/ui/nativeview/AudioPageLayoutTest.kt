package org.videolan.television.ui.nativeview

import android.app.Application
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.SeekBar
import androidx.core.view.children
import androidx.fragment.app.FragmentActivity
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.videolan.television.R

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "w960dp-h540dp-land-xhdpi", manifest = Config.NONE, application = Application::class)
@LooperMode(LooperMode.Mode.PAUSED)
class AudioPageLayoutTest {
    private val controller = Robolectric.buildActivity(FragmentActivity::class.java).setup()
    private val activity = controller.get()

    @Test
    fun audioPlayerPageKeepsToolbarAndTransportButtonsSquareWithEightDpAboveAndBelow() {
        val page = AudioPlayerPage(activity)
        activity.setContentView(page.host)
        activity.installCinemaAmbient()
        controller.windowFocusChanged(true)
        settle()
        assertNull(page.host.background)
        assertNull(page.content.background)
        assertTrue(page.content.cinemaAmbient() != null)
        val header = page.more.parent as LinearLayout
        val body = page.content.getChildAt(1) as LinearLayout
        val left = body.getChildAt(0) as LinearLayout
        val transport = left.getChildAt(left.childCount - 1) as LinearLayout
        assertOpen(page.host, page.content, header, body, left, transport)
        assertEquals(activity.dp(28), header.top)
        assertEquals(activity.dp(20), body.top - header.bottom)
        assertEquals(activity.dp(58), header.height)
        val icons = header.children.filterIsInstance<ImageButton>().toList()
        assertEquals(7, icons.size)
        icons.forEach { assertButton(it, 42) }
        assertEquals(activity.dp(60), transport.height)
        assertEquals(5, transport.childCount)
        transport.children.forEach { assertButton(it, 44) }
        assertLiftFits(page.more)
        assertLiftFits(transport.getChildAt(4))
    }

    @Test
    fun playbackTimelineHasFixedEndpointsAndOnlyTheHaloChangesWithFocusOrPress() {
        val page = AudioPlayerPage(activity)
        activity.setContentView(page.host)
        controller.windowFocusChanged(true)
        settle()
        val body = page.content.getChildAt(1) as LinearLayout
        val left = body.getChildAt(0) as LinearLayout
        val bar = left.children.filterIsInstance<SeekBar>().single()
        assertOpen(left, body)
        assertEquals(activity.dp(36), bar.height)
        assertFalse(bar.splitTrack)
        assertEquals(true, bar.getTag(R.id.tv_focus_ring_disabled))
        val rail = bar.progressDrawable as LayerDrawable
        val base = rail.findDrawableByLayerId(android.R.id.background) as GradientDrawable
        assertEquals(0x29FFFFFF, base.color!!.defaultColor)
        assertEquals(activity.dp(5), base.bounds.height())
        bar.secondaryProgress = 7500
        assertEquals(7500, rail.findDrawableByLayerId(android.R.id.secondaryProgress).level)
        val thumb = bar.thumb as LayerDrawable
        val halo = thumb.getDrawable(0) as StateListDrawable
        val core = thumb.getDrawable(1) as GradientDrawable
        assertEquals(activity.dp(22), thumb.intrinsicWidth)
        assertEquals(activity.dp(11), bar.thumbOffset)
        assertTrue(bar.paddingLeft >= bar.thumbOffset && bar.paddingRight >= bar.thumbOffset)
        assertEquals(activity.dp(14), core.bounds.width())
        assertEquals(Color.WHITE, core.color!!.defaultColor)
        assertFalse(halo.current is GradientDrawable)
        assertTrue(bar.requestFocus())
        settle()
        assertEquals(0x40FFFFFF, (halo.current as GradientDrawable).color!!.defaultColor)
        assertEquals(activity.dp(22), halo.bounds.height())
        assertEquals(activity.dp(14), core.bounds.height())
        assertTrue(page.focusPlay())
        settle()
        assertFalse(halo.current is GradientDrawable)
        bar.isPressed = true
        settle()
        assertEquals(0x40FFFFFF, (halo.current as GradientDrawable).color!!.defaultColor)
        for (position in listOf(0, bar.max)) {
            bar.progress = position
            val start = bar.paddingLeft - bar.thumbOffset + thumb.bounds.left
            assertTrue(start >= 0 && start + thumb.bounds.width() <= bar.width)
        }
    }

    @Test
    fun audioPlayerPageSizesQueueRowsInsideBothGutters() {
        val page = AudioPlayerPage(activity)
        activity.setContentView(page.host)
        controller.windowFocusChanged(true)
        settle()
        page.showQueue(listOf(CinemaNativeRow("song", "Nocturne Sessions")))
        settle()
        val frame = page.queue.parent as ViewGroup
        assertOpen(frame, frame.parent as ViewGroup)
        assertRows(page.queue, 58, 8)
    }

    @Test
    fun audioCategoryPageLeavesTheAppendIconAndArtworkMaskIntact() {
        val cover = activity.mediaArtwork(R.drawable.ic_album_big)
        val header = AudioCategoryHeader(activity, cover, "Nocturne Sessions", activity.cinemaText("Artist"))
        val append = activity.mediaCircleButton(R.drawable.ic_tv_list_append, R.string.insert_next) {}
        val strip = header.controls
        strip.addMediaControl(activity.mediaPrimaryButton("Play") {})
        strip.addMediaControl(append)
        activity.setContentView(header)
        controller.windowFocusChanged(true)
        settle()
        assertOpen(header, strip.parent as ViewGroup, strip)
        assertTrue(cover.clipToOutline)
        assertEquals(activity.dp(8), strip.paddingStart)
        assertEquals(activity.dp(8), strip.paddingEnd)
        assertButton(append, 44)
        assertLiftFits(append)
    }

    @Test
    @Config(qualifiers = "w1280dp-h720dp-land-hdpi")
    fun audioCategoryPageSizesTracksAndCountsAlbumColumnsAfterSubtractingBothGutters() {
        val width = activity.dp(800)
        val tracks = CinemaNativeRowsView(activity)
        tracks.sizeAudioRows(width, heightDp = 54, gapDp = 5, topDp = 10)
        tracks.update(listOf(CinemaNativeRow("track", "Track")), CinemaVerticalSelection())
        tracks.layoutAt(width)
        assertRows(tracks, 54, 10)

        val albums = CinemaCatalogGridView(activity)
        albums.sizeMediaPage(width, cards = true, wide = false)
        albums.update(List(6) {
            CinemaGridItem(CinemaShelfCard("album-$it", "Album", 132f, R.drawable.ic_album_big), it)
        }, CinemaVerticalSelection())
        albums.layoutAt(width)
        assertEquals(activity.dp(12), albums.paddingStart)
        assertEquals(activity.dp(12), albums.paddingEnd)
        assertEquals(activity.dp(10), albums.paddingTop)
        // The old 4dp gutters would incorrectly leave room for a sixth 132dp column.
        val first = requireNotNull(albums.findViewHolderForAdapterPosition(0)).itemView
        val fifth = requireNotNull(albums.findViewHolderForAdapterPosition(4)).itemView
        val sixth = requireNotNull(albums.findViewHolderForAdapterPosition(5)).itemView
        assertEquals(first.top, fifth.top)
        assertTrue(fifth.right <= width - albums.paddingEnd)
        assertTrue(sixth.top > first.top)
    }

    private fun assertButton(button: View, size: Int) {
        assertEquals(activity.dp(size), button.height)
        if (button is ImageButton) assertEquals(button.height, button.width)
        assertEquals(activity.dp(8), button.top)
        assertEquals(activity.dp(8), (button.parent as View).height - button.bottom)
    }

    private fun assertLiftFits(button: View) {
        assertTrue(button.requestFocus())
        settle()
        val parent = button.parent as View
        assertEquals(1.025f, button.scaleY, .001f)
        assertEquals(button.scaleY, button.scaleX, .001f)
        val location = IntArray(2)
        button.getLocationInWindow(location)
        assertTrue(location[0] > 0 && location[0] + button.width * button.scaleX < button.rootView.width)
        assertTrue(button.height * (button.scaleY - 1f) / 2 < minOf(button.top, parent.height - button.bottom))
    }

    private fun assertRows(rows: CinemaNativeRowsView, height: Int, top: Int) {
        assertEquals(activity.dp(12), rows.paddingStart)
        assertEquals(activity.dp(12), rows.paddingEnd)
        assertEquals(activity.dp(top), rows.paddingTop)
        val row = requireNotNull(rows.findViewHolderForAdapterPosition(0)).itemView
        assertEquals(activity.dp(height), row.height)
        assertEquals(rows.width - rows.paddingStart - rows.paddingEnd, row.width)
    }

    private fun assertOpen(vararg groups: ViewGroup) {
        for (group in groups) {
            assertFalse(group.clipChildren)
            assertFalse(group.clipToPadding)
        }
    }

    private fun View.layoutAt(width: Int) {
        val height = activity.dp(480)
        measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        layout(0, 0, width, height)
    }

    private fun settle() = shadowOf(Looper.getMainLooper()).idleFor(300, TimeUnit.MILLISECONDS)
}
