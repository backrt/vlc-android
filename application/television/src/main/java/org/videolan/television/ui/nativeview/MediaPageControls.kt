package org.videolan.television.ui.nativeview

import org.videolan.vlc.gui.TvModalAction
import org.videolan.vlc.gui.applyTvModalAction
import org.videolan.vlc.gui.tv.infuse.styleInfusePanel
import android.content.Context
import org.videolan.vlc.gui.tv.infuse.styleInfuseControl
import android.text.format.DateUtils
import android.view.Gravity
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
    styleInfusePanel(14f)
    clipToOutline = true
}

internal fun Context.audioControlStrip() = LinearLayout(this).apply {
    gravity = Gravity.CENTER_VERTICAL
    allowCinemaFocusOverflow(8)
}

internal fun LinearLayout.addMediaControl(button: View) {
    val height = context.dp(44)
    val width = if (button is ImageView) height else LinearLayout.LayoutParams.WRAP_CONTENT
    addView(button, LinearLayout.LayoutParams(width, height).apply {
        if (childCount > 0) marginStart = context.dp(8)
    })
}

internal fun CinemaNativeRowsView.sizeAudioRows(viewportWidth: Int, heightDp: Int, gapDp: Int = 0, topDp: Int = 8) {
    val inset = context.dp(12)
    val width = (viewportWidth - 2 * inset).coerceAtLeast(1)
    configure(1, width, 0, context.dp(gapDp), inset, context.dp(topDp))
    sizeCells(width, context.dp(heightDp), focusableBounds = true)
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
