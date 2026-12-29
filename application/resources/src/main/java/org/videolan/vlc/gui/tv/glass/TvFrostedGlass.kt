package org.videolan.vlc.gui.tv.glass

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Resources
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import androidx.annotation.DrawableRes
import androidx.core.content.res.ResourcesCompat
import org.videolan.resources.R
import kotlin.math.roundToInt

object TvFrostedGlass {
    const val CANVAS = TvGlassPalette.CANVAS
    const val INK = TvGlassPalette.INK
    const val CARD_RIM = TvGlassPalette.CARD_RIM

    fun drawable(
        context: Context,
        level: TvGlassLevel = TvGlassLevel.CARD,
        radiusDp: Float = 16f,
        tone: TvGlassTone = TvGlassTone.NEUTRAL,
        focusable: Boolean = false,
        focusStrokeDp: Float = TvGlassPalette.CARD_FOCUS_STROKE_DP,
    ): Drawable {
        val compact = level == TvGlassLevel.TROUGH && radiusDp <= 4f
        val customStroke = focusStrokeDp.takeIf {
            level == TvGlassLevel.CARD && it != TvGlassPalette.CARD_FOCUS_STROKE_DP
        }
        return stateDrawable(context, radiusDp, tone, focusable, customStroke,
            disabledAlpha = if (level == TvGlassLevel.CARD) 230 else 150,
            fallbackSpec = { tint, focused -> TvGlassPalette.spec(level, tint, focused && !compact) },
        ) { tint, focused ->
            texture(level, tint, focused, compact)
        }
    }

    fun chip(
        context: Context,
        radiusDp: Float = 16f,
        tone: TvGlassTone = TvGlassTone.NEUTRAL,
        focusable: Boolean = false,
    ): Drawable = stateDrawable(context, radiusDp, tone, focusable, fallbackSpec = TvGlassPalette::chipSpec) { tint, focused ->
        when {
            focused -> R.drawable.tv_glass_chip_focused
            tint == TvGlassTone.ACCENT -> R.drawable.tv_glass_chip_accent
            else -> R.drawable.tv_glass_chip_normal
        }
    }

    private fun stateDrawable(
        context: Context,
        radiusDp: Float,
        tone: TvGlassTone,
        focusable: Boolean,
        customFocusStrokeDp: Float? = null,
        disabledAlpha: Int = 150,
        fallbackSpec: (TvGlassTone, Boolean) -> TvGlassSpec,
        textureId: (TvGlassTone, Boolean) -> Int,
    ): Drawable {
        fun load(tint: TvGlassTone, focused: Boolean): Drawable {
            if (focused && customFocusStrokeDp != null) {
                return fallback(context, fallbackSpec(tint, true).copy(rimDp = customFocusStrokeDp), radiusDp)
            }
            val id = textureId(tint, focused)
            return try {
                ResourcesCompat.getDrawable(context.resources, id, context.theme)?.mutate()
            } catch (_: Resources.NotFoundException) {
                null
            } ?: fallback(context, fallbackSpec(tint, focused), radiusDp)
        }
        return TvFrostedGlassDrawable().apply {
            if (focusable) {
                addState(intArrayOf(-android.R.attr.state_enabled), load(tone, false).apply { alpha = disabledAlpha })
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

    @DrawableRes
    internal fun texture(level: TvGlassLevel, tone: TvGlassTone, focused: Boolean, compact: Boolean = false): Int =
        when (level) {
            TvGlassLevel.TROUGH -> when {
                compact -> R.drawable.tv_glass_trough_compact
                focused -> R.drawable.tv_glass_trough_focused
                else -> R.drawable.tv_glass_trough
            }
            TvGlassLevel.CARD -> when {
                focused -> R.drawable.tv_glass_card_focused
                tone == TvGlassTone.ACCENT -> R.drawable.tv_glass_card_selected
                tone == TvGlassTone.DANGER -> R.drawable.tv_glass_pill_destructive
                else -> R.drawable.tv_glass_card_normal
            }
            TvGlassLevel.BUTTON -> when {
                focused -> R.drawable.tv_glass_pill_focused
                tone == TvGlassTone.ACCENT -> R.drawable.tv_glass_pill_accent
                tone == TvGlassTone.DANGER -> R.drawable.tv_glass_pill_destructive
                else -> R.drawable.tv_glass_pill_normal
            }
            TvGlassLevel.MODAL -> R.drawable.tv_glass_modal
        }

    private fun fallback(context: Context, spec: TvGlassSpec, radiusDp: Float) =
        GradientDrawable().apply {
            val density = context.resources.displayMetrics.density
            cornerRadius = radiusDp * density
            if (spec.fill == spec.bottom) setColor(spec.fill) else {
                orientation = GradientDrawable.Orientation.TOP_BOTTOM
                colors = intArrayOf(spec.fill, spec.bottom)
            }
            setStroke((spec.rimDp * density).roundToInt().coerceAtLeast(1), spec.rim)
        }

    fun buttonText(
        idle: Int = TvGlassPalette.TEXT,
        selected: Int = idle,
    ) = ColorStateList(
        arrayOf(intArrayOf(android.R.attr.state_focused), intArrayOf(android.R.attr.state_selected),
            intArrayOf(android.R.attr.state_activated), intArrayOf()),
        intArrayOf(INK, selected, selected, idle),
    )
}

class TvFrostedGlassDrawable internal constructor() : StateListDrawable() {
    // The source patch must never enlarge compact rows, chips, or controls measured as wrap_content.
    override fun getMinimumWidth() = 0
    override fun getMinimumHeight() = 0
    override fun getIntrinsicWidth() = -1
    override fun getIntrinsicHeight() = -1
}
