package org.videolan.television.ui.nativeview

import org.videolan.vlc.gui.tv.infuse.tvPalette
import org.videolan.vlc.gui.tv.infuse.InfuseTokens
import org.videolan.vlc.gui.tv.infuse.styleInfuseControl
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.ClipDrawable
import org.videolan.vlc.gui.tv.glass.TvGlassTone
import org.videolan.vlc.gui.tv.glass.TvGlassLevel
import org.videolan.vlc.gui.tv.glass.TvFrostedGlass
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import kotlin.math.roundToInt

internal object CinemaStyle {
    const val Canvas = TvFrostedGlass.CANVAS
    val Glass = 0xFF141821.toInt()
    val Raised = 0xFF1F2636.toInt()
    val Depth = 0xFF0D1017.toInt()
    const val Rim = TvFrostedGlass.CARD_RIM
    val Accent = 0xFF7EB6FF.toInt()
    val AccentLight = 0xFFA8CCFF.toInt()
    val AccentSurface = 0xFF1B283D.toInt()
    val Text = 0xFFF5F7FA.toInt()
    val Muted = 0xFFA4B0C2.toInt()
    val Weak = 0xFF6C778A.toInt()
    const val Focus = Color.WHITE
    val Danger = 0xFFF26D7D.toInt()
    val DangerSurface = 0xFF2D171C.toInt()
    val Online = 0xFF63D6A8.toInt()
    const val RimStrokePx = 1f

    fun alpha(color: Int, opacity: Float) = (color and 0x00FFFFFF) or ((opacity * 255).roundToInt() shl 24)

    fun solid(context: Context, fill: Int, radius: Float) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = radius * context.resources.displayMetrics.density
    }

    fun card(context: Context, radius: Float = 16f) =
        TvFrostedGlass.drawable(context, TvGlassLevel.CARD, radius)

    fun trough(context: Context, radius: Float = 23f, focusable: Boolean = false) =
        TvFrostedGlass.drawable(context, TvGlassLevel.TROUGH, radius, focusable = focusable)

    fun button(
        context: Context, radius: Float = 12f, accent: Boolean = false, danger: Boolean = false,
        focusable: Boolean = false,
    ) = TvFrostedGlass.drawable(context, TvGlassLevel.BUTTON, radius, when {
        danger -> TvGlassTone.DANGER
        accent -> TvGlassTone.ACCENT
        else -> TvGlassTone.NEUTRAL
    }, focusable)

    fun chip(context: Context, accent: Boolean = false, focusable: Boolean = false) =
        TvFrostedGlass.chip(context, 8f,
            if (accent) TvGlassTone.ACCENT else TvGlassTone.NEUTRAL, focusable)

    fun progress(context: Context, radius: Float, fill: Int = Accent) = LayerDrawable(arrayOf(
        trough(context, radius),
        ClipDrawable(solid(context, context.tvPalette.ink(fill), radius), Gravity.START, ClipDrawable.HORIZONTAL),
    )).apply {
        setId(0, android.R.id.background)
        setId(1, android.R.id.progress)
    }

    fun focusBackground(context: Context, radius: Float = 12f, accent: Boolean = false) =
        TvFrostedGlass.drawable(context, TvGlassLevel.CARD, radius,
            if (accent) TvGlassTone.ACCENT else TvGlassTone.NEUTRAL, focusable = true)

}

internal fun Context.dp(value: Float): Int = (value * resources.displayMetrics.density).roundToInt()
internal fun Context.dp(value: Int): Int = dp(value.toFloat())

/** Only for layout wrappers. Scrolling viewports keep their own clipping policy. */
internal fun ViewGroup.allowCinemaFocusOverflow(horizontalDp: Int = 0, verticalDp: Int = horizontalDp) {
    clipChildren = false
    clipToPadding = false
    if (horizontalDp > 0 || verticalDp > 0) {
        val horizontal = context.dp(horizontalDp)
        val vertical = context.dp(verticalDp)
        setPadding(horizontal, vertical, horizontal, vertical)
    }
}

internal fun View.useCinemaFocus() {
    isFocusable = true
    if (Build.VERSION.SDK_INT >= 26) defaultFocusHighlightEnabled = false
}

internal fun Context.cinemaText(text: CharSequence = "", size: Float = 15f, color: Int = CinemaStyle.Text) =
    TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(context.tvPalette.ink(color))
        includeFontPadding = false
        ellipsize = TextUtils.TruncateAt.END
        isFocusable = false
    }

internal fun Context.cinemaButton(
    label: CharSequence,
    accent: Boolean = false,
    danger: Boolean = false,
    onClick: () -> Unit,
) = cinemaText(label, color = when {
    danger -> 0xFFFFAAB4.toInt()
    accent -> CinemaStyle.AccentLight
    else -> CinemaStyle.Text
}).apply {
    id = View.generateViewId()
    maxLines = 1
    minimumHeight = context.dp(40)
    setPaddingRelative(context.dp(12), 0, context.dp(12), 0)
    gravity = Gravity.CENTER
    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    background = CinemaStyle.button(context, radius = 999f, accent = accent, danger = danger, focusable = true)
    setTextColor(TvFrostedGlass.buttonText(context, currentTextColor, CinemaStyle.AccentLight))
    useCinemaFocus()
    setOnClickListener { onClick() }
}

internal fun Context.infuseButton(
    label: CharSequence,
    primary: Boolean = false,
    normalColor: Int = if (primary) InfuseTokens.SELECTED_SUBTLE else InfuseTokens.GHOST_SURFACE,
    onClick: () -> Unit,
) = cinemaButton(label, onClick = onClick).apply {
    styleInfuseControl(normalColor)
}
