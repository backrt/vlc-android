package org.videolan.vlc.gui.tv.glass

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Resources
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.StateListDrawable
import androidx.annotation.DrawableRes
import androidx.core.content.res.ResourcesCompat
import org.videolan.resources.R
import kotlin.math.roundToInt

object TvFrostedGlass {
    const val CANVAS = TvGlassPalette.CANVAS
    const val INK = TvGlassPalette.INK

    fun drawable(
        context: Context,
        level: TvGlassLevel = TvGlassLevel.CARD,
        radiusDp: Float = 16f,
        tone: TvGlassTone = TvGlassTone.NEUTRAL,
        focusable: Boolean = false,
        focusStrokeDp: Float = 2.5f,
    ): Drawable {
        val compact = level == TvGlassLevel.TROUGH && radiusDp <= 4f
        val stroke = if (level == TvGlassLevel.CARD) focusStrokeDp else 2.5f
        return stateDrawable(context, radiusDp, tone, focusable, stroke, { tint, focused ->
            TvGlassPalette.spec(level, tint, focused)
        }) { tint, focused ->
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
        focusStrokeDp: Float = 2.5f,
        fallbackSpec: (TvGlassTone, Boolean) -> TvGlassSpec,
        textureId: (TvGlassTone, Boolean) -> Int,
    ): Drawable {
        fun load(tint: TvGlassTone, focused: Boolean): Drawable {
            val id = textureId(tint, focused)
            return try {
                ResourcesCompat.getDrawable(context.resources, id, context.theme)?.mutate()
            } catch (_: Resources.NotFoundException) {
                null
            } ?: fallback(context, fallbackSpec(tint, focused), focused, radiusDp)
        }
        return TvFrostedGlassDrawable().apply {
            if (focusable) {
                addState(intArrayOf(-android.R.attr.state_enabled), load(tone, false).apply { alpha = 150 })
                val focus = if (focusStrokeDp != 2.5f) {
                    LayerDrawable(arrayOf(load(TvGlassTone.ACCENT, false), GradientDrawable().apply {
                        setColor(Color.TRANSPARENT)
                        cornerRadius = radiusDp * context.resources.displayMetrics.density
                        setStroke((focusStrokeDp * context.resources.displayMetrics.density).roundToInt(), Color.WHITE)
                    }))
                } else load(tone, true)
                addState(intArrayOf(android.R.attr.state_focused), focus)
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

    private fun fallback(context: Context, spec: TvGlassSpec, focused: Boolean, radiusDp: Float) =
        GradientDrawable().apply {
            val density = context.resources.displayMetrics.density
            cornerRadius = radiusDp * density
            setColor(spec.top)
            setStroke((spec.rimDp * density).roundToInt(), if (focused) Color.WHITE else spec.rimTop)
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
