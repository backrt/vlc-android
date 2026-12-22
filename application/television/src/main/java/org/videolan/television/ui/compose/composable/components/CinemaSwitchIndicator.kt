package org.videolan.television.ui.compose.composable.components

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.view.View
import android.view.animation.PathInterpolator
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import kotlin.math.roundToInt
import org.videolan.television.ui.compose.theme.CinemaCopper
import org.videolan.television.ui.compose.theme.CinemaFocusTop
import org.videolan.television.ui.compose.theme.CinemaTextPrimary

internal object CinemaSwitchGeometry {
    const val TrackWidthDp = 44
    const val TrackHeightDp = 24
    const val ThumbInsetDp = 3
    const val ThumbDiameterDp = TrackHeightDp - 2 * ThumbInsetDp
    const val LabelGapDp = 16

    fun thumbCenterXDp(fraction: Float): Float =
        ThumbInsetDp + ThumbDiameterDp / 2f + (TrackWidthDp - TrackHeightDp) * fraction
}

private const val SwitchMotionMillis = 160
private val TrackOn = CinemaCopper.toArgb()
private val TrackOff = CinemaTextPrimary.copy(alpha = .18f).toArgb()
private val TrackOffRim = CinemaTextPrimary.copy(alpha = .22f).toArgb()
private val ThumbOn = CinemaFocusTop.toArgb()
private val ThumbOff = Color(0xFFEFE6E0).toArgb()

@Composable
internal fun CinemaSwitchIndicator(checked: Boolean) {
    val painter = remember { CinemaSwitchPainter() }
    val fraction = animateFloatAsState(
        if (checked) 1f else 0f, tween(SwitchMotionMillis), label = "TV switch thumb",
    )
    Canvas(Modifier.requiredSize(CinemaSwitchGeometry.TrackWidthDp.dp, CinemaSwitchGeometry.TrackHeightDp.dp)) {
        drawIntoCanvas { painter.draw(it.nativeCanvas, center.x, center.y, density, fraction.value) }
    }
}

internal class CinemaSwitchView(context: Context) : View(context) {
    private val painter = CinemaSwitchPainter()
    private var target = 0f
    private var fraction = 0f
    private var animation: ValueAnimator? = null

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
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

    override fun onDraw(canvas: AndroidCanvas) {
        painter.draw(canvas, width / 2f, height / 2f, resources.displayMetrics.density, fraction)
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

private class CinemaSwitchPainter {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    fun draw(canvas: AndroidCanvas, centerX: Float, centerY: Float, density: Float, fraction: Float) {
        val halfWidth = CinemaSwitchGeometry.TrackWidthDp * density / 2
        val radius = CinemaSwitchGeometry.TrackHeightDp * density / 2
        val left = centerX - halfWidth
        val top = centerY - radius
        val right = centerX + halfWidth
        val bottom = centerY + radius

        paint.style = Paint.Style.FILL
        paint.color = ColorUtils.blendARGB(TrackOff, TrackOn, fraction)
        canvas.drawRoundRect(left, top, right, bottom, radius, radius, paint)
        if (fraction < 1f) {
            val inset = density / 2f
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = density
            paint.color = TrackOffRim
            paint.alpha = (paint.alpha * (1f - fraction)).roundToInt()
            canvas.drawRoundRect(left + inset, top + inset, right - inset, bottom - inset, radius - inset, radius - inset, paint)
        }

        paint.style = Paint.Style.FILL
        paint.color = ColorUtils.blendARGB(ThumbOff, ThumbOn, fraction)
        canvas.drawCircle(
            left + CinemaSwitchGeometry.thumbCenterXDp(fraction) * density,
            centerY,
            CinemaSwitchGeometry.ThumbDiameterDp * density / 2,
            paint,
        )
    }
}
