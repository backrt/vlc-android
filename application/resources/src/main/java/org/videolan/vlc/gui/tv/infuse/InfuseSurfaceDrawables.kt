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
import android.view.View
import kotlin.math.roundToInt

/** The common rim separates resting cards. Only the focus animation lifts them. */
fun View.styleInfusePanel(cornerDp: Float = 16f) {
    background = InfuseSurfaceDrawables(context).groupedPanel(cornerDp)
}

class InfuseSurfaceDrawables(private val context: Context) {
    private val palette = context.tvPalette

    fun canvas() = GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        intArrayOf(palette.canvasTop, palette.canvas),
    )

    fun control(normalColor: Int = InfuseTokens.GHOST_SURFACE, cornerDp: Float = 999f) = StateListDrawable().apply {
        addState(disabled, disabledSurface(cornerDp))
        addState(focused, focusBar(cornerDp))
        addState(selected, selectedSubtlePill(cornerDp))
        addState(intArrayOf(), rounded(normalColor, cornerDp))
    }

    fun groupedRow(sidebar: Boolean = false) = StateListDrawable().apply {
        val corner = InfuseRowAppearance.corner(sidebar)
        addState(disabled, disabledSurface(corner))
        addState(focused, focusBar(corner))
        addState(selected, rounded(InfuseRowAppearance.surface(false, true, sidebar), corner))
        addState(intArrayOf(), rounded(InfuseRowAppearance.surface(false, false, sidebar), corner))
    }

    fun groupedPanel(cornerDp: Float = 16f) = rounded(InfuseTokens.GROUP_SURFACE, cornerDp)
    fun playbackPanel() = rounded(if (palette.isLight) palette.surface else 0xE611151E.toInt(), 20f)
    fun playbackSegment() = StateListDrawable().apply {
        addState(disabled, disabledSurface(999f))
        addState(focused, focusBar(999f))
        addState(selected, rounded(InfuseTokens.GHOST_SURFACE, 999f))
        addState(intArrayOf(), rounded(Color.TRANSPARENT, 999f))
    }
    fun focusBar(cornerDp: Float = 14f): GradientDrawable = TvFocusSurface(context, cornerDp)
    fun selectedSubtlePill(cornerDp: Float = 12f) = rounded(InfuseTokens.SELECTED_SUBTLE, cornerDp)
    fun ghostPill(cornerDp: Float = 999f) = rounded(InfuseTokens.GHOST_SURFACE, cornerDp)
    fun ghostCircle(color: Int = InfuseTokens.GHOST_SURFACE) = circle(color)
    fun focusCircle() = focusBar(999f).apply { shape = GradientDrawable.OVAL }

    fun disabledSurface(cornerDp: Float) = GradientDrawable().apply {
        cornerRadius = context.infuseDp(cornerDp)
        setColor(palette.disabledSurface)
        setStroke(context.infuseDp(1f).roundToInt().coerceAtLeast(1), palette.disabledBorder)
    }

    fun switchTrack(
        unchecked: Int = if (palette.isLight) 0x420F172A else InfuseTokens.SWITCH_OFF,
        checked: Int = palette.accent,
        focusedUnchecked: Int = unchecked,
        focusedChecked: Int = checked,
    ) = switchTint(palette.disabledTrack, unchecked, checked, focusedUnchecked, focusedChecked)

    fun switchThumb(
        unchecked: Int = InfuseTokens.FOCUS_WHITE,
        checked: Int = InfuseTokens.FOCUS_WHITE,
        focusedUnchecked: Int = unchecked,
        focusedChecked: Int = checked,
    ) = switchTint(palette.disabledThumb, unchecked, checked, focusedUnchecked, focusedChecked)

    /** Use as a foreground so the edge stays above the artwork. */
    fun cardFocusOutline(cornerDp: Float = 14f) = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_focused), TvFocusSurface(context, cornerDp, outlineOnly = true))
        addState(intArrayOf(), rounded(Color.TRANSPARENT, cornerDp).apply {
            setStroke(context.infuseDp(1f).roundToInt().coerceAtLeast(1), palette.border)
        })
    }

    fun codecBadge() = rounded(if (palette.isLight) 0x0F0F172A else Color.TRANSPARENT, InfuseTokens.BADGE_CORNER_DP).apply {
        setStroke(context.infuseDp(InfuseTokens.BADGE_STROKE_DP).roundToInt().coerceAtLeast(1), if (palette.isLight) palette.border else InfuseTokens.BADGE_STROKE)
    }

    fun favoriteTileBackground(preset: InfuseTokens.TilePreset): Drawable = FavoriteTile(preset, context.infuseDp(16f), palette.isLight)

    companion object {
        private val disabled = intArrayOf(-android.R.attr.state_enabled)
        private val focused = intArrayOf(android.R.attr.state_focused, android.R.attr.state_enabled)
        private val selected = intArrayOf(android.R.attr.state_selected)

        // A dependent switch may still be checked when its parent disables it.
        private fun switchTint(off: Int, unchecked: Int, checked: Int, focusedUnchecked: Int, focusedChecked: Int) =
            ColorStateList(
                arrayOf(disabled, intArrayOf(android.R.attr.state_focused, android.R.attr.state_checked),
                    focused, intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(off, focusedChecked, focusedUnchecked, checked, unchecked),
            )

        fun controlText(context: Context, normal: Int = InfuseTokens.TEXT_PRIMARY, focusedColor: Int = InfuseTokens.FOCUS_WHITE) =
            context.tvPalette.run {
                val idle = ink(normal)
                controlText(idle, ink(focusedColor), if (idle == secondary || idle == muted) disabledSecondary else disabledPrimary)
            }

        fun controlText(normal: Int = InfuseTokens.TEXT_PRIMARY, focusedColor: Int = InfuseTokens.FOCUS_WHITE,
                        disabledColor: Int = TvThemePalette.DARK.disabledPrimary) =
            ColorStateList(arrayOf(disabled, focused, intArrayOf()), intArrayOf(disabledColor, focusedColor, normal))
    }

    private fun rounded(color: Int, cornerDp: Float) = GradientDrawable().apply {
        cornerRadius = context.infuseDp(cornerDp)
        setColor(palette.fill(color))
        if (color != Color.TRANSPARENT) {
            setStroke(context.infuseDp(1f).roundToInt().coerceAtLeast(1), palette.border)
        }
    }

    private fun circle(color: Int) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(palette.fill(color))
        if (color != Color.TRANSPARENT) {
            setStroke(context.infuseDp(1f).roundToInt().coerceAtLeast(1), palette.border)
        }
    }

    private class FavoriteTile(preset: InfuseTokens.TilePreset, private val radius: Float, light: Boolean) : GradientDrawable() {
        private val clip = Path()
        private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x14FFFFFF }

        init {
            cornerRadius = radius
            orientation = Orientation.TL_BR
            colors = if (!light) intArrayOf(preset.start, preset.end) else when (preset) {
                InfuseTokens.TilePreset.LIBRARY -> intArrayOf(0xFF2563EB.toInt(), 0xFF1D4ED8.toInt())
                InfuseTokens.TilePreset.MOVIES -> intArrayOf(0xFFEB5A0B.toInt(), 0xFFBD3E06.toInt())
                InfuseTokens.TilePreset.FILES -> intArrayOf(0xFF0D9488.toInt(), 0xFF0F766E.toInt())
                InfuseTokens.TilePreset.MUSIC -> intArrayOf(0xFF7C3AED.toInt(), 0xFF5B21B6.toInt())
                InfuseTokens.TilePreset.STREAM -> intArrayOf(0xFF475569.toInt(), 0xFF1E293B.toInt())
            }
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

/** Keep a local outline only for controls hosted outside a managed TV window. */
internal open class TvFocusSurface(context: Context, cornerDp: Float, private val outlineOnly: Boolean = false) :
    GradientDrawable() {
    val radiusPx = context.infuseDp(cornerDp)
    private val density = context.resources.displayMetrics.density
    private var fallback: Paint? = null
    private val palette = context.tvPalette

    init {
        cornerRadius = radiusPx
        setColor(if (outlineOnly) Color.TRANSPARENT else palette.focused)
    }

    override fun draw(canvas: Canvas) {
        if (!outlineOnly) super.draw(canvas)
        var owner = callback
        while (owner is Drawable) owner = owner.callback
        val view = owner as? View ?: return
        if (bounds.isEmpty || alpha == 0 || !view.hasWindowFocus() || TvFocusRingController.isInstalled(view) ||
            (!outlineOnly && (!view.isFocused || view.foreground != null))) return
        val paint = fallback ?: Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = palette.focusOuter
        }.also { fallback = it }
        paint.strokeWidth = tvRingStroke(bounds.width().toFloat(), bounds.height().toFloat(), radiusPx, density)
        val inset = paint.strokeWidth * .5f
        val radius = (radiusPx - inset).coerceAtLeast(0f)
        canvas.drawRoundRect(bounds.left + inset, bounds.top + inset, bounds.right - inset, bounds.bottom - inset,
            radius, radius, paint)
    }
}
