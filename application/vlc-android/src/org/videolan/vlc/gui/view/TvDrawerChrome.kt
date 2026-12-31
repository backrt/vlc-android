package org.videolan.vlc.gui.view

import android.content.Context
import android.graphics.Typeface
import android.os.Build
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.annotation.ColorRes
import androidx.recyclerview.widget.RecyclerView
import org.videolan.vlc.R
import org.videolan.vlc.gui.tv.infuse.tvPalette
import org.videolan.vlc.gui.applyTvModalAction
import org.videolan.vlc.gui.tv.infuse.InfuseFocusAnimator
import org.videolan.vlc.gui.tv.infuse.InfuseSurfaceDrawables
import org.videolan.vlc.gui.tv.infuse.InfuseTokens
import org.videolan.vlc.gui.tv.infuse.TvFocusRingController
import org.videolan.vlc.gui.tv.infuse.styleInfuseControl
import kotlin.math.roundToInt

internal fun Context.drawerPx(dp: Int): Int = (dp * resources.displayMetrics.density).roundToInt()

internal fun ViewGroup.insetTvDrawerRows(horizontalDp: Int = 12) {
    if (this is RecyclerView || this is ScrollView) {
        clipTvScrollViewport()
    } else {
        clipChildren = false
        clipToPadding = false
    }
    val horizontal = context.drawerPx(horizontalDp)
    val vertical = context.drawerPx(8)
    setPaddingRelative(horizontal, vertical, horizontal, vertical)
}

internal fun Context.drawerText(
    text: CharSequence,
    size: Float,
    @ColorRes color: Int = R.color.tv_player_text,
): TextView = TextView(this).apply {
    this.text = text
    textSize = size
    setTextColor(context.tvPalette.ink(context.getColor(color)))
}

internal fun View.drawerFocusRing() {
    if (Build.VERSION.SDK_INT >= 26) defaultFocusHighlightEnabled = false
    TvFocusRingController.radius(this, context.drawerPx(18).toFloat())
    if (Build.VERSION.SDK_INT >= 23) foreground = InfuseSurfaceDrawables(context).cardFocusOutline(18f)
}

internal fun View.drawerRowChrome() {
    isFocusable = true
    if (id == View.NO_ID) id = View.generateViewId()
    if (Build.VERSION.SDK_INT >= 26) defaultFocusHighlightEnabled = false
    background = InfuseSurfaceDrawables(context).groupedRow(sidebar = true)
    onFocusChangeListener = View.OnFocusChangeListener { row, focused ->
        InfuseFocusAnimator.applyGroupedRowLift(row, focused)
    }
}

internal fun Context.drawerButton(text: CharSequence, size: Float = 16f, modal: Boolean = false, onClick: () -> Unit): TextView =
    drawerText(text, size).apply {
        gravity = Gravity.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
        minimumHeight = drawerPx(34)
        setPadding(drawerPx(8), drawerPx(3), drawerPx(8), drawerPx(3))
        isFocusable = true
        id = View.generateViewId()
        if (Build.VERSION.SDK_INT >= 26) defaultFocusHighlightEnabled = false
        if (modal) applyTvModalAction() else styleInfuseControl(normalColor = InfuseTokens.TOOL_SURFACE)
        setOnClickListener { onClick() }
    }

internal class TvDrawerPanel(context: Context, title: CharSequence) : LinearLayout(context) {
    val subtitle = context.drawerText("", 14f, R.color.tv_player_text_muted).apply {
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
        visibility = View.GONE
    }

    init {
        orientation = VERTICAL
        clipChildren = false
        clipToPadding = false
        background = InfuseSurfaceDrawables(context).playbackPanel()
        val inset = context.drawerPx(16)
        setPadding(inset, inset, inset, inset)
        isClickable = true
        addView(context.drawerText(title, 24f).apply {
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            maxLines = 2
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(subtitle, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    fun attachTo(root: FrameLayout, widthDp: Int, marginDp: Int, height: Int) {
        val margin = context.drawerPx(marginDp)
        val viewportWidth = resources.displayMetrics.widthPixels
        val width = minOf(context.drawerPx(widthDp), viewportWidth - margin * 2).coerceAtLeast(1)
        root.addView(this, FrameLayout.LayoutParams(width, height, Gravity.END or Gravity.CENTER_VERTICAL).apply {
            setMargins(margin, margin, margin, margin)
        })
    }
}
