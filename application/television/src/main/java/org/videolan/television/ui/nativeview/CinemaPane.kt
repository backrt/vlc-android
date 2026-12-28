package org.videolan.television.ui.nativeview

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.recyclerview.widget.RecyclerView

internal data class CinemaPageVisibility(val visibility: Int, val focusability: Int, val accessibility: Int)

internal fun cinemaPageVisibility(active: Boolean) = if (active) {
    CinemaPageVisibility(View.VISIBLE, ViewGroup.FOCUS_AFTER_DESCENDANTS, View.IMPORTANT_FOR_ACCESSIBILITY_AUTO)
} else {
    CinemaPageVisibility(View.GONE, ViewGroup.FOCUS_BLOCK_DESCENDANTS, View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS)
}

internal fun ViewGroup.setCinemaPageActive(active: Boolean) {
    val state = cinemaPageVisibility(active)
    descendantFocusability = state.focusability
    importantForAccessibility = state.accessibility
    visibility = state.visibility
    if (!active) stopCinemaPageMotion()
}

private fun View.stopCinemaPageMotion() {
    if (this is RecyclerView) stopScroll()
    if (this is CinemaVerticalView<*>) cancelFocusRequest()
    if (this is ViewGroup) for (index in 0 until childCount) getChildAt(index).stopCinemaPageMotion()
}

internal abstract class CinemaPane(context: Context) : FrameLayout(context) {
    init {
        clipChildren = false
        clipToPadding = false
    }

    abstract fun focusEntry(): Boolean
    open fun focusContent(): Boolean = focusEntry()
    open fun leave() = Unit
    open fun back(): Boolean = false
    open fun release() = Unit
}
