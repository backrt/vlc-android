package org.videolan.vlc.gui.video

import android.view.KeyEvent
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.videolan.vlc.R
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
        assertEquals("0.54", view("tv_infuse_panel_top").getAttribute("app:layout_constraintGuide_percent"))
        assertEquals("@id/tv_infuse_panel_top", view("tv_infuse_panel").getAttribute("app:layout_constraintTop_toTopOf"))
        assertEquals("gone", view("tv_infuse_panel").getAttribute("android:visibility"))
        assertTrue(view("tv_hud_panel_hint").getAttribute("android:text").endsWith("tv_hud_panel_hint"))
    }

    @Test
    fun onlyPanelContentScrollsAndOpenFocusesTheSelectedSegment() {
        val panel = videoSource("TvPlayerInfusePanel.kt")
        val scroller = panel.substringAfter("private val scroll = ScrollView(context).apply {")
            .substringBefore("private val tracks")
        assertTrue("addView(content)" in scroller)
        assertTrue("clipToOutline = true" in scroller)
        assertFalse("tabRail" in scroller)

        val initialization = panel.substringAfter("    init {").substringBefore("    fun bind")
        assertTrue("orientation = VERTICAL" in initialization)
        assertTrue("addView(tabRail, LayoutParams(LayoutParams.MATCH_PARENT, px(36)))" in initialization)
        assertTrue("addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)" in initialization)
        assertTrue(initialization.indexOf("addView(tabRail,") < initialization.indexOf("addView(scroll,"))

        val open = panel.substringAfter("    fun open(").substringBefore("    fun close(")
        assertTrue("tabs.getValue(section).requestDrawerFocus()" in open)
        assertFalse("translationY" in open)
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
