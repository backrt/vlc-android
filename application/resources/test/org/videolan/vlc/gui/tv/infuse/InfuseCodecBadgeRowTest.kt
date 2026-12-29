package org.videolan.vlc.gui.tv.infuse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InfuseCodecBadgeRowTest {
    @Test
    fun retainsBadgeOrderAndLocalizedTextWhileOmittingMissingValues() {
        assertEquals(listOf("1080P", "H.264", "AAC", "中字"),
            infuseBadgeLabels(listOf(" 1080P ", null, "H.264", "", "AAC", " ", "中字")))
    }

    @Test
    fun noUsableMetadataProducesAnEmptyBadgeRow() {
        assertTrue(infuseBadgeLabels(emptyList()).isEmpty())
        assertTrue(infuseBadgeLabels(listOf(null, " ", "\t")).isEmpty())
    }
}
