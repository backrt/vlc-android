package org.videolan.vlc.gui.tv.infuse

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.preference.PreferenceManager

enum class TvTheme { DARK, LIGHT }

/** A window keeps the palette its views were built with until the next theme transition. */
interface TvThemeHost {
    val tvPalette: TvThemePalette
}

object TvThemeManager {
    const val KEY = "tv_theme_appearance"

    fun preferences(context: Context): SharedPreferences =
        PreferenceManager.getDefaultSharedPreferences(context.applicationContext)

    fun read(preferences: SharedPreferences): TvTheme =
        if (preferences.getString(KEY, null) == TvTheme.LIGHT.name) TvTheme.LIGHT else TvTheme.DARK

    fun setTheme(preferences: SharedPreferences, theme: TvTheme) {
        if (read(preferences) != theme) preferences.edit().putString(KEY, theme.name).apply()
    }

    fun activity(context: Context): Activity? {
        var current = context
        while (current is ContextWrapper) {
            if (current is Activity) return current
            val base = current.baseContext ?: break
            if (base === current) break
            current = base
        }
        return null
    }

    // In particular, a dialog's ContextThemeWrapper must respect the playback window's dark override.
    fun palette(context: Context): TvThemePalette =
        (activity(context) as? TvThemeHost)?.tvPalette ?: savedPalette(context)

    fun savedPalette(context: Context) = TvThemePalette.forTheme(read(preferences(context)))
}

val Context.tvPalette: TvThemePalette get() = TvThemeManager.palette(this)

/** ARGB roles shared by native pages, legacy TV views, dialog windows and focus rendering. */
class TvThemePalette private constructor(val isLight: Boolean) {
    val canvasTop = if (isLight) 0xFFFFFFFF.toInt() else InfuseTokens.CANVAS_TOP
    val canvas = if (isLight) 0xFFF7F9FC.toInt() else InfuseTokens.CANVAS
    val ambientTop = if (isLight) 0xF0FFFFFF.toInt() else 0x47111827
    val ambientMiddle = if (isLight) 0xF2FBFCFE.toInt() else 0x7A0D121B
    val ambientBottom = if (isLight) 0xF4F7F9FC.toInt() else 0xEB0A0C10.toInt()
    val frostedTop = if (isLight) ambientTop else 0xD9111827.toInt()
    val frostedMiddle = if (isLight) ambientMiddle else 0xE60D121B.toInt()
    val frostedBottom = if (isLight) ambientBottom else 0xF50A0C10.toInt()
    val primary = if (isLight) 0xFF0F172A.toInt() else InfuseTokens.TEXT_PRIMARY
    val secondary = if (isLight) 0xFF475569.toInt() else InfuseTokens.TEXT_SECONDARY
    val muted = if (isLight) 0xFF64748B.toInt() else InfuseTokens.TEXT_TERTIARY
    val accent = if (isLight) 0xFF0071E3.toInt() else InfuseTokens.ACCENT_BLUE
    val danger = if (isLight) 0xFFAE243D.toInt() else 0xFFF26D7D.toInt()
    val surface = if (isLight) 0xFFFFFFFF.toInt() else InfuseTokens.GHOST_SURFACE
    val warningSurface = if (isLight) 0xFFFCE6EA.toInt() else 0xC9341B24.toInt()
    val dockTop = if (isLight) surface else 0xE6222935.toInt()
    val dockBottom = if (isLight) canvas else 0xEE10141D.toInt()
    val group = if (isLight) surface else InfuseTokens.GROUP_SURFACE
    val selected = if (isLight) 0xFFE0EEFF.toInt() else InfuseTokens.SELECTED_SUBTLE
    val focused = if (isLight) 0xFFFFFFFF.toInt() else InfuseTokens.FOCUS_SURFACE
    val pressed = if (isLight) 0xFFE2E8F0.toInt() else 0xFF3B4659.toInt()
    val border = if (isLight) 0x180F172A else 0x1AFFFFFF
    val disabledSurface = if (isLight) 0xFFECEFF4.toInt() else 0xFF0B1018.toInt()
    val disabledBorder = if (isLight) 0x120F172A else 0x12FFFFFF
    val disabledPrimary = if (isLight) 0xFF94A3B8.toInt() else 0xFF5E6B80.toInt()
    val disabledSecondary = if (isLight) 0xFFA8B3C2.toInt() else disabledPrimary
    val disabledTrack = if (isLight) 0xFFCBD5E1.toInt() else 0xFF334155.toInt()
    val disabledThumb = if (isLight) 0xFFF1F5F9.toInt() else 0xFF64748B.toInt()
    val divider = if (isLight) border else InfuseTokens.DIVIDER_HAIRLINE
    val pressFlash = if (isLight) 0x140F172A else 0x24FFFFFF
    val dialogScrim = if (isLight) 0x42F8FAFD else 0x5C060A14
    val dialogSurface = if (isLight) surface else 0xFF141B29.toInt()
    val dialogBorder = if (isLight) border else 0x2EFFFFFF
    val inputSurface = if (isLight) 0xFFEDF1F7.toInt() else InfuseTokens.INPUT_SURFACE
    val inputBorder = if (isLight) 0xFFCBD5E1.toInt() else 0x36FFFFFF
    val inputFocusedBorder = if (isLight) primary else InfuseTokens.ACCENT_ICE
    val focusOuter = if (isLight) primary else InfuseTokens.FOCUS_WHITE
    val focusInner = (focusOuter and 0x00FFFFFF) or 0x5C000000
    val focusGlow = focusOuter

    /** Translate legacy TV text roles only. Artwork, swatches and tile lettering keep their own colors. */
    fun ink(color: Int): Int = if (!isLight) color else when (color) {
        InfuseTokens.TEXT_PRIMARY, InfuseTokens.FOCUS_WHITE -> primary
        InfuseTokens.TEXT_SECONDARY, 0xFFA4B0C2.toInt(), 0xFF9AA6BA.toInt() -> secondary
        InfuseTokens.TEXT_TERTIARY, 0xFF6C778A.toInt(), 0xFFBCC5D1.toInt(), 0xFF919DB0.toInt() -> muted
        InfuseTokens.ACCENT_BLUE, InfuseTokens.ACCENT_ICE, 0xFFA8CCFF.toInt() -> accent
        0xFFF26D7D.toInt(), 0xFFFFAAB4.toInt(), 0xFFFFB4BC.toInt() -> danger
        0xFF63D6A8.toInt() -> 0xFF007653.toInt()
        else -> color
    }

    internal fun fill(color: Int): Int = if (!isLight) color else when (color) {
        InfuseTokens.GROUP_SURFACE -> group
        InfuseTokens.SELECTED_SUBTLE -> selected
        InfuseTokens.INPUT_SURFACE -> inputSurface
        InfuseTokens.CANVAS, InfuseTokens.GHOST_SURFACE,
        InfuseTokens.DEVICE_SURFACE, InfuseTokens.TOOL_SURFACE -> surface
        InfuseTokens.ACCENT_BLUE -> accent
        else -> color
    }

    companion object {
        val DARK = TvThemePalette(false)
        val LIGHT = TvThemePalette(true)
        fun forTheme(theme: TvTheme) = if (theme == TvTheme.LIGHT) LIGHT else DARK
    }
}
