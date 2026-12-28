package org.videolan.vlc.gui.view

import android.content.Context
import android.graphics.Typeface
import android.os.Build
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.ColorRes
import org.videolan.vlc.R
import org.videolan.vlc.gui.tv.glass.TvFrostedGlass
import org.videolan.vlc.gui.tv.glass.TvGlassLevel
import kotlin.math.roundToInt

internal fun Context.drawerPx(dp: Int): Int = (dp * resources.displayMetrics.density).roundToInt()

internal fun Context.drawerText(
    text: CharSequence,
    size: Float,
    @ColorRes color: Int = R.color.tv_player_text,
): TextView = TextView(this).apply {
    this.text = text
    textSize = size
    setTextColor(context.getColor(color))
}

internal fun View.drawerFocusRing() {
    if (Build.VERSION.SDK_INT >= 26) defaultFocusHighlightEnabled = false
    foreground = context.getDrawable(R.drawable.tv_drawer_focus)
}

internal fun View.drawerRowChrome() {
    isFocusable = true
    id = View.generateViewId()
    if (Build.VERSION.SDK_INT >= 26) defaultFocusHighlightEnabled = false
    background = TvFrostedGlass.drawable(context, focusable = true)
}

internal fun Context.drawerButton(text: CharSequence, size: Float = 16f, onClick: () -> Unit): TextView =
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
        background = TvFrostedGlass.drawable(context, TvGlassLevel.BUTTON, focusable = true)
        setTextColor(context.getColorStateList(R.color.tv_player_control_text))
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
        setBackgroundResource(R.drawable.tv_drawer_surface)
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
