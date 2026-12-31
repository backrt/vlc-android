package org.videolan.television.ui.nativeview

import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.core.view.doOnLayout
import androidx.lifecycle.lifecycleScope
import androidx.paging.LoadState
import androidx.recyclerview.widget.DiffUtil
import kotlinx.coroutines.launch
import org.videolan.medialibrary.interfaces.Medialibrary
import org.videolan.medialibrary.interfaces.media.Folder
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.medialibrary.interfaces.media.VideoGroup
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.television.R
import org.videolan.television.ui.VideoGroupFolderActivity
import org.videolan.television.util.homeMediaKey
import org.videolan.television.viewmodel.CtxMenuContext
import org.videolan.television.viewmodel.MainActivityViewModel
import org.videolan.tools.KEY_CASTING_AUDIO_ONLY
import org.videolan.tools.Settings
import org.videolan.vlc.PlaybackService
import org.videolan.vlc.gui.helpers.DefaultPlaybackAction
import org.videolan.vlc.gui.helpers.DefaultPlaybackActionMediaType
import org.videolan.vlc.gui.helpers.UiTools
import org.videolan.vlc.media.MediaUtils
import org.videolan.vlc.providers.medialibrary.MedialibraryProvider
import org.videolan.vlc.util.MediaListEntry
import org.videolan.vlc.viewmodels.PlaylistModel
import org.videolan.vlc.viewmodels.mobile.VideosViewModel
import org.videolan.vlc.gui.tv.infuse.styleInfusePanel
import org.videolan.vlc.gui.tv.infuse.styleInfuseControl
import kotlin.math.roundToInt

internal class VideoGroupPage(
    private val activity: VideoGroupFolderActivity,
    private val shell: MainActivityViewModel,
    private val model: VideosViewModel,
    private val parent: MediaLibraryItem,
    saved: Bundle?,
) {
    private val provider = model.provider
    private val entry = if (parent is Folder) MediaListEntry.VIDEO_FOLDER else MediaListEntry.VIDEO_GROUPS
    private var cards = MediaListEntry.VIDEO.displayInCard(activity)
    private var items = emptyMap<String, MediaLibraryItem>()
    private var loading: LoadState = LoadState.Loading
    private var itemCount = 0
    private val selection = CinemaVerticalSelection(CinemaGridMemory(saved?.getString("group_item"), saved?.getInt("group_position") ?: 0))
    private var restoreGrid = saved?.getBoolean("group_focused") == true
    val view = CinemaToolPage(activity, activity.getString(
        if (parent is Folder) R.string.talkback_folder else R.string.talkback_video_group, parent.title,
    ), clock = true).apply { background = null }
    private val play = activity.cinemaButton(activity.getString(R.string.play_all), accent = true) {
        items.values.firstOrNull()?.let { open(it, 0, true) }
    }
    private val settings = activity.cinemaButton(activity.getString(R.string.display_settings)) {}
    private val message = activity.cinemaText(size = 17f, color = CinemaStyle.Muted).apply {
        styleInfusePanel(18f)
        setPaddingRelative(context.dp(16), context.dp(10), context.dp(16), context.dp(10))
    }
    private val retry = activity.cinemaButton(activity.getString(R.string.retry)) { grid.retryPaging() }
    private val grid = CinemaCatalogGridView(activity).apply {
        id = View.generateViewId()
        onTop = play::requestCinemaNativeFocus
        fallback = play::requestCinemaNativeFocus
        menuKeysEnabled = true
        onClick = { cell -> items[cell.card.key]?.let { open(it, cell.sourceIndex) } }
        onOptions = { cell ->
            val item = items[cell.card.key]
            item != null && showCinemaItemOptions(
                activity, shell, entry, item, cell.sourceIndex, CtxMenuContext(isGroup = parent is VideoGroup),
                findFocus(), selection::enter,
            ) { runVideoCinemaAction(activity, shell, model, entry, item, cell.sourceIndex, castAsAudio(), it) }
        }
        onDetails = { cell, released -> items[cell.card.key]?.let { openCinemaDetails(activity, it, released) } == true }
        loadArtwork = { items[it.key]?.catalogArtwork(true) }
    }
    private val dock = TvMiniPlayerView(activity, PlaylistModel.get(activity), {
        selection.enter() || play.requestCinemaNativeFocus()
    }, {})

    init {
        grid.onBottom = dock::focusEntry
        listOf(play, settings, retry).forEach { it.styleInfuseControl() }
        view.addHeaderAction(play)
        view.addHeaderAction(settings)
        view.back.nextFocusDownId = play.id
        settings.setOnClickListener { showSettings() }
        play.routeToolDirections { it == org.videolan.vlc.gui.view.TvEdgeDirection.Down && enter() }
        settings.routeToolDirections { it == org.videolan.vlc.gui.view.TvEdgeDirection.Down && enter() }
        view.addView(FrameLayout(activity).apply {
            allowCinemaFocusOverflow()
            addView(grid, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                allowCinemaFocusOverflow(8)
                addView(message, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
                addView(retry, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
            }, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER))
            addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
                if (right - left != oldRight - oldLeft) sizeGrid(right - left)
            }
        }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        view.addView(dock, LinearLayout.LayoutParams(WRAP_CONTENT, activity.dp(44)).apply { gravity = Gravity.END })
        renderStatus()
    }

    fun start() {
        view.doOnLayout { (if (restoreGrid) play else view.back).requestFocus() }
        activity.lifecycleScope.launch { collect(provider) }
        activity.lifecycleScope.launch {
            shell.invalidateMediaListEntry.collect {
                if (it == entry || it == MediaListEntry.VIDEO) {
                    provider.refresh()
                    shell.invalidationDone()
                }
            }
        }
        activity.lifecycleScope.launch {
            shell.snackBarFlow.collect { notice ->
                if (notice != null) {
                    UiTools.snacker(activity, notice.message)
                    shell.showSnackbar(null)
                }
            }
        }
    }

    fun saveFocus(state: Bundle) {
        state.putString("group_item", selection.memory.key)
        state.putInt("group_position", selection.memory.position)
        state.putBoolean("group_focused", grid.hasFocus())
    }

    private suspend fun <T : MediaLibraryItem> collect(provider: MedialibraryProvider<T>) {
        grid.collectPaging(provider.pager, selection, MediaPageDiff<T>(), { it.catalogCard(activity, true) },
            onLoadState = { loading = it.refresh; renderStatus() },
            onSnapshot = { snapshot ->
                items = snapshot.items.associateBy { it.homeMediaKey() }
                itemCount = snapshot.size
                renderStatus()
                if (restoreGrid && items.isNotEmpty()) {
                    restoreGrid = false
                    if (play.hasFocus()) selection.enter()
                }
            },
        )
    }

    private fun enter() = selection.enter() || (retry.isShown && retry.requestCinemaNativeFocus()) || dock.focusEntry()

    private fun renderStatus() {
        if (parent is VideoGroup && loading is LoadState.NotLoading && itemCount == 1) {
            activity.finish()
            return
        }
        val empty = items.isEmpty()
        message.visibility = if (empty) View.VISIBLE else View.GONE
        val retryVisible = empty && loading is LoadState.Error
        if (!retryVisible && retry.hasFocus()) play.requestCinemaNativeFocus()
        retry.visibility = if (retryVisible) View.VISIBLE else View.GONE
        message.setText(when (loading) {
            is LoadState.Loading -> R.string.loading
            is LoadState.Error -> R.string.tv_catalog_load_error
            else -> R.string.tv_cinema_library_empty
        })
    }

    private fun castAsAudio() = PlaybackService.renderer.value != null &&
        Settings.getInstance(activity).getBoolean(KEY_CASTING_AUDIO_ONLY, false)

    private fun open(item: MediaLibraryItem, position: Int, playAll: Boolean = false) {
        val media = item as? MediaWrapper ?: return
        val cast = castAsAudio()
        val action = DefaultPlaybackActionMediaType.VIDEO.getCurrentPlaybackAction(Settings.getInstance(activity))
        if (cast && !playAll) media.addFlags(MediaWrapper.MEDIA_FORCE_AUDIO)
        when {
            playAll -> model.playVideo(activity, media, position, forceAll = true, forceAudio = cast)
            action == DefaultPlaybackAction.ADD_TO_QUEUE -> MediaUtils.appendMedia(activity, media)
            action == DefaultPlaybackAction.INSERT_NEXT -> MediaUtils.insertNext(activity, media)
            else -> model.playVideo(activity, media, position, forceAll = action == DefaultPlaybackAction.PLAY_ALL, forceAudio = cast)
        }
    }

    private fun showSettings() {
        val type = DefaultPlaybackActionMediaType.VIDEO
        val preferences = Settings.getInstance(activity)
        val actions = type.getDefaultPlaybackActions(preferences)
        DisplaySettings.show(activity, settings, listOf(
            Medialibrary.SORT_ALPHA, Medialibrary.SORT_FILENAME, Medialibrary.SORT_DURATION,
            Medialibrary.SORT_RELEASEDATE, Medialibrary.SORT_LASTMODIFICATIONDATE,
            Medialibrary.SORT_FILESIZE, Medialibrary.SORT_INSERTIONDATE,
        ).filter(provider::canSortBy), provider.sort, provider.desc, toggles = listOf(
            DisplaySettings.Toggle(R.string.display_in_list, !cards) {
                cards = !it
                MediaListEntry.VIDEO.saveDisplayInCard(activity, cards)
                sizeGrid(grid.width)
            },
            DisplaySettings.Toggle(R.string.show_only_favs, provider.onlyFavorites) {
                provider.showOnlyFavs(it)
                provider.refresh()
            },
        ), choices = listOf(
            DisplaySettings.Choice(R.string.default_playback_action, actions.map { it.title }, actions.indexOfFirst { it.selected }) {
                type.saveCurrentPlaybackAction(preferences, actions[it])
            },
        )) { sort, descending ->
            provider.sort = sort
            provider.desc = descending
            provider.saveSort()
            provider.refresh()
        }
    }

    private fun sizeGrid(width: Int) = grid.sizeMediaPage(width, cards, wide = true)
}

internal class MediaPageDiff<T : MediaLibraryItem> : DiffUtil.ItemCallback<T>() {
    override fun areItemsTheSame(oldItem: T, newItem: T) = oldItem.homeMediaKey() == newItem.homeMediaKey()
    override fun areContentsTheSame(oldItem: T, newItem: T) = oldItem === newItem
}

internal fun CinemaCatalogGridView.sizeMediaPage(width: Int, cards: Boolean, wide: Boolean) {
    val inset = context.dp(when {
        !cards -> 18
        wide -> 14
        else -> 12
    })
    val spacing = context.dp(12)
    val available = (width - inset * 2).coerceAtLeast(1)
    val columns = if (cards) (available / context.dp(if (wide) 180 else 132)).coerceAtLeast(1) else 1
    val cell = ((available - spacing * (columns - 1)) / columns).coerceAtLeast(1)
    val art = when {
        !cards -> context.dp(42)
        wide -> (cell * 9f / 16).roundToInt()
        else -> cell
    }
    val verticalGap = if (cards) context.dp(CinemaShelfContentGap) else context.dp(10)
    configure(columns, cell, spacing, verticalGap, inset, context.dp(10))
    sizeCells(cell, art, art + context.dp(14), !cards, false)
}
