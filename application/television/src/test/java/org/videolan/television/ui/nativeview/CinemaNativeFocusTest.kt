package org.videolan.television.ui.nativeview

import android.view.KeyEvent
import android.view.View
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.videolan.vlc.gui.view.TvEdgeKeys

class CinemaNativeFocusTest {
    @Test
    fun laidOutCardIsFocusedDirectlyOutsideTouchMode() {
        val card = readyCard(inTouchMode = false)
        var hasFocus = false
        every { card.hasFocus() } answers { hasFocus }
        every { card.requestFocus() } answers {
            hasFocus = true
            true
        }

        assertEquals(CinemaFocusAttempt.Focused, card.focusCinemaItem())
        verify(exactly = 1) { card.requestFocus() }
        verify(exactly = 0) { card.requestFocusFromTouch() }
    }

    @Test
    fun touchModeUsesAndroidsFocusFromTouchEntry() {
        val card = readyCard(inTouchMode = true)
        var hasFocus = false
        every { card.hasFocus() } answers { hasFocus }
        every { card.requestFocusFromTouch() } answers {
            hasFocus = true
            true
        }

        assertEquals(CinemaFocusAttempt.Focused, card.focusCinemaItem())
        verify(exactly = 1) { card.requestFocusFromTouch() }
        verify(exactly = 0) { card.requestFocus() }
    }

    @Test
    fun onlyAnUnlaidOutCardReportsThatItCanBeRetried() {
        val card = readyCard(inTouchMode = true)
        every { card.requestFocusFromTouch() } returns false
        assertEquals(CinemaFocusAttempt.Unavailable, card.focusCinemaItem())

        every { card.isLaidOut } returns false
        assertEquals(CinemaFocusAttempt.WaitingForLayout, card.focusCinemaItem())
        verify(exactly = 1) { card.requestFocusFromTouch() }
    }

    @Test
    fun backgroundWindowNeverAttemptsToLeaveTouchMode() {
        val card = readyCard(inTouchMode = true)
        every { card.hasWindowFocus() } returns false

        assertEquals(CinemaFocusAttempt.Unavailable, card.focusCinemaItem())
        verify(exactly = 0) { card.requestFocusFromTouch() }
    }

    @Test
    fun anAcceptedRequestStillNeedsActualCardFocus() {
        val card = readyCard(inTouchMode = false)
        every { card.requestFocus() } returns true

        assertEquals(CinemaFocusAttempt.Unavailable, card.focusCinemaItem())
    }

    @Test
    fun failedVerticalHandoffLeavesBothKeyEventsUnhandled() {
        val keys = TvEdgeKeys()
        var phase = KeyEvent.ACTION_DOWN
        val event = mockk<KeyEvent> {
            every { hasNoModifiers() } returns true
            every { keyCode } returns KeyEvent.KEYCODE_DPAD_UP
            every { repeatCount } returns 0
            every { action } answers { phase }
        }
        assertFalse(keys.intercept(event) { false })
        phase = KeyEvent.ACTION_UP
        assertFalse(keys.intercept(event) { error("Release must not request focus") })
    }

    @Test
    fun trailingBoundaryConsumesDownRepeatAndReleaseWithoutMovingFocus() {
        val keys = TvEdgeKeys()
        var phase = KeyEvent.ACTION_DOWN
        var repeats = 0
        val event = mockk<KeyEvent> {
            every { hasNoModifiers() } returns true
            every { keyCode } returns KeyEvent.KEYCODE_DPAD_DOWN
            every { repeatCount } answers { repeats }
            every { action } answers { phase }
        }
        val edge = { direction: org.videolan.vlc.gui.view.TvEdgeDirection ->
            cinemaGridEdge(position = 7, size = 8, columns = 1, direction = direction, rtl = false) == CinemaGridEdge.Bottom
        }
        assertEquals(true, keys.intercept(event, edge))
        repeats = 1
        assertEquals(true, keys.intercept(event, edge))
        phase = KeyEvent.ACTION_UP
        assertEquals(true, keys.intercept(event) { error("A paired release must not move focus") })
        assertFalse(keys.intercept(event, edge))
    }

    private fun readyCard(inTouchMode: Boolean): View = mockk {
        every { isLaidOut } returns true
        every { isLayoutRequested } returns false
        every { isAttachedToWindow } returns true
        every { hasWindowFocus() } returns true
        every { hasFocus() } returns false
        every { isShown } returns true
        every { isFocusable } returns true
        every { isEnabled } returns true
        every { isInTouchMode } returns inTouchMode
        every { isFocusableInTouchMode } returns false
    }
}
