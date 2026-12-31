package org.videolan.vlc.gui.view

import org.videolan.vlc.gui.tv.infuse.tvPalette
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import androidx.recyclerview.widget.RecyclerView
import org.videolan.vlc.gui.tv.infuse.InfuseTokens
import org.videolan.vlc.gui.tv.infuse.showInfuseDivider
import kotlin.math.roundToInt

/** Draws a continuous surface behind each visible run of rows in a single-column list. */
class InfuseListDecoration(private val heading: (Int) -> Boolean = { false }) : RecyclerView.ItemDecoration() {
    private val panel = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val divider = Paint()
    private val bounds = RectF()
    private val insets = Rect()

    override fun onDraw(canvas: Canvas, parent: RecyclerView, state: RecyclerView.State) {
        val manager = parent.layoutManager ?: return
        val palette = parent.context.tvPalette
        panel.color = palette.group
        divider.color = palette.divider
        val rows = (0 until parent.childCount).map(parent::getChildAt)
            .filter { parent.getChildAdapterPosition(it) != RecyclerView.NO_POSITION }
            .sortedBy { parent.getChildAdapterPosition(it) }
        var start = 0
        while (start < rows.size) {
            if (heading(parent.getChildAdapterPosition(rows[start]))) {
                start++
                continue
            }
            var end = start + 1
            while (end < rows.size && !heading(parent.getChildAdapterPosition(rows[end]))) end++
            val first = rows[start]
            val last = rows[end - 1]
            val firstPosition = parent.getChildAdapterPosition(first)
            val lastPosition = parent.getChildAdapterPosition(last)
            val density = parent.resources.displayMetrics.density
            val radius = 16f * density
            val extendsUp = firstPosition > 0 && !heading(firstPosition - 1)
            val extendsDown = lastPosition < state.itemCount - 1 && !heading(lastPosition + 1)
            bounds.set(first.left.toFloat(), if (extendsUp) minOf(-radius, first.top.toFloat()) else first.top.toFloat(),
                first.right.toFloat(), if (extendsDown) maxOf(parent.height + radius, last.bottom.toFloat()) else last.bottom.toFloat())
            canvas.drawRoundRect(bounds, radius, radius, panel)
            rim.color = palette.border
            rim.strokeWidth = density
            canvas.drawRoundRect(bounds, radius, radius, rim)

            val inset = (density * InfuseTokens.DIVIDER_INSET_DP).roundToInt().toFloat()
            for (index in start + 1 until end) {
                val above = rows[index - 1]
                val below = rows[index]
                if (!showInfuseDivider(true, above.hasFocus(), below.hasFocus())) continue
                manager.getDecoratedBoundsWithMargins(below, insets)
                val y = below.top.toFloat()
                val left = insets.left + inset
                val right = insets.right - inset
                if (left < right) canvas.drawRect(left, y - 1f, right, y, divider)
            }
            start = end
        }
    }
}
