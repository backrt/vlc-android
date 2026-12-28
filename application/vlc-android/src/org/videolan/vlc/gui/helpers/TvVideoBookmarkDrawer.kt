package org.videolan.vlc.gui.helpers

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import org.videolan.medialibrary.interfaces.media.Bookmark
import org.videolan.vlc.R
import org.videolan.vlc.gui.view.TvPlayerDrawer
import org.videolan.vlc.gui.view.drawerButton
import org.videolan.vlc.gui.view.drawerPx
import org.videolan.vlc.gui.view.drawerText
import org.videolan.vlc.gui.view.requestDrawerFocus
import org.videolan.vlc.gui.view.tvPlayerDrawerList

internal class TvVideoBookmarkDrawer(
    context: Context,
    adapter: BookmarkAdapter,
    onDismiss: () -> Unit,
    onAdd: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
) {
    private val drawer = TvPlayerDrawer(context, context.getString(R.string.bookmarks), onDismiss = onDismiss)
    private val add = context.drawerButton(context.getString(R.string.add_bookmark), onClick = onAdd)
    private val empty = context.drawerText(context.getString(R.string.no_bookmark), 16f, R.color.tv_player_text_muted)
    private val list = context.tvPlayerDrawerList().apply { this.adapter = adapter }
    private val listBody = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        addView(add, rowParams(context))
        addView(FrameLayout(context).apply {
            addView(list, FrameLayout.LayoutParams(-1, -1))
            addView(empty, FrameLayout.LayoutParams(-1, -2))
        }, LinearLayout.LayoutParams(-1, 0, 1f))
        addView(LinearLayout(context).apply {
            addView(context.drawerButton(context.getString(R.string.previous_bookmark), 14f, onPrevious),
                LinearLayout.LayoutParams(0, -2, 1f))
            addView(context.drawerButton(context.getString(R.string.next_bookmark), 14f, onNext),
                LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = context.drawerPx(6) })
        })
    }
    private val actions = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        visibility = View.GONE
    }
    private var origin: View? = null
    val visible get() = drawer.isAttachedToWindow

    init {
        drawer.body.addView(listBody, LinearLayout.LayoutParams(-1, -1))
        drawer.body.addView(actions, LinearLayout.LayoutParams(-1, -2))
    }

    fun show(host: FrameLayout) {
        drawer.mount(host)
        add.doOnLayout { if (visible) add.requestDrawerFocus() }
    }

    fun hide() {
        dismissActions()
        drawer.unmount()
    }

    fun showEmpty(isEmpty: Boolean) {
        empty.isVisible = isEmpty
        list.isVisible = !isEmpty
    }

    fun showActions(trigger: View, bookmark: Bookmark, onJump: () -> Unit, onRename: () -> Unit, onDelete: () -> Unit) {
        val context = drawer.context
        origin = trigger
        listBody.isVisible = false
        actions.removeAllViews()
        actions.isVisible = true
        actions.addView(context.drawerText(bookmark.title.orEmpty(), 18f), rowParams(context))
        val play = context.drawerButton(context.getString(R.string.play)) { dismissActions(); onJump() }
        actions.addView(play, rowParams(context))
        actions.addView(context.drawerButton(context.getString(R.string.rename)) { dismissActions(); onRename() }, rowParams(context))
        actions.addView(context.drawerButton(context.getString(R.string.delete)) { dismissActions(); onDelete() }, rowParams(context))
        play.doOnLayout { if (actions.isShown) play.requestDrawerFocus() }
    }

    fun dismissActions(): Boolean {
        if (!actions.isVisible) return false
        actions.isVisible = false
        listBody.isVisible = true
        val target = origin
        origin = null
        listBody.doOnLayout {
            if (visible && target?.takeIf { it.isShown }?.requestDrawerFocus() != true) add.requestDrawerFocus()
        }
        return true
    }

    private fun rowParams(context: Context) =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = context.drawerPx(6)
        }
}
