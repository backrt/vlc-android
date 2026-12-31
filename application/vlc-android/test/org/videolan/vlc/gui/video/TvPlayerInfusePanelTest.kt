package org.videolan.vlc.gui.video

import android.app.Activity
import android.app.Application
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.text.TextUtils
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.widget.SwitchCompat
import androidx.core.view.children
import androidx.core.view.descendants
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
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
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.videolan.vlc.R
import org.videolan.vlc.gui.view.drawerPx
import org.w3c.dom.Element

class TvPlayerInfusePanelTest {
    private val module = generateSequence(File(".").canonicalFile) { it.parentFile }
        .flatMap { sequenceOf(it, it.resolve("application/vlc-android")) }
        .first { it.resolve("res/layout/player_tv_hud.xml").isFile }

    @Test
    fun sectionsFollowTheRemoteInLtrAndRtlWithoutWrapping() {
        val order = listOf(TvInfuseSection.Info, TvInfuseSection.Audio, TvInfuseSection.Subtitles, TvInfuseSection.Video)
        assertEquals(order, TvInfuseSection.entries)
        order.forEachIndexed { index, tab ->
            assertEquals(order.getOrNull(index + 1), tab.adjacent(right = true, rtl = false))
            assertEquals(order.getOrNull(index - 1), tab.adjacent(right = false, rtl = false))
            assertEquals(order.getOrNull(index - 1), tab.adjacent(right = true, rtl = true))
            assertEquals(order.getOrNull(index + 1), tab.adjacent(right = false, rtl = true))
        }
    }

    @Test
    fun hudButtonsAndRemoteShortcutsLandOnTheirSections() {
        val shortcuts = mapOf(
            R.id.tv_hud_audio to TvInfuseEntry.Audio,
            R.id.tv_hud_subtitles to TvInfuseEntry.Subtitles,
            R.id.tv_hud_speed to TvInfuseEntry.Speed,
            R.id.tv_hud_aspect to TvInfuseEntry.Aspect,
            R.id.tv_hud_stats to TvInfuseEntry.Stats,
            R.id.tv_hud_options to TvInfuseEntry.More,
        )
        shortcuts.forEach { (id, entry) -> assertEquals(entry, tvInfuseShortcut(id)) }
        assertNull(tvInfuseShortcut(R.id.tv_hud_play))
        assertEquals(TvInfuseSection.Info, TvInfuseEntry.Down.section)
        assertEquals(TvInfuseSection.Info, tvInfuseRemoteShortcut(KeyEvent.KEYCODE_MENU)?.section)
        assertEquals(TvInfuseSection.Audio, tvInfuseRemoteShortcut(KeyEvent.KEYCODE_MEDIA_AUDIO_TRACK)?.section)
        assertEquals(TvInfuseSection.Subtitles, tvInfuseRemoteShortcut(KeyEvent.KEYCODE_CAPTIONS)?.section)
        assertEquals(TvInfuseSection.Info, TvInfuseEntry.Stats.section)
        listOf(TvInfuseEntry.Speed, TvInfuseEntry.Aspect, TvInfuseEntry.More).forEach {
            assertEquals(TvInfuseSection.Video, it.section)
        }
        assertNull(tvInfuseRemoteShortcut(KeyEvent.KEYCODE_DPAD_DOWN))
    }

    @Test
    fun codecBadgesAreCompactAcrossFourCcsAndVerboseLibVlcNames() {
        assertEquals("H.264", tvCodecBadge("H264 - MPEG-4 AVC (PART 10)"))
        assertEquals("H.264", tvCodecBadge(" avc1 "))
        assertEquals("HEVC", tvCodecBadge("hev1"))
        assertEquals("HEVC", tvCodecBadge("H.265 (High Efficiency Video Coding)"))
        assertEquals("AAC", tvCodecBadge("mp4a"))
        assertEquals("AAC", tvCodecBadge("AAC LC"))
        assertEquals("E-AC-3", tvCodecBadge("ec-3"))
        assertEquals("AV1", tvCodecBadge("av01"))
        assertEquals("FLAC", tvCodecBadge("fLaC"))
        assertNull(tvCodecBadge("Unknown long codec description"))
        assertNull(tvCodecBadge("  "))
        assertNull(tvCodecBadge(null))
        assertEquals("1080P", tvResolutionBadge(1920, 800))
        assertEquals("720P", tvResolutionBadge(1280, 720))
        assertEquals("4K", tvResolutionBadge(3840, 1600))
        assertNull(tvResolutionBadge(0, 720))
        assertEquals("AAC 2.0", TvPlaybackDetails(audioCodec = "AAC", audioChannels = 2).audioFormat)
    }

    @Test
    fun cinemaLayoutLeavesVideoOpenAndUsesOnlyEdgeGradients() {
        val hud = parse("layout/player_tv_hud.xml")
        val elements = hud.getElementsByTagName("*")
        fun view(id: String) = (0 until elements.length).map { elements.item(it) as Element }
            .single { it.getAttribute("android:id") == "@+id/$id" }

        assertEquals("180dp", view("tv_hud_top_scrim").getAttribute("android:layout_height"))
        assertEquals("240dp", view("tv_hud_bottom_scrim").getAttribute("android:layout_height"))
        assertEquals("#B8000000", stops("top").getAttribute("android:startColor"))
        assertEquals("#D6000000", stops("bottom").getAttribute("android:startColor"))
        assertEquals("#6B000000", stops("bottom").getAttribute("android:centerColor"))
        assertEquals("#00000000", stops("bottom").getAttribute("android:endColor"))
        assertEquals("26sp", view("tv_hud_title").getAttribute("android:textSize"))
        assertEquals("22sp", view("tv_hud_clock").getAttribute("android:textSize"))
        assertEquals("13sp", view("tv_hud_end_time").getAttribute("android:textSize"))
        listOf("tv_hud_bottom", "tv_hud_specs", "tv_hud_end_time").forEach {
            assertFalse(view(it).hasAttribute("android:background"))
        }
        assertEquals("0.40", view("tv_infuse_panel_top").getAttribute("app:layout_constraintGuide_percent"))
        assertEquals("@id/tv_infuse_panel_top", view("tv_infuse_panel").getAttribute("app:layout_constraintTop_toTopOf"))
        assertEquals("gone", view("tv_infuse_panel").getAttribute("android:visibility"))
        assertTrue(view("tv_hud_panel_hint").getAttribute("android:text").endsWith("tv_hud_panel_hint"))
    }

    @Test
    fun whiteCurrentClockIsAttachedAboveTheEstimatedEndTime() {
        val hud = parse("layout/player_tv_hud.xml")
        val clock = hud.getElementsByTagName("TextClock").item(0) as Element
        val group = clock.parentNode as Element
        val end = group.getElementsByTagName("TextView").item(0) as Element
        assertEquals("@+id/tv_hud_clock_group", group.getAttribute("android:id"))
        assertEquals("end", group.getAttribute("android:gravity"))
        assertEquals("@+id/tv_hud_clock", clock.getAttribute("android:id"))
        assertEquals("#FFFFFF", clock.getAttribute("android:textColor"))
        assertEquals("22sp", clock.getAttribute("android:textSize"))
        assertEquals("HH:mm", clock.getAttribute("android:format12Hour"))
        assertEquals("HH:mm", clock.getAttribute("android:format24Hour"))
        assertEquals("@+id/tv_hud_end_time", end.getAttribute("android:id"))
        assertTrue(clock.compareDocumentPosition(end).toInt() and org.w3c.dom.Node.DOCUMENT_POSITION_FOLLOWING.toInt() != 0)
        assertFalse("tv_hud_clock" in videoSource("TvPlayerHudDelegate.kt"))
    }

    private fun videoSource(name: String) = module.resolve("src/org/videolan/vlc/gui/video/$name").readText()

    private fun parse(path: String): Element =
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(module.resolve("res/$path")).documentElement

    private fun stops(edge: String) = parse("drawable/tv_player_scrim_$edge.xml").getElementsByTagName("gradient").item(0) as Element
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [28], application = Application::class, qualifiers = "w960dp-h540dp-land-xhdpi")
class TvPlayerInfuseLayoutTest {
    private val controller = Robolectric.buildActivity(Activity::class.java).setup()
    private val activity = controller.get()
    private val hud = activity.layoutInflater.inflate(R.layout.player_tv_hud, FrameLayout(activity), false)
    private val panel = hud.findViewById<TvPlayerInfusePanel>(R.id.tv_infuse_panel)
    private val rail = panel.getChildAt(0) as LinearLayout
    private val divider = panel.getChildAt(1)
    private val columns = panel.getChildAt(2) as LinearLayout
    private val left = columns.getChildAt(0) as ScrollView
    private val right = columns.getChildAt(1) as ScrollView

    init {
        activity.setContentView(hud)
        hud.visibility = View.VISIBLE
    }

    @After fun destroy() { controller.pause().stop().destroy() }

    private fun px(dp: Int) = activity.drawerPx(dp)

    private fun show(entry: TvInfuseEntry, details: TvPlaybackDetails = TvPlaybackDetails()) {
        panel.open(entry, details, loading = false)
        val metrics = activity.resources.displayMetrics
        hud.measure(View.MeasureSpec.makeMeasureSpec(metrics.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(metrics.heightPixels, View.MeasureSpec.EXACTLY))
        hud.layout(0, 0, metrics.widthPixels, metrics.heightPixels)
    }

    @Test fun compactRailAndTwoClippedColumnsFitAt960dp() = assertLayout(960)

    @Test
    @Config(qualifiers = "w1280dp-h720dp-land-hdpi")
    fun compactRailAndTwoClippedColumnsFitAt1280dp() = assertLayout(1280)

    private fun assertLayout(screenWidth: Int) {
        for (entry in listOf(TvInfuseEntry.Down, TvInfuseEntry.Audio, TvInfuseEntry.Subtitles, TvInfuseEntry.Speed)) {
            show(entry)
            assertEquals(px(screenWidth - 84), panel.width)
            assertEquals(px(22), hud.height - panel.bottom)
            assertEquals(px(22), panel.paddingStart)
            assertEquals(px(22), panel.paddingEnd)
            assertEquals(px(16), panel.paddingTop)
            assertEquals(px(16), panel.paddingBottom)
            val surface = panel.background as GradientDrawable
            assertEquals(0xE6111622.toInt(), surface.color?.defaultColor)
            assertEquals(px(24).toFloat(), surface.cornerRadius, .01f)

            assertEquals(4, rail.childCount)
            assertTrue(rail.width < panel.width / 2)
            assertEquals(panel.width / 2f, (rail.left + rail.right) / 2f, 1f)
            rail.children.forEachIndexed { index, tab ->
                assertEquals(px(96), tab.width)
                assertEquals(px(36), tab.height)
                assertEquals(index == entry.section.ordinal, tab.isSelected)
            }
            val segment = rail.getChildAt(entry.section.ordinal) as TextView
            assertSame(segment, panel.findFocus())
            assertTrue(segment.typeface.isBold)
            assertEquals(px(1), divider.height)
            assertTrue(divider.top >= rail.bottom && divider.bottom <= columns.top)
            assertEquals(2, columns.childCount)
            assertEquals(px(20), right.left - left.right)
            assertEquals(54f / 42f, left.width.toFloat() / right.width, .01f)
            for (viewport in listOf(left, right)) {
                assertTrue(viewport.isShown && viewport.height > 0)
                assertTrue(viewport.getChildAt(0).height > 0)
                assertTrue(viewport.clipChildren && viewport.clipToOutline)
                assertFalse(viewport.clipToPadding)
                assertTrue(viewport.paddingStart >= px(8) && viewport.paddingEnd >= px(8))
                assertTrue(viewport.paddingTop >= px(6) && viewport.paddingBottom >= px(6))
                if (entry == TvInfuseEntry.Speed || (entry != TvInfuseEntry.Down && viewport === right)) {
                    assertFalse("Initial controls overflow in $entry", viewport.canScrollVertically(1))
                    viewport.descendants.filterIsInstance<TextView>().filter { it.isClickable }.forEach { button ->
                        assertTrue(button.text.toString(), (0 until button.lineCount).all { button.layout.getEllipsisCount(it) == 0 })
                    }
                }
            }
        }
    }

    @Test
    @Config(qualifiers = "zh-rCN-w960dp-h540dp-land-xhdpi")
    fun chineseLabelsFitTheSameGrid() = assertLayout(960)

    @Test fun infoKeepsMediaBadgesAndTabsInPlaceWhileTrackDetailsScroll() {
        val details = TvPlaybackDetails(
            title = "Feature", location = Uri.parse("file:///media/feature.mkv"), width = 1920, height = 1080,
            videoCodec = "HEVC", frameRate = 23.976, bitrate = 12_000_000, audioCodec = "AAC",
            audioChannels = 6, audioSampleRate = 48_000, trackDetails = List(20) { "Track $it" },
        )
        show(TvInfuseEntry.Down, details)
        val labels = left.descendants.filterIsInstance<TextView>().associateBy { it.text.toString() }
        assertTrue(labels.getValue(details.title).typeface.isBold)
        val path = labels.getValue(details.path)
        assertEquals(TextUtils.TruncateAt.MIDDLE, path.ellipsize)
        assertEquals(1, path.maxLines)
        val badges = listOf("1920×1080", "HEVC", String.format("%.3f fps", 23.976),
            activity.getString(R.string.tv_hud_bitrate, 12.0), "AAC 5.1", "48000 Hz")
        for (badge in badges) {
            val view = labels.getValue(badge)
            assertTrue(badge, view.isShown && view.width > 0 && view.background != null)
        }
        assertTrue(right.descendants.single { it is SwitchCompat }.isShown)
        assertTrue(right.descendants.filterIsInstance<TextView>().any { it.text == details.trackDetails.last() })
        val top = rail.top
        right.scrollTo(0, right.getChildAt(0).height)
        assertTrue(right.scrollY > 0)
        assertEquals(0, left.scrollY)
        assertEquals(top, rail.top)
        assertEquals(0, panel.scrollY)
    }
}
