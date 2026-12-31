package org.videolan.vlc.gui.tv.infuse

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import android.view.ViewTreeObserver
import android.view.animation.AnimationUtils
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.SeekBar
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import java.lang.ref.WeakReference
import org.videolan.resources.R

/** A sibling of the window content, outside every clipping list, card mask and scroll viewport. */
class TvFlyingFocusOverlay internal constructor(context: Context) : FrameLayout(context), ViewTreeObserver.OnPreDrawListener {
    internal val directions = TvDirectionKeys()
    private val motion = TvFocusMotion()
    private val destination = TvRingFrame()
    private val lastDrawnRect = TvRingFrame()
    private var lastDrawnTarget: WeakReference<View>? = null
    private var lastPresentedAt = -1L
    private var holding = false
    private var handoffDrawingSuppressed = false
    private val transform = Matrix()
    private val bounds = RectF()
    private val visible = Rect()
    private val renderer = TvRingRenderer()
    private var palette = TvThemeManager.palette(context)
    private var target: WeakReference<View>? = null
    private var observer: ViewTreeObserver? = null
    private var started = 0L
    private var duration = 0L
    private var density = 1f
    private var active = false
    private var pulseTarget: WeakReference<View>? = null
    private var pulseStart = 0L
    private var pulseStrength = 0f

    init {
        isFocusable = false
        isClickable = false
        descendantFocusability = FOCUS_BLOCK_DESCENDANTS
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        clipChildren = false
        clipToPadding = false
        translationZ = context.infuseDp(1000f)
        setWillNotDraw(false)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        active = hasWindowFocus()
        observer = viewTreeObserver.also { it.addOnPreDrawListener(this) }
    }

    override fun onDetachedFromWindow() {
        observer?.takeIf { it.isAlive }?.removeOnPreDrawListener(this)
        observer = null
        active = false
        directions.reset()
        hideRing()
        super.onDetachedFromWindow()
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        active = hasWindowFocus
        if (hasWindowFocus) {
            palette = TvThemeManager.palette(context)
            invalidate()
        } else {
            directions.reset()
            hideRing()
        }
    }

    internal fun pulse(view: View) {
        if (!active || (Build.VERSION.SDK_INT >= 26 && !ValueAnimator.areAnimatorsEnabled())) return
        pulseTarget = WeakReference(view)
        pulseStart = AnimationUtils.currentAnimationTimeMillis()
        invalidate()
    }

    internal fun suppressHandoffDrawing(root: View) {
        fun belongsToRoot(view: View?) = generateSequence(view) { it.parent as? View }.any { it === root }
        // Focus can change again between the last pre-draw and the visibility change.
        val current = rootView.findFocus()?.let(TvFocusRingController::resolve) ?: target?.get()
        if (!belongsToRoot(current) && !belongsToRoot(lastDrawnTarget?.get())) return

        // Drop the displayed ring now. An existing handoff keeps its original deadline.
        handoffDrawingSuppressed = true
        awaitTarget(AnimationUtils.currentAnimationTimeMillis(), keepVisible = false)
    }

    private fun hideRing() {
        if (target != null || holding) invalidate()
        target = null
        duration = 0L
        pulseTarget = null
        pulseStrength = 0f
        lastDrawnTarget = null
        lastPresentedAt = -1L
        holding = false
        handoffDrawingSuppressed = false
    }

    private fun awaitTarget(now: Long, keepVisible: Boolean) {
        if (target != null) {
            // A static display list can have been on screen for seconds without another draw.
            // Its handoff clock starts when the target disappears, never on a held redraw.
            if (lastPresentedAt >= 0L) {
                lastPresentedAt = now
                postInvalidateDelayed(HANDOFF_MS)
            }
            target = null
            duration = 0L
            pulseTarget = null
            pulseStrength = 0f
            invalidate()
        }
        if (lastPresentedAt < 0L || now - lastPresentedAt >= HANDOFF_MS) hideRing()
        else if (holding != keepVisible) {
            holding = keepVisible
            invalidate()
        }
    }

    override fun onPreDraw(): Boolean {
        if (!active) return true
        val now = AnimationUtils.currentAnimationTimeMillis()
        val host = rootView.findFocus()
        val view = host?.let(TvFocusRingController::resolve)
        if (host == null || view == null || !readTarget(host, view)) {
            // A SeekBar, video surface or explicitly opted-out control draws its own feedback.
            awaitTarget(now, !handoffDrawingSuppressed && (host == null || !host.isShown))
            return true
        }
        val previous = target?.get()
        if (previous !== view) {
            if (Build.VERSION.SDK_INT >= 26 && host.defaultFocusHighlightEnabled) host.defaultFocusHighlightEnabled = false
            val enter = lastPresentedAt < 0L || (target == null && now - lastPresentedAt >= HANDOFF_MS)
            if (!enter) motion.current.copyFrom(lastDrawnRect)
            val source = previous?.takeIf { it.isShown && it.rootView === rootView }
            fun sharedAxis(horizontal: Boolean) = source != null &&
                TvFocusRingController.scrollParent(source, horizontal) === TvFocusRingController.scrollParent(view, horizontal)
            holding = false
            handoffDrawingSuppressed = false
            palette = TvThemeManager.palette(context)
            target = WeakReference(view)
            val scale = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
            val sharedX = sharedAxis(true)
            val sharedY = sharedAxis(false)
            val travel = directions.consume(SystemClock.uptimeMillis(), sharedX, sharedY)
            duration = motion.begin(destination, enter, density, travel, scale, sharedX, sharedY)
            started = now
        } else if (duration == 0L && pulseTarget == null && motion.current == destination) return true

        val pulseElapsed = now - pulseStart
        if (pulseTarget?.get() !== view || pulseElapsed >= TvPressMotion.PULSE_MS) pulseTarget = null
        pulseStrength = if (pulseTarget != null) TvPressMotion.pulse(pulseElapsed) else 0f

        if (Build.VERSION.SDK_INT >= 26 && !ValueAnimator.areAnimatorsEnabled()) duration = 0L
        val elapsed = (now - started).coerceAtLeast(0L)
        if (elapsed >= duration) duration = 0L
        val fraction = if (duration == 0L) 1f else elapsed.toFloat() / duration
        motion.sample(destination, fraction)
        invalidate()
        if (duration != 0L || pulseTarget != null) postInvalidateOnAnimation()
        return true
    }

    private fun readTarget(host: View, view: View): Boolean {
        if (!host.isEnabled || host.excluded() || view.excluded() || !view.isAttachedToWindow ||
            view.width <= 0 || view.height <= 0 || !view.getGlobalVisibleRect(visible)) return false
        val decor = parent as? View ?: return false
        // getGlobalVisibleRect is only a visibility test. Its integer, clipped bounds must never
        // become the shape. Map the complete local rect through child AND ancestor matrices.
        bounds.set(0f, 0f, view.width.toFloat(), view.height.toFloat())
        transform.reset()
        var child = view
        while (child !== decor) {
            if (child.visibility != VISIBLE || child.alpha <= 0f || child.getTag(R.id.tv_focus_ring_disabled) == true) return false
            val container = child.parent as? View ?: return false
            if (!child.matrix.isIdentity) transform.postConcat(child.matrix)
            transform.postTranslate((child.left - container.scrollX).toFloat(), (child.top - container.scrollY).toFloat())
            child = container
        }
        transform.mapRect(bounds)
        bounds.offset((decor.scrollX - left).toFloat(), (decor.scrollY - top).toFloat())
        if (bounds.isEmpty) return false
        if (view !is TextView && bounds.width() >= width * .94f && bounds.height() >= height * .94f &&
            width >= resources.displayMetrics.widthPixels * .85f && height >= resources.displayMetrics.heightPixels * .80f)
            return false

        density = view.resources.displayMetrics.density
        destination.place(bounds.left, bounds.top, bounds.right, bounds.bottom, view.width.toFloat(),
            view.height.toFloat(), tvRingLocalRadius(host, view), density)
        return true
    }

    private fun View.excluded() = this is SurfaceView || this is TextureView || this is SeekBar || this is RecyclerView ||
        getTag(R.id.tv_focus_ring_disabled) == true

    override fun onDraw(canvas: Canvas) {
        if (target != null) {
            renderer.draw(canvas, motion.current, density, palette, pulseStrength)
            lastDrawnRect.copyFrom(motion.current)
            lastDrawnTarget = target
            lastPresentedAt = AnimationUtils.currentAnimationTimeMillis()
        } else if (holding) renderer.draw(canvas, lastDrawnRect, density, palette, 0f)
    }

    private companion object {
        const val HANDOFF_MS = 220L
    }
}

/** Local pixels before the target, host or any parent is scaled. Shared with the press highlight. */
internal fun tvRingLocalRadius(host: View, view: View): Float {
    val explicit = host.getTag(R.id.tv_focus_ring_corner_radius) as? Number
        ?: view.getTag(R.id.tv_focus_ring_corner_radius) as? Number
    val shape = view.background.focusShape()
    val oval = Build.VERSION.SDK_INT >= 24 && shape?.shape == GradientDrawable.OVAL
    val corner = explicit?.toFloat() ?: (shape as? TvFocusSurface)?.radiusPx
        ?: if (Build.VERSION.SDK_INT >= 24 && !oval) shape?.cornerRadius else null
    return tvRingRadius(view.width.toFloat(), view.height.toFloat(), corner,
        oval || view is Button || view is ImageButton, view.resources.displayMetrics.density)
}

private tailrec fun Drawable?.focusShape(): GradientDrawable? {
    val drawable = this?.current ?: return null
    return when (drawable) {
        is GradientDrawable -> drawable
        is InsetDrawable -> drawable.drawable.focusShape()
        is LayerDrawable -> if (drawable.numberOfLayers > 0) drawable.getDrawable(0).focusShape() else null
        else -> null
    }
}

/** Concentric hardware strokes only. The glow starts outside the ring, leaving the air gap clear. */
internal class TvRingRenderer {
    private val edge = RectF()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    fun draw(canvas: Canvas, frame: TvRingFrame, density: Float, palette: TvThemePalette, pulse: Float) {
        fun stroke(outset: Float, width: Float, color: Int, alpha: Int) {
            edge.set(frame.left - outset, frame.top - outset, frame.right + outset, frame.bottom + outset)
            paint.strokeWidth = width
            paint.color = color
            paint.alpha = (alpha * frame.opacity + .5f).toInt()
            canvas.drawRoundRect(edge, (frame.radius + outset).coerceAtLeast(0f),
                (frame.radiusY + outset).coerceAtLeast(0f), paint)
        }

        val outside = frame.outset + frame.stroke * .5f
        val far = (8f + 3f * pulse) * density
        val near = (3f + 1.5f * pulse) * density
        stroke(outside + far * .5f, far, palette.focusGlow, 13 + (22 * pulse).toInt())
        stroke(outside + near * .5f, near, palette.focusGlow, 32 + (50 * pulse).toInt())
        stroke(0f, density, palette.focusInner, Color.alpha(palette.focusInner))
        stroke(frame.outset, frame.stroke, palette.focusOuter, 255)
    }
}
