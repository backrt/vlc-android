package org.videolan.vlc.gui.tv.infuse

import android.content.Context

object InfuseTokens {
    const val CANVAS = 0xFF0A0C10.toInt()
    const val CANVAS_TOP = 0xFF111827.toInt()
    const val GROUP_SURFACE = 0x0CFFFFFF
    const val DIVIDER_HAIRLINE = 0x0FFFFFFF
    const val GHOST_SURFACE = 0x1EFFFFFF
    const val TOOL_SURFACE = 0x14FFFFFF
    const val INPUT_SURFACE = 0xFF0A0F1A.toInt()
    const val DEVICE_SURFACE = 0x0EFFFFFF
    const val SWITCH_OFF = 0x29FFFFFF
    const val SWITCH_OFF_FOCUSED = 0x52FFFFFF
    const val SELECTED_SUBTLE = 0x1AFFFFFF
    const val FOCUS_SURFACE = 0xCC354052.toInt()
    const val FOCUS_WHITE = 0xFFFFFFFF.toInt()
    const val TEXT_PRIMARY = 0xFFF5F7FA.toInt()
    const val TEXT_SECONDARY = 0xADFFFFFF.toInt()
    const val TEXT_TERTIARY = 0x73FFFFFF
    const val ACCENT_BLUE = 0xFF3B82F6.toInt()
    const val ACCENT_ICE = 0xFF7EB6FF.toInt()
    const val BADGE_STROKE = 0x57FFFFFF

    const val CARD_SCALE = 1.06f
    const val PILL_SCALE = 1.025f
    const val TAB_SCALE = 1.02f
    const val ROW_SCALE = 1.01f
    const val WIDE_ROW_SCALE = 1.008f
    const val SIDEBAR_SCALE = 1.018f

    const val SCREEN_MARGIN_H = 58
    const val MENU_ROW_GAP_DP = 12
    const val DIVIDER_INSET_DP = 22
    const val BADGE_CORNER_DP = 4f
    const val BADGE_STROKE_DP = 1f

    enum class TilePreset(val start: Int, val end: Int) {
        LIBRARY(0xFF2B6AD8.toInt(), 0xFF16377A.toInt()),
        MOVIES(0xFFE26B34.toInt(), 0xFF993916.toInt()),
        FILES(0xFF27786B.toInt(), 0xFF123E38.toInt()),
        MUSIC(0xFF57439E.toInt(), 0xFF2B1F5C.toInt()),
        STREAM(0xFF324156.toInt(), 0xFF18202D.toInt()),
    }
}

internal fun Context.infuseDp(dp: Float): Float = dp * resources.displayMetrics.density

object InfuseRowAppearance {
    fun surface(focused: Boolean, selected: Boolean, sidebar: Boolean = false): Int = when {
        focused -> InfuseTokens.FOCUS_SURFACE
        sidebar && selected -> InfuseTokens.SELECTED_SUBTLE
        else -> 0
    }

    fun primary(focused: Boolean) = if (focused) InfuseTokens.FOCUS_WHITE else InfuseTokens.TEXT_PRIMARY
    fun secondary(focused: Boolean) = if (focused) InfuseTokens.FOCUS_WHITE else InfuseTokens.TEXT_SECONDARY
    fun corner(sidebar: Boolean) = if (sidebar) 12f else 14f
    fun scale(sidebar: Boolean) = if (sidebar) InfuseTokens.SIDEBAR_SCALE else InfuseTokens.ROW_SCALE
}
