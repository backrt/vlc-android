package org.videolan.vlc.gui.video

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Bundle
import android.os.SystemClock
import android.util.AttributeSet
import android.util.TypedValue
import android.view.KeyEvent
import org.videolan.vlc.gui.view.TvEdgeBump
import org.videolan.vlc.gui.view.TvEdgeDirection
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import org.videolan.vlc.R
import org.videolan.medialibrary.Tools

/** Draws the timeline without sampling the video surface or allocating shaders on progress ticks. */
class TvPlayerSeekBar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val copperGlow = context.getColor(R.color.tv_player_copper_glow)
    private val ivoryThumb = context.getColor(R.color.tv_player_ivory)
    private val railColor = context.getColor(R.color.tv_player_rail)
    private val glassBubble = context.getColor(R.color.tv_player_glass_panel)
    private val glassRim = context.getColor(R.color.tv_player_specular)
    private val chapterColor = context.getColor(R.color.tv_player_text)
    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 12f, resources.displayMetrics)
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val copperFill = LinearGradient(
        0f, 0f, 1f, 0f, context.getColor(R.color.tv_player_copper_start),
        context.getColor(R.color.tv_player_copper_end), Shader.TileMode.CLAMP,
    )
    private val copperMatrix = Matrix()
    private var position = 0L
    private var duration = 0L
    private var preview: Long? = null
    private var canPreview = false
    private var chapters = emptyList<Long>()
    private var lastRepeat = 0L
    private val clearPreview = Runnable { clearPreview() }
    internal var onSeekBy: ((Long) -> Unit)? = null

    private val focusRim = android.graphics.RectF()

    private val trackStart get() = 10 * density
    private val trackEnd get() = (width - trackStart).coerceAtLeast(trackStart)

    internal fun update(time: Long, length: Long, seekable: Boolean, previewAvailable: Boolean) {
        val nextDuration = length.coerceAtLeast(0L)
        val nextPosition = time.coerceIn(0L, nextDuration)
        val enabled = seekable && nextDuration > 0
        if (position == nextPosition && duration == nextDuration && isEnabled == enabled && canPreview == previewAvailable) return
        position = nextPosition
        duration = nextDuration
        isEnabled = enabled
        isFocusable = enabled
        canPreview = previewAvailable
        if (!canPreview) clearPreview()
        invalidate()
    }

    internal fun setChapters(offsets: List<Long>) {
        chapters = offsets
        invalidate()
    }

    internal fun showPreview(target: Long) {
        if (!canPreview) return
        preview = target
        removeCallbacks(clearPreview)
        postDelayed(clearPreview, 1_500L)
        invalidate()
    }

    internal fun clearPreview() {
        removeCallbacks(clearPreview)
        if (preview == null) return
        preview = null
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val y = height - 13 * density
        val radius = 2.5f * density
        paint.color = railColor
        canvas.drawRoundRect(trackStart, y - radius, trackEnd, y + radius, radius, radius, paint)
        if (duration <= 0 || trackEnd <= trackStart) return

        val x = positionX(position)
        if (x > trackStart) {
            paint.color = withGlowAlpha(0x40)
            canvas.drawRoundRect(trackStart, y - 4 * density, x, y + 4 * density, radius, radius, paint)
            copperMatrix.setScale(x - trackStart, 1f)
            copperMatrix.postTranslate(trackStart, 0f)
            copperFill.setLocalMatrix(copperMatrix)
            paint.color = Color.WHITE
            paint.shader = copperFill
            canvas.drawRoundRect(trackStart, y - radius, x, y + radius, radius, radius, paint)
            paint.shader = null
        }
        paint.color = chapterColor
        for (offset in chapters) {
            if (offset > 0 && offset < duration)
                canvas.drawCircle(positionX(offset), y, 1.35f * density, paint)
        }
        if (!isEnabled) return

        val active = isFocused || preview != null
        val thumbRadius = if (active) 5.5f * density else 3.6f * density
        if (active) {
            paint.color = withGlowAlpha(0x38)
            canvas.drawCircle(x, y, 8 * density, paint)
            paint.color = withGlowAlpha(0x8C)
            canvas.drawCircle(x, y, 6.8f * density, paint)
        }
        paint.color = ivoryThumb
        canvas.drawCircle(x, y, thumbRadius, paint)
        if (active && canPreview) {
            val target = (preview ?: position).coerceIn(0L, duration)
            drawTimeBubble(canvas, positionX(target), target, y)
        }
        if (isFocused) {
            val inset = 1.75f * density
            focusRim.set(inset, y - 10.5f * density, width - inset, height - inset)
            paint.color = ivoryThumb
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2.5f * density
            canvas.drawRoundRect(focusRim, 7f * density, 7f * density, paint)
            paint.style = Paint.Style.FILL
        }
    }

    private fun withGlowAlpha(alpha: Int) = (alpha shl 24) or (copperGlow and 0xFFFFFF)

    private fun positionX(time: Long) = trackStart + (trackEnd - trackStart) * (time.toDouble() / duration).toFloat()

    private fun drawTimeBubble(canvas: Canvas, x: Float, time: Long, trackY: Float) {
        val label = Tools.millisToString(time)
        val halfWidth = (timePaint.measureText(label) / 2 + 10 * density).coerceAtMost(width / 2f)
        val center = x.coerceIn(halfWidth, width - halfWidth)
        val bottom = trackY - 9 * density
        val top = (bottom - 23 * density).coerceAtLeast(0f)
        val corner = 7 * density
        paint.color = glassBubble
        canvas.drawRoundRect(center - halfWidth, top, center + halfWidth, bottom, corner, corner, paint)
        paint.color = glassRim
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = density * .75f
        canvas.drawRoundRect(center - halfWidth, top, center + halfWidth, bottom, corner, corner, paint)
        paint.style = Paint.Style.FILL
        canvas.drawText(label, center, (top + bottom - timePaint.ascent() - timePaint.descent()) / 2, timePaint)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (!isEnabled || !event.hasNoModifiers()) return super.onKeyDown(keyCode, event)
        val step = when (keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT -> -10_000L
            KeyEvent.KEYCODE_DPAD_RIGHT -> 10_000L
            else -> return super.onKeyDown(keyCode, event)
        }
        val time = preview ?: position
        if ((step < 0 && time <= 0) || (step > 0 && time >= duration)) {
            TvEdgeBump.play(this, if (step < 0) TvEdgeDirection.Left else TvEdgeDirection.Right)
            return true
        }
        val now = SystemClock.uptimeMillis()
        if (event.repeatCount == 0 || now - lastRepeat >= 160L) {
            lastRepeat = now
            onSeekBy?.invoke(step)
        }
        return true
    }

    override fun onFocusChanged(gainFocus: Boolean, direction: Int, previouslyFocusedRect: Rect?) {
        super.onFocusChanged(gainFocus, direction, previouslyFocusedRect)
        if (!gainFocus) TvEdgeBump.clear(this)
        invalidate()
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = "android.widget.SeekBar"
        if (!isEnabled) return
        info.rangeInfo = AccessibilityNodeInfo.RangeInfo.obtain(
            AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_PERCENT, 0f, 1f, position.toFloat() / duration
        )
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
    }

    override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean {
        if (isEnabled && onSeekBy != null) {
            when (action) {
                AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> {
                    onSeekBy?.invoke(10_000L)
                    return true
                }
                AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> {
                    onSeekBy?.invoke(-10_000L)
                    return true
                }
            }
        }
        return super.performAccessibilityAction(action, arguments)
    }

    override fun onDetachedFromWindow() {
        TvEdgeBump.clear(this)
        clearPreview()
        super.onDetachedFromWindow()
    }
}
