package org.videolan.television.ui.nativeview

import org.videolan.vlc.gui.tv.infuse.styleInfusePanel
import org.videolan.vlc.gui.tv.infuse.styleInfuseControl
import android.Manifest
import android.content.Intent
import android.os.Build
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.ProgressBar
import androidx.core.app.ActivityCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.paging.LoadState
import androidx.recyclerview.widget.DiffUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.videolan.medialibrary.interfaces.Medialibrary
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.television.R
import org.videolan.television.showcase.ShowcaseMedia
import org.videolan.television.showcase.TvShowcaseCatalog
import org.videolan.television.showcase.openMedia
import org.videolan.television.showcase.shelfCard
import org.videolan.television.ui.MainActivity
import org.videolan.television.util.homeMediaKey
import org.videolan.television.viewmodel.CtxMenuContext
import org.videolan.television.di.posterUi
import org.videolan.television.metadata.PosterMedia
import org.videolan.television.viewmodel.MainActivityViewModel
import org.videolan.tools.KEY_ARTISTS_SHOW_ALL
import org.videolan.tools.KEY_GROUP_VIDEOS
import org.videolan.tools.Settings
import org.videolan.tools.putSingle
import org.videolan.vlc.gui.helpers.hf.StoragePermissionsDelegate.Companion.askStoragePermission
import org.videolan.vlc.providers.medialibrary.ArtistsProvider
import org.videolan.vlc.util.Permissions
import org.videolan.vlc.viewmodels.mobile.VideoGroupingType
import org.videolan.vlc.viewmodels.mobile.VideosViewModel
import org.videolan.vlc.gui.SecondaryActivity
import org.videolan.vlc.gui.dialogs.CtxMenuItem
import org.videolan.vlc.gui.view.TvEdgeBump
import org.videolan.vlc.gui.view.TvEdgeDirection
import org.videolan.vlc.providers.medialibrary.MedialibraryProvider
import org.videolan.vlc.util.MediaListEntry

internal const val CinemaCatalogInsetDp = 26
internal const val CinemaCatalogTopInsetDp = 7

internal class CatalogPaneView(
    private val activity: MainActivity,
    shellModel: MainActivityViewModel,
    entry: MediaListEntry,
    provider: MedialibraryProvider<out MediaLibraryItem>,
    private val wide: Boolean,
    private val onUp: () -> Boolean,
    onBottom: () -> Boolean,
    onBrowse: () -> Unit,
    onOpen: (MediaLibraryItem, Int) -> Unit,
    onAction: (MediaLibraryItem, Int, CtxMenuItem) -> Unit,
    private val videoModel: VideosViewModel? = null,
    private val showcase: StateFlow<TvShowcaseCatalog>? = null,
    demoList: (TvShowcaseCatalog) -> List<ShowcaseMedia> = { emptyList() },
) : CinemaPane(activity), DefaultLifecycleObserver {
    private var provider = provider
    private var entry = entry
    private val settings = Settings.getInstance(activity)
    private var pagingJob: Job? = null
    private val memory = CinemaVerticalSelection()
    private var inCards = entry.displayInCard(activity)
    @Volatile private var items = emptyMap<String, MediaLibraryItem>()
    private val posterUi = if (videoModel != null) activity.posterUi() else null
    private val posters = posterUi?.posterRepository()
    private var mediaInputs = emptyMap<String, PosterMedia>()
    private var baseTiles = emptyList<CinemaGridItem>()
    private val posterTileMetadata = PosterTileMetadata()
    private var displayedTiles = emptyList<CinemaGridItem>()
    private var posterUpdates: Job? = null
    private var demos = emptyMap<String, ShowcaseMedia>()
    private var demoCards = emptyList<CinemaGridItem>()
    private var showingDemo = false
    private var loading: LoadState = LoadState.Loading
    private var scanning = Medialibrary.getState().value == true
    private var missingPermission = needsPermission()
    private val grid = CinemaCatalogGridView(context).apply {
        onTop = onUp
        fallback = onUp
        this.onBottom = onBottom
        menuKeysEnabled = true
        onClick = { tile ->
            items[tile.card.key]?.let { onOpen(it, tile.sourceIndex) }
                ?: showcase?.value?.let { catalog -> demos[tile.card.key]?.let { catalog.openMedia(activity, it) } }
        }
        onOptions = { tile ->
            val media = items[tile.card.key]
            media != null && showCinemaItemOptions(
                activity, shellModel, this@CatalogPaneView.entry, media, tile.sourceIndex, CtxMenuContext(),
                findFocus(), {
                    if (memory.memory.key != tile.card.key) memory.select(tile.card.key, tile.sourceIndex)
                    memory.enter()
                },
            ) { action -> onAction(media, tile.sourceIndex, action) }
        }
        onDetails = { tile, released -> items[tile.card.key]?.let { openCinemaDetails(activity, it, released) } == true }
        onItemBound = { tile -> mediaInputs[tile.card.key]?.let { posters?.enqueueIfNeeded(it) } }
        loadArtwork = { card ->
            items[card.key]?.let { item ->
                if (card.artworkRole == null) item.catalogArtwork(wide)
                else posterUi?.metadataProvider()?.loadVideoCardArtwork(item, card, 600)
            }
        }
    }
    private val spinner = ProgressBar(context).apply { isFocusable = false }
    private val stateTitle = activity.cinemaText(size = 23f)
    private val stateHint = activity.cinemaText(
        activity.getString(R.string.tv_cinema_library_empty_hint), 14f, CinemaStyle.Muted,
    ).apply { gravity = Gravity.CENTER; maxLines = 2 }
    private val browse = activity.cinemaButton(activity.getString(R.string.tv_cinema_sources), accent = true, onClick = onBrowse)
    private val directories = activity.cinemaButton(activity.getString(R.string.medialibrary_directories)) {
        activity.startActivity(Intent(activity, SecondaryActivity::class.java)
            .putExtra(SecondaryActivity.KEY_FRAGMENT, SecondaryActivity.STORAGE_BROWSER))
    }
    private val retry = activity.cinemaButton(activity.getString(R.string.retry)) { grid.retryPaging() }
    private val permission = activity.cinemaButton(activity.getString(R.string.permission_ask_again)) {
        when {
            Build.VERSION.SDK_INT < 33 || !Permissions.canReadStorage(activity) -> activity.askStoragePermission(false, null)
            this.provider.isAudioPermDependant -> ActivityCompat.requestPermissions(
                activity, arrayOf(Manifest.permission.READ_MEDIA_AUDIO), Permissions.FINE_STORAGE_PERMISSION_REQUEST_CODE,
            )
            this.provider.isVideoPermDependant -> ActivityCompat.requestPermissions(
                activity, arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_IMAGES),
                Permissions.FINE_STORAGE_PERMISSION_REQUEST_CODE,
            )
        }
    }
    private val empty = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        allowCinemaFocusOverflow()
        setPadding(context.dp(20), context.dp(14), context.dp(20), context.dp(16))
        styleInfusePanel(18f)
        addView(stateTitle)
        addView(stateHint, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = context.dp(6) })
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER
            allowCinemaFocusOverflow(8)
            for (button in listOf(browse, directories, permission, retry)) {
                button.styleInfuseControl()
                addView(button, LinearLayout.LayoutParams(WRAP_CONTENT, context.dp(38)).apply { marginStart = context.dp(6) })
            }
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = context.dp(4) })
    }

    private val posterProjection = Mutex()

    init {
        addView(grid, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        addView(spinner, LayoutParams(context.dp(30), context.dp(30), Gravity.CENTER))
        addView(empty, LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER))
        renderState()
        activity.lifecycle.addObserver(this)
        Medialibrary.getState().observe(activity) { scanning = it; renderState() }
        startPaging(this.provider)
        if (posters != null) posterUpdates = activity.lifecycleScope.launch {
            activity.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                posters.metadataVersionFlow.collectLatest {
                    if (mediaInputs.isEmpty()) return@collectLatest
                    grid.awaitStableArtworkLayout()
                    submitPosterTiles(refreshExisting = true)
                }
            }
        }
        if (showcase != null) activity.lifecycleScope.launch {
            showcase.collect { catalog ->
                demos = demoList(catalog).associateBy { it.id }
                demoCards = demos.values.mapIndexed { index, media ->
                    CinemaGridItem(media.shelfCard(catalog, 0f, showBadge = wide), index)
                }
                renderState()
            }
        }
        activity.lifecycleScope.launch {
            shellModel.invalidateMediaListEntry.collect {
                if (it == this@CatalogPaneView.entry) {
                    this@CatalogPaneView.provider.refresh()
                    shellModel.invalidationDone()
                }
            }
        }
        activity.lifecycleScope.launch {
            shellModel.currentDisplaySettingsChange.collect {
                if (it?.entry == this@CatalogPaneView.entry) {
                    inCards = this@CatalogPaneView.entry.displayInCard(activity)
                    sizeGrid(width)
                    this@CatalogPaneView.provider.refresh()
                }
            }
        }
    }

    private fun startPaging(provider: MedialibraryProvider<out MediaLibraryItem>) {
        pagingJob?.cancel()
        pagingJob = activity.lifecycleScope.launch { collectCatalog(provider) }
    }

    private suspend fun <T : MediaLibraryItem> collectCatalog(provider: MedialibraryProvider<T>) {
        grid.collectPaging(
            provider.pager, memory, CatalogDiff<T>(), { it.catalogCard(activity, wide) },
            onLoadState = { loading = it.refresh; renderState() },
            onSnapshot = { snapshot ->
                items = snapshot.items.associateBy { it.homeMediaKey() }
                mediaInputs = if (posters == null) emptyMap() else items.mapNotNull { (key, item) ->
                    item.posterInput()?.let { key to it }
                }.toMap()
            },
            submitItems = { tiles ->
                baseTiles = tiles
                submitPosterTiles(refreshExisting = false)
                renderState()
            },
        )
    }

    private suspend fun submitPosterTiles(refreshExisting: Boolean) = posterProjection.withLock {
        val source = baseTiles
        val inputs = mediaInputs
        val next = if (posters == null) source else withContext(Dispatchers.Default) {
            posterTileMetadata.project(source, inputs, refreshExisting, posters::cardMetadata)
        }
        if (source !== baseTiles) return@withLock
        if (next != displayedTiles || showingDemo) {
            displayedTiles = next
            grid.update(next, memory)
        }
    }

    override fun onResume(owner: LifecycleOwner) {
        videoModel?.let { videos ->
            val key = settings.getString(KEY_GROUP_VIDEOS, videos.groupingType.settingsKey)
            VideoGroupingType.entries.firstOrNull { it.settingsKey == key }?.let(::changeGrouping)
        }
        refreshPermissions()
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (hasWindowFocus && isShown) refreshPermissions()
    }

    private fun needsPermission() = !Permissions.canReadStorage(activity) || provider.checkPermissions()

    private fun refreshPermissions() {
        val permission = needsPermission()
        if (permission != missingPermission) {
            missingPermission = permission
            provider.refresh()
            renderState()
        }
    }

    override fun focusEntry() = when {
        grid.visibility == VISIBLE -> memory.enter()
        empty.visibility == VISIBLE -> browse.requestCinemaNativeFocus()
        else -> false
    }

    override fun release() {
        posterUpdates?.cancel()
        pagingJob?.cancel()
        grid.release()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (empty.hasFocus()) {
            val direction = event.keyCode.cinemaDirection()
            if (direction == TvEdgeDirection.Up || direction == TvEdgeDirection.Down) {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    val transferred = if (direction == TvEdgeDirection.Up) onUp() else grid.onBottom()
                    if (!transferred) findFocus()?.let { TvEdgeBump.play(it, direction) }
                }
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    fun showSort(origin: View) = showSettings(origin, sortOnly = true)

    fun showSettings(origin: View, sortOnly: Boolean = false) {
        val currentProvider = provider
        val playbackType = entry.defaultPlaybackActionMediaType
        val actions = playbackType.getDefaultPlaybackActions(settings)
        val toggles = buildList {
            add(DisplaySettings.Toggle(R.string.display_in_grid, inCards) {
                inCards = it
                entry.saveDisplayInCard(activity, it)
                sizeGrid(width)
            })
            add(DisplaySettings.Toggle(R.string.show_only_favs, currentProvider.onlyFavorites) {
                currentProvider.showOnlyFavs(it)
                currentProvider.refresh()
            })
            if (currentProvider is ArtistsProvider) add(
                DisplaySettings.Toggle(R.string.artists_show_all_title, currentProvider.showAll) {
                    settings.putSingle(KEY_ARTISTS_SHOW_ALL, it)
                    currentProvider.showAll = it
                    currentProvider.refresh()
                },
            )
        }
        lateinit var dialog: android.app.Dialog
        val choices = buildList {
            add(DisplaySettings.Choice(R.string.default_playback_action, actions.map { it.title }, actions.indexOfFirst { it.selected }) {
                playbackType.saveCurrentPlaybackAction(settings, actions[it])
            })
            videoModel?.let { videos ->
                add(DisplaySettings.Choice(
                    R.string.video_min_group_length_title,
                    listOf(R.string.video_min_group_length_disable, R.string.video_min_group_length_folder, R.string.video_min_group_length_name),
                    videos.groupingType.ordinal,
                ) {
                    val grouping = VideoGroupingType.entries[it]
                    settings.putSingle(KEY_GROUP_VIDEOS, grouping.settingsKey)
                    changeGrouping(grouping)
                    dialog.dismiss()
                })
            }
        }
        dialog = DisplaySettings.show(
            activity, origin, Sorts.filter(currentProvider::canSortBy), currentProvider.sort, currentProvider.desc,
            toggles = if (sortOnly) emptyList() else toggles,
            title = if (sortOnly) R.string.sortby else R.string.display_settings,
            choices = if (sortOnly) emptyList() else choices,
        ) { sort, descending ->
            currentProvider.sort = sort
            currentProvider.desc = descending
            currentProvider.saveSort()
            currentProvider.refresh()
        }
    }

    private fun changeGrouping(grouping: VideoGroupingType) {
        val videos = videoModel ?: return
        if (provider === videos.provider && grouping == videos.groupingType) return
        videos.changeGroupingType(grouping)
        provider = videos.provider
        entry = grouping.catalogEntry()
        items = emptyMap()
        mediaInputs = emptyMap()
        baseTiles = emptyList()
        displayedTiles = emptyList()
        loading = LoadState.Loading
        grid.update(emptyList(), memory)
        renderState()
        startPaging(provider)
    }

    fun scrollToTop() = memory.scrollToTop()
    fun manageLibrary() = directories.performClick()

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        sizeGrid(w)
    }

    private fun sizeGrid(w: Int) {
        if (w <= 0) return
        val inset = context.dp(CinemaCatalogInsetDp)
        val spacing = context.dp(13)
        val available = (w - inset * 2).coerceAtLeast(1)
        val columns = if (inCards) (available / context.dp(if (wide) 180 else 132)).coerceAtLeast(1) else 1
        val cell = ((available - spacing * (columns - 1)) / columns).coerceAtLeast(1)
        val art = if (!inCards) context.dp(42) else if (wide) (cell * 9f / 16).toInt() else cell
        val verticalGap = if (inCards) context.dp(CinemaShelfContentGap) else context.dp(11)
        grid.configure(columns, cell, spacing, verticalGap, inset, context.dp(CinemaCatalogTopInsetDp))
        grid.sizeCells(cell, art, art + context.dp(12), !inCards, false)
    }

    private fun renderState() {
        val working = loading is LoadState.Loading || (scanning && loading !is LoadState.Error && !provider.onlyFavorites)
        val demo = items.isEmpty() && demoCards.isNotEmpty() && !scanning &&
            loading is LoadState.NotLoading && !provider.onlyFavorites
        if (demo) {
            grid.update(demoCards, memory)
        } else if (showingDemo && items.isEmpty()) grid.update(emptyList(), memory)
        showingDemo = demo
        val hasItems = items.isNotEmpty() || demo
        val showSpinner = !hasItems && working && !missingPermission
        val showEmpty = !hasItems && !showSpinner
        if ((!hasItems && grid.hasFocus()) || (!showEmpty && empty.hasFocus())) onUp()
        grid.visibility = if (hasItems) VISIBLE else INVISIBLE
        spinner.visibility = if (showSpinner) VISIBLE else GONE
        empty.visibility = if (showEmpty) VISIBLE else GONE
        retry.visibility = if (!missingPermission && loading is LoadState.Error) VISIBLE else GONE
        permission.visibility = if (missingPermission) VISIBLE else GONE
        directories.visibility = if (missingPermission) GONE else VISIBLE
        stateHint.text = activity.getString(when {
            !missingPermission -> R.string.tv_cinema_library_empty_hint
            !Permissions.canReadStorage(activity) -> R.string.permission_expanation_allow
            provider.isVideoPermDependant -> R.string.permission_video
            else -> R.string.permission_audio
        })
        stateTitle.text = activity.getString(when {
            missingPermission -> R.string.permission_not_granted
            loading is LoadState.Error -> R.string.tv_catalog_load_error
            provider.onlyFavorites -> R.string.favorites
            else -> R.string.tv_cinema_library_empty
        })
    }

    private class CatalogDiff<T : MediaLibraryItem> : DiffUtil.ItemCallback<T>() {
        override fun areItemsTheSame(oldItem: T, newItem: T) = oldItem.homeMediaKey() == newItem.homeMediaKey()
        override fun areContentsTheSame(oldItem: T, newItem: T) = oldItem === newItem
    }

    private companion object {
        val Sorts = listOf(
            Medialibrary.SORT_ALPHA, Medialibrary.SORT_FILENAME, Medialibrary.SORT_ARTIST,
            Medialibrary.SORT_ALBUM, Medialibrary.SORT_DURATION, Medialibrary.SORT_RELEASEDATE,
            Medialibrary.SORT_LASTMODIFICATIONDATE, Medialibrary.SORT_FILESIZE,
            Medialibrary.NbMedia, Medialibrary.SORT_INSERTIONDATE,
        )
    }
}
