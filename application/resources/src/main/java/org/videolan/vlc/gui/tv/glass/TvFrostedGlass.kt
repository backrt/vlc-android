package org.videolan.vlc.gui.tv.glass

import org.videolan.vlc.gui.tv.infuse.tvPalette
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import org.videolan.vlc.gui.tv.infuse.InfuseSurfaceDrawables
import org.videolan.vlc.gui.tv.infuse.InfuseTokens
import org.videolan.vlc.gui.tv.infuse.TvFocusSurface
import org.videolan.vlc.gui.tv.infuse.TvThemePalette
import kotlin.math.roundToInt

object TvFrostedGlass {
    const val CANVAS = TvGlassPalette.CANVAS
    const val CARD_RIM = TvGlassPalette.CARD_RIM

    fun drawable(
        context: Context,
        level: TvGlassLevel = TvGlassLevel.CARD,
        radiusDp: Float = 16f,
        tone: TvGlassTone = TvGlassTone.NEUTRAL,
        focusable: Boolean = false,
    ): Drawable {
        val compact = level == TvGlassLevel.TROUGH && radiusDp <= 4f
        return stateDrawable(context, radiusDp, tone, focusable) { tint, focused ->
            TvGlassPalette.spec(level, tint, focused && !compact)
        }
    }

    fun chip(
        context: Context,
        radiusDp: Float = 16f,
        tone: TvGlassTone = TvGlassTone.NEUTRAL,
        focusable: Boolean = false,
    ): Drawable = stateDrawable(context, radiusDp, tone, focusable, TvGlassPalette::chipSpec)

    private fun stateDrawable(
        context: Context,
        radiusDp: Float,
        tone: TvGlassTone,
        focusable: Boolean,
        spec: (TvGlassTone, Boolean) -> TvGlassSpec,
    ): Drawable {
        val palette = context.tvPalette
        fun load(tint: TvGlassTone, focused: Boolean): Drawable {
            val glass = spec(tint, focused)
            if (glass.fill == InfuseTokens.FOCUS_SURFACE) return TvFocusSurface(context, radiusDp)
            return surface(context, glass.themed(palette, tint), radiusDp)
        }
        return TvFrostedGlassDrawable().apply {
            if (focusable) {
                addState(intArrayOf(-android.R.attr.state_enabled), InfuseSurfaceDrawables(context).disabledSurface(radiusDp))
                addState(intArrayOf(android.R.attr.state_focused), load(tone, true))
                if (tone == TvGlassTone.NEUTRAL) {
                    addState(intArrayOf(android.R.attr.state_pressed), load(TvGlassTone.ACCENT, false))
                    addState(intArrayOf(android.R.attr.state_selected), load(TvGlassTone.ACCENT, false))
                    addState(intArrayOf(android.R.attr.state_activated), load(TvGlassTone.ACCENT, false))
                    addState(intArrayOf(android.R.attr.state_checked), load(TvGlassTone.ACCENT, false))
                }
            }
            addState(intArrayOf(), load(tone, false))
        }
    }

    private fun surface(context: Context, spec: TvGlassSpec, radiusDp: Float) =
        GradientDrawable().apply {
            val density = context.resources.displayMetrics.density
            cornerRadius = radiusDp * density
            if (spec.fill == spec.bottom) setColor(spec.fill) else {
                orientation = GradientDrawable.Orientation.TOP_BOTTOM
                colors = intArrayOf(spec.fill, spec.bottom)
            }
            setStroke((spec.rimDp * density).roundToInt().coerceAtLeast(1), spec.rim)
        }

    fun buttonText(context: Context, idle: Int = TvGlassPalette.TEXT, selected: Int = idle) =
        context.tvPalette.run { buttonText(ink(idle), ink(selected), focusOuter, disabledPrimary) }

    fun buttonText(
        idle: Int = TvGlassPalette.TEXT,
        selected: Int = idle,
        focused: Int = InfuseTokens.FOCUS_WHITE,
        disabled: Int = TvThemePalette.DARK.disabledPrimary,
    ) = ColorStateList(
        arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf(android.R.attr.state_focused), intArrayOf(android.R.attr.state_selected),
            intArrayOf(android.R.attr.state_activated), intArrayOf()),
        intArrayOf(disabled, focused, selected, selected, idle),
    )
}

class TvFrostedGlassDrawable internal constructor() : StateListDrawable() {
    // Keep compact controls independent of their background when measured as wrap_content.
    override fun getMinimumWidth() = 0
    override fun getMinimumHeight() = 0
    override fun getIntrinsicWidth() = -1
    override fun getIntrinsicHeight() = -1
}
