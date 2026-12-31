package org.videolan.television.ui.nativeview

import org.videolan.vlc.gui.tv.infuse.tvPalette
import org.videolan.vlc.gui.applyTvModalInput
import org.videolan.vlc.gui.applyTvSliderChrome
import org.videolan.vlc.gui.tv.infuse.InfuseFocusAnimator
import org.videolan.vlc.gui.tv.infuse.InfuseSurfaceDrawables
import org.videolan.vlc.gui.tv.infuse.styleInfuseControl
import android.app.Activity
import android.content.Context
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageButton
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
        setPaddingRelative(inset, context.dp(28), inset, context.dp(24))
        header.addView(back, LayoutParams(context.dp(42), context.dp(42)))
        header.addView(breadcrumb, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            marginStart = context.dp(14)
        })
        header.addView(section, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = context.dp(14) })
        if (clock) addHeaderAction(TextClock(context).apply {
            setTextColor(context.tvPalette.secondary)
            textSize = 16f
            isFocusable = false
        })
        addView(header, LayoutParams(LayoutParams.MATCH_PARENT, context.dp(58)).apply { bottomMargin = context.dp(20) })
    }

    fun setSection(parent: CharSequence, current: CharSequence?) {
        breadcrumb.text = if (current != null) "$parent /" else ""
        breadcrumb.visibility = if (current != null) VISIBLE else GONE
        section.text = current ?: parent
    }

    fun setHeaderContent(view: View) {
        header.removeView(section)
        header.addView(view, 2, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = context.dp(14) })
    }

    fun addHeaderAction(view: View) {
        val height = context.dp(42)
        val width = if (view is ImageButton) height else LayoutParams.WRAP_CONTENT
        header.addView(view, LayoutParams(width, height).apply { marginStart = context.dp(8) })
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
    textSize = 16f
    minimumHeight = context.dp(50)
    useCinemaFocus()
    applyTvModalInput()
    if (infuse) InfuseFocusAnimator.bindControlLift(this, scale = 1f)
}

internal fun Context.cinemaSeekBar(): SeekBar = SeekBar(this).apply {
    id = View.generateViewId()
    useCinemaFocus()
    applyTvSliderChrome()
}
