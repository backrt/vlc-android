/*
 * ************************************************************************
 *  BrowseList.kt
 * *************************************************************************
 * Copyright © 2025 VLC authors and VideoLAN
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

import android.app.Application
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.runtime.remember
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewmodel.MutableCreationExtras
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.medialibrary.media.DummyItem
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.resources.HEADER_SERVER
import org.videolan.television.R
import org.videolan.television.showcase.showSelection
import org.videolan.television.showcase.LocalTvShowcaseCatalog
import org.videolan.television.showcase.ShowcaseDevice
import org.videolan.television.showcase.ShowcaseProtocol
import org.videolan.television.ui.MediaInfoActivity
import org.videolan.television.ui.TvUtil
import org.videolan.television.ui.compose.composable.components.CinemaAction
import org.videolan.television.ui.compose.composable.components.CinemaFilterTabs
import org.videolan.television.ui.compose.composable.components.CinemaTextTabs
import org.videolan.television.ui.compose.composable.components.CtxClickListenerEffect
import org.videolan.television.ui.compose.composable.components.LocalCtxMenuContext
import org.videolan.television.viewmodel.CtxMenuContext
import org.videolan.television.viewmodel.MainActivityViewModel
import org.videolan.television.viewmodel.SnackbarContent
import org.videolan.tools.NetworkMonitor
import org.videolan.vlc.gui.dialogs.SavePlaylistDialog
import org.videolan.vlc.gui.helpers.UiTools.addToPlaylist
import org.videolan.vlc.media.MediaUtils
import org.videolan.vlc.util.ContextOption.CTX_ADD_TO_PLAYLIST
import org.videolan.vlc.util.ContextOption.CTX_APPEND
import org.videolan.vlc.util.ContextOption.CTX_FAV_ADD
import org.videolan.vlc.util.ContextOption.CTX_FAV_REMOVE
import org.videolan.vlc.util.ContextOption.CTX_INFORMATION
import org.videolan.vlc.util.ContextOption.CTX_PLAY
import org.videolan.vlc.util.ContextOption.CTX_PLAY_NEXT
import org.videolan.vlc.util.ContextOption.CTX_PLAY_SHUFFLE
import org.videolan.vlc.util.MediaListEntry
import org.videolan.vlc.viewmodels.browser.BrowserFavoritesModel
import org.videolan.vlc.viewmodels.browser.BrowserModel
import org.videolan.vlc.viewmodels.browser.NetworkModel
import org.videolan.vlc.viewmodels.browser.TYPE_STORAGE

internal data class BrowseSources(
    val favorites: List<MediaLibraryItem>?,
    val storages: List<MediaLibraryItem>?,
    val networks: List<MediaLibraryItem>,
    val favoritesDescription: Pair<Int, String>?,
    val storagesDescription: Pair<Int, String>?,
)

@Composable
internal fun observeBrowseSources(): BrowseSources {
    val context = LocalContext.current
    val extras = remember(context) {
        MutableCreationExtras().apply {
            set(APPLICATION_KEY, context.applicationContext as Application)
        }
    }
    val favoritesModel: BrowserFavoritesModel = viewModel(
        factory = BrowserFavoritesModel.Factory,
        extras = extras
    )

    val browserExtras = remember(context) {
        MutableCreationExtras().apply {
            set(APPLICATION_KEY, context.applicationContext as Application)
            set(BrowserModel.TYPE_KEY, TYPE_STORAGE)
            set(BrowserModel.URL_KEY, null)
            set(BrowserModel.SHOW_DUMMY_KEY, false)
        }
    }
    val browserModel: BrowserModel = viewModel(
        factory = BrowserModel.Factory,
        extras = browserExtras
    )

    val networkExtras = remember(context) {
        MutableCreationExtras().apply {
            set(APPLICATION_KEY, context.applicationContext as Application)
            set(NetworkModel.URL_KEY, null)
            set(NetworkModel.MOCKED_KEY, null)
        }
    }
    val networkModel: NetworkModel = viewModel(
        factory = NetworkModel.Factory,
        extras = networkExtras
    )

    val favorites by favoritesModel.favorites.observeAsState()
    val storages by browserModel.dataset.observeAsState()
    val networkFlow = remember(networkModel) {
        networkModel.dataset.convertToFlow()
        networkModel.dataset.datasetFlow
    }
    val networks = networkFlow.collectAsStateWithLifecycle()
    // Servers that aren't discovered (FTP, SFTP, NFS...) can only be added manually
    val connection by NetworkMonitor.getInstance(context).connectionFlow.collectAsStateWithLifecycle()
    val addServerTitle = stringResource(R.string.server_add_title)
    val addServerItem = remember(addServerTitle) { DummyItem(HEADER_SERVER, addServerTitle, null) }
    val discovered = networks.value
    val hasLocalNetwork = connection.connected && !connection.mobile
    val networkItems = remember(discovered, hasLocalNetwork, addServerItem) {
        if (hasLocalNetwork) discovered + addServerItem else discovered
    }

    val favoritesDescription by favoritesModel.provider.descriptionUpdate.observeAsState()
    val storagesDescription by browserModel.provider.descriptionUpdate.observeAsState()
    return BrowseSources(favorites, storages, networkItems, favoritesDescription, storagesDescription)
}

private val SourceFilterLabels = listOf(
    R.string.tv_cinema_all_devices, R.string.tv_cinema_local_storage,
    R.string.network_browsing, R.string.favorites,
)

@Composable
fun BrowseList(
    onFocusExit: () -> Unit,
    onFocusEnter: () -> Unit,
    bottomInset: Dp = 28.dp,
    entryFocus: FocusRequester? = null,
    navFocus: FocusRequester? = null,
    mainActivityViewModel: MainActivityViewModel? = if (LocalInspectionMode.current) null else hiltViewModel(),
) {
    val activity = LocalActivity.current
    val coroutineScope = rememberCoroutineScope()
    val sourceData = observeBrowseSources()
    val sources = remember(sourceData) { sourceData.asCinemaSources() }
    var selected by rememberSaveable { mutableIntStateOf(0) }
    var selectedProtocol by rememberSaveable { mutableIntStateOf(ShowcaseProtocol.All.ordinal) }
    val labels = SourceFilterLabels
    val category = SourceKind.entries.getOrNull(selected - 1)
    val sections = remember(sources, category) {
        val byKind = sources.groupBy(CinemaSource::kind)
        val kinds = category?.let(::listOf) ?: SourceKind.entries
        kinds.mapNotNull { kind -> byKind[kind]?.let { kind to it } }
    }
    val addSourceTitle = stringResource(R.string.server_add_title)
    val addSource = remember(addSourceTitle) { DummyItem(HEADER_SERVER, addSourceTitle, null) }
    val host = activity as? FragmentActivity
    val catalog = LocalTvShowcaseCatalog.current
    val mockDevices = remember(sources, catalog) { showcaseFallbackDevices(sources, catalog.devices) }
    val localFilters = remember { FocusRequester() }
    val filters = entryFocus ?: localFilters

    CtxClickListenerEffect(mainActivityViewModel, MediaListEntry.BROWSER) { item, position, ctxMenuItem ->
        val showSnackbar: (String) -> Unit = {
            mainActivityViewModel?.showSnackbar(SnackbarContent(it))
        }
        when(ctxMenuItem.id) {
            CTX_PLAY -> MediaUtils.openMedia(activity, (item as MediaWrapper))
            CTX_PLAY_SHUFFLE -> TvUtil.playShuffled(activity!!, item)
            CTX_APPEND -> MediaUtils.appendMedia(activity!!, item.tracks, showSnackbar)
            CTX_PLAY_NEXT -> MediaUtils.insertNext(activity, item.tracks, showSnackbar)
            CTX_INFORMATION -> MediaInfoActivity.start(activity!!, item.id, item.itemType)
            CTX_ADD_TO_PLAYLIST -> (activity as FragmentActivity).addToPlaylist(item.tracks, SavePlaylistDialog.KEY_NEW_TRACKS)
            CTX_FAV_ADD, CTX_FAV_REMOVE -> coroutineScope.launch { withContext(Dispatchers.IO) { item.isFavorite = ctxMenuItem.id == CTX_FAV_ADD } }
            else -> {}
        }
    }


    val browseFocus = Modifier.fillMaxSize().focusProperties {
        onExit = { onFocusExit() }
        onEnter = { onFocusEnter() }
    }.focusGroup()
    if (mockDevices.isNotEmpty()) {
        ShowcaseBrowse(
            sources, mockDevices, bottomInset, browseFocus, filters, navFocus,
            selected = selectedProtocol, onSelect = { selectedProtocol = it },
            onAdd = { host?.let { TvUtil.openMedia(it, addSource) } },
            onOpen = { item -> host?.let { TvUtil.openMedia(it, item) } },
        )
        return
    }

    val scroll = rememberScrollState()
    val laneFocus = rememberCinemaLaneFocus()
    val laneKeys = sections.map { it.first.name }
    laneFocus.trackOrder(laneKeys)
    fun enterSources() = laneKeys.firstOrNull()?.let { laneFocus.focusLane(it) } ?: true
    val exitToNav = if (navFocus != null) Modifier.onShelfDpad(Key.DirectionUp) {
        laneFocus.focusControl(navFocus)
    } else Modifier

    Column(
        browseFocus,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f)) {
                CinemaFilterTabs(labels, selected, modifier = exitToNav, entryFocus = filters,
                    onEnterContent = { enterSources() }) { selected = it }
            }
            CinemaAction(R.string.tv_cinema_add_source, Icons.Default.Add, exitToNav.onShelfDpad(Key.DirectionDown, ::enterSources)) {
                host?.let { TvUtil.openMedia(it, addSource) }
            }
        }
        if (sections.isEmpty()) {
            Text(
                stringResource(R.string.tv_cinema_no_sources), Modifier.padding(top = 22.dp),
                style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            CompositionLocalProvider(
                LocalCtxMenuContext provides CtxMenuContext(isRoot = true),
                LocalCinemaShelfFocusFallback provides filters,
            ) {
                Column(
                    Modifier.weight(1f).verticalScroll(scroll).padding(bottom = bottomInset),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for ((kind, devices) in sections) key(kind) {
                        Column {
                            if (category == null) {
                                Text(
                                    stringResource(labels[kind.ordinal + 1]),
                                    Modifier.padding(horizontal = 8.dp),
                                    style = MaterialTheme.typography.titleLarge,
                                )
                            }
                            CinemaSourceShelf(
                                devices, horizontalInset = 8.dp, contextMenu = true, verticalInset = 10.dp,
                                selection = laneFocus.rememberSelection(kind.name),
                                onMoveUp = { laneFocus.move(laneKeys, kind.name, -1) { laneFocus.focusControl(filters) } },
                                onMoveDown = { laneFocus.move(laneKeys, kind.name, 1) { true } },
                            ) { item ->
                                host?.let { TvUtil.openMedia(it, item) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShowcaseBrowse(
    sources: List<CinemaSource>,
    mock: List<ShowcaseDevice>,
    bottomInset: Dp,
    modifier: Modifier,
    filters: FocusRequester,
    navFocus: FocusRequester?,
    selected: Int,
    onSelect: (Int) -> Unit,
    onAdd: () -> Unit,
    onOpen: (MediaLibraryItem) -> Unit,
) {
    val catalog = LocalTvShowcaseCatalog.current
    val labels = catalog.labels ?: return
    val protocol = ShowcaseProtocol.entries[selected]
    val visibleMock = remember(mock, protocol) {
        if (protocol == ShowcaseProtocol.All) mock
        else mock.filter { it.protocol == protocol }
    }
    val visibleReal = remember(sources, protocol) {
        sources.distinctBy(CinemaSource::key).filter {
            protocol == ShowcaseProtocol.All || it.showcaseProtocol() == protocol
        }
    }
    val showDirectory = mock.any { it.protocol == ShowcaseProtocol.Smb } &&
        (protocol == ShowcaseProtocol.All || protocol == ShowcaseProtocol.Smb)

    val laneKeys = buildList {
        if (visibleMock.isNotEmpty() || visibleReal.isNotEmpty()) add("devices")
        if (showDirectory) add("directory")
    }
    val scroll = rememberScrollState()
    val laneFocus = rememberCinemaLaneFocus()
    laneFocus.trackOrder(laneKeys)
    fun enterSources() = laneKeys.firstOrNull()?.let { laneFocus.focusLane(it) } ?: true
    val exitToNav = if (navFocus != null) Modifier.onShelfDpad(Key.DirectionUp) {
        laneFocus.focusControl(navFocus)
    } else Modifier
    CompositionLocalProvider(LocalCinemaShelfFocusFallback provides filters) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) {
                    CinemaTextTabs(labels.protocols, selected, modifier = exitToNav, entryFocus = filters,
                        onEnterContent = { enterSources() }, onSelect = onSelect)
                }
                CinemaAction(R.string.tv_cinema_add_source, Icons.Default.Add,
                    exitToNav.onShelfDpad(Key.DirectionDown, ::enterSources), onClick = onAdd)
            }
            Column(
                Modifier.weight(1f).verticalScroll(scroll).padding(bottom = bottomInset),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (visibleMock.isNotEmpty() || visibleReal.isNotEmpty()) {
                    CompositionLocalProvider(LocalCtxMenuContext provides CtxMenuContext(isRoot = true)) {
                        BoxWithConstraints {
                            val cardWidth = ((maxWidth - 48.dp) / 3).coerceIn(200.dp, 282.dp)
                            val context = LocalContext.current
                            CinemaSourceShelf(
                                visibleReal, horizontalInset = 8.dp, contextMenu = true, cardWidth = cardWidth,
                                selection = laneFocus.rememberSelection("devices"),
                                onMoveUp = { laneFocus.focusControl(filters) },
                                onMoveDown = { laneFocus.move(laneKeys, "devices", 1) { true } },
                                leading = visibleMock.map { device ->
                                    SourceShelfAction(device.shelfCard(cardWidth)) {
                                        catalog.showSelection(context, device.title)
                                    }
                                },
                                onOpen = onOpen,
                            )
                        }
                    }
                }
                if (showDirectory) {
                    Column {
                        Text(labels.directory, Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.titleLarge)
                        val context = LocalContext.current
                        val films = remember(catalog) { catalog.directory.associateBy { it.id } }
                        val folders = remember(catalog) { catalog.folders.associateBy { it.id } }
                        val cards = remember(catalog, films, folders) {
                            folders.values.map { it.shelfCard(catalog, 194.dp) } +
                                films.values.map { it.shelfCard(catalog, 194.dp) }
                        }
                        LeanbackCinemaShelf(
                            cards, 8.dp, artworkHeight = 194.dp / (16f / 9f),
                            selection = laneFocus.rememberSelection("directory"),
                            onMoveUp = { laneFocus.move(laneKeys, "directory", -1) { laneFocus.focusControl(filters) } },
                            onMoveDown = { true },
                        ) { key ->
                            films[key]?.let { catalog.openMedia(context, it) }
                                ?: folders[key]?.let { catalog.showSelection(context, it.title) }
                        }
                    }
                }
                if (visibleMock.isEmpty() && visibleReal.isEmpty()) {
                    Text(stringResource(R.string.tv_cinema_no_sources), Modifier.padding(top = 22.dp),
                        style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
