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
        assertEquals("@drawable/tv_glass_pill_focused", focused.getAttribute("android:drawable"))
        val unlock = parse("layout/tv_player_unlock.xml")
        assertEquals("@color/tv_player_control_text", unlock.getAttribute("android:textColor"))
        val track = module.resolve("res/drawable/tv_player_legacy_seek_track.xml").readText()
        assertTrue("tv_player_legacy_seek_track" in chrome)
        assertTrue("styleInfuseControl(normalColor = Color.TRANSPARENT" in chrome)
        assertTrue("#3DFFFFFF" in track && "#FFFFFF" in track)
        assertTrue("20dp" in module.resolve("res/drawable/tv_player_glass_panel.xml").readText())
        assertTrue("tv_player_scrim_bottom" in module.resolve(
            "src/org/videolan/vlc/gui/video/VideoPlayerOverlayDelegate.kt",
        ).readText())
        assertFalse(Regex("orange[0-9]+|#(?:df7c60|090709|181214)", RegexOption.IGNORE_CASE)
            .containsMatchIn(chrome + track + module.resolve("res/drawable/tv_player_glass_pill.xml").readText()))
    }

    private fun parse(path: String): Element =
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(module.resolve("res/$path")).documentElement
}
