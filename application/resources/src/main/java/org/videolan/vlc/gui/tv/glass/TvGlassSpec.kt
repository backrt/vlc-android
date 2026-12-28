package org.videolan.vlc.gui.tv.glass

import kotlin.math.roundToInt

enum class TvGlassLevel { TROUGH, CARD, BUTTON, MODAL }
enum class TvGlassTone { NEUTRAL, ACCENT, DANGER }

internal data class TvGlassSpec(
    val top: Int,
    val bottom: Int,
    val rimTop: Int,
    val rimBottom: Int,
    val rimDp: Float = 1f,
    val sheenTop: Int = 0x10FFFFFF,
)

internal object TvGlassPalette {
    const val CANVAS = 0xFF070A10.toInt()
    const val INK = 0xFF080A0F.toInt()
    const val TEXT = 0xFFF5F7FA.toInt()
    const val NOISE_ALPHA = 8

    fun spec(level: TvGlassLevel, tone: TvGlassTone, focused: Boolean): TvGlassSpec = when {
        focused && level == TvGlassLevel.BUTTON -> TvGlassSpec(
            0xFFFFFFFF.toInt(), 0xFFF4F7FC.toInt(), -1, -1, 2.5f, 0x26FFFFFF,
        )
        focused -> TvGlassSpec(0xC22C3C5C.toInt(), 0xD61A243A.toInt(), -1, -1, 2.5f, 0x257EB6FF)
        tone == TvGlassTone.DANGER -> TvGlassSpec(0xB44B222F.toInt(), 0xC42A131C.toInt(), 0xA0F26D7D.toInt(), 0x38F26D7D, sheenTop = 0x17FFB9C6)
        tone == TvGlassTone.ACCENT -> TvGlassSpec(0xAC435F88.toInt(), 0xC3374F71.toInt(), 0x707EB6FF, 0x347EB6FF, sheenTop = 0x18A8CCFF)
        level == TvGlassLevel.TROUGH -> TvGlassSpec(0x8F101624.toInt(), 0x8F101624.toInt(), 0x26FFFFFF, 0x0FFFFFFF, sheenTop = 0x0BFFFFFF)
        level == TvGlassLevel.CARD -> TvGlassSpec(0x85182032.toInt(), 0xA30E1320.toInt(), 0x2EFFFFFF, 0x10FFFFFF)
        level == TvGlassLevel.BUTTON -> TvGlassSpec(0x8F1E283E.toInt(), 0xAD121928.toInt(), 0x3DFFFFFF, 0x14FFFFFF, sheenTop = 0x17FFFFFF)
        else -> TvGlassSpec(0xC7182032.toInt(), 0xE00E131F.toInt(), 0x63FFFFFF, 0x22FFFFFF, 1.25f, 0x21FFFFFF)
    }

    fun chipSpec(tone: TvGlassTone, focused: Boolean) = if (!focused && tone == TvGlassTone.NEUTRAL) {
        TvGlassSpec(0xA9212D45.toInt(), 0xC0111928.toInt(), 0x55E7F2FF, 0x227F98B7)
    } else {
        spec(TvGlassLevel.MODAL, tone, focused)
    }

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
