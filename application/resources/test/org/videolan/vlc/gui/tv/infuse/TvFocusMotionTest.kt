package org.videolan.vlc.gui.tv.infuse

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TvFocusMotionTest {
    private val circle = TvRingFrame(12f, 40f, 52f, 80f, 20f, 3.25f, gap = 2f)
    private val card = TvRingFrame(80f, 90f, 220f, 200f, 14f, 4f)
    private val motion = TvFocusMotion()

    @Test
    fun shapeInferenceClampsPillsAndRespectsCardCorners() {
        assertEquals(20f, tvRingRadius(40f, 40f, null, false, 1f))
        assertEquals(18f, tvRingRadius(108f, 36f, null, true, 1f))
        assertEquals(18f, tvRingRadius(108f, 36f, 999f, false, 1f))
        assertEquals(16f, tvRingRadius(126f, 86f, 16f, false, 1f))
        assertEquals(0f, tvRingRadius(126f, 86f, 0f, false, 1f))
        assertEquals(28f, tvRingRadius(252f, 172f, null, false, 2f))
    }

    @Test
    fun onlySmallCircularControlsUseTheNarrowerStroke() {
        assertEquals(3.25f, tvRingStroke(44f, 44f, 22f, 1f))
        assertEquals(4f, tvRingStroke(44f, 44f, 8f, 1f))
        assertEquals(4f, tvRingStroke(120f, 36f, 18f, 1f))
        assertEquals(6.5f, tvRingStroke(96f, 96f, 48f, 2f))
        assertEquals(8f, tvRingStroke(97f, 97f, 48.5f, 2f))
    }

    @Test
    fun firstFrameFadesAtTheDestinationAndDoesNotFlyFromTheOrigin() {
        assertEquals(130L, motion.begin(card, enter = true))
        motion.sample(card, 0f)
        val frame = motion.current
        assertEquals(0f, frame.opacity)
        assertEquals(1.018f * card.width, frame.width, .001f)
        assertEquals(1.018f * card.height, frame.height, .001f)
        assertEquals(card.left + card.right, frame.left + frame.right, .001f)
        assertEquals(card.top + card.bottom, frame.top + frame.bottom, .001f)
        motion.sample(card, 1f)
        assertEquals(card, frame)
    }

    @Test
    fun everyEdgeRadiusAndStrokeMorphFromTheLastPresentedFrameOnReversal() {
        motion.begin(circle, enter = true)
        motion.sample(circle, 1f)
        assertEquals(160L, motion.begin(card, enter = false))
        motion.sample(card, .5f)
        assertTrue(motion.current.radius in card.radius..circle.radius)
        assertTrue(motion.current.stroke in circle.stroke..card.stroke)
        assertTrue(motion.current.gap in circle.gap..card.gap)
        val midway = motion.current.copy()
        motion.begin(circle, enter = false)
        motion.sample(circle, 0f)
        assertEquals(midway, motion.current)
        motion.sample(circle, .5f)
        assertTrue(motion.current.left in circle.left..midway.left)
        motion.sample(circle, 1f)
        assertEquals(circle, motion.current)
    }

    @Test
    fun scrollDeltaIsAppliedInFullDuringAndAfterFlight() {
        motion.begin(circle, enter = true)
        motion.sample(circle, 1f)
        motion.begin(card, enter = false)
        motion.sample(card, .25f)
        val before = motion.current.copy()
        val moved = card.copy(left = 67f, right = 207f, top = 73f, bottom = 183f)
        motion.sample(moved, .25f)
        assertEquals(before.left - 13f, motion.current.left, .001f)
        assertEquals(before.bottom - 17f, motion.current.bottom, .001f)
        motion.sample(moved, 1f)
        assertEquals(moved, motion.current)
        motion.sample(card, 1f)
        assertEquals(card, motion.current)
    }

    @Test
    fun scrollingInAnotherShelfLeavesTheFixedOriginAloneAndTracksTheSharedAxis() {
        motion.sample(circle, 1f)
        val to = translated(420f, 120f)
        val moved = translated(360f, 100f)
        val keys = TvDirectionKeys()
        keys.down(KeyEvent.KEYCODE_DPAD_RIGHT, 0, 0L)
        keys.down(KeyEvent.KEYCODE_DPAD_RIGHT, 1, 450L)
        val travel = keys.consume(451L, sharedX = false)
        val duration = motion.begin(to, false, travel = travel, sharedX = false)
        assertTrue(duration in 160L..240L)
        motion.sample(moved, 0f)
        assertEquals(circle.centerX, motion.current.centerX, .001f)
        assertEquals(circle.centerY - 20f, motion.current.centerY, .001f)
        motion.sample(to, .3f)
        val mid = motion.current.copy()
        motion.sample(moved, .3f)
        assertTrue(motion.current.centerX > mid.centerX - 60 && motion.current.centerX < mid.centerX)
        assertEquals(mid.centerY - 20f, motion.current.centerY, .001f)
        motion.sample(moved, 1f)
        assertEquals(moved, motion.current)

        // HomeGridView: each row has a different shelf but shares the vertical scroller.
        keys.down(KeyEvent.KEYCODE_DPAD_DOWN, 0, 500L)
        keys.down(KeyEvent.KEYCODE_DPAD_DOWN, 1, 950L)
        val down = keys.consume(951L, sharedX = false, sharedY = true)
        assertEquals(TvFocusTravel.REPEAT, down)
        assertEquals(88L, motion.begin(to, false, travel = down, sharedX = false))
        motion.sample(to, .5f)
        val duringRepeat = motion.current.copy()
        motion.sample(moved, .5f)
        assertEquals(duringRepeat.centerY - 20f, motion.current.centerY, .001f)
        assertEquals(duringRepeat.centerX - 60f * .875f, motion.current.centerX, .001f)
    }

    @Test
    fun favoriteCornersStayConcentricThroughLiftAndPressAndNeverCrossTheAirGap() {
        for (density in listOf(.75f, 1f, 1.5f, 2f)) {
            for (scale in listOf(.96f, 1f, 1.06f, 1.06f * .96f, 1.06f * 1.1f)) {
                val width = 218f * density
                val height = 114f * density
                val frame = TvRingFrame()
                frame.place(17f, 23f, 17f + width * scale, 23f + height * scale, width, height, 16f * density, density)
                assertEquals(16f * density * scale, frame.radius, .001f)
                assertEquals(frame.radius, frame.radiusY, .001f)
                assertEquals(4f * density, frame.stroke, .001f)
                assertEquals(4.5f * density, frame.outset, .001f)
                val centerLineRadius = frame.radius + frame.outset
                assertEquals(frame.left + frame.radius, frame.left - frame.outset + centerLineRadius, .001f)
                assertEquals(frame.right - frame.radius, frame.right + frame.outset - centerLineRadius, .001f)
                assertEquals(frame.top + frame.radiusY, frame.top - frame.outset + centerLineRadius, .001f)
                assertEquals(frame.bottom - frame.radiusY, frame.bottom + frame.outset - centerLineRadius, .001f)
                // Concentric arcs stay this far apart at every angle, including the diagonals.
                assertEquals(2.5f * density, centerLineRadius - frame.stroke / 2 - frame.radius, .001f)
            }
        }
    }

    @Test
    fun circlesKeepTheirLocalSizeClassAndAxisSpecificRadiiWhenScaled() {
        val frame = TvRingFrame()
        frame.place(0f, 0f, 48f * 1.06f, 48f * 1.1f, 48f, 48f, 24f, 1f)
        assertEquals(2f, frame.gap)
        assertEquals(3.25f, frame.stroke)
        assertEquals(3.625f, frame.outset)
        assertEquals(frame.width * .5f + frame.outset, frame.radius + frame.outset, .001f)
        assertEquals(frame.height * .5f + frame.outset, frame.radiusY + frame.outset, .001f)
    }

    private fun translated(dx: Float, dy: Float) = circle.copy(
        left = circle.left + dx, right = circle.right + dx, top = circle.top + dy, bottom = circle.bottom + dy,
    )

    @Test
    fun travelTimeUsesCenterDistanceInDpAndSaturates() {
        motion.sample(circle, 1f)
        assertEquals(160L, motion.begin(translated(160f, 0f), false))
        assertEquals(160L, motion.begin(translated(0f, -320f), false, density = 2f))
        assertEquals(200L, motion.begin(translated(-360f, 0f), false))
        assertEquals(228L, motion.begin(translated(300f, -400f), false))
        assertEquals(240L, motion.begin(translated(0f, 560f), false))
        assertEquals(240L, motion.begin(translated(1800f, 200f), false))
    }

    @Test
    fun allDirectionsHaveIndependentLeadingEdgesAndThirtyMillisecondLag() {
        // Small moves expose the edge delay before the 6% stretch limit takes effect.
        for (dx in listOf(-5f, 0f, 5f)) for (dy in listOf(-5f, 0f, 5f)) {
            if (dx == 0f && dy == 0f) continue
            motion.sample(circle, 1f)
            val destination = translated(dx, dy)
            val duration = motion.begin(destination, false)
            motion.sample(destination, 29f / duration)
            val frame = motion.current
            if (dx != 0f) {
                val front = if (dx > 0) frame.right - circle.right else frame.left - circle.left
                val rear = if (dx > 0) frame.left - circle.left else frame.right - circle.right
                assertTrue(front / dx > .4f)
                assertEquals(0f, rear, .001f)
            } else assertEquals(circle.width, frame.width)
            if (dy != 0f) {
                val front = if (dy > 0) frame.bottom - circle.bottom else frame.top - circle.top
                val rear = if (dy > 0) frame.top - circle.top else frame.bottom - circle.bottom
                assertTrue(front / dy > .4f)
                assertEquals(0f, rear, .001f)
            } else assertEquals(circle.height, frame.height)
            motion.sample(destination, 32f / duration)
            if (dx != 0f) assertTrue((if (dx > 0) frame.left - circle.left else frame.right - circle.right) / dx > 0f)
            if (dy != 0f) assertTrue((if (dy > 0) frame.top - circle.top else frame.bottom - circle.bottom) / dy > 0f)
            motion.sample(destination, 1f)
            assertEquals(destination, frame)
        }
    }

    @Test
    fun repeatedDownEvery45msNeverEnclosesAnotherRowAndLandsOnTheLiveTarget() {
        val row = TvRingFrame(64f, 50f, 544f, 98f, 14f, 4f)
        val keys = TvDirectionKeys()
        motion.sample(row, 1f)
        repeat(16) { step ->
            val top = row.top + 60f * (step + 1)
            val target = row.copy(top = top, bottom = top + row.height)
            keys.down(20, step, step * 45L)
            val duration = motion.begin(target, false, travel = keys.consume(step * 45L))
            assertEquals(if (step == 0) 160L else 88L, duration)
            for (ms in 0..45) {
                motion.sample(target, ms.toFloat() / duration)
                assertTrue(motion.current.height <= row.height * 1.06f + .001f)
                assertEquals(row.width, motion.current.width, .001f)
            }
            if (step > 0) assertTrue(target.centerY - motion.current.centerY in 0f..14f)
            if (step == 15) {
                motion.sample(target, 1f)
                assertEquals(target, motion.current)
            }
        }
    }

    @Test
    fun onlyHeldSameDirectionRepeatsAreFastAndEachEventCanBeConsumedOnce() {
        val keys = TvDirectionKeys()
        fun down(direction: Int, count: Int, at: Long): TvFocusTravel {
            keys.down(direction, count, at)
            return keys.consume(at + 8L)
        }
        assertEquals(TvFocusTravel.NORMAL, down(20, 0, 100L))
        keys.up(20)
        assertEquals(TvFocusTravel.TAP, down(20, 0, 146L))
        assertEquals(TvFocusTravel.NORMAL, down(19, 0, 180L))
        assertEquals(TvFocusTravel.REPEAT, down(19, 1, 680L))
        assertEquals(TvFocusTravel.NORMAL, keys.consume(690L))
        assertEquals(TvFocusTravel.NORMAL, down(20, 2, 720L))
        keys.up(20)
        assertEquals(TvFocusTravel.NORMAL, down(20, 3, 760L))
        keys.down(20, 4, 800L)
        assertEquals(TvFocusTravel.NORMAL, keys.consume(1100L))
        keys.reset()
        assertEquals(TvFocusTravel.NORMAL, down(20, 5, 1160L))
    }

    @Test
    fun quickTapsRemainVisibleAndOnlyRepeatsDropSpringAndEdgeLag() {
        motion.sample(circle, 1f)
        val far = translated(900f, -720f)
        motion.begin(far, false)
        for (ms in 0..240) {
            motion.sample(far, ms / 240f)
            assertTrue(motion.current.height <= circle.height * 1.06f + .001f)
            assertTrue(motion.current.width <= circle.width * 1.06f + .001f)
        }
        assertEquals(240L, motion.begin(circle, false))
        assertTrue(motion.begin(circle, false, travel = TvFocusTravel.TAP) in 120L..160L)
        motion.sample(circle, .4f)
        assertTrue(motion.current.width > circle.width)
        assertTrue(motion.current.centerX > circle.centerX)
        motion.sample(far, 1f)
        val duration = motion.begin(circle, false, travel = TvFocusTravel.REPEAT, durationScale = 2f)
        assertTrue(duration in 80L..100L)
        for (ms in 0L..duration) {
            motion.sample(circle, ms.toFloat() / duration)
            assertEquals(circle.width, motion.current.width, .001f)
            assertEquals(circle.height, motion.current.height, .001f)
        }
        assertEquals(circle, motion.current)
        assertEquals(0L, motion.begin(far, false, travel = TvFocusTravel.REPEAT, durationScale = 0f))
    }

    @Test
    fun alternatingTapsAndRepeatsNeverCompoundAnInterruptedStretch() {
        motion.sample(circle, 1f)
        val cadence = listOf(140L, 140L, 45L, 45L, 140L, 160L, 45L)
        repeat(40) { index ->
            val target = if (index % 2 == 0) translated(650f, 410f) else circle
            val travel = if (cadence[index % cadence.size] == 45L) TvFocusTravel.REPEAT else TvFocusTravel.TAP
            val duration = motion.begin(target, false, travel = travel)
            val untilNextKey = cadence[(index + 1) % cadence.size]
            for (ms in 0L..untilNextKey) {
                motion.sample(target, ms.toFloat() / duration)
                assertTrue(motion.current.width <= 1.06f * circle.width + .001f)
                assertTrue(motion.current.height <= 1.06f * circle.height + .001f)
            }
        }
    }

    @Test
    fun landingSpringDoesNotOvershootPositionOrInvertWideToNarrowMorphs() {
        motion.sample(circle, 1f)
        val right = translated(100f, 0f)
        motion.begin(right, false)
        motion.sample(right, .8f)
        assertEquals(1.018f, motion.current.height / circle.height, .001f)
        assertTrue(motion.current.centerX <= right.centerX)
        motion.sample(right, 1f)
        assertEquals(right, motion.current)
        motion.sample(card.copy(left = -550f, right = 610f), 1f)
        motion.begin(circle, false)
        repeat(101) {
            motion.sample(circle, it * .01f)
            assertTrue(motion.current.width > 0f && motion.current.height > 0f)
            assertTrue(motion.current.radius <= motion.current.width * .5f + .001f)
        }
    }

    @Test
    fun focusNeverInvertsForegroundAndBackground() {
        assertEquals(0xCC354052.toInt(), InfuseRowAppearance.surface(true, true))
        assertEquals(InfuseTokens.FOCUS_SURFACE, InfuseRowAppearance.surface(true, false, sidebar = true))
        assertEquals(-1, InfuseRowAppearance.primary(true))
        assertEquals(-1, InfuseRowAppearance.secondary(true))
    }
}
