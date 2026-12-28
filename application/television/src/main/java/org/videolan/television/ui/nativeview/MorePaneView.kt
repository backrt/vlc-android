package org.videolan.television.ui.nativeview

import android.content.Intent
import android.view.Gravity
import android.view.KeyEvent
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.LinearLayout
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import org.videolan.medialibrary.interfaces.Medialibrary
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.television.R
import org.videolan.television.ui.AboutActivity
import org.videolan.television.ui.MainActivity
import org.videolan.television.ui.TvUtil
import org.videolan.television.util.homeMediaKey
import org.videolan.television.viewmodel.CtxMenuContext
import org.videolan.television.viewmodel.MainActivityViewModel
import org.videolan.television.viewmodel.MoreViewModel
import org.videolan.vlc.reloadLibrary
import org.videolan.vlc.util.MediaListEntry
import org.videolan.vlc.util.Permissions

internal class MorePaneView(
    private val activity: MainActivity,
    private val model: MoreViewModel,
    private val shellModel: MainActivityViewModel,
    private val onUp: () -> Boolean,
    onBottom: () -> Boolean,
    openSettings: () -> Unit,
    private val openStreams: () -> Unit,
) : CinemaPane(activity), DefaultLifecycleObserver {
    private val memory = CinemaShelvesMemory()
    private val shelves = CinemaShelvesView(context).apply {
        onTop = this@MorePaneView::focusEntry
        fallback = onTop
        this.onBottom = onBottom
    }
    private val preferences = activity.cinemaButton(activity.getString(R.string.preferences), onClick = openSettings)
    private val buttons = LinearLayout(context).apply {
        gravity = Gravity.CENTER
        val refresh = activity.cinemaButton(activity.getString(R.string.refresh)) {
            if (!Medialibrary.getInstance().isWorking) activity.reloadLibrary()
        }.apply { visibility = if (Permissions.canReadStorage(activity)) VISIBLE else GONE }
        val about = activity.cinemaButton(activity.getString(R.string.about)) {
            activity.startActivity(Intent(activity, AboutActivity::class.java))
        }
        for (button in listOf(preferences, refresh, about, activity.cinemaButton(activity.getString(R.string.streams), onClick = openStreams))) {
            addView(button, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, MATCH_PARENT).apply { marginStart = context.dp(6) })
        }
    }

    init {
        addView(buttons, LayoutParams(MATCH_PARENT, context.dp(40)))
        addView(shelves, LayoutParams(MATCH_PARENT, MATCH_PARENT).apply { topMargin = context.dp(45) })
        model.history.observe(activity) { submit() }
        activity.lifecycle.addObserver(this)
    }

    override fun onResume(owner: LifecycleOwner) { model.refresh() }
    override fun focusEntry() = preferences.requestCinemaNativeFocus()
    override fun focusContent() = memory.enter() || focusEntry()
    override fun release() = shelves.release()

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (buttons.hasFocus() && event.keyCode in listOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN)) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                if (event.keyCode == KeyEvent.KEYCODE_DPAD_UP) onUp() else memory.enter()
            }
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        submit(w)
    }

    private fun submit(w: Int = width) {
        if (w <= 0) return
        val history = historyShelf(model.history.value.orEmpty())
        shelves.submitShelves(listOfNotNull(history), memory, w / resources.displayMetrics.density, 28f)
    }

    private fun historyShelf(media: List<MediaLibraryItem>): CinemaNativeShelf? {
        val items = media.filterIsInstance<MediaWrapper>().associateBy { it.homeMediaKey() }
        if (items.isEmpty()) return null
        val entry = MediaListEntry.HISTORY
        return CinemaNativeShelf(
            "history", activity.getString(R.string.history), items.values.map { it.catalogCard(activity, true).copy(width = 176f) }, 99f,
            loadArtwork = { card -> items[card.key]?.catalogArtwork(true) },
            onOptions = { key, position ->
                val item = items[key]
                item != null && showCinemaItemOptions(activity, shellModel, entry, item, position, CtxMenuContext(), findFocus(), memory::enter) {
                    runCommonCinemaAction(activity, shellModel, entry, item, it)
                }
            },
        ) { key -> items[key]?.let { TvUtil.openMedia(activity, it) } }
    }
}
