package org.videolan.vlc.gui.tv.infuse

import org.junit.Assert.assertEquals
import org.junit.Test

class InfuseFocusAnimatorTest {
    @Test
    fun eachComponentLiftsToItsOwnScaleAndDepth() {
        assertEquals(180L, InfuseFocusAnimator.DURATION_MS)
        assertEquals(1.02f, InfuseTokens.TAB_SCALE, 0f)
        assertEquals(1.008f, InfuseTokens.WIDE_ROW_SCALE, 0f)
        assertEquals(1.018f, InfuseRowAppearance.scale(true), 0f)
        assertEquals(InfuseLift.Row.scale, InfuseRowAppearance.scale(false), 0f)
        assertEquals(1.06f, InfuseLift.Card.scaleFor(true), 0f)
        assertEquals(10f, InfuseLift.Card.depthFor(true), 0f)
        assertEquals(1.01f, InfuseLift.Row.scaleFor(true), 0f)
        assertEquals(8f, InfuseLift.Row.depthFor(true), 0f)
        assertEquals(1.025f, InfuseLift.Pill.scaleFor(true), 0f)
        assertEquals(6f, InfuseLift.Pill.depthFor(true), 0f)
    }

    @Test
    fun customFocusScaleClearsAlongWithDepthOnFocusLoss() {
        assertEquals(1.06f, InfuseLift.Pill.scaleFor(true, 1.06f), 0f)
        for (lift in InfuseLift.entries) {
            assertEquals(1f, lift.scaleFor(false, 1.1f), 0f)
            assertEquals(0f, lift.depthFor(false), 0f)
        }
    }
}
