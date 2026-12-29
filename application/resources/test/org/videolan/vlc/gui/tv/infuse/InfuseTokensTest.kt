package org.videolan.vlc.gui.tv.infuse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class InfuseTokensTest {
    @Test
    fun surfacesAndTextUseTheSpecifiedArgbValues() {
        assertEquals(0xFF0A0C10.toInt(), InfuseTokens.CANVAS)
        assertEquals(0xFF111827.toInt(), InfuseTokens.CANVAS_TOP)
        assertEquals(0x0CFFFFFF, InfuseTokens.GROUP_SURFACE)
        assertEquals(0x0FFFFFFF, InfuseTokens.DIVIDER_HAIRLINE)
        assertEquals(0x1EFFFFFF, InfuseTokens.GHOST_SURFACE)
        assertEquals(0x14FFFFFF, InfuseTokens.TOOL_SURFACE)
        assertEquals(0x1AFFFFFF, InfuseTokens.SELECTED_SUBTLE)
        assertEquals(-1, InfuseTokens.FOCUS_WHITE)
        assertEquals(InfuseTokens.CANVAS, InfuseTokens.INK_DARK)
        assertEquals(0x9E0A0C10.toInt(), InfuseTokens.INK_DARK_SECONDARY)
        assertEquals(0xFFF5F7FA.toInt(), InfuseTokens.TEXT_PRIMARY)
        assertEquals(0xADFFFFFF.toInt(), InfuseTokens.TEXT_SECONDARY)
        assertEquals(0x73FFFFFF, InfuseTokens.TEXT_TERTIARY)
        assertEquals(0xFF3B82F6.toInt(), InfuseTokens.ACCENT_BLUE)
        assertEquals(0xFF7EB6FF.toInt(), InfuseTokens.ACCENT_ICE)
        assertEquals(0x57FFFFFF, InfuseTokens.BADGE_STROKE)
        assertEquals(1f, InfuseTokens.BADGE_STROKE_DP, 0f)
        assertEquals(4f, InfuseTokens.BADGE_CORNER_DP, 0f)
        assertEquals(22, InfuseTokens.DIVIDER_INSET_DP)
        assertTrue(InfuseTokens.SCREEN_MARGIN_H in 56..60)
    }

    @Test
    fun tilePresetsHaveDistinctOrderedGradientStops() {
        assertEquals(
            mapOf(
                "LIBRARY" to (0xFF2B6AD8.toInt() to 0xFF16377A.toInt()),
                "MOVIES" to (0xFFE26B34.toInt() to 0xFF993916.toInt()),
                "FILES" to (0xFF27786B.toInt() to 0xFF123E38.toInt()),
                "MUSIC" to (0xFF57439E.toInt() to 0xFF2B1F5C.toInt()),
                "STREAM" to (0xFF324156.toInt() to 0xFF18202D.toInt()),
            ),
            InfuseTokens.TilePreset.entries.associate { it.name to (it.start to it.end) },
        )
    }
}
