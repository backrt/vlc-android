package org.videolan.vlc.gui.tv.infuse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TvPressMotionTest {
    @Test
    fun firstDownCompressesAndRepeatDoesNotRetrigger() {
        val motion = TvPressMotion()
        assertFalse(motion.release())
        assertFalse(motion.down(1))
        assertTrue(motion.down(0))
        assertEquals(80L, motion.duration)
        motion.sample(.5f)
        assertEquals(.97f, motion.scale, .0001f)
        assertEquals(.75f, motion.flash, .0001f)
        assertFalse(motion.down(0))
        assertFalse(motion.down(4))
        motion.sample(1f)
        assertTrue(motion.held)
        assertEquals(1.06f * .96f, 1.06f * motion.scale, .0001f)
        assertEquals(1f, motion.flash, .0001f)
    }

    @Test
    fun releaseOrCancelReboundsFromCurrentCompressionWithSmallOvershoot() {
        val motion = TvPressMotion()
        motion.down(0)
        motion.sample(.6f)
        val before = motion.scale
        assertTrue(motion.release())
        assertFalse(motion.release())
        assertEquals(140L, motion.duration)
        motion.sample(0f)
        assertEquals(before, motion.scale, .0001f)
        motion.sample(.6f)
        assertTrue(motion.scale > 1f && motion.scale < 1.004f)
        assertEquals(0f, motion.flash, 0f)
        val rebound = motion.scale
        assertTrue(motion.down(0))
        motion.sample(0f)
        assertEquals(rebound, motion.scale, .0001f)
        motion.sample(1f)
        motion.release()
        motion.sample(1f)
        assertEquals(1f, motion.scale, 0f)
        assertFalse(motion.held)
    }

    @Test
    fun singlePulseHasAFastAttackAndLongerFade() {
        assertEquals(160L, TvPressMotion.PULSE_MS)
        assertEquals(0f, TvPressMotion.pulse(-1), 0f)
        assertEquals(0f, TvPressMotion.pulse(0), 0f)
        assertEquals(.5f, TvPressMotion.pulse(20), .0001f)
        assertEquals(1f, TvPressMotion.pulse(40), 0f)
        assertEquals(.5f, TvPressMotion.pulse(100), .0001f)
        assertEquals(0f, TvPressMotion.pulse(160), 0f)
        assertEquals(0f, TvPressMotion.pulse(240), 0f)
    }

    @Test
    fun sameFrameTapIsVisibleButCancelledGestureDoesNotDip() {
        for (cancelled in listOf(false, true)) {
            val motion = TvPressMotion()
            motion.down(0)
            motion.release(cancelled)
            motion.sample(0f)
            assertEquals(1f, motion.scale, .0001f)
            motion.sample(.2f)
            assertEquals(if (cancelled) 1f else .96f, motion.scale, .0001f)
            motion.sample(1f)
            assertEquals(1f, motion.scale, .0001f)
        }
    }
}
