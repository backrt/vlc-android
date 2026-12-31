package org.videolan.television.ui.nativeview

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.view.View
import org.videolan.television.R
import kotlin.math.roundToInt

internal data class SubtitleInk(
    val text: Int = Color.WHITE,
    val background: Int = Color.TRANSPARENT,
    val shadow: Int = Color.BLACK,
    val outline: Int = Color.BLACK,
)

/** The preview is always a dark film frame, even when the surrounding tools are light. */
internal class SubtitlePreview(context: Context, private val role: SubtitleColorRole) : View(context) {
    private val badge = context.getString(R.string.tv_picker_preview)
    private val lines = context.getString(R.string.tv_picker_sample).lines()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        strokeJoin = Paint.Join.ROUND
    }
    private val sky = LinearGradient(0f, 0f, 0f, 216f, intArrayOf(
        0xFF081127.toInt(), 0xFF294769.toInt(), 0xFFC48675.toInt(), 0xFF223B51.toInt(), 0xFF050B14.toInt(),
    ), floatArrayOf(0f, .37f, .55f, .57f, 1f), Shader.TileMode.CLAMP)
    private val glow = RadialGradient(274f, 55f, 54f, 0x88E1F4FF.toInt(), 0x00CEE8FF, Shader.TileMode.CLAMP)
    private val frame = Path()
    private val mountains = Path().apply {
        moveTo(0f, 59f)
        lineTo(56f, 91f)
        lineTo(98f, 75f)
        lineTo(157f, 103f)
        lineTo(194f, 95f)
        lineTo(238f, 110f)
        lineTo(317f, 75f)
        lineTo(342f, 83f)
        lineTo(384f, 60f)
        lineTo(384f, 122f)
        lineTo(0f, 122f)
        close()
    }
    private val shore = Path().apply {
        moveTo(0f, 78f)
        cubicTo(41f, 83f, 72f, 113f, 133f, 112f)
        lineTo(212f, 121f)
        cubicTo(281f, 117f, 302f, 101f, 384f, 88f)
        lineTo(384f, 127f)
        lineTo(0f, 127f)
        close()
    }
    var ink = SubtitleInk()
        private set

    init {
        background = CinemaStyle.solid(context, Color.BLACK, 20f)
        clipToOutline = true
        contentDescription = "$badge. ${lines.joinToString(" ")}"
    }

    fun showColor(color: Int) {
        ink = when (role) {
            SubtitleColorRole.TEXT -> SubtitleInk(text = color)
            SubtitleColorRole.BACKGROUND -> SubtitleInk(background = color)
            SubtitleColorRole.SHADOW -> SubtitleInk(shadow = color)
            SubtitleColorRole.OUTLINE -> SubtitleInk(outline = color)
        }
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        // Leave space for the comparison card, button row and both gaps on short displays.
        val available = (MeasureSpec.getSize(heightMeasureSpec) - context.dp(148)).coerceAtLeast(0)
        val width = minOf(MeasureSpec.getSize(widthMeasureSpec), available * 16 / 9)
        setMeasuredDimension(width, (width * 9f / 16).roundToInt())
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        val radius = context.dp(20).toFloat()
        frame.rewind()
        frame.addRoundRect(0f, 0f, w.toFloat(), h.toFloat(), radius, radius, Path.Direction.CW)
    }

    override fun onDraw(canvas: Canvas) {
        val save = canvas.save()
        // Software canvases ignore clipToOutline, including on older TV devices.
        if (!canvas.isHardwareAccelerated) canvas.clipPath(frame)
        canvas.scale(width / 384f, height / 216f)
        drawNightHarbor(canvas)
        paint.textSize = 12f
        paint.textAlign = Paint.Align.LEFT
        paint.color = 0xA608101F.toInt()
        canvas.drawRoundRect(14f, 14f, 47f + paint.measureText(badge), 39f, 12.5f, 12.5f, paint)
        paint.color = 0xFF93C5FD.toInt()
        canvas.drawCircle(26f, 26.5f, 3f, paint)
        paint.color = Color.WHITE
        canvas.drawText(badge, 35f, 31f, paint)

        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 17f
        lines.forEachIndexed { index, line ->
            val baseline = 164f + index * 25f
            val halfWidth = paint.measureText(line) / 2f + 8f
            paint.color = ink.background
            canvas.drawRoundRect(192f - halfWidth, baseline - 18f, 192f + halfWidth, baseline + 5f, 4f, 4f, paint)
            paint.setShadowLayer(2f, 2f, 3f, ink.shadow)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 3f
            paint.color = ink.outline
            canvas.drawText(line, 192f, baseline, paint)
            paint.clearShadowLayer()
            paint.style = Paint.Style.FILL
            paint.color = ink.text
            canvas.drawText(line, 192f, baseline, paint)
        }
        canvas.restoreToCount(save)
    }

    private fun drawNightHarbor(canvas: Canvas) {
        paint.color = Color.WHITE
        paint.shader = sky
        canvas.drawRect(0f, 0f, 384f, 216f, paint)
        paint.shader = glow
        canvas.drawCircle(274f, 55f, 54f, paint)
        paint.shader = null
        paint.color = 0xFFE5F4FF.toInt()
        canvas.drawCircle(274f, 55f, 9f, paint)
        paint.color = 0xFF233751.toInt()
        canvas.drawPath(mountains, paint)
        paint.color = 0xFF0B1A2B.toInt()
        canvas.drawPath(shore, paint)
        // Fixed harbor lights and broken reflections keep the scene still while changing colors.
        repeat(60) { index ->
            val x = (index * 47 % 384).toFloat()
            val y = 125f - (index * 13 % 5)
            paint.color = if (index % 4 == 0) 0xFFBADAF0.toInt() else 0xFFFFCC87.toInt()
            canvas.drawCircle(x, y, if (index % 3 == 0) 1.3f else .7f, paint)
            paint.alpha = 85
            canvas.drawRect(x - .6f, 129f, x + .6f, 130f + index * 17 % 11, paint)
        }
        paint.color = 0x55D6E8FA
        repeat(17) { index ->
            val x = 266f + index * 11 % 19
            val y = 128f + index * 1.7f
            canvas.drawRect(x - 5, y, x + index * 5 % 14, y + .8f, paint)
        }
    }
}
