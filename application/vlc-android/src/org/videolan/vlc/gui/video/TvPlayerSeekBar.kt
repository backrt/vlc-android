package org.videolan.vlc.gui.video

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.LayerDrawable
import android.os.Bundle
import android.os.SystemClock
import android.util.AttributeSet
import android.util.TypedValue
import android.view.KeyEvent
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import org.videolan.medialibrary.Tools
import org.videolan.vlc.R
import org.videolan.vlc.gui.tv.infuse.InfuseSurfaceDrawables
import org.videolan.vlc.gui.tv.infuse.TvFocusRingController
import org.videolan.vlc.gui.view.TvEdgeBump
import org.videolan.vlc.gui.view.TvEdgeDirection
import kotlin.math.roundToInt

/** Keep chapter markers and remote preview on the same axis as the native audio timeline. */
class TvPlayerSeekBar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    init {
        // The timeline draws its own active track, thumb and preview.
        TvFocusRingController.disable(this)
        if (android.os.Build.VERSION.SDK_INT >= 26) defaultFocusHighlightEnabled = false
    }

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

    private val track = context.getDrawable(R.drawable.tv_playback_seek_track) as LayerDrawable
    private val played = track.findDrawableByLayerId(android.R.id.progress)
    private val thumb = requireNotNull(context.getDrawable(R.drawable.tv_player_legacy_seek_thumb)).apply {
        callback = this@TvPlayerSeekBar
    }
    private val previewState = intArrayOf(android.R.attr.state_enabled, android.R.attr.state_focused)
    private val inset = (thumb.intrinsicWidth + 1) / 2

    override fun verifyDrawable(who: Drawable) = who === thumb || super.verifyDrawable(who)

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        invalidate() // The custom HUD has no background to invalidate on press or release.
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        track.setBounds(inset, 0, (w - inset).coerceAtLeast(inset), h)
    }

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
        val state = if (preview != null) previewState else drawableState
        track.state = state
        val target = (preview ?: position).coerceIn(0L, duration)
        val fraction = if (duration > 0) (target.toDouble() / duration).toFloat() else 0f
        played.level = (fraction * 10_000).roundToInt()
        track.draw(canvas)
        if (duration <= 0 || track.bounds.isEmpty) return

        val y = height / 2f
        val span = track.bounds.width()
        paint.color = 0xA6FFFFFF.toInt()
        for (offset in chapters) {
            if (offset > 0 && offset < duration) {
                canvas.drawCircle(inset + span * (offset.toDouble() / duration).toFloat(), y, density, paint)
            }
        }
        if (!isEnabled) return
        val x = inset + span * fraction
        val left = x.roundToInt() - thumb.intrinsicWidth / 2
        val top = (height - thumb.intrinsicHeight) / 2
        thumb.state = state
        thumb.setBounds(left, top, left + thumb.intrinsicWidth, top + thumb.intrinsicHeight)
        thumb.draw(canvas)
        if ((isFocused || preview != null) && canPreview) drawTimeBubble(canvas, x, target, y)
    }

    private fun drawTimeBubble(canvas: Canvas, x: Float, time: Long, trackY: Float) {
        val label = Tools.millisToString(time)
        val halfWidth = (timePaint.measureText(label) / 2 + 10 * density).coerceAtMost(width / 2f)
        val center = x.coerceIn(halfWidth, width - halfWidth)
        val bottom = trackY - 13 * density
        val top = bottom - 23 * density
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
