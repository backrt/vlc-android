package org.videolan.television.ui.nativeview

import android.content.Context
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import org.videolan.vlc.gui.view.TvEdgeBump
import org.videolan.vlc.gui.view.TvEdgeDirection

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

internal fun cinemaSwatchFocusBackground(context: Context, fill: Int, selected: Boolean) =
    StateListDrawable().apply {
        fun swatch(border: Int, width: Int) = CinemaStyle.solid(context, fill, 7f).apply { setStroke(width, border) }
        addState(intArrayOf(android.R.attr.state_focused), swatch(CinemaStyle.Focus, context.dp(3).coerceAtLeast(1)))
        addState(intArrayOf(), swatch(if (selected) CinemaStyle.Accent else CinemaStyle.Rim, 1))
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

internal fun MotionEvent.isCinemaOptionsClick(): Boolean =
    Build.VERSION.SDK_INT >= 23 && actionMasked == MotionEvent.ACTION_BUTTON_PRESS &&
        actionButton == MotionEvent.BUTTON_SECONDARY

internal fun Int.isCinemaOptionsKey(): Boolean =
    this == KeyEvent.KEYCODE_MENU || this == KeyEvent.KEYCODE_BUTTON_X
