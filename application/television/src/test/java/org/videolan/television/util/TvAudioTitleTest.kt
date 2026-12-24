package org.videolan.television.util

import org.junit.Assert.assertEquals
import org.junit.Test

class TvAudioTitleTest {
    @Test
    fun keepsMetadataEvenWhenItContainsASlash() {
        assertEquals("AC/DC", tvAudioTitle("/Music/track.flac", "AC/DC"))
        assertEquals("Track title", tvAudioTitle("/Music/track.flac", "/Music/track.flac", "Track title"))
    }

    @Test
    fun usesTheDecodedBasenameForBlankAndPathTitles() {
        val path = "/sdcard/Music/vlc_autotest/A%2BB%20%E9%9F%B3%E4%B9%90.flac"
        for (title in listOf(null, " ", path, "file://$path", "sdcard/Music/vlc_autotest/A+B 音乐.flac")) {
            assertEquals("A+B 音乐.flac", tvAudioTitle(path, title))
        }
    }

    @Test
    fun handlesFileUrlsAndUnescapedPlusWithoutAMediaUri() {
        assertEquals("A+B.ogg", tvAudioTitle(null, "file:///Music/A+B.ogg"))
        assertEquals("A+B.ogg", tvAudioTitle(null, "/Music/A%2BB.ogg"))
        assertEquals("100% Live.ogg", tvAudioTitle(null, "/Music/100% Live.ogg"))
        assertEquals("", tvAudioTitle(null, null))
    }

    @Test
    fun preservesNetworkStreamTitles() {
        val title = "https://example.test/radio"
        assertEquals(title, tvAudioTitle("/radio", title))
    }
}
