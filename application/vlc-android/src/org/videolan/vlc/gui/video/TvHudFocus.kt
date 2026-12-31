package org.videolan.vlc.gui.video

import android.view.View
import android.view.ViewGroup
import android.view.Window
import androidx.core.view.doOnPreDraw
import org.videolan.vlc.gui.view.requestDrawerFocus

/** The legacy HUD has a second, separate row of controls above the video. */
internal class TvHudFocus(
    private val window: Window,
    private val play: View,
    controls: ViewGroup,
    secondary: ViewGroup? = null,
    private val canFocus: () -> Boolean,
) {
    private val regions = listOfNotNull(controls, secondary).associateWith { it.descendantFocusability }
    private var active = true

    init {
        if (!controls.isShown) setActive(false)
    }

    fun ensureFocus() {
        if (!needsPlayFocus()) return
        play.requestDrawerFocus()
        // Layout may discard the request, or a key may have selected another control by now.
        play.doOnPreDraw { if (needsPlayFocus()) play.requestDrawerFocus() }
    }

    private fun needsPlayFocus(): Boolean {
        if (!active || !play.hasWindowFocus() || !play.canTakeFocus()) return false
        val focused = window.currentFocus
        if (focused != null && focused.canTakeFocus() &&
            regions.keys.any { it !== focused && it.findFocus() === focused }) return false
        return canFocus()
    }

    private fun View.canTakeFocus() = isShown && isEnabled && isFocusable

    // Block focus through the fade-out and reveal. Otherwise Android can automatically
    // select the first child (the timeline) as soon as the HUD becomes visible again.
    fun setActive(active: Boolean) {
        if (this.active == active) return
        this.active = active
        for ((region, original) in regions) {
            region.descendantFocusability = if (active) original else ViewGroup.FOCUS_BLOCK_DESCENDANTS
        }
        if (!active) regions.keys.forEach { it.clearFocus() }
    }
}
