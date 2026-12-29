package org.videolan.television.ui.nativeview

import android.app.Activity
import android.app.Dialog
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import org.videolan.vlc.R
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.television.viewmodel.withPosterMenuItems
import org.videolan.vlc.gui.TvModalDialog
import org.videolan.vlc.gui.applyTvModalAction
import org.videolan.vlc.gui.applyTvModalGroup
import org.videolan.vlc.gui.applyTvModalRow
import org.videolan.vlc.gui.tvModalRowInk
import org.videolan.vlc.gui.dialogs.CtxMenuItem
import org.videolan.vlc.gui.view.TvEdgeDirection
import org.videolan.vlc.gui.view.TvEdgeKeys
import org.videolan.vlc.util.ContextOption

internal object ItemOptions {
    fun show(
        activity: Activity,
        origin: View?,
        title: String,
        options: List<CtxMenuItem>,
        onRestoreFocus: () -> Boolean = { origin?.requestCinemaNativeFocus() == true },
        media: MediaLibraryItem? = null,
        onAction: (CtxMenuItem) -> Unit,
    ): Dialog {
        var openingPosterMatch = false
        val posterMedia = media?.posterInput()
        return CinemaOptionsDialog.show(activity, title, { !openingPosterMatch && onRestoreFocus() }, footer = { dialog ->
            activity.cinemaButton(activity.getString(R.string.close), onClick = dialog::dismiss).apply { applyTvModalAction() }
        }) { dialog, column ->
            withPosterMenuItems(activity, options, posterMedia != null).forEach { item ->
                val option = activity.cinemaOption(item.title, item.icon) {
                    openingPosterMatch = item.id == ContextOption.CTX_MATCH_POSTER && posterMedia != null
                    dialog.dismiss()
                    if (posterMedia == null || !activity.handlePosterOption(item.id, posterMedia, onRestoreFocus)) {
                        onAction(item)
                    }
                }
                column.addCinemaOption(option)
                if (item.id == ContextOption.CTX_DELETE) {
                    option.setTextColor(tvModalRowInk(CinemaStyle.Danger))
                    option.compoundDrawableTintList = option.textColors
                }
            }
            column.getChildAt(0)?.requestFocus()
        }
    }
}

internal object CinemaOptionsDialog {
    fun show(
        activity: Activity,
        title: CharSequence,
        restoreFocus: () -> Boolean,
        footer: ((Dialog) -> View)? = null,
        content: (Dialog, LinearLayout) -> Unit,
    ): Dialog {
        val dialog = TvModalDialog(activity, 550)
        val context = dialog.contentInflater.context
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
        }
        val heading = context.cinemaText(title, 22f).apply {
            maxLines = 2
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        root.addView(heading, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            applyTvModalGroup()
        }
        val scroll = ScrollView(context).apply {
            isFocusable = false
            clipChildren = false
            clipToPadding = false
            setPaddingRelative(context.dp(10), context.dp(8), context.dp(10), context.dp(8))
            addView(column)
        }
        root.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f,
        ).apply { topMargin = context.dp(10) })
        footer?.let {
            root.addView(it(dialog), LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = context.dp(12) })
        }
        dialog.setContentView(root)
        val keys = TvEdgeKeys()
        dialog.setOnKeyListener { _, _, event ->
            keys.intercept(event) { direction ->
                val focused = root.findFocus() ?: return@intercept false
                val androidDirection = when (direction) {
                    TvEdgeDirection.Up -> View.FOCUS_UP
                    TvEdgeDirection.Down -> View.FOCUS_DOWN
                    TvEdgeDirection.Left -> View.FOCUS_LEFT
                    TvEdgeDirection.Right -> View.FOCUS_RIGHT
                }
                val next = focused.focusSearch(androidDirection)
                if (next == null || next === focused || next === scroll) {
                    org.videolan.vlc.gui.view.TvEdgeBump.play(focused, direction, if (direction.horizontal) .7f else 1f)
                    true
                } else false
            }
        }
        dialog.setOnDismissListener { activity.restoreCinemaWindowFocus(restoreFocus) }
        content(dialog, column)
        dialog.show()
        return dialog
    }
}

internal fun LinearLayout.addCinemaOption(view: View) {
    if (view.isFocusable && view.isClickable) {
        view.applyTvModalRow()
        if (view is TextView) view.gravity = Gravity.CENTER_VERTICAL or Gravity.START
    }
    addView(view, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
}

internal fun Activity.cinemaOption(label: CharSequence, icon: Int = 0, danger: Boolean = false, click: () -> Unit): TextView =
    cinemaButton(label, danger = danger, onClick = click).apply {
        gravity = Gravity.CENTER_VERTICAL
        if (icon != 0) {
            val drawable = ContextCompat.getDrawable(this@cinemaOption, icon)?.mutate()
            drawable?.setBounds(0, 0, context.dp(22), context.dp(22))
            setCompoundDrawablesRelative(drawable, null, null, null)
            compoundDrawableTintList = tvModalRowInk()
            compoundDrawablePadding = context.dp(12)
        }
    }

internal fun Activity.restoreCinemaWindowFocus(restoreFocus: () -> Boolean) {
    val owner = window.decorView
    owner.post {
        if (isFinishing || isDestroyed || !owner.isAttachedToWindow) return@post
        if (owner.hasWindowFocus()) {
            restoreFocus()
        } else {
            val observer = owner.viewTreeObserver
            observer.addOnWindowFocusChangeListener(object : ViewTreeObserver.OnWindowFocusChangeListener {
                override fun onWindowFocusChanged(hasFocus: Boolean) {
                    if (!hasFocus) return
                    if (observer.isAlive) observer.removeOnWindowFocusChangeListener(this)
                    if (!isFinishing && !isDestroyed) restoreFocus()
                }
            })
        }
    }
}
