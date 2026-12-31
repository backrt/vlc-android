package org.videolan.vlc.gui.tv.glass

import kotlin.math.roundToInt
import org.videolan.vlc.gui.tv.infuse.InfuseTokens
import org.videolan.vlc.gui.tv.infuse.TvThemePalette

enum class TvGlassLevel { TROUGH, CARD, BUTTON, MODAL }
enum class TvGlassTone { NEUTRAL, ACCENT, DANGER }

internal data class TvGlassSpec(
    val fill: Int,
    val rim: Int,
    val rimDp: Float = .5f,
    val bottom: Int = fill,
) {
    fun themed(palette: TvThemePalette, tone: TvGlassTone): TvGlassSpec {
        if (!palette.isLight) return this
        val color = when (tone) {
            TvGlassTone.DANGER -> palette.warningSurface
            TvGlassTone.ACCENT -> palette.selected
            TvGlassTone.NEUTRAL -> palette.surface
        }
        return copy(fill = color, bottom = color, rim = palette.border)
    }
}

internal object TvGlassPalette {
    const val CANVAS = 0xFF080A0F.toInt()
    const val TEXT = 0xFFF5F7FA.toInt()
    const val CARD_RIM = 0x11FFFFFF

    // Shared geometry for native glass controls and the legacy XML textures.
    private val trough = TvGlassSpec(0xBD0F141E.toInt(), 0x1AFFFFFF)
    private val troughFocused = trough.copy(rim = 0x24FFFFFF)
    private val card = TvGlassSpec(0xC7131823.toInt(), CARD_RIM)
    private val cardSelected = TvGlassSpec(0xD1131823.toInt(), CARD_RIM)
    private val focusSurface = TvGlassSpec(InfuseTokens.FOCUS_SURFACE, 0, 0f)
    private val pill = TvGlassSpec(0xC2151B28.toInt(), 0x1CFFFFFF)
    // #7EB6FF at 18% composited over the neutral pill fill.
    private val accent = TvGlassSpec(0xCD2D3E58.toInt(), 0x577EB6FF)
    private val destructive = TvGlassSpec(0xC9341B24.toInt(), 0x4DF26D7D)
    private val modal = TvGlassSpec(0xE0121722.toInt(), 0x21FFFFFF, 1f)

    fun spec(level: TvGlassLevel, tone: TvGlassTone, focused: Boolean): TvGlassSpec = when (level) {
        TvGlassLevel.TROUGH -> if (focused) troughFocused else trough
        TvGlassLevel.CARD -> when {
            focused -> focusSurface
            tone == TvGlassTone.ACCENT -> cardSelected
            tone == TvGlassTone.DANGER -> destructive
            else -> card
        }
        TvGlassLevel.BUTTON -> when {
            focused -> focusSurface
            tone == TvGlassTone.ACCENT -> accent
            tone == TvGlassTone.DANGER -> destructive
            else -> pill
        }
        TvGlassLevel.MODAL -> modal
    }

    fun chipSpec(tone: TvGlassTone, focused: Boolean) =
        spec(TvGlassLevel.BUTTON, if (tone == TvGlassTone.ACCENT) tone else TvGlassTone.NEUTRAL, focused)

    fun rimInset(rimPx: Float, width: Float, height: Float) = minOf(rimPx, width, height) / 2f

    fun scaledSize(width: Int, height: Int, divisor: Int = 1, limit: Int = FastStackBlur.MAX_WIDTH): Pair<Int, Int>? {
        if (width <= 0 || height <= 0 || divisor < 1) return null
        val scale = minOf(1.0 / divisor, limit.toDouble() / maxOf(width, height))
        return (width * scale).roundToInt().coerceAtLeast(1) to (height * scale).roundToInt().coerceAtLeast(1)
    }

    const val DIALOG_BLUR_RADIUS = 9

    /** Keep the same sample rate through 8K without changing the artwork budget. */
    fun dialogCaptureSize(secure: Boolean, containsSurface: Boolean, width: Int, height: Int): Pair<Int, Int>? =
        if (secure || containsSurface) null else scaledSize(width, height, divisor = 6, limit = 1280)
}
