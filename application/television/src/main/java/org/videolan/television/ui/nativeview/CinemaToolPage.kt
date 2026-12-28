package org.videolan.television.ui.nativeview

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
    private val header = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
    val back = context.cinemaIconButton(R.drawable.ic_arrow_back, R.string.close, activity::finish)
    private val section = context.cinemaText(title, 22f).apply { maxLines = 1 }
    private val breadcrumb = context.cinemaText(size = 15f, color = CinemaStyle.Muted).apply { visibility = GONE }

    init {
        orientation = VERTICAL
        clipChildren = false
        clipToPadding = false
        val inset = context.dp(48)
        setPaddingRelative(inset, inset, inset, inset)
        header.addView(back, LayoutParams(context.dp(42), context.dp(42)))
        header.addView(breadcrumb, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            marginStart = context.dp(14)
        })
        header.addView(section, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = context.dp(14) })
        if (clock) addHeaderAction(TextClock(context).apply {
            setTextColor(CinemaStyle.Muted)
            textSize = 16f
            isFocusable = false
        })
        addView(header, LayoutParams(LayoutParams.MATCH_PARENT, context.dp(48)).apply { bottomMargin = context.dp(12) })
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

internal fun Context.cinemaEditText(): EditText = object : EditText(this) {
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
