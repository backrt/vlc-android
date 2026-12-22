package org.videolan.television.ui.compose.composable.lists

import android.view.View
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Test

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
