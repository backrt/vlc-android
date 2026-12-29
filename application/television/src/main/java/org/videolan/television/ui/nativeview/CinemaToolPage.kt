package org.videolan.television.ui.nativeview

import org.videolan.vlc.gui.tv.infuse.InfuseSurfaceDrawables
import org.videolan.vlc.gui.tv.infuse.InfuseTokens
import org.videolan.vlc.gui.tv.infuse.styleInfuseControl
import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextClock
import org.videolan.vlc.R
import org.videolan.vlc.gui.view.TvEdgeDirection
import org.videolan.vlc.gui.view.TvEdgeKeys

internal class CinemaToolPage(activity: Activity, title: CharSequence, clock: Boolean = false) : LinearLayout(activity) {
    private val header = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL; clipChildren = false; clipToPadding = false }
    val back = context.cinemaIconButton(R.drawable.ic_arrow_back, R.string.close, activity::finish).apply { styleInfuseControl() }
    private val section = context.cinemaText(title, 28f).apply {
        maxLines = 1
        typeface = android.graphics.Typeface.DEFAULT_BOLD
    }
    private val breadcrumb = context.cinemaText(size = 15f, color = CinemaStyle.Muted).apply { visibility = GONE }

    init {
        orientation = VERTICAL
        clipChildren = false
        clipToPadding = false
        background = InfuseSurfaceDrawables(context).canvas()
        val inset = context.dp(64)
        setPaddingRelative(inset, context.dp(36), inset, context.dp(24))
        header.addView(back, LayoutParams(context.dp(42), context.dp(42)))
        header.addView(breadcrumb, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            marginStart = context.dp(14)
        })
        header.addView(section, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = context.dp(14) })
        if (clock) addHeaderAction(TextClock(context).apply {
            setTextColor(InfuseTokens.TEXT_SECONDARY)
            textSize = 16f
            isFocusable = false
        })
        addView(header, LayoutParams(LayoutParams.MATCH_PARENT, context.dp(42)).apply { bottomMargin = context.dp(28) })
    }

    fun setSection(parent: CharSequence, current: CharSequence?) {
        breadcrumb.text = if (current != null) "$parent /" else ""
        breadcrumb.visibility = if (current != null) VISIBLE else GONE
        section.text = current ?: parent
    }

    fun setHeaderContent(view: View) {
        header.removeView(section)
        header.addView(view, 2, LayoutParams(0, context.dp(42), 1f).apply { marginStart = context.dp(14) })
    }

    fun addHeaderAction(view: View) {
        header.addView(view, LayoutParams(LayoutParams.WRAP_CONTENT, context.dp(42)).apply { marginStart = context.dp(8) })
    }
}

internal fun View.routeToolDirections(handle: (TvEdgeDirection) -> Boolean) {
    val directions = TvEdgeKeys()
    setOnKeyListener { _, _, event -> directions.intercept(event, handle) }
}

internal fun Context.cinemaEditText(infuse: Boolean = false): EditText = object : EditText(this) {
    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER && isFocused) {
            context.getSystemService(InputMethodManager::class.java)?.showSoftInput(this, InputMethodManager.SHOW_IMPLICIT)
            return true
        }
        return super.onKeyUp(keyCode, event)
    }
}.apply {
    id = View.generateViewId()
    setSingleLine(true)
    setTextColor(CinemaStyle.Text)
    setHintTextColor(CinemaStyle.Muted)
    highlightColor = CinemaStyle.AccentSurface
    textSize = 16f
    minimumHeight = context.dp(46)
    setPaddingRelative(context.dp(14), 0, context.dp(14), 0)
    background = CinemaStyle.trough(context, 12f, focusable = true)
    useCinemaFocus()
    if (infuse) {
        styleInfuseControl(InfuseTokens.INPUT_SURFACE, 12f, scale = 1f)
        setHintTextColor(InfuseSurfaceDrawables.controlText(InfuseTokens.TEXT_SECONDARY, InfuseTokens.INK_DARK_SECONDARY))
        highlightColor = CinemaStyle.alpha(InfuseTokens.ACCENT_BLUE, .32f)
    }
}

internal fun Context.cinemaSeekBar(): SeekBar = SeekBar(this).apply {
    id = View.generateViewId()
    useCinemaFocus()
    background = CinemaStyle.focusBackground(context)
    minimumHeight = context.dp(44)
    setPaddingRelative(context.dp(16), 0, context.dp(16), 0)
    progressDrawable = CinemaStyle.progress(context, 3f)
    thumbTintList = ColorStateList.valueOf(CinemaStyle.Text)
}
