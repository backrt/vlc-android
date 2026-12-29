package org.videolan.vlc.gui.tv.infuse

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.view.View
import android.view.ViewTreeObserver
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.roundToInt

class InfuseGroupedSectionView(context: Context) : LinearLayout(context) {
    private val heading = TextView(context).apply {
        textSize = 13f
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(InfuseTokens.TEXT_TERTIARY)
        setPaddingRelative(context.infuseDp(16f).roundToInt(), 0, 0, 0)
        visibility = GONE
    }
    private val panel = Rows(context)
    private var observer: ViewTreeObserver? = null
    private val focusChanged = ViewTreeObserver.OnGlobalFocusChangeListener { _, focused ->
        panel.updateFocusedRow(focused)
    }

    init {
        orientation = VERTICAL
        clipChildren = false
        clipToPadding = false
        addView(heading, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = context.infuseDp(10f).roundToInt()
        })
        addView(panel, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    fun setTitle(title: CharSequence?) {
        heading.text = title
        heading.visibility = if (title.isNullOrBlank()) GONE else VISIBLE
    }

    fun addRow(row: View, params: LayoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)) {
        panel.addView(row, params)
    }

    fun removeRow(row: View) {
        panel.removeView(row)
        panel.updateFocusedRow(panel.findFocus())
    }

    fun clearRows() {
        panel.removeAllViews()
        panel.updateFocusedRow(null)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        observer = viewTreeObserver.also { it.addOnGlobalFocusChangeListener(focusChanged) }
        panel.updateFocusedRow(panel.findFocus())
    }

    override fun onDetachedFromWindow() {
        observer?.takeIf { it.isAlive }?.removeOnGlobalFocusChangeListener(focusChanged)
        observer = null
        panel.updateFocusedRow(null)
        super.onDetachedFromWindow()
    }

    private class Rows(context: Context) : LinearLayout(context) {
        private val divider = Paint().apply { color = InfuseTokens.DIVIDER_HAIRLINE }
        private val inset = context.infuseDp(InfuseTokens.DIVIDER_INSET_DP.toFloat()).roundToInt().toFloat()
        private var focusedRow: View? = null

        init {
            orientation = VERTICAL
            background = InfuseSurfaceDrawables(context).groupedPanel()
            clipChildren = false
            clipToPadding = false
        }

        fun updateFocusedRow(focus: View?) {
            var row = focus
            while (row != null && row !== this && row.parent !== this) row = row.parent as? View
            if (row === this) row = null
            if (focusedRow === row) return
            focusedRow = row
            invalidate()
        }

        override fun dispatchDraw(canvas: Canvas) {
            var previous: View? = null
            val end = width - inset
            if (end > inset) {
                for (index in 0 until childCount) {
                    val row = getChildAt(index)
                    if (row.visibility != VISIBLE) continue
                    if (showInfuseDivider(previous != null, previous === focusedRow, row === focusedRow)) {
                        val y = row.top.toFloat()
                        canvas.drawRect(inset, y - 1f, end, y, divider)
                    }
                    previous = row
                }
            }
            super.dispatchDraw(canvas)
        }
    }
}

fun showInfuseDivider(hasPrevious: Boolean, previousFocused: Boolean, nextFocused: Boolean) =
    hasPrevious && !previousFocused && !nextFocused
