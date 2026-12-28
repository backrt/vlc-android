package org.videolan.television.ui.nativeview

import org.videolan.vlc.gui.tv.glass.TvGlassLevel
import org.videolan.vlc.gui.tv.glass.TvDialogBlurHelper
import org.videolan.vlc.gui.tv.glass.TvFrostedGlass
import android.app.Activity
import android.app.Dialog
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.Window
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import org.videolan.vlc.R
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.television.viewmodel.withPosterMenuItems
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
        return CinemaOptionsDialog.show(activity, title, { !openingPosterMatch && onRestoreFocus() }) { dialog, column ->
            withPosterMenuItems(activity, options, posterMedia != null).forEach { item ->
                column.addCinemaOption(
                    activity.cinemaOption(item.title, item.icon, item.id == ContextOption.CTX_DELETE) {
                        openingPosterMatch = item.id == ContextOption.CTX_MATCH_POSTER && posterMedia != null
                        dialog.dismiss()
                        if (posterMedia == null || !activity.handlePosterOption(item.id, posterMedia, onRestoreFocus)) {
                            onAction(item)
                        }
                    },
                )
            }
            val close = activity.cinemaButton(activity.getString(R.string.close)) { dialog.dismiss() }
            column.addCinemaOption(close)
            (column.getChildAt(0) ?: close).requestFocus()
        }
    }
}

internal object CinemaOptionsDialog {
    fun show(
        activity: Activity,
        title: CharSequence,
        restoreFocus: () -> Boolean,
        content: (Dialog, LinearLayout) -> Unit,
    ): Dialog {
        val dialog = Dialog(activity)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(activity.dp(20), activity.dp(18), activity.dp(20), activity.dp(18))
            background = TvFrostedGlass.drawable(activity, TvGlassLevel.MODAL, 20f)
            elevation = activity.dp(16).toFloat()
        }
        val heading = activity.cinemaText(title, 22f).apply {
            maxLines = 2
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        root.addView(heading)
        val column = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(activity).apply {
            isFocusable = false
            addView(column)
        }
        root.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f,
        ).apply { topMargin = activity.dp(10) })
        dialog.setContentView(TvDialogBlurHelper.modalFrame(activity, root, 550, dialog::cancel))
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
                    org.videolan.vlc.gui.view.TvEdgeBump.play(focused, direction)
                    true
                } else false
            }
        }
        dialog.setOnDismissListener { activity.restoreCinemaWindowFocus(restoreFocus) }
        content(dialog, column)
        dialog.show()
        TvDialogBlurHelper.applyWindow(dialog.window)
        return dialog
    }
}

internal fun LinearLayout.addCinemaOption(view: View) {
    addView(view, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
        bottomMargin = context.dp(6)
    })
}

internal fun Activity.cinemaOption(label: CharSequence, icon: Int = 0, danger: Boolean = false, click: () -> Unit): TextView =
    cinemaButton(label, danger = danger, onClick = click).apply {
        gravity = Gravity.CENTER_VERTICAL
        if (icon != 0) {
            val drawable = ContextCompat.getDrawable(this@cinemaOption, icon)?.mutate()
            drawable?.setTintList(TvFrostedGlass.buttonText(if (danger) CinemaStyle.Danger else CinemaStyle.Accent))
            drawable?.setBounds(0, 0, context.dp(22), context.dp(22))
            setCompoundDrawablesRelative(drawable, null, null, null)
            compoundDrawableTintList = TvFrostedGlass.buttonText(if (danger) CinemaStyle.Danger else CinemaStyle.Accent)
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
