package org.videolan.television.ui.nativeview

import org.videolan.vlc.gui.TvModalAction
import org.videolan.vlc.gui.applyTvModalAction
import org.videolan.vlc.gui.tv.infuse.InfuseSurfaceDrawables
import android.content.Context
import org.videolan.vlc.gui.tv.infuse.styleInfuseControl
import android.text.format.DateUtils
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import org.videolan.vlc.gui.view.TvEdgeDirection

internal fun Context.mediaPrimaryButton(label: CharSequence, action: () -> Unit) =
    cinemaButton(label, accent = true, onClick = action).apply {
        styleInfuseControl()
        setPaddingRelative(context.dp(18), 0, context.dp(18), 0)
    }

internal fun Context.mediaCircleButton(icon: Int, label: Int, action: () -> Unit) =
    cinemaIconButton(icon, label, action).apply {
        if (label == org.videolan.vlc.R.string.delete) applyTvModalAction(TvModalAction.DANGER)
        else styleInfuseControl()
    }

internal fun Context.mediaArtwork(fallback: Int) = ImageView(this).apply {
    scaleType = ImageView.ScaleType.CENTER_INSIDE
    setImageResource(fallback)
    background = InfuseSurfaceDrawables(context).groupedPanel(14f)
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
