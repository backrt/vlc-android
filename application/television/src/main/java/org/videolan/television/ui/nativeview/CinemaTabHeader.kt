package org.videolan.television.ui.nativeview

import org.videolan.vlc.gui.tv.infuse.tvPalette
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import androidx.appcompat.content.res.AppCompatResources
import org.videolan.vlc.gui.tv.infuse.InfuseSurfaceDrawables

internal object CinemaTabHeaderStyle {
    const val HeightDp = 40
    const val TrackThicknessDp = 1f
    const val TrackColor = 0x17FFFFFF
    const val ContentGapDp = 20
    const val ActionHeightDp = 34
    const val ActionTextSizeSp = 13f
}

internal class CinemaTabHeader(context: Context, rail: CinemaTabRail, private val showTrack: Boolean = true) : LinearLayout(context) {
    private val track = Paint().apply { color = if (context.tvPalette.isLight) context.tvPalette.border else CinemaTabHeaderStyle.TrackColor }
    private val actions = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        clipChildren = false
        clipToPadding = false
    }

    init {
        gravity = Gravity.CENTER_VERTICAL
        clipChildren = false
        clipToPadding = false
        setWillNotDraw(!showTrack)
        addView(rail, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        addView(actions, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!showTrack) return
        val thickness = CinemaTabHeaderStyle.TrackThicknessDp * resources.displayMetrics.density
        canvas.drawRect(0f, height - thickness, width.toFloat(), height.toFloat(), track)
    }

    fun addAction(action: View, width: Int) {
        actions.addView(action, LayoutParams(width, context.dp(CinemaTabHeaderStyle.ActionHeightDp)).apply {
            marginStart = context.dp(8)
        })
    }
}

private fun Context.cinemaHeaderActionBackground(accent: Boolean) = StateListDrawable().apply {
    addState(intArrayOf(android.R.attr.state_focused), InfuseSurfaceDrawables(this@cinemaHeaderActionBackground).focusBar(999f))
    addState(intArrayOf(), CinemaStyle.solid(this@cinemaHeaderActionBackground,
        if (tvPalette.isLight) (if (accent) tvPalette.selected else tvPalette.surface)
        else if (accent) 0x1A7EB6FF else 0xCC0E121A.toInt(), 999f).apply {
        setStroke(dp(1), if (accent && !tvPalette.isLight) 0x567EB6FF else tvPalette.border)
    })
}

private fun Context.cinemaHeaderActionTint(accent: Boolean = false) = ColorStateList(
    arrayOf(intArrayOf(android.R.attr.state_focused), intArrayOf()),
    intArrayOf(tvPalette.focusOuter, tvPalette.ink(if (accent) CinemaStyle.AccentLight else 0xFF9AA6BA.toInt())),
)

internal fun Context.cinemaHeaderAction(
    label: CharSequence, icon: Int? = null, accent: Boolean = false, onClick: () -> Unit,
) = cinemaText(label, CinemaTabHeaderStyle.ActionTextSizeSp).apply {
    id = View.generateViewId()
    maxLines = 1
    gravity = Gravity.CENTER
    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    background = cinemaHeaderActionBackground(accent)
    setPaddingRelative(context.dp(10), 0, context.dp(10), 0)
    val tint = cinemaHeaderActionTint(accent)
    setTextColor(tint)
    if (icon != null) {
        val drawable = AppCompatResources.getDrawable(context, icon)?.mutate()
        drawable?.setBounds(0, 0, context.dp(16), context.dp(16))
        setCompoundDrawablesRelative(drawable, null, null, null)
        compoundDrawableTintList = tint
        compoundDrawablePadding = context.dp(6)
    }
    useCinemaFocus()
    setOnClickListener { onClick() }
}

internal fun Context.cinemaHeaderIconAction(icon: Int, label: Int, onClick: () -> Unit) =
    cinemaIconButton(icon, label, onClick).apply {
        background = cinemaHeaderActionBackground(accent = false)
        val inset = context.dp(8)
        setPadding(inset, inset, inset, inset)
        imageTintList = cinemaHeaderActionTint()
    }
