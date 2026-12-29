package org.videolan.vlc.gui.tv.glass

import kotlin.math.roundToInt

enum class TvGlassLevel { TROUGH, CARD, BUTTON, MODAL }
enum class TvGlassTone { NEUTRAL, ACCENT, DANGER }

internal data class TvGlassSpec(
    val fill: Int,
    val rim: Int,
    val rimDp: Float = .5f,
    val bottom: Int = fill,
)

internal object TvGlassPalette {
    const val CANVAS = 0xFF080A0F.toInt()
    const val AMBIENT_PEAK = 0xFF121B2D.toInt()
    const val INK = CANVAS
    const val TEXT = 0xFFF5F7FA.toInt()
    const val CARD_RIM = 0x11FFFFFF
    const val CARD_FOCUS_STROKE_DP = 2.5f

    // Keep the flat fallback surfaces in sync with the xhdpi NinePatch textures.
    private val trough = TvGlassSpec(0xBD0F141E.toInt(), 0x1AFFFFFF)
    private val troughFocused = trough.copy(rim = 0x24FFFFFF)
    private val card = TvGlassSpec(0xC7131823.toInt(), CARD_RIM)
    private val cardSelected = TvGlassSpec(0xD1131823.toInt(), CARD_RIM)
    private val cardFocused = TvGlassSpec(0xE01E283B.toInt(), -1, CARD_FOCUS_STROKE_DP)
    private val pill = TvGlassSpec(0xC2151B28.toInt(), 0x1CFFFFFF)
    // #7EB6FF at 18% composited over the neutral pill fill.
    private val accent = TvGlassSpec(0xCD2D3E58.toInt(), 0x577EB6FF)
    private val pearl = TvGlassSpec(-1, -1, bottom = TEXT)
    private val destructive = TvGlassSpec(0xC9341B24.toInt(), 0x4DF26D7D)
    private val modal = TvGlassSpec(0xE0121722.toInt(), 0x21FFFFFF, 1f)

    fun spec(level: TvGlassLevel, tone: TvGlassTone, focused: Boolean): TvGlassSpec = when (level) {
        TvGlassLevel.TROUGH -> if (focused) troughFocused else trough
        TvGlassLevel.CARD -> when {
            focused -> cardFocused
            tone == TvGlassTone.ACCENT -> cardSelected
            tone == TvGlassTone.DANGER -> destructive
            else -> card
        }
        TvGlassLevel.BUTTON -> when {
            focused -> pearl
            tone == TvGlassTone.ACCENT -> accent
            tone == TvGlassTone.DANGER -> destructive
            else -> pill
        }
        TvGlassLevel.MODAL -> modal
    }

    fun chipSpec(tone: TvGlassTone, focused: Boolean) =
        spec(TvGlassLevel.BUTTON, if (tone == TvGlassTone.ACCENT) tone else TvGlassTone.NEUTRAL, focused)

    fun rimInset(rimPx: Float, width: Float, height: Float) = minOf(rimPx, width, height) / 2f

    fun scaledSize(width: Int, height: Int, divisor: Int = 1): Pair<Int, Int>? {
        if (width <= 0 || height <= 0 || divisor < 1) return null
        val scale = minOf(1.0 / divisor, FastStackBlur.MAX_WIDTH.toDouble() / maxOf(width, height))
        return (width * scale).roundToInt().coerceAtLeast(1) to (height * scale).roundToInt().coerceAtLeast(1)
    }

    fun dialogVeilColor(hasCapture: Boolean) = if (hasCapture) 0xAB070A10.toInt() else 0xDC0A101D.toInt()

    fun dialogCaptureAllowed(secure: Boolean, containsSurface: Boolean, width: Int, height: Int) =
        !secure && !containsSurface && scaledSize(width, height, divisor = 8) != null
}
