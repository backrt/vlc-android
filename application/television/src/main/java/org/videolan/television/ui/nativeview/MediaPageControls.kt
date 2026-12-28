package org.videolan.television.ui.nativeview

import org.videolan.vlc.gui.tv.glass.TvFrostedGlass
import android.content.Context
import android.text.format.DateUtils
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import org.videolan.vlc.gui.view.TvEdgeDirection

internal fun Context.mediaPrimaryButton(label: CharSequence, action: () -> Unit) =
    cinemaButton(label, accent = true, onClick = action).apply {
        background = CinemaStyle.button(context, 24f, accent = true, focusable = true)
        setPaddingRelative(context.dp(18), 0, context.dp(18), 0)
    }

internal fun Context.mediaCircleButton(icon: Int, label: Int, action: () -> Unit) =
    cinemaIconButton(icon, label, action).apply {
        if (label == org.videolan.vlc.R.string.delete) {
            background = CinemaStyle.button(context, 24f, danger = true, focusable = true)
            imageTintList = TvFrostedGlass.buttonText(CinemaStyle.Danger)
        } else {
            imageTintList = TvFrostedGlass.buttonText(selected = CinemaStyle.AccentLight)
        }
    }

internal fun Context.mediaArtwork(fallback: Int) = ImageView(this).apply {
    scaleType = ImageView.ScaleType.CENTER_INSIDE
    setImageResource(fallback)
    background = CinemaStyle.card(context, 16f)
    clipToOutline = true
}

internal fun LinearLayout.addMediaControl(button: View, width: Int = LinearLayout.LayoutParams.WRAP_CONTENT) {
    addView(button, LinearLayout.LayoutParams(width, context.dp(44)).apply {
        if (childCount > 0) marginStart = context.dp(8)
    })
}

internal fun View.mediaVerticalFocus(up: (() -> Boolean)? = null, down: (() -> Boolean)? = null) =
    routeToolDirections {
        when (it) {
            TvEdgeDirection.Up -> up?.invoke() == true
            TvEdgeDirection.Down -> down?.invoke() == true
            else -> false
        }
    }

internal fun audioTime(timeMs: Long): String = DateUtils.formatElapsedTime(timeMs.coerceAtLeast(0L) / 1000)
