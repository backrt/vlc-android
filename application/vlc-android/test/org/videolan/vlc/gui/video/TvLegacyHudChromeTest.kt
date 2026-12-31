package org.videolan.vlc.gui.video

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class TvLegacyHudChromeTest {
    private val module = generateSequence(File(".").canonicalFile) { it.parentFile }
        .map { it.resolve("application/vlc-android") }
        .first(File::isDirectory)

    @Test
    fun repeatMarkersFollowTheSeekTrackAndHideWithoutAValidDuration() {
        assertNull(abRepeatMarkerFraction(-1L, 4000L))
        assertNull(abRepeatMarkerFraction(500L, 0L))
        assertNull(abRepeatMarkerFraction(500L, -1L))
        assertEquals(0f, abRepeatMarkerFraction(0L, 4000L))
        assertEquals(.25f, abRepeatMarkerFraction(1000L, 4000L))
        assertEquals(.75f, abRepeatMarkerFraction(3000L, 4000L))
        assertEquals(1f, abRepeatMarkerFraction(5000L, 4000L))
    }

    @Test
    fun bothPlayerLayoutsExposeTheRemoteUnlockWithinTheSafeArea() {
        for (name in listOf("player", "player_remote_control")) {
            val root = parse("layout/$name.xml")
            val includes = root.getElementsByTagName("include")
            val unlock = (0 until includes.length).map { includes.item(it) as Element }
                .single { it.getAttribute("layout") == "@layout/tv_player_unlock" }
            assertEquals("48dp", unlock.getAttribute("android:layout_marginBottom"))
        }
        val unlock = parse("layout/tv_player_unlock.xml")
        assertEquals("gone", unlock.getAttribute("android:visibility"))
        assertEquals("true", unlock.getAttribute("android:focusable"))
        assertEquals("@drawable/tv_player_glass_pill", unlock.getAttribute("android:background"))
    }

    @Test
    fun tvFallbackUsesTheBorderlessCinemaFocusAndSeekTokens() {
        val chrome = module.resolve("src/org/videolan/vlc/gui/video/TvLegacyHudChrome.kt").readText()
        val pill = parse("drawable/tv_player_glass_pill.xml")
        val states = pill.getElementsByTagName("item")
        val focused = (0 until states.length).map { states.item(it) as Element }
            .single { it.getAttribute("android:state_focused") == "true" }
        assertEquals("@drawable/tv_focus_glass_pill", focused.getAttribute("android:drawable"))
        val unlock = parse("layout/tv_player_unlock.xml")
        assertEquals("@color/tv_player_control_text", unlock.getAttribute("android:textColor"))
        val track = module.resolve("res/drawable/tv_playback_seek_track.xml").readText()
        assertTrue("playerOverlaySeekbar.styleTvPlaybackTimeline()" in chrome)
        assertTrue("styleInfuseControl(normalColor = Color.TRANSPARENT" in chrome)
        assertTrue("#74B2FF" in track && "#DDEEFF" in track && "#4DFFFFFF" in track)
        assertTrue("20dp" in module.resolve("res/drawable/tv_player_glass_panel.xml").readText())
        assertTrue("tv_player_scrim_bottom" in module.resolve(
            "src/org/videolan/vlc/gui/video/VideoPlayerOverlayDelegate.kt",
        ).readText())
        assertFalse(Regex("orange[0-9]+|#(?:df7c60|090709|181214)", RegexOption.IGNORE_CASE)
            .containsMatchIn(chrome + track + module.resolve("res/drawable/tv_player_glass_pill.xml").readText()))
    }

    @Test
    fun focusedSelectorsUseBorderlessGlassAndWhiteInk() {
        fun focusItem(path: String): Element {
            val items = parse(path).getElementsByTagName("item")
            return (0 until items.length).map { items.item(it) as Element }
                .single { it.getAttribute("android:state_focused") == "true" }
        }
        for (name in listOf("tv_infuse_modal_button", "tv_player_glass_control", "tv_player_glass_pill",
            "tv_player_icon_background", "tv_player_primary_control", "tv_player_tab_background", "tv_player_glass_row")) {
            val shape = if (name == "tv_player_glass_row") "card" else "pill"
            assertEquals(name, "@drawable/tv_focus_glass_$shape", focusItem("drawable/$name.xml").getAttribute("android:drawable"))
        }
        for (name in listOf("tv_drawer_control_text", "tv_infuse_modal_button_text", "tv_player_control_text",
            "tv_player_icon_text", "tv_player_tab_text")) {
            assertEquals(name, "@android:color/white", focusItem("color/$name.xml").getAttribute("android:color"))
        }
        for (name in listOf("tv_dialog_focus", "tv_drawer_focus")) {
            val seek = focusItem("drawable/$name.xml")
            assertEquals("true", seek.getAttribute("android:state_window_focused"))
            assertEquals(0, seek.getElementsByTagName("solid").length)
        }
    }

    @Test
    fun playbackLayersUseApi23SizesAndUnqualifiedResources() {
        val track = parse("drawable/tv_playback_seek_track.xml")
        val layers = track.getElementsByTagName("item")
        assertEquals(3, layers.length)
        for (i in 0 until layers.length) {
            val layer = layers.item(i) as Element
            assertEquals("5dp", layer.getAttribute("android:height"))
            assertEquals("2.5dp", (layer.getElementsByTagName("corners").item(0) as Element).getAttribute("android:radius"))
        }
        assertEquals(2, track.getElementsByTagName("scale").length)
        val thumb = parse("drawable/tv_player_legacy_seek_thumb.xml")
        val selector = thumb.getElementsByTagName("selector").item(0) as Element
        assertTrue(selector.hasAttribute("android:enterFadeDuration"))
        assertTrue(selector.hasAttribute("android:exitFadeDuration"))
        assertEquals("#33000000", (thumb.getElementsByTagName("stroke").item(0) as Element).getAttribute("android:color"))
        for (xml in listOf(track, thumb, parse("color/tv_playback_rail.xml"))) {
            val nodes = xml.getElementsByTagName("*")
            for (i in 0 until nodes.length) {
                val child = nodes.item(i) as Element
                assertFalse(child.hasAttribute("android:start") || child.hasAttribute("android:end"))
            }
        }
    }

    private fun parse(path: String): Element =
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(module.resolve("res/$path")).documentElement
}
