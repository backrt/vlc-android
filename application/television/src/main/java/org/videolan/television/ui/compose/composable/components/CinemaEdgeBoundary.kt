package org.videolan.television.ui.compose.composable.components

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.os.SystemClock
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import org.videolan.vlc.gui.view.TvEdgeBump
import org.videolan.vlc.gui.view.TvEdgeDirection
import org.videolan.vlc.gui.view.TvEdgeKeys

internal fun Modifier.cinemaEdgeBoundary(
    blockLeft: Boolean = false,
    blockRight: Boolean = false,
    blockUp: Boolean = false,
    blockDown: Boolean = false,
    handoffDown: (() -> Boolean)? = null,
): Modifier {
    if (!(blockLeft || blockRight || blockUp || blockDown) && handoffDown == null) return this
    return composed {
        val density = LocalDensity.current.density
        val bump = remember(density) { CinemaComposeBump(density) }
        val keys = remember { TvEdgeKeys() }
        DisposableEffect(bump) { onDispose { bump.clear() } }

        Modifier.onPreviewKeyEvent { event ->
            bump.focused && keys.intercept(event.nativeKeyEvent) { direction ->
                if (direction == TvEdgeDirection.Down && handoffDown != null) {
                    if (!handoffDown()) bump.play(direction)
                    return@intercept true
                }
                val blocked = when (direction) {
                    TvEdgeDirection.Left -> blockLeft
                    TvEdgeDirection.Right -> blockRight
                    TvEdgeDirection.Up -> blockUp
                    TvEdgeDirection.Down -> blockDown
                }
                if (blocked) bump.play(direction)
                blocked
            }
        }.onFocusChanged {
            bump.focused = it.isFocused
            if (!it.isFocused) {
                bump.clear()
                keys.reset()
            }
        }.graphicsLayer {
            translationX = bump.x.floatValue
            translationY = bump.y.floatValue
        }
    }
}

internal fun Modifier.cinemaRowEdge(
    index: Int,
    lastIndex: Int,
    exitStart: Boolean = false,
    exitEnd: Boolean = false,
    blockUp: Boolean = false,
    blockDown: Boolean = false,
): Modifier = cinemaHorizontalEdges(
    start = index == 0 && !exitStart,
    end = index == lastIndex && !exitEnd,
    blockUp = blockUp,
    blockDown = blockDown,
)

internal fun Modifier.cinemaHorizontalEdges(
    start: Boolean,
    end: Boolean,
    blockUp: Boolean = false,
    blockDown: Boolean = false,
): Modifier = composed {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    cinemaEdgeBoundary(
        blockLeft = if (rtl) end else start,
        blockRight = if (rtl) start else end,
        blockUp = blockUp,
        blockDown = blockDown,
    )
}

private class CinemaComposeBump(private val density: Float) {
    val x = mutableFloatStateOf(0f)
    val y = mutableFloatStateOf(0f)
    var focused = false
    private var animation: ValueAnimator? = null
    private var lastStart = -TvEdgeBump.repeatIntervalMillis

    fun play(direction: TvEdgeDirection) {
        if (!focused) return
        val now = SystemClock.uptimeMillis()
        if (now - lastStart < TvEdgeBump.repeatIntervalMillis) return
        val axis = if (direction.horizontal) x else y
        val start = axis.floatValue
        animation?.cancel()
        lastStart = now
        val animator = ValueAnimator.ofPropertyValuesHolder(TvEdgeBump.motion(direction, density, start, "offset"))
        TvEdgeBump.configure(animator)
        animation = animator
        animator.addUpdateListener { axis.floatValue = it.animatedValue as Float }
        animator.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationCancel(animation: Animator) = finish()
            override fun onAnimationEnd(animation: Animator) = finish()

            private fun finish() {
                if (this@CinemaComposeBump.animation !== animator) return
                this@CinemaComposeBump.animation = null
                x.floatValue = 0f
                y.floatValue = 0f
            }
        })
        animator.start()
    }

    fun clear() {
        animation?.cancel()
        lastStart = -TvEdgeBump.repeatIntervalMillis
        x.floatValue = 0f
        y.floatValue = 0f
    }
}
