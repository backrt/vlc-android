package org.videolan.television.ui.nativeview

import org.videolan.vlc.gui.tv.infuse.tvPalette
import org.videolan.vlc.gui.tv.infuse.InfuseTokens
import org.videolan.vlc.gui.tv.infuse.InfuseSurfaceDrawables
import org.videolan.vlc.gui.tv.infuse.styleInfuseControl
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.PathInterpolator
import android.widget.LinearLayout
import android.widget.Switch
import androidx.core.graphics.ColorUtils

internal object CinemaSwitchGeometry {
    const val TrackWidthDp = 48
    const val TrackHeightDp = 28
    const val ThumbInsetDp = 3
    const val ThumbDiameterDp = TrackHeightDp - 2 * ThumbInsetDp
    const val LabelGapDp = 16

    fun thumbCenterXDp(fraction: Float): Float =
        ThumbInsetDp + ThumbDiameterDp / 2f + (TrackWidthDp - TrackHeightDp) * fraction
}

internal const val SwitchMotionMillis = 160

internal class CinemaSwitchView(context: Context) : View(context) {
    private val painter = CinemaSwitchPainter(context)
    private var target = 0f
    private var fraction = 0f
    private var animation: ValueAnimator? = null

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun bind(checked: Boolean, animate: Boolean) {
        val next = if (checked) 1f else 0f
        if (!isEnabled || !animate || !isAttachedToWindow || !isShown) {
            target = next
            snapToTarget()
            return
        }
        if (next == target) return
        target = next
        val animator = animation ?: ValueAnimator().apply {
            duration = SwitchMotionMillis.toLong()
            interpolator = PathInterpolator(.4f, 0f, .2f, 1f)
            addUpdateListener { updateFraction(it.animatedValue as Float) }
            animation = this
        }
        animator.cancel()
        animator.setFloatValues(fraction, next)
        animator.start()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        painter.layout(w, h)
    }

    override fun onDraw(canvas: AndroidCanvas) {
        painter.draw(canvas, fraction, isEnabled)
    }

    override fun onDetachedFromWindow() {
        snapToTarget()
        super.onDetachedFromWindow()
    }

    private fun snapToTarget() {
        animation?.cancel()
        updateFraction(target)
    }

    private fun updateFraction(value: Float) {
        if (fraction == value) return
        fraction = value
        invalidate()
    }
}

private class CinemaSwitchPainter(context: Context) {
    private val palette = context.tvPalette
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val density = context.resources.displayMetrics.density
    private val bounds = android.graphics.RectF()

    fun layout(width: Int, height: Int) {
        val trackWidth = CinemaSwitchGeometry.TrackWidthDp * density
        val trackHeight = CinemaSwitchGeometry.TrackHeightDp * density
        val left = (width - trackWidth) / 2
        val top = (height - trackHeight) / 2
        bounds.set(left, top, left + trackWidth, top + trackHeight)
    }

    fun draw(canvas: AndroidCanvas, fraction: Float, enabled: Boolean) {
        val radius = bounds.height() / 2
        paint.color = if (enabled) ColorUtils.blendARGB(
            if (palette.isLight) 0x420F172A else InfuseTokens.SWITCH_OFF, palette.accent, fraction
        ) else palette.disabledTrack
        canvas.drawRoundRect(bounds, radius, radius, paint)
        paint.color = if (enabled) InfuseTokens.FOCUS_WHITE else palette.disabledThumb
        canvas.drawCircle(
            bounds.left + CinemaSwitchGeometry.thumbCenterXDp(fraction) * density,
            bounds.centerY(),
            CinemaSwitchGeometry.ThumbDiameterDp * density / 2,
            paint,
        )
    }
}

internal class CinemaToggleRow(
    context: Context, label: CharSequence, infuse: Boolean = false, onClick: () -> Unit,
) : LinearLayout(context) {
    private val toggle = CinemaSwitchView(context)
    private var checked = false

    init {
        id = View.generateViewId()
        gravity = Gravity.CENTER_VERTICAL
        background = CinemaStyle.focusBackground(context)
        setPaddingRelative(context.dp(16), 0, context.dp(16), 0)
        minimumHeight = context.dp(42)
        useCinemaFocus()
        val caption = context.cinemaText(label).apply {
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            isDuplicateParentStateEnabled = true
            setTextColor(InfuseSurfaceDrawables.controlText(context))
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        if (infuse) {
            styleInfuseControl(InfuseTokens.GROUP_SURFACE, cornerDp = 14f, scale = InfuseTokens.WIDE_ROW_SCALE)
        }
        contentDescription = caption.text
        addView(caption, LayoutParams(WRAP_CONTENT, WRAP_CONTENT, 1f))
        addView(toggle, LayoutParams(context.dp(CinemaSwitchGeometry.TrackWidthDp), context.dp(CinemaSwitchGeometry.TrackHeightDp)).apply {
            marginStart = context.dp(CinemaSwitchGeometry.LabelGapDp)
        })
        setOnClickListener { if (isEnabled) onClick() }
    }

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        isFocusable = enabled
        toggle.isEnabled = enabled
    }

    fun bind(value: Boolean) {
        checked = value
        toggle.bind(value, animate = true)
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = Switch::class.java.name
        info.isCheckable = true
        info.isChecked = checked
    }
}
