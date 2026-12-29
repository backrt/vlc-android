package org.videolan.vlc.gui.tv.infuse

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import kotlin.math.roundToInt

class InfuseSurfaceDrawables(private val context: Context) {
    fun canvas() = GradientDrawable(
        GradientDrawable.Orientation.TL_BR, intArrayOf(InfuseTokens.CANVAS_TOP, InfuseTokens.CANVAS, InfuseTokens.CANVAS),
    )

    fun control(normalColor: Int = InfuseTokens.GHOST_SURFACE, cornerDp: Float = 999f) = StateListDrawable().apply {
        addState(focused, whiteFocusBar(cornerDp))
        addState(selected, selectedSubtlePill(cornerDp))
        addState(intArrayOf(), rounded(normalColor, cornerDp))
    }

    fun groupedRow(sidebar: Boolean = false) = StateListDrawable().apply {
        val corner = InfuseRowAppearance.corner(sidebar)
        addState(focused, rounded(InfuseRowAppearance.surface(true, false, sidebar), corner))
        addState(selected, rounded(InfuseRowAppearance.surface(false, true, sidebar), corner))
        addState(intArrayOf(), rounded(InfuseRowAppearance.surface(false, false, sidebar), corner))
    }

    fun groupedPanel(cornerDp: Float = 16f) = rounded(InfuseTokens.GROUP_SURFACE, cornerDp)
    fun playbackPanel() = rounded(0xE611151E.toInt(), 20f)
    fun playbackSegment() = StateListDrawable().apply {
        addState(focused, whiteFocusBar(999f))
        addState(selected, rounded(InfuseTokens.GHOST_SURFACE, 999f))
        addState(intArrayOf(), rounded(Color.TRANSPARENT, 999f))
    }
    fun whiteFocusBar(cornerDp: Float = 14f) = rounded(InfuseTokens.FOCUS_WHITE, cornerDp)
    fun selectedSubtlePill(cornerDp: Float = 12f) = rounded(InfuseTokens.SELECTED_SUBTLE, cornerDp)
    fun ghostPill(cornerDp: Float = 999f) = rounded(InfuseTokens.GHOST_SURFACE, cornerDp)
    fun ghostCircle(color: Int = InfuseTokens.GHOST_SURFACE) = circle(color)
    fun whiteCircle() = circle(InfuseTokens.FOCUS_WHITE)

    /** Use as a foreground so the edge stays above the artwork. */
    fun cardFocusOutline(cornerDp: Float = 14f, strokeDp: Float = 1.75f) = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_focused), CardEdge(context.infuseDp(cornerDp), context.infuseDp(strokeDp)))
        addState(intArrayOf(), rounded(Color.TRANSPARENT, cornerDp))
    }

    fun codecBadge() = rounded(Color.TRANSPARENT, InfuseTokens.BADGE_CORNER_DP).apply {
        setStroke(context.infuseDp(InfuseTokens.BADGE_STROKE_DP).roundToInt().coerceAtLeast(1), InfuseTokens.BADGE_STROKE)
    }

    fun favoriteTileBackground(preset: InfuseTokens.TilePreset): Drawable = FavoriteTile(preset, context.infuseDp(16f))

    companion object {
        private val focused = intArrayOf(android.R.attr.state_focused, android.R.attr.state_enabled)
        private val selected = intArrayOf(android.R.attr.state_selected)

        fun controlText(normal: Int = InfuseTokens.TEXT_PRIMARY, focusedColor: Int = InfuseTokens.INK_DARK) =
            ColorStateList(arrayOf(focused, intArrayOf()), intArrayOf(focusedColor, normal))
    }

    private fun rounded(color: Int, cornerDp: Float) = GradientDrawable().apply {
        cornerRadius = context.infuseDp(cornerDp)
        setColor(color)
    }

    private fun circle(color: Int) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(color)
    }

    private class CardEdge(private val radius: Float, stroke: Float) : GradientDrawable() {
        private val inset = stroke / 2
        private val edge = RectF()
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = stroke
            color = 0xD9FFFFFF.toInt()
        }

        override fun onBoundsChange(bounds: Rect) {
            super.onBoundsChange(bounds)
            edge.set(bounds)
            edge.inset(inset, inset)
        }

        override fun draw(canvas: Canvas) {
            val corner = (radius - inset).coerceAtLeast(0f)
            canvas.drawRoundRect(edge, corner, corner, paint)
        }
    }

    private class FavoriteTile(private val preset: InfuseTokens.TilePreset, private val radius: Float) : GradientDrawable() {
        private val clip = Path()
        private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x14FFFFFF }

        init {
            cornerRadius = radius
            orientation = Orientation.TL_BR
            colors = intArrayOf(preset.start, preset.end)
        }

        override fun onBoundsChange(bounds: Rect) {
            super.onBoundsChange(bounds)
            clip.rewind()
            clip.addRoundRect(RectF(bounds), radius, radius, Path.Direction.CW)
        }

        override fun draw(canvas: Canvas) {
            super.draw(canvas)
            val save = canvas.save()
            canvas.clipPath(clip)
            val size = bounds.height()
            canvas.drawCircle(bounds.right - size * .24f, bounds.top + size * .19f, size * .45f, glow)
            canvas.restoreToCount(save)
        }
    }
}
