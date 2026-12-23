/*
 * ************************************************************************
 *  BrowserList.kt
 * *************************************************************************
 * Copyright © 2026 VLC authors and VideoLAN
 * Author: Nicolas POMEPUY
 * This program is free software; you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston MA 02110-1301, USA.
 * **************************************************************************
 *
 *
 */

package org.videolan.television.ui.compose.composable.lists

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.res.stringResource
import org.videolan.television.ui.compose.composable.components.CinemaAction
import org.videolan.television.ui.compose.composable.components.ItemOptions
import org.videolan.television.ui.compose.composable.components.openCinemaDetails
import android.app.Application
import android.util.Log
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.videolan.medialibrary.interfaces.Medialibrary
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.medialibrary.media.Storage
import org.videolan.medialibrary.stubs.StubMediaWrapper
import org.videolan.television.R
import org.videolan.television.ui.TvUtil
import org.videolan.television.ui.CONFIRM_DELETE_DIALOG_RESULT_BROWSER
import org.videolan.television.ui.compose.composable.components.CtxClickListenerEffect
import org.videolan.television.ui.compose.composable.components.LocalCtxMenuContext
import org.videolan.television.ui.compose.composable.components.InvalidationComposable
import org.videolan.television.ui.compose.composable.components.MediaListSidePanel
import org.videolan.television.ui.compose.composable.components.MediaListSidePanelContent
import org.videolan.television.ui.compose.composable.components.MediaListSidePanelListenerKey
import org.videolan.television.ui.compose.composable.components.VlcEmptyViewLoader
import org.videolan.television.ui.compose.composable.components.CinemaCatalogSkeleton
import org.videolan.television.ui.compose.theme.VlcTVTheme
import org.videolan.television.viewmodel.FileBrowserViewModel
import org.videolan.television.viewmodel.CtxMenuContext
import org.videolan.television.viewmodel.MainActivityViewModel
import org.videolan.television.viewmodel.SnackbarContent
import org.videolan.tools.Settings
import org.videolan.vlc.BuildConfig
import org.videolan.vlc.gui.dialogs.CONFIRM_DELETE_DIALOG_RESULT_BAN_FOLDER
import org.videolan.vlc.gui.dialogs.ConfirmDeleteDialog
import org.videolan.vlc.gui.dialogs.RenameDialog
import org.videolan.vlc.gui.dialogs.SavePlaylistDialog
import org.videolan.vlc.gui.helpers.DefaultPlaybackAction
import org.videolan.vlc.gui.helpers.DefaultPlaybackActionMediaType
import org.videolan.vlc.gui.helpers.UiTools.addToPlaylist
import org.videolan.vlc.gui.view.EmptyLoadingState
import org.videolan.vlc.media.MediaUtils
import org.videolan.vlc.media.PlaylistManager
import org.videolan.vlc.repository.BrowserFavRepository
import org.videolan.vlc.util.ContextOption.CTX_ADD_TO_PLAYLIST
import org.videolan.vlc.util.ContextOption.CTX_APPEND
import org.videolan.vlc.util.ContextOption.CTX_BAN_FOLDER
import org.videolan.vlc.util.ContextOption.CTX_DELETE
import org.videolan.vlc.util.ContextOption.CTX_DOWNLOAD_SUBTITLES
import org.videolan.vlc.util.ContextOption.CTX_FAV_ADD
import org.videolan.vlc.util.ContextOption.CTX_FAV_REMOVE
import org.videolan.vlc.util.ContextOption.CTX_MARK_AS_PLAYED
import org.videolan.vlc.util.ContextOption.CTX_MARK_AS_UNPLAYED
import org.videolan.vlc.util.ContextOption.CTX_PLAY
import org.videolan.vlc.util.ContextOption.CTX_PLAY_ALL
import org.videolan.vlc.util.ContextOption.CTX_PLAY_AS_AUDIO
import org.videolan.vlc.util.ContextOption.CTX_PLAY_FROM_START
import org.videolan.vlc.util.ContextOption.CTX_PLAY_NEXT
import org.videolan.vlc.util.ContextOption.CTX_PLAY_SHUFFLE
import org.videolan.vlc.util.MediaListEntry
import org.videolan.vlc.util.Permissions
import org.videolan.vlc.viewmodels.browser.BrowserModel
import org.videolan.vlc.viewmodels.browser.TYPE_FILE
import java.util.LinkedList

@Composable
fun BrowserList(
    modifier: Modifier = Modifier,
    mainActivityViewModel: MainActivityViewModel? = null,
    fileBrowserViewModel: FileBrowserViewModel? = null,
    breadcrumbFocus: FocusRequester? = null,
    onParent: () -> Unit = {},
) {
    val fileVM = fileBrowserViewModel ?: if (LocalInspectionMode.current) viewModel() else hiltViewModel()
    val root by fileVM.currentPathEntry.collectAsStateWithLifecycle()
    if (root == null) return
    CompositionLocalProvider(LocalCtxMenuContext provides CtxMenuContext(isRoot = (root as? MediaWrapper)?.uri.toString().isEmpty())) {
        BrowserListContent(modifier, mainActivityViewModel, fileVM, breadcrumbFocus, onParent)
    }
}

@Composable
private fun BrowserListContent(
    modifier: Modifier, mainActivityViewModel: MainActivityViewModel?, fileVM: FileBrowserViewModel,
    breadcrumbFocus: FocusRequester?, onParent: () -> Unit,
) {
    val mainVM = mainActivityViewModel ?: if (LocalInspectionMode.current) viewModel() else hiltViewModel()

    val context = LocalContext.current
    val root = fileVM.currentPathEntry.collectAsStateWithLifecycle()
    var isFavorite by remember(root.value) { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()

    val browserFavRepository = BrowserFavRepository.getInstance(context)
    LaunchedEffect(root.value) {
        isFavorite = (root.value as? MediaWrapper)?.let { browserFavRepository.browserFavExists(it.uri) } == true
    }

    InvalidationComposable(root.value) {
        val entry = MediaListEntry.BROWSER
        val path = when (root.value) {
            is Storage -> (root.value as Storage).uri.toString()
            is MediaWrapper if (root.value as MediaWrapper).type == MediaWrapper.TYPE_DIR -> (root.value as MediaWrapper).uri.toString()
            else -> throw IllegalStateException("Invalid browsing item")
        }
        val browserExtras = MutableCreationExtras().apply {
            set(APPLICATION_KEY, context.applicationContext as Application)
            set(BrowserModel.TYPE_KEY, TYPE_FILE)
            set(BrowserModel.URL_KEY, path)
            set(BrowserModel.SHOW_DUMMY_KEY, false)
        }
        val browserModel: BrowserModel = viewModel(
            factory = BrowserModel.Factory,
            extras = browserExtras,
            key = path
        )
        val invalidatedEntry by mainVM.invalidateMediaListEntry.collectAsStateWithLifecycle()
        LaunchedEffect(invalidatedEntry, browserModel) {
            if (invalidatedEntry == entry) {
                browserModel.refresh()
                mainVM.invalidationDone()
            }
        }
        browserModel.dataset.convertToFlow()
        val items by browserModel.dataset.datasetFlow.collectAsStateWithLifecycle()
        val loading by browserModel.loading.observeAsState(false)
        val isWorking by Medialibrary.getState().observeAsState(false)
        val descriptionUpdates by browserModel.provider.descriptionUpdate.observeAsState()

        val emptyState =
            if (loading || (items.isEmpty() && isWorking))
                EmptyLoadingState.LOADING
            else if (items.isEmpty() && path.startsWith("file:") && !Permissions.canReadStorage(context))
                EmptyLoadingState.MISSING_PERMISSION
            else if (items.isEmpty())
                EmptyLoadingState.EMPTY
            else
                EmptyLoadingState.NONE
        val activity = LocalActivity.current
        val settings = Settings.getInstance(activity!!)
        val onClick: (MediaLibraryItem, Int, String) -> Unit = { item, position, lastFocusedKey ->
            if (item is MediaWrapper && item.type != MediaWrapper.TYPE_DIR) {
                when (DefaultPlaybackActionMediaType.FILE.getCurrentPlaybackAction(settings)) {
                    DefaultPlaybackAction.PLAY -> TvUtil.openMedia(activity as FragmentActivity, item)
                    DefaultPlaybackAction.PLAY_ALL -> MediaUtils.openList(activity, browserModel.dataset.value.mapNotNull { it as? MediaWrapper }, position, false)
                    DefaultPlaybackAction.ADD_TO_QUEUE -> MediaUtils.appendMedia(activity, listOf(*item.tracks), showSnackbar = {
                        mainVM.showSnackbar(SnackbarContent(it))
                    })
                    DefaultPlaybackAction.INSERT_NEXT -> MediaUtils.insertNext(activity, listOf(*item.tracks).toTypedArray(), showSnackbar = {
                        mainVM.showSnackbar(SnackbarContent(it))
                    })
                }
            } else
                fileVM.setCurrentPathEntry(item, lastFocusedKey)
        }

        CtxClickListenerEffect(mainVM, entry) { item, _, ctxMenuItem ->
            if (BuildConfig.DEBUG) Log.d("CtxClickListener", "Ctx clicked: ${ctxMenuItem.id} for $item in list $entry")
            val showSnackbar: (String) -> Unit = {
                mainVM.showSnackbar(SnackbarContent(it))
            }
            when(ctxMenuItem.id) {
                CTX_PLAY -> MediaUtils.openMedia(activity, (item as MediaWrapper))
                CTX_PLAY_FROM_START -> {
                    (item as MediaWrapper).addFlags(MediaWrapper.MEDIA_FROM_START)
                    MediaUtils.openMedia(activity, item)
                }
                CTX_PLAY_ALL -> coroutineScope.launch {
                    var positionInPlaylist = 0
                    val mediaLocations = LinkedList<MediaWrapper>()
//                    scheduler.scheduleAction(MSG_SHOW_ENQUEUING, 1000L)
                    withContext(Dispatchers.IO) {
                        val files = if (browserModel.url?.startsWith("file") == true) browserModel.provider.browseUrl(browserModel.url!!) else browserModel.dataset.getList()
                        for (file in files.filterIsInstance<MediaWrapper>())
                            if (file.type == MediaWrapper.TYPE_VIDEO || file.type == MediaWrapper.TYPE_AUDIO) {
                                mediaLocations.add(browserModel.getMediaWithMeta(activity, file))
                                if (file.equals(item))
                                    positionInPlaylist = mediaLocations.size - 1
                            }
                    }
//                    scheduler.startAction(MSG_HIDE_ENQUEUING)
                    activity.let { MediaUtils.openList(it, mediaLocations, positionInPlaylist, shuffle = PlaylistManager.shuffling.value) }
                }
                CTX_PLAY_SHUFFLE -> TvUtil.playShuffled(activity, item)
                CTX_PLAY_AS_AUDIO -> coroutineScope.launch(Dispatchers.IO) {
                    item.tracks?.let { trackArray ->
                        MediaUtils.openList(activity, trackArray.map {
                            it.addFlags(MediaWrapper.MEDIA_FORCE_AUDIO)
                            it
                        }.toList(), 0)
                    }
                }
                CTX_DOWNLOAD_SUBTITLES -> MediaUtils.getSubs((activity as FragmentActivity), (item as MediaWrapper))
                CTX_APPEND -> MediaUtils.appendMedia(activity, item.tracks, showSnackbar)
                CTX_PLAY_NEXT -> MediaUtils.insertNext(activity, item.tracks, showSnackbar)
                CTX_ADD_TO_PLAYLIST -> (activity as FragmentActivity).addToPlaylist(item.tracks, SavePlaylistDialog.KEY_NEW_TRACKS)
                CTX_DELETE -> {
                    ConfirmDeleteDialog.newInstance(arrayListOf(item), resultType = CONFIRM_DELETE_DIALOG_RESULT_BROWSER)
                        .show((activity as FragmentActivity).supportFragmentManager, ConfirmDeleteDialog::class.simpleName)
                }
                CTX_FAV_ADD, CTX_FAV_REMOVE -> coroutineScope.launch(Dispatchers.IO) {
                    item.isFavorite = ctxMenuItem.id == CTX_FAV_ADD
                    browserModel.refresh()
                }
                CTX_BAN_FOLDER -> {
                    val dialog = ConfirmDeleteDialog.newInstance(
                        medias = arrayListOf(item),
                        title = activity.resources.getString(R.string.group_ban_folder),
                        description = activity.resources.getString(R.string.ban_folder_explanation, activity.resources.getString(R.string.medialibrary_directories)),
                        buttonText = activity.resources.getString(R.string.ban_folder),
                        resultType = CONFIRM_DELETE_DIALOG_RESULT_BAN_FOLDER
                    )
                    dialog.show((activity as FragmentActivity).supportFragmentManager, RenameDialog::class.simpleName)
                }
                CTX_MARK_AS_PLAYED -> coroutineScope.launch(Dispatchers.IO) {
                    (item as? MediaWrapper)?.let { mw ->
                        mw.playCount = mw.seen + 1L
                        mw.seen += 1L
                        browserModel.refresh()
                    }
                }
                CTX_MARK_AS_UNPLAYED -> coroutineScope.launch(Dispatchers.IO) {
                    (item as? MediaWrapper)?.let { mw ->
                        mw.playCount = 0L
                        mw.seen = 0L
                        browserModel.refresh()
                    }
                }
                else -> {}

            }
        }
        val displaySettingsChange by mainVM.currentDisplaySettingsChange.collectAsStateWithLifecycle()
        val ctxMenuContext = LocalCtxMenuContext.current.copy(browserProvider = browserModel.provider)
        InvalidationComposable(displaySettingsChange) { invalidate ->
            CompositionLocalProvider(LocalCtxMenuContext provides ctxMenuContext) {
                BrowserListContent(
                    modifier = modifier,
                    items = items,
                    emptyState = emptyState,
                    inCard = entry.displayInCard(context),
                    isFavorite = isFavorite,
                    entry = entry,
                    descriptionUpdates = descriptionUpdates,
                    fileBrowserViewModel = fileVM,
                    mainActivityViewModel = mainVM,
                    currentPath = path,
                    breadcrumbFocus = breadcrumbFocus,
                    onParent = onParent,
                    onRefresh = { browserModel.refresh() },
                    onClick = onClick,
                    onSidePanelAction = { first, second ->
                        when (first) {
                            MediaListSidePanelListenerKey.DISPLAY_MODE -> {
                                val inCard = second as Boolean
                                Settings.getInstance(context).edit { putBoolean(entry.inCardsKey, inCard) }
                                invalidate()
                            }

                            MediaListSidePanelListenerKey.RESUME_PLAYBACK -> Log.w("VLC/BrowserList", "Cannot resume playback for file browser")

                            MediaListSidePanelListenerKey.CHANGE_FAVORITE -> {
                                (root.value as? MediaWrapper)?.let {
                                    coroutineScope.launch {
                                        if (second as Boolean)
                                            browserFavRepository.addLocalFavItem(it.uri, it.title, it.artworkURL)
                                        else
                                            browserFavRepository.deleteBrowserFav(it.uri)
                                        isFavorite = second
                                    }
                                }
                            }

                            MediaListSidePanelListenerKey.DISPLAY_SETTINGS -> {
                                entry.sorts = arrayListOf(Medialibrary.SORT_ALPHA, Medialibrary.SORT_FILENAME)
                                entry.currentSort = browserModel.provider.sort
                                entry.currentSortDesc = browserModel.provider.desc
                                mainVM.openDisplaySettings(second as MediaListEntry)
                            }
                        }
                    }
                )
            }
        }
    }
}

@Composable
internal fun BrowserListContent(
    modifier: Modifier = Modifier,
    items: List<MediaLibraryItem>,
    emptyState: EmptyLoadingState,
    inCard: Boolean,
    isFavorite: Boolean,
    entry: MediaListEntry,
    descriptionUpdates: Pair<Int, String>?,
    fileBrowserViewModel: FileBrowserViewModel? = null,
    mainActivityViewModel: MainActivityViewModel? = null,
    currentPath: String,
    breadcrumbFocus: FocusRequester? = null,
    onParent: () -> Unit = {},
    onRefresh: () -> Unit = {},
    onClick: (MediaLibraryItem, Int, String) -> Unit,
    onSidePanelAction: (MediaListSidePanelListenerKey, Any) -> Unit
) {
    val initialKey by fileBrowserViewModel?.focusToRestore?.collectAsStateWithLifecycle()
        ?: remember { mutableStateOf("") }
    val context = LocalContext.current
    val side = remember { FocusRequester() }
    val parent = remember { FocusRequester() }
    val refresh = remember { FocusRequester() }
    var menu by remember(currentPath) { mutableStateOf<CinemaGridItem?>(null) }
    var inGrid by rememberSaveable(inCard) { mutableStateOf(inCard) }
    val toBreadcrumb = { breadcrumbFocus?.tryCinemaFocus() == true }

    key(currentPath) {
        val selection = rememberCinemaVerticalSelection()
        var initialFocusRequested by remember { mutableStateOf(false) }
        var refreshingEmptyFolder by remember { mutableStateOf(false) }
        val enter = {
            when (emptyState) {
                EmptyLoadingState.NONE -> selection.enter()
                EmptyLoadingState.EMPTY -> parent.tryCinemaFocus()
                else -> false
            }
        }
        CinemaCatalogEntryEffect(enter)
        if (!LocalInspectionMode.current) LaunchedEffect(emptyState, initialKey) {
            if (refreshingEmptyFolder && emptyState == EmptyLoadingState.NONE) {
                refreshingEmptyFolder = false
                withFrameNanos { }
                selection.enter()
            }
            if (!initialFocusRequested && emptyState != EmptyLoadingState.LOADING) {
                if (selection.memory.key == null && initialKey.isNotEmpty()) selection.select(initialKey, 0)
                withFrameNanos { }
                initialFocusRequested = enter()
            }
        }

        Box(modifier.fillMaxSize()) {
            val displayedState = if (refreshingEmptyFolder && emptyState == EmptyLoadingState.LOADING) {
                EmptyLoadingState.EMPTY
            } else emptyState
            when (displayedState) {
                EmptyLoadingState.EMPTY -> Column(
                    Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(stringResource(R.string.tv_browser_empty_folder), style = MaterialTheme.typography.titleLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CinemaAction(
                            R.string.tv_browser_parent_folder, null,
                            Modifier.focusRequester(parent).onShelfDpad(Key.DirectionUp, toBreadcrumb), onClick = onParent,
                        )
                        CinemaAction(
                            R.string.refresh, null,
                            Modifier.focusRequester(refresh).onShelfDpad(Key.DirectionUp, toBreadcrumb), onClick = {
                                refreshingEmptyFolder = true
                                onRefresh()
                            },
                        )
                    }
                }
                EmptyLoadingState.NONE -> {
                    val cells = remember(items, descriptionUpdates, context) {
                        items.mapIndexed { index, item ->
                            val media = item as? MediaWrapper
                            val itemKey = media?.uri?.toString() ?: (item as? Storage)?.uri?.toString() ?: item.id.toString()
                            val description = descriptionUpdates?.takeIf { it.first == index }?.second ?: item.description
                            val card = if (media?.type == MediaWrapper.TYPE_DIR || item is Storage) {
                                CinemaSource(item, SourceKind.Favorite, description).shelfCard(0.dp, "").copy(key = itemKey)
                            } else {
                                item.catalogCard(context, media?.type == MediaWrapper.TYPE_VIDEO, itemKey)
                                    .copy(detail = description.takeUnless { it.isNullOrBlank() } ?: item.shelfAudioDescription(context))
                            }
                            CinemaGridItem(card, index)
                        }.distinctBy { it.card.key }
                    }
                    val byKey = remember(cells) { cells.associateBy { it.card.key } }
                    val showTabs by mainActivityViewModel?.showTabs?.collectAsStateWithLifecycle()
                        ?: remember { mutableStateOf(false) }
                    LeanbackVerticalGrid(
                        cells, selection, Modifier.fillMaxSize().padding(end = if (showTabs) 0.dp else 42.dp),
                        listMode = !inGrid, minimumCardWidth = 210.dp, aspectRatio = 16f / 9f,
                        up = toBreadcrumb, right = { !showTabs && side.tryCinemaFocus() },
                        onOptions = { menu = it; true },
                        onDetails = { cell, released ->
                            items.getOrNull(byKey[cell.card.key]?.sourceIndex ?: -1)
                                ?.let { openCinemaDetails(context, it, released) } == true
                        },
                        loadArtwork = { card ->
                            items.getOrNull(byKey[card.key]?.sourceIndex ?: -1)?.catalogArtwork(card.wideArtwork)
                        },
                    ) { cell ->
                        items.getOrNull(cell.sourceIndex)?.let { onClick(it, cell.sourceIndex, cell.card.key) }
                    }
                    MediaListSidePanel(
                        content = MediaListSidePanelContent(
                            show = !showTabs, showScrollToTop = true, showResumePlayback = false,
                            isFavorite = isFavorite, entry = entry, onScrollToTop = selection::scrollToTop,
                        ),
                        entryFocus = side, onFocusExit = selection::enter,
                    ) { first, second ->
                        if (first == MediaListSidePanelListenerKey.DISPLAY_MODE) inGrid = second as Boolean
                        onSidePanelAction(first, second)
                    }
                    menu?.let { cell ->
                        byKey[cell.card.key]?.let { current ->
                            items.getOrNull(current.sourceIndex)?.let {
                                ItemOptions(it, current.sourceIndex, entry, onDismiss = { menu = null })
                            }
                        }
                    }
                }
                else -> VlcEmptyViewLoader(emptyState, loadingContent = {
                    Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        repeat(3) { CinemaCatalogSkeleton(wide = true, modifier = Modifier.weight(1f)) }
                    }
                }) {}
            }
        }
    }
}

@Preview(device = "id:tv_1080p", showBackground = true, backgroundColor = 0xFF090709)
@Composable
private fun BrowserListPreview() {
    val items = (1..10).map {
        StubMediaWrapper(
            it.toLong(), "file:///track$it.mp3", 0L, 0f, 300000L,
            MediaWrapper.TYPE_AUDIO,
            "Track $it", "track$it.mp3", 1L, 1L, "Sample Artist", "Genre",
            1L, "Sample Album", "Sample Artist", 0, 0, "", 0, 0, it, 1,
            0L, 0L, false, false, 2024, true, 0L
        )
    }

    VlcTVTheme {
        BrowserListContent(
            items = items,
            emptyState = EmptyLoadingState.NONE,
            inCard = false,
            isFavorite = false,
            entry = MediaListEntry.BROWSER,
            descriptionUpdates = null,
            fileBrowserViewModel = null,
            mainActivityViewModel = null,
            currentPath = "/",
            onClick = { _, _, _ -> },
            onSidePanelAction = { _, _ -> }
        )
    }
}

@Preview(device = "id:tv_1080p", showBackground = true, backgroundColor = 0xFF090709)
@Composable
private fun BrowserListCardPreview() {
    val items = (1..10).map {
        StubMediaWrapper(
            it.toLong(), "file:///track$it.mp3", 0L, 0f, 300000L,
            MediaWrapper.TYPE_AUDIO,
            "Track $it", "track$it.mp3", 1L, 1L, "Sample Artist", "Genre",
            1L, "Sample Album", "Sample Artist", 0, 0, "", 0, 0, it, 1,
            0L, 0L, false, false, 2024, true, 0L
        )
    }

    VlcTVTheme {
        BrowserListContent(
            items = items,
            emptyState = EmptyLoadingState.NONE,
            inCard = true,
            isFavorite = false,
            entry = MediaListEntry.BROWSER,
            descriptionUpdates = null,
            fileBrowserViewModel = null,
            mainActivityViewModel = null,
            currentPath = "/",
            onClick = { _, _, _ -> },
            onSidePanelAction = { _, _ -> }
        )
    }
}
