package org.videolan.vlc.gui

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import kotlin.math.roundToInt

private const val TV_LAYOUT_WIDTH_DP = 960

/** A local resource density for inflated TV controls. The activity and the video surface keep their density. */
internal fun Activity.tvUiConfiguration(): Configuration {
    val viewport = window.decorView
    val metrics = resources.displayMetrics
    val width = viewport.width.takeIf { it > 0 } ?: metrics.widthPixels
    val height = viewport.height.takeIf { it > 0 } ?: metrics.heightPixels
    return Configuration(resources.configuration).apply {
        densityDpi = (width * 160f / TV_LAYOUT_WIDTH_DP).roundToInt().coerceAtLeast(1)
        screenWidthDp = TV_LAYOUT_WIDTH_DP
        screenHeightDp = (height * 160f / densityDpi).roundToInt()
        smallestScreenWidthDp = minOf(screenWidthDp, screenHeightDp)
    }
}

internal fun Activity.tvUiContext(): Context =
    ContextThemeWrapper(this, theme).apply { applyOverrideConfiguration(this@tvUiContext.tvUiConfiguration()) }

fun Activity.tvUiInflater(inflater: LayoutInflater = layoutInflater): LayoutInflater =
    inflater.cloneInContext(tvUiContext())
