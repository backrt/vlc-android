package org.videolan.vlc.gui.tv.infuse

import android.animation.ValueAnimator
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.Window
import android.view.animation.LinearInterpolator
import android.widget.AbsListView
import android.widget.SeekBar
import org.videolan.resources.R

/** A single press can reverse a rebound, but key auto-repeat never starts another pulse. */
internal class TvPressMotion {
    var held = false
        private set
    var scale = 1f
        private set
    private var start = 1f
    private var quickTap = false
    val duration get() = if (held) DOWN_MS else UP_MS
    val flash get() = ((1f - scale) / (1f - DEPTH)).coerceIn(0f, 1f)

    fun down(repeat: Int): Boolean {
        if (held || repeat != 0) return false
        held = true
        start = scale
        return true
    }

    fun release(cancelled: Boolean = false): Boolean {
        if (!held) return false
        held = false
        start = scale
        quickTap = !cancelled && start > .985f
        return true
    }

    fun sample(fraction: Float) {
        // Some remotes deliver both events in the same frame. Give an accepted tap its first
        // 28 ms of compression inside the rebound, without delaying click dispatch or a cancel.
        val tap = !held && quickTap
        val remaining = if (tap) (1f - fraction) / .8f else 1f - fraction
        // Ease out on the way down. Rebound overshoot is only 8% of the 4% compression.
        scale = when {
            held -> DEPTH + (start - DEPTH) * remaining * remaining
            tap && fraction < .2f -> DEPTH + (start - DEPTH) * (1f - fraction * 5f) * (1f - fraction * 5f)
            else -> 1f + ((if (tap) DEPTH else start) - 1f) * remaining * remaining * (2.5f * remaining - 1.5f)
        }
    }

    companion object {
        const val DOWN_MS = 80L
        const val UP_MS = 140L
        const val PULSE_MS = 160L
        const val DEPTH = .96f

        fun pulse(elapsedMs: Long): Float {
            if (elapsedMs !in 0L until PULSE_MS) return 0f
            val t = if (elapsedMs < 40L) elapsedMs / 40f else (PULSE_MS - elapsedMs) / 120f
            return t * t * (3f - 2f * t)
        }
    }
}

/**
 * Observe the window before it dispatches to a dialog, activity or child. Every event still goes
 * to the original callback exactly once, including long presses, cancelled gestures and key-up.
 */
internal class TvPressFeedback private constructor(
    private val original: Window.Callback,
    private val decor: View,
    private val overlay: TvFlyingFocusOverlay,
) : Window.Callback by original, View.OnAttachStateChangeListener, ViewTreeObserver.OnPreDrawListener {
    private val hit = Rect()
    private val slop = ViewConfiguration.get(decor.context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var active: Press? = null
    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        interpolator = LinearInterpolator()
        addUpdateListener {
            val press = active ?: return@addUpdateListener
            press.motion.sample(it.animatedFraction)
            press.draw()
            if (!press.motion.held && it.animatedFraction == 1f) clear()
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> when {
                event.isCanceled -> overlay.directions.reset()
                event.action == KeyEvent.ACTION_DOWN -> overlay.directions.down(event.keyCode, event.repeatCount,
                    event.eventTime.takeIf { it > 0L } ?: SystemClock.uptimeMillis())
                event.action == KeyEvent.ACTION_UP -> overlay.directions.up(event.keyCode)
            }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                overlay.directions.reset()
                when (event.action) {
                    KeyEvent.ACTION_DOWN -> decor.findFocus()?.let { down(it, event.keyCode, event.repeatCount) }
                    KeyEvent.ACTION_UP -> release(event.keyCode, event.isCanceled)
                }
            }
            else -> if (event.action == KeyEvent.ACTION_DOWN) overlay.directions.reset()
        }
        return original.dispatchKeyEvent(event)
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                overlay.directions.reset()
                downX = event.x
                downY = event.y
                decor.hitControl(downX.toInt(), downY.toInt())?.let { down(it, TOUCH, 0) }
            }
            MotionEvent.ACTION_MOVE -> {
                // A scrolling parent may cancel its child without sending ACTION_CANCEL to Window.
                val dx = event.x - downX
                val dy = event.y - downY
                if (dx * dx + dy * dy > slop * slop) release(TOUCH, cancelled = true)
            }
            MotionEvent.ACTION_UP -> release(TOUCH)
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> release(TOUCH, cancelled = true)
        }
        val handled = original.dispatchTouchEvent(event)
        if (!handled && event.actionMasked == MotionEvent.ACTION_DOWN) release(TOUCH, cancelled = true)
        return handled
    }

    private fun View.eligible() = isEnabled && isFocusable && (isClickable || isLongClickable || this is AbsListView) &&
        this !is SeekBar && this !is SurfaceView && this !is TextureView && getTag(R.id.tv_focus_ring_disabled) != true &&
        (this !is ViewGroup || this is AbsListView || width < resources.displayMetrics.widthPixels * .9f ||
            height < resources.displayMetrics.heightPixels * .8f)

    // getGlobalVisibleRect accounts for ancestor scroll, clipping, pivots and animated transforms.
    private fun View.hitControl(x: Int, y: Int): View? {
        if (visibility != View.VISIBLE || alpha <= 0f || !getGlobalVisibleRect(hit) || !hit.contains(x, y)) return null
        if (this is ViewGroup) {
            var match: View? = null
            var elevation = Float.NEGATIVE_INFINITY
            for (index in childCount - 1 downTo 0) {
                val child = getChildAt(index)
                if (child.z <= elevation) continue
                match = child.hitControl(x, y) ?: continue
                elevation = child.z
            }
            if (match != null) return match
        }
        return takeIf { eligible() }
    }

    private fun down(host: View, key: Int, repeat: Int) {
        if (repeat != 0 || !host.eligible()) return
        val target = TvFocusRingController.resolve(host) ?: return
        if (!target.isAttachedToWindow || !target.isShown || target.width == 0 || target.height == 0) return
        if (active?.target !== target || active?.key != key) clear()
        val press = active ?: Press(host, target, key).also { active = it }
        if (!press.motion.down(repeat)) return
        overlay.pulse(target)
        animate(press)
    }

    private fun release(key: Int, cancelled: Boolean = false) {
        val press = active ?: return
        if (press.key == key && press.motion.release(cancelled)) animate(press)
    }

    private fun animate(press: Press) {
        animator.cancel()
        animator.duration = press.motion.duration
        animator.start()
    }

    override fun onPreDraw(): Boolean {
        val press = active ?: return true
        if (!press.host.isEnabled || !press.target.isShown || TvFocusRingController.resolve(press.host) !== press.target ||
            (press.key != TOUCH && !press.host.isFocused)) clear()
        else press.draw()
        return true
    }

    private fun clear() {
        val press = active ?: return
        active = null
        animator.cancel()
        press.finish()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        if (!hasFocus) {
            overlay.directions.reset()
            clear()
        }
        original.onWindowFocusChanged(hasFocus)
    }

    override fun onViewAttachedToWindow(v: View) = v.viewTreeObserver.addOnPreDrawListener(this)

    override fun onViewDetachedFromWindow(v: View) {
        v.viewTreeObserver.takeIf { it.isAlive }?.removeOnPreDrawListener(this)
        clear()
    }

    private class Press(val host: View, val target: View, val key: Int) {
        val motion = TvPressMotion()
        private var baseX = target.scaleX
        private var baseY = target.scaleY
        private var drawnX = baseX
        private var drawnY = baseY
        private val flash = GradientDrawable().apply {
            cornerRadius = tvRingLocalRadius(host, target)
            setColor(TvThemeManager.palette(target.context).pressFlash)
            setBounds(0, 0, target.width, target.height)
            alpha = 0
        }

        init {
            host.quietRipple()
            if (host !== target) target.quietRipple()
            target.overlay.add(flash)
        }

        private fun View.quietRipple() {
            background?.quietRipple()
            if (Build.VERSION.SDK_INT >= 23) foreground?.quietRipple()
        }

        private fun Drawable.quietRipple() {
            // Keep the content and mask of Material controls intact.
            val ripple = current as? RippleDrawable ?: return
            ripple.mutate()
            ripple.setColor(transparent)
            if (Build.VERSION.SDK_INT >= 31) ripple.effectColor = transparent
        }

        // A lift can still be running when OK is pressed. Compose with each newly published
        // absolute scale, without cancelling the lift, edge bounce, or another animator's listener.
        private fun applyScale(factor: Float) {
            if (target.scaleX != drawnX) baseX = target.scaleX
            if (target.scaleY != drawnY) baseY = target.scaleY
            drawnX = baseX * factor
            drawnY = baseY * factor
            if (target.scaleX != drawnX) target.scaleX = drawnX
            if (target.scaleY != drawnY) target.scaleY = drawnY
        }

        fun draw() {
            applyScale(motion.scale)
            flash.alpha = (255f * motion.flash).toInt()
        }

        fun finish() {
            applyScale(1f)
            target.overlay.remove(flash)
        }
    }

    companion object {
        private const val TOUCH = 0
        private val transparent = ColorStateList.valueOf(Color.TRANSPARENT)

        fun install(window: Window, overlay: TvFlyingFocusOverlay) {
            val decor = window.decorView
            if (decor.getTag(R.id.tv_press_feedback) != null) return
            val feedback = TvPressFeedback(window.callback ?: return, decor, overlay)
            decor.setTag(R.id.tv_press_feedback, feedback)
            decor.addOnAttachStateChangeListener(feedback)
            if (decor.isAttachedToWindow) feedback.onViewAttachedToWindow(decor)
            window.callback = feedback
        }

        fun uninstall(window: Window) {
            val decor = window.peekDecorView() ?: return
            val feedback = decor.getTag(R.id.tv_press_feedback) as? TvPressFeedback ?: return
            if (window.callback === feedback) window.callback = feedback.original
            decor.removeOnAttachStateChangeListener(feedback)
            feedback.onViewDetachedFromWindow(decor)
            decor.setTag(R.id.tv_press_feedback, null)
        }
    }
}
