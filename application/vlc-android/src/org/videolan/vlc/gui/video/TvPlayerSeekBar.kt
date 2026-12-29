package org.videolan.vlc.gui.video

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.os.Bundle
import android.os.SystemClock
import android.util.AttributeSet
import android.util.TypedValue
import android.view.KeyEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import org.videolan.medialibrary.Tools
import org.videolan.vlc.gui.tv.infuse.InfuseSurfaceDrawables
import org.videolan.vlc.gui.view.TvEdgeBump
import org.videolan.vlc.gui.view.TvEdgeDirection
import kotlin.math.roundToInt

/** Draws the timeline without sampling the video surface or allocating shaders on progress ticks. */
class TvPlayerSeekBar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val glassBubble = InfuseSurfaceDrawables(context).playbackPanel()
    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 12f, resources.displayMetrics)
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private var position = 0L
    private var duration = 0L
    private var preview: Long? = null
    private var canPreview = false
    private var chapters = emptyList<Long>()
    private var lastRepeat = 0L
    private val clearPreview = Runnable { clearPreview() }
    internal var onSeekBy: ((Long) -> Unit)? = null

    private val thumbRadius get() = 7f * density
    private val trackEnd get() = width.toFloat()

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
        val y = height - thumbRadius
        val active = isFocused || preview != null
        val radius = (if (active) 4f else 3f) * density
        paint.color = 0x3DFFFFFF
        canvas.drawRoundRect(0f, y - radius, trackEnd, y + radius, radius, radius, paint)
        if (duration <= 0 || trackEnd <= 0f) return

        val x = positionX((preview ?: position).coerceIn(0L, duration))
        paint.color = Color.WHITE
        if (x > 0f) canvas.drawRoundRect(0f, y - radius, x, y + radius, radius, radius, paint)

        paint.color = 0xA6FFFFFF.toInt()
        for (offset in chapters) {
            if (offset > 0 && offset < duration) canvas.drawCircle(positionX(offset), y, density, paint)
        }
        if (!isEnabled) return

        paint.color = Color.WHITE
        val inset = thumbRadius.coerceAtMost(trackEnd / 2)
        val thumbX = x.coerceIn(inset, trackEnd - inset)
        canvas.drawCircle(thumbX, y, thumbRadius, paint)
        if (active && canPreview) {
            val target = (preview ?: position).coerceIn(0L, duration)
            drawTimeBubble(canvas, thumbX, target, y)
        }
    }

    private fun positionX(time: Long) = trackEnd * (time.toDouble() / duration).toFloat()

    private fun drawTimeBubble(canvas: Canvas, x: Float, time: Long, trackY: Float) {
        val label = Tools.millisToString(time)
        val halfWidth = (timePaint.measureText(label) / 2 + 10 * density).coerceAtMost(width / 2f)
        val center = x.coerceIn(halfWidth, width - halfWidth)
        val bottom = trackY - 9 * density
        val top = (bottom - 23 * density).coerceAtLeast(0f)
        glassBubble.setBounds((center - halfWidth).roundToInt(), top.roundToInt(),
            (center + halfWidth).roundToInt(), bottom.roundToInt())
        glassBubble.draw(canvas)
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
