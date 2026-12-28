package org.videolan.television.ui.nativeview

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import android.widget.ImageView

internal class CinemaBackdropImageView(context: Context) : ImageView(context) {
    private val mask = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
    private var horizontalMask: Shader? = null
    private var verticalMask: Shader? = null

    init {
        scaleType = ScaleType.CENTER_CROP
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return
        val opaque = CinemaStyle.Canvas
        val transparent = opaque and 0x00FFFFFF
        val colors = intArrayOf(transparent, opaque, opaque, transparent)
        horizontalMask = LinearGradient(0f, 0f, w.toFloat(), 0f, colors,
            floatArrayOf(0f, .46f, .88f, 1f), Shader.TileMode.CLAMP)
        verticalMask = LinearGradient(0f, 0f, 0f, h.toFloat(), colors,
            floatArrayOf(0f, .16f, .65f, 1f), Shader.TileMode.CLAMP)
    }

    override fun onDraw(canvas: Canvas) {
        if (drawable == null || width == 0 || height == 0) return
        val right = width.toFloat()
        val bottom = height.toFloat()
        // Mask only the artwork so the canvas or page gradient shows through at every edge.
        val layer = canvas.saveLayer(0f, 0f, right, bottom, null)
        super.onDraw(canvas)
        mask.shader = horizontalMask
        canvas.drawRect(0f, 0f, right, bottom, mask)
        mask.shader = verticalMask
        canvas.drawRect(0f, 0f, right, bottom, mask)
        canvas.restoreToCount(layer)
    }
}
