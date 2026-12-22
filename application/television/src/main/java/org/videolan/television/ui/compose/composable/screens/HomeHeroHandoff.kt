package org.videolan.television.ui.compose.composable.screens

import org.videolan.television.ui.compose.composable.lists.CinemaFocusAttempt

internal const val HomeHandoffTimeoutMillis = 1_000L

internal enum class HomeHeroHandoff {
    Idle, EnteringShelves, ReturningToHero;

    fun afterShelfRequest(attempt: CinemaFocusAttempt) =
        if (this == EnteringShelves && attempt == CinemaFocusAttempt.Unavailable) Idle else this

    fun confirmShelfFocus() = if (this == EnteringShelves) Idle else this
    fun confirmHeroFocus() = if (this == ReturningToHero) Idle else this
    fun expire() = Idle
}

internal fun focusHomeNavigation(requestSelectedTab: () -> Boolean, moveUp: () -> Boolean): Boolean =
    requestSelectedTab() || moveUp()
