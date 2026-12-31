package org.videolan.vlc.gui.view

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.Keyframe
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.graphics.Outline
import android.graphics.Rect
import android.graphics.RectF
import android.os.Build
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import android.widget.HorizontalScrollView
import android.widget.ScrollView
import androidx.core.widget.NestedScrollView
import androidx.recyclerview.widget.RecyclerView
import org.videolan.vlc.gui.tv.infuse.InfuseFocusAnimator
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

    /** A shelf item may lift just its cover while the focus and bounce belong to the whole item. */
    interface ScaledItem {
        val focusScale: Float
    }

    /** Bounds in translation pixels, including any pending lift and the opposite rebound. */
    internal fun limits(view: View, horizontal: Boolean): ClosedFloatingPointRange<Float> {
        val bounds = RectF(0f, 0f, view.width.toFloat(), view.height.toFloat())
        var child = view
        var negative = Float.POSITIVE_INFINITY
        var positive = Float.POSITIVE_INFINITY
        var units = 1f
        while (true) {
            val parent = child.parent as? ViewGroup ?: break
            child.matrix.mapRect(bounds)
            if (child === view) {
                // A rapid second key can arrive before the first scale animation settles.
                val lift = (view as? ScaledItem)?.focusScale ?: InfuseFocusAnimator.targetScale(view)
                val dx = (lift - view.scaleX).coerceAtLeast(0f)
                val dy = (lift - view.scaleY).coerceAtLeast(0f)
                bounds.left -= dx * view.pivotX
                bounds.right += dx * (view.width - view.pivotX)
                bounds.top -= dy * view.pivotY
                bounds.bottom += dy * (view.height - view.pivotY)
            } else {
                units *= if (horizontal) child.scaleX else child.scaleY
                if (units <= 0f) return 0f..0f
            }
            bounds.offset((child.left - parent.scrollX).toFloat(), (child.top - parent.scrollY).toFloat())
            val clip = parent.effectiveClip()
            val padded = parent.clipToPadding &&
                (parent.paddingLeft or parent.paddingTop or parent.paddingRight or parent.paddingBottom) != 0
            if (parent.clipChildren || padded || parent.clipToOutline || clip != null ||
                parent is RecyclerView || parent is ScrollView || parent is HorizontalScrollView ||
                parent is NestedScrollView || parent.parent !is ViewGroup) {
                var min = 0
                var max = if (horizontal) parent.width else parent.height
                if (padded) {
                    min = if (horizontal) parent.paddingLeft else parent.paddingTop
                    max -= if (horizontal) parent.paddingRight else parent.paddingBottom
                }
                if (clip != null) {
                    min = maxOf(min, if (horizontal) clip.left else clip.top)
                    max = minOf(max, if (horizontal) clip.right else clip.bottom)
                }
                negative = minOf(negative, ((if (horizontal) bounds.left else bounds.top) - min) / units)
                positive = minOf(positive, (max - (if (horizontal) bounds.right else bounds.bottom)) / units)
            }
            child = parent
        }
        // Keep the antialiased edge clear of the last pixel of the viewport.
        return -(negative - 1f).coerceAtLeast(0f)..(positive - 1f).coerceAtLeast(0f)
    }

    private fun View.effectiveClip(): Rect? {
        val clip = clipBounds
        if (!clipToOutline || Build.VERSION.SDK_INT < 24) return clip
        val outline = Outline()
        outlineProvider?.getOutline(this, outline)
        val rect = Rect()
        if (!outline.getRect(rect)) return clip
        if (clip != null && !rect.intersect(clip)) rect.setEmpty()
        return rect
    }

    private fun motion(
        direction: TvEdgeDirection, density: Float, start: Float, propertyName: String,
        limits: ClosedFloatingPointRange<Float>,
    ): PropertyValuesHolder {
        val distance = direction.sign * density
        val peak = ((if (direction.horizontal) 7f else 6f) * distance).coerceIn(limits)
        val overshoot = ((if (direction.horizontal) -2.5f else -2f) * distance).coerceIn(limits)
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
        val current = if (bounce.direction?.horizontal == direction.horizontal) property.get(view) else 0f
        bounce.animation?.cancel()
        val limits = limits(view, direction.horizontal)
        val start = current.coerceIn(limits)
        if (start == 0f && (if (direction.sign < 0) limits.start else limits.endInclusive) == 0f) return
        bounce.lastStart = now
        bounce.direction = direction

        val frames = motion(direction, view.resources.displayMetrics.density * distanceScale, start, property.name, limits)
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
