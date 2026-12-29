package org.videolan.television.ui.nativeview

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.videolan.medialibrary.interfaces.media.Bookmark
import org.videolan.tools.KEY_AUDIO_SHOW_BOOKMARK_BUTTONS
import org.videolan.tools.KEY_AUDIO_SHOW_BOOKMARK_MARKERS
import org.videolan.tools.Settings
import org.videolan.vlc.R
import org.videolan.vlc.gui.dialogs.CONFIRM_BOOKMARK_RENAME_DIALOG_RESULT
import org.videolan.vlc.gui.dialogs.ConfirmDeleteDialog
import org.videolan.vlc.gui.dialogs.RenameDialog
import org.videolan.vlc.gui.view.TvPlayerDrawer
import org.videolan.vlc.gui.applyTvModalGroup
import org.videolan.vlc.viewmodels.BookmarkModel
import org.videolan.vlc.viewmodels.PlaylistModel

internal class TvAudioBookmarkDrawer(
    private val activity: FragmentActivity,
    private val host: FrameLayout,
    private val content: ViewGroup,
    private val bookmarks: BookmarkModel,
    private val playlist: PlaylistModel,
    private val close: () -> Unit,
) {
    private val settings = Settings.getInstance(activity)
    private val drawer = TvPlayerDrawer(activity, activity.getString(R.string.bookmarks), onDismiss = close)
    private val selection = CinemaVerticalSelection()
    private val add = activity.mediaPrimaryButton(activity.getString(R.string.add_bookmark)) { bookmarks.addBookmark(activity) }
    private val empty = activity.cinemaText(activity.getString(R.string.no_bookmark), 16f, CinemaStyle.Muted)
    private val rows = CinemaNativeRowsView(activity)
    private val markers = BookmarkMarkersView(activity)
    private val navigation = LinearLayout(activity).apply { gravity = Gravity.CENTER_VERTICAL }
    private val previous = activity.infuseButton(activity.getString(R.string.previous_bookmark)) {
        bookmarks.findPrevious()?.let { bookmarks.service?.setTime(it.time) }
    }
    private var data = emptyMap<String, Bookmark>()
    private var origin: View? = null
    private var open = false

    init {
        drawer.applyTvModalPanel()
        rows.applyTvModalGroup()
        drawer.body.addView(add, LinearLayout.LayoutParams(MATCH_PARENT, activity.dp(44)))
        drawer.body.addView(FrameLayout(activity).apply {
            addView(rows, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(empty, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER))
            addOnLayoutChangeListener { _, l, _, r, _, oldL, _, oldR, _ ->
                if (r - l != oldR - oldL) {
                    val width = (r - l - activity.dp(8)).coerceAtLeast(1)
                    rows.configure(1, width, 0, activity.dp(6), activity.dp(4), activity.dp(8))
                    rows.sizeCells(width, activity.dp(52), focusableBounds = true)
                }
            }
        }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        drawer.body.addView(navigation, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        drawer.body.addView(markers, LinearLayout.LayoutParams(MATCH_PARENT, activity.dp(16)).apply { topMargin = activity.dp(8) })
        navigation.addView(previous, LinearLayout.LayoutParams(0, activity.dp(42), 1f))
        navigation.addMediaControl(activity.mediaCircleButton(R.drawable.ic_previous, R.string.previous) {
            playlist.jump(false, false, activity)
        }, activity.dp(40))
        navigation.addMediaControl(activity.mediaCircleButton(R.drawable.ic_next, R.string.next) {
            playlist.jump(true, false, activity)
        }, activity.dp(40))
        navigation.addView(activity.infuseButton(activity.getString(R.string.next_bookmark)) {
            bookmarks.findNext()?.let { bookmarks.service?.setTime(it.time) }
        }, LinearLayout.LayoutParams(0, activity.dp(42), 1f).apply { marginStart = activity.dp(8) })
        add.mediaVerticalFocus(down = { selection.enter() || (navigation.isShown && previous.requestCinemaNativeFocus()) })
        rows.onTop = add::requestCinemaNativeFocus
        rows.fallback = add::requestCinemaNativeFocus
        rows.onBottom = { navigation.isShown && previous.requestCinemaNativeFocus() }
        rows.onClick = ::jumpTo
        rows.onOptions = ::showActions
        rows.onEnd = { selection.memory.key?.let(::showActions) == true }
        bookmarks.dataset.observe(activity) { if (open) render() }
        playlist.progress.observe(activity) { if (open) renderMarkers() }
        activity.lifecycleScope.launch { Settings.audioControlsChanges.collect { if (open) renderMarkers() } }
    }

    fun show(entrance: View) {
        if (open) return
        origin = entrance
        open = true
        content.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        content.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        drawer.mount(host)
        render()
        bookmarks.refresh()
        add.doOnLayout { if (open) add.requestFocus() }
    }

    fun hide(): Boolean {
        if (!open) return false
        open = false
        drawer.unmount()
        content.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        content.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        origin?.requestCinemaNativeFocus()
        origin = null
        return true
    }

    private fun render() {
        val mediaId = bookmarks.service?.currentMediaWrapper?.id
        data = bookmarks.dataset.value.orEmpty().filter { it.mediaId == mediaId }
            .associateBy { "${it.id}:${it.time}" }
        rows.update(data.map { (key, bookmark) ->
            CinemaNativeRow(key, bookmark.title.orEmpty(), value = audioTime(bookmark.time),
                icon = R.drawable.ic_bookmark, focusStroke = 3f)
        }, selection)
        empty.isVisible = data.isEmpty()
        renderMarkers()
    }

    private fun renderMarkers() {
        val showButtons = settings.getBoolean(KEY_AUDIO_SHOW_BOOKMARK_BUTTONS, true)
        if (!showButtons && navigation.hasFocus()) add.requestCinemaNativeFocus()
        navigation.isVisible = showButtons
        val length = playlist.progress.value?.length ?: 0
        markers.isVisible = length > 0 && data.isNotEmpty() && settings.getBoolean(KEY_AUDIO_SHOW_BOOKMARK_MARKERS, true)
        if (markers.isVisible) markers.render(data.values.map { (it.time.toDouble() / length).coerceIn(0.0, 1.0).toFloat() })
    }

    private fun jumpTo(key: String) {
        val service = bookmarks.service ?: return
        val bookmark = data[key]?.takeIf { it.mediaId == service.currentMediaWrapper?.id } ?: return
        service.setTime(bookmark.time)
    }

    private fun showActions(key: String): Boolean {
        val bookmark = data[key]?.takeIf { it.mediaId == bookmarks.service?.currentMediaWrapper?.id }
            ?: return false
        val media = bookmarks.service?.currentMediaWrapper?.uri ?: return false
        CinemaOptionsDialog.show(activity, bookmark.title.orEmpty(), {
            open && (selection.enter() || add.requestCinemaNativeFocus())
        }) { dialog, column ->
            fun action(label: Int, icon: Int, run: () -> Unit) = activity.cinemaOption(activity.getString(label), icon, danger = label == R.string.delete) {
                dialog.dismiss()
                run()
            }
            val jump = action(R.string.play, R.drawable.ic_play_tv) { jumpTo(key) }
            column.addCinemaOption(jump)
            column.addCinemaOption(action(R.string.rename, R.drawable.ic_edit) {
                RenameDialog.newInstance(bookmark, resultKey = CONFIRM_BOOKMARK_RENAME_DIALOG_RESULT)
                    .show(activity.supportFragmentManager, "audio_bookmark_rename")
            })
            column.addCinemaOption(action(R.string.delete, R.drawable.ic_delete) {
                ConfirmDeleteDialog.newInstance(title = activity.getString(R.string.delete),
                    description = bookmark.title.orEmpty(), buttonText = activity.getString(R.string.delete)).apply {
                    setListener {
                        if (bookmarks.service?.currentMediaWrapper?.uri == media) data[key]?.let(bookmarks::delete)
                    }
                }.show(activity.supportFragmentManager, "audio_bookmark_delete")
            })
            jump.requestFocus()
        }
        return true
    }
}

private class BookmarkMarkersView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var fractions = emptyList<Float>()

    fun render(fractions: List<Float>) {
        this.fractions = fractions
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val radius = context.dp(3).toFloat()
        val middle = height / 2f
        paint.color = CinemaStyle.Weak
        paint.strokeWidth = context.dp(2).toFloat()
        canvas.drawLine(radius, middle, width - radius, middle, paint)
        paint.color = CinemaStyle.Accent
        fractions.forEach { canvas.drawCircle(radius + (width - 2 * radius) * it, middle, radius, paint) }
    }
}
