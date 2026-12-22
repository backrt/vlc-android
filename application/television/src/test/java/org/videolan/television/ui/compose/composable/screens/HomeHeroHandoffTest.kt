package org.videolan.television.ui.compose.composable.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.videolan.television.ui.compose.composable.lists.CinemaFocusAttempt
import org.videolan.television.ui.compose.composable.screens.HomeHeroHandoff.*

class HomeHeroHandoffTest {
    @Test fun upPrefersSelectedTabAndFallsBackToSystemFocusSearch() {
        assertTrue(focusHomeNavigation({ true }) { error("Selected tab already has focus") })
        assertTrue(focusHomeNavigation({ false }) { true })
        assertFalse(focusHomeNavigation({ false }) { false })
    }

    @Test fun focusedCardOrPendingLayoutStillRequiresFocusConfirmation() {
        for (attempt in listOf(CinemaFocusAttempt.Focused, CinemaFocusAttempt.WaitingForLayout)) {
            val handoff = EnteringShelves.afterShelfRequest(attempt)
            assertEquals(EnteringShelves, handoff)
            assertEquals(EnteringShelves, handoff.confirmHeroFocus())
            assertEquals(Idle, handoff.confirmShelfFocus())
        }
    }

    @Test fun unavailableTargetAndTimeoutAllowAnotherDownPress() {
        assertEquals(Idle, EnteringShelves.afterShelfRequest(CinemaFocusAttempt.Unavailable))
        assertEquals(Idle, EnteringShelves.expire())
        assertEquals(EnteringShelves, EnteringShelves.afterShelfRequest(CinemaFocusAttempt.WaitingForLayout))
    }

    @Test fun returningToHeroSurvivesShelfFocusUntilHeroGainsFocusOrTimesOut() {
        assertEquals(ReturningToHero, ReturningToHero.confirmShelfFocus())
        assertEquals(Idle, ReturningToHero.confirmHeroFocus())
        assertEquals(Idle, ReturningToHero.expire())
    }
}
