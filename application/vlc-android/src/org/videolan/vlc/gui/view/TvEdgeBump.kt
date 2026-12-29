package org.videolan.vlc.gui.view

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.Keyframe
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.ViewTreeObserver
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import java.util.WeakHashMap

enum class TvEdgeDirection(val horizontal: Boolean, val sign: Int) {
    Left(true, -1), Right(true, 1), Up(false, -1), Down(false, 1);

    companion object {
        fun fromKeyCode(keyCode: Int): TvEdgeDirection? = when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> Left
            KeyEvent.KEYCODE_DPAD_RIGHT -> Right
            KeyEvent.KEYCODE_DPAD_UP -> Up
            KeyEvent.KEYCODE_DPAD_DOWN -> Down
            else -> null
        }
    }
}

/** Shared motion profile for the TV player HUD and Leanback. */
object TvEdgeBump {
    const val repeatIntervalMillis = 150L
    const val durationMillis = 200L

    private val push = PathInterpolator(.18f, .68f, .36f, 1f)
    private val rebound = PathInterpolator(.30f, 0f, .30f, 1f)
    private val settle = PathInterpolator(.18f, .58f, .34f, 1f)
    private val linear = LinearInterpolator()

    private val bumps = WeakHashMap<View, Bounce>()

    fun motion(direction: TvEdgeDirection, density: Float, start: Float, propertyName: String): PropertyValuesHolder {
        val distance = direction.sign * density
        val peak = (if (direction.horizontal) 7f else 6f) * distance
        val overshoot = (if (direction.horizontal) -2.5f else -2f) * distance
        return PropertyValuesHolder.ofKeyframe(
            propertyName,
            Keyframe.ofFloat(0f, start),
            Keyframe.ofFloat(.275f, peak).apply { interpolator = push },
            Keyframe.ofFloat(.65f, overshoot).apply { interpolator = rebound },
            Keyframe.ofFloat(1f, 0f).apply { interpolator = settle },
        )
    }

    fun configure(animator: ValueAnimator) {
        animator.duration = durationMillis
        animator.interpolator = linear
    }

    fun play(view: View, direction: TvEdgeDirection, distanceScale: Float = 1f) {
        if (!view.isAttachedToWindow) return
        val focused = view.findFocus() ?: return
        val bounce = bumps.getOrPut(view) { Bounce() }
        val now = SystemClock.uptimeMillis()
        if (now - bounce.lastStart < repeatIntervalMillis) return
        val property = if (direction.horizontal) View.TRANSLATION_X else View.TRANSLATION_Y
        val start = if (bounce.direction?.horizontal == direction.horizontal) property.get(view) else 0f
        bounce.animation?.cancel()
        bounce.lastStart = now
        bounce.direction = direction

        val frames = motion(direction, view.resources.displayMetrics.density * distanceScale, start, property.name)
        frames.setProperty(property)
        val animator = ObjectAnimator.ofPropertyValuesHolder(view, frames)
        configure(animator)
        bounce.animation = animator

        val observer = view.viewTreeObserver
        val focusListener = ViewTreeObserver.OnGlobalFocusChangeListener { oldFocus, newFocus ->
            if (oldFocus === focused && newFocus !== focused) clear(view)
        }
        val attachListener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit
            override fun onViewDetachedFromWindow(v: View) = clear(v)
        }
        observer.addOnGlobalFocusChangeListener(focusListener)
        view.addOnAttachStateChangeListener(attachListener)
        animator.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationCancel(animation: Animator) = finish()
            override fun onAnimationEnd(animation: Animator) = finish()

            private fun finish() {
                if (bounce.animation !== animator) return
                bounce.animation = null
                bounce.direction = null
                view.translationX = 0f
                view.translationY = 0f
                view.removeOnAttachStateChangeListener(attachListener)
                (if (observer.isAlive) observer else view.viewTreeObserver)
                    .removeOnGlobalFocusChangeListener(focusListener)
            }
        })
        property.set(view, start)
        animator.start()
    }

    fun clear(view: View) {
        bumps.remove(view)?.animation?.cancel()
    }

    private class Bounce {
        var lastStart = -repeatIntervalMillis
        var direction: TvEdgeDirection? = null
        var animation: ObjectAnimator? = null
    }
}

/** Pairs the up event with its consumed directional down, including repeat events. */
class TvEdgeKeys {
    private var consumed = 0

    fun intercept(event: KeyEvent?, onDown: (TvEdgeDirection) -> Boolean): Boolean {
        if (event == null || !event.hasNoModifiers()) return false
        val direction = TvEdgeDirection.fromKeyCode(event.keyCode) ?: return false
        val bit = 1 shl direction.ordinal
        if (event.action == KeyEvent.ACTION_UP) {
            val handled = consumed and bit != 0
            consumed = consumed and bit.inv()
            return handled
        }
        if (event.action != KeyEvent.ACTION_DOWN) return false
        if (event.repeatCount == 0) consumed = consumed and bit.inv()
        if (!onDown(direction)) return false
        consumed = consumed or bit
        return true
    }

    fun reset() { consumed = 0 }
}
