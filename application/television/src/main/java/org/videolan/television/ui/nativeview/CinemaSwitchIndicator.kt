package org.videolan.television.ui.nativeview

import org.videolan.vlc.gui.tv.infuse.InfuseTokens
import org.videolan.vlc.gui.tv.infuse.InfuseRowAppearance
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

    fun setOnWhiteSurface(onWhite: Boolean) {
        if (painter.onWhite == onWhite) return
        painter.onWhite = onWhite
        invalidate()
    }

    fun bind(checked: Boolean, animate: Boolean) {
        val next = if (checked) 1f else 0f
        if (!animate || !isAttachedToWindow || !isShown) {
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
        painter.draw(canvas, fraction)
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
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val density = context.resources.displayMetrics.density
    private val bounds = android.graphics.RectF()
    var onWhite = false

    fun layout(width: Int, height: Int) {
        val trackWidth = CinemaSwitchGeometry.TrackWidthDp * density
        val trackHeight = CinemaSwitchGeometry.TrackHeightDp * density
        val left = (width - trackWidth) / 2
        val top = (height - trackHeight) / 2
        bounds.set(left, top, left + trackWidth, top + trackHeight)
    }

    fun draw(canvas: AndroidCanvas, fraction: Float) {
        val off = if (onWhite) InfuseTokens.SWITCH_OFF_FOCUSED else InfuseTokens.SWITCH_OFF
        val radius = bounds.height() / 2
        paint.color = ColorUtils.blendARGB(off, InfuseTokens.ACCENT_BLUE, fraction)
        canvas.drawRoundRect(bounds, radius, radius, paint)
        paint.color = InfuseTokens.FOCUS_WHITE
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
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        if (infuse) {
            onFocusChangeListener = OnFocusChangeListener { _, focused ->
                caption.setTextColor(InfuseRowAppearance.primary(focused))
                toggle.setOnWhiteSurface(focused)
            }
            styleInfuseControl(InfuseTokens.GROUP_SURFACE, cornerDp = 14f, scale = 1.018f)
        }
        contentDescription = caption.text
        addView(caption, LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
        addView(View(context), LayoutParams(0, 1, 1f))
        addView(toggle, LayoutParams(context.dp(CinemaSwitchGeometry.TrackWidthDp), context.dp(CinemaSwitchGeometry.TrackHeightDp)).apply {
            marginStart = context.dp(CinemaSwitchGeometry.LabelGapDp)
        })
        setOnClickListener { onClick() }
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
