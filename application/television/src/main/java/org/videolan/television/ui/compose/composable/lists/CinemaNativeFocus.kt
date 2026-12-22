package org.videolan.television.ui.compose.composable.lists

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.toArgb
import androidx.recyclerview.widget.RecyclerView
import org.videolan.vlc.gui.view.TvEdgeBump
import org.videolan.vlc.gui.view.TvEdgeDirection
import kotlin.math.roundToInt
import org.videolan.television.ui.compose.theme.CinemaFocus
import org.videolan.television.ui.compose.theme.CinemaGlass

internal interface CinemaNativeFocus {
    fun disarmFocus(restoreFocus: Boolean = true)
}

internal fun View.focusedCinemaNativeGrid(): CinemaNativeFocus? =
    generateSequence(findFocus()) { it.parent as? View }
        .filterIsInstance<CinemaNativeFocus>().lastOrNull()

internal fun View.clearCinemaFocus() {
    val windowRoot = rootView as? ViewGroup
    if (hasFocus() && windowRoot != null && windowRoot !== this) {
        val old = windowRoot.descendantFocusability
        windowRoot.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        try {
            clearFocus()
            isFocusable = false
        } finally {
            windowRoot.descendantFocusability = old
        }
    } else {
        isFocusable = false
    }
}

internal fun ViewGroup.cinemaChildParams(width: Int, height: Int): ViewGroup.LayoutParams {
    val dimensions = ViewGroup.LayoutParams(width, height)
    return (this as? RecyclerView)?.layoutManager?.generateLayoutParams(dimensions) ?: dimensions
}

internal fun stillOwnsCinemaRequest(
    original: Any?, current: Any?, insideGrid: Boolean, windowFocused: Boolean = true,
): Boolean = windowFocused && (insideGrid || current === original)

internal enum class CinemaFocusAttempt { Focused, WaitingForLayout, Unavailable }

internal fun View.requestCinemaNativeFocus(): Boolean =
    isAttachedToWindow && hasWindowFocus() && isShown && isFocusable && isEnabled &&
        if (isInTouchMode && !isFocusableInTouchMode) requestFocusFromTouch() else requestFocus()

internal fun View?.focusCinemaItem(): CinemaFocusAttempt = when {
    this == null || !isLaidOut || isLayoutRequested -> CinemaFocusAttempt.WaitingForLayout
    hasFocus() || (requestCinemaNativeFocus() && hasFocus()) -> CinemaFocusAttempt.Focused
    else -> CinemaFocusAttempt.Unavailable
}

internal fun FocusRequester.tryCinemaFocus(): Boolean =
    runCatching { requestFocus() }.getOrDefault(false)

internal fun cinemaNativeFocusBackground(
    context: Context,
    stroke: Float = 2.5f,
    radius: Float = 12f,
    fill: Int = CinemaGlass.toArgb(),
    idleStroke: Int? = null,
) = StateListDrawable().apply {
    val density = context.resources.displayMetrics.density
    fun shape(border: Int?) = GradientDrawable().apply {
        cornerRadius = radius * density
        setColor(fill)
        if (border != null) setStroke((stroke * density).roundToInt().coerceAtLeast(1), border)
    }
    addState(intArrayOf(android.R.attr.state_focused), shape(CinemaFocus.toArgb()))
    addState(intArrayOf(android.R.attr.state_activated), shape(CinemaFocus.toArgb()))
    addState(intArrayOf(), shape(idleStroke))
}

internal fun View.handleCinemaEdge(
    edge: CinemaGridEdge?,
    direction: TvEdgeDirection,
    crossRegion: (() -> Boolean)? = null,
): Boolean {
    if (edge == null) return false
    val focused = findFocus()?.takeUnless { it === this } ?: return false
    if (cinemaEdgeNavigation(edge, crossRegion?.invoke() == true) == CinemaEdgeNavigation.Bump) {
        TvEdgeBump.play(focused, direction)
    }
    return true
}
