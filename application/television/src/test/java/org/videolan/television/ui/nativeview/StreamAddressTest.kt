package org.videolan.television.ui.nativeview

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StreamAddressTest {
    @Test
    fun acceptsNetworkProtocolsAndTrimsOnlyOuterWhitespace() {
        listOf(
            "https://localhost/live%20tv.m3u8",
            "rtsp://[2001:db8::1]:8554/live",
            "smb://nas.local/Media",
            "udp://@239.1.2.3:1234",
            "udp://@:1234",
            "rtp://:5004",
            "srt://:9000?mode=listener",
            "rist://@:65535",
            "https://host:1/live?token=a%2Bb",
        ).forEach { address ->
            assertEquals(address, normalizedStreamAddress("  $address\n"))
        }
    }

    @Test
    fun rejectsBlankLocalAndMalformedAddresses() {
        listOf(
            "", "  ", "nas.local/file", "https:///live", "https://host:",
            "https://host:65536/live", "rtsp://host:0/feed", "http://host/live stream",
            "udp://@:99999", "udp://@:0", "https://@:1234", "rtp://@", "file://host/clip", "content://provider/id",
        ).forEach { address ->
            assertNull(address, normalizedStreamAddress(address))
        }
    }
}
