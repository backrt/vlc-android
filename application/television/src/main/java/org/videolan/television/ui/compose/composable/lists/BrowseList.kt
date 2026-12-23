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

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateOf
import org.videolan.television.ui.compose.composable.components.cinemaRowEdge
import org.videolan.television.ui.compose.composable.components.ItemOptions
import org.videolan.television.ui.compose.composable.components.openCinemaDetails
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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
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
import org.videolan.television.showcase.ShowcaseProtocol
import org.videolan.television.ui.MediaInfoActivity
import org.videolan.television.ui.TvUtil
import org.videolan.television.ui.compose.composable.components.CinemaAction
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
    val host = activity as? FragmentActivity
    val catalog = LocalTvShowcaseCatalog.current
    val protocols = if (catalog.enabled) ShowcaseProtocol.entries
        else ShowcaseProtocol.entries.filterNot { it == ShowcaseProtocol.WebDav }
    var selected by rememberSaveable { mutableIntStateOf(ShowcaseProtocol.All.ordinal) }
    val protocol = ShowcaseProtocol.entries[selected].takeIf { it in protocols } ?: ShowcaseProtocol.All
    val context = LocalContext.current
    val mockDevices = remember(sources, catalog) { showcaseFallbackDevices(sources, catalog.devices) }
    val localFilters = remember { FocusRequester() }
    val filters = entryFocus ?: localFilters
    val addFocus = remember { FocusRequester() }
    val addServer = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        addFocus.tryCinemaFocus()
    }
    val endFocus = LocalCinemaShelfEndFocus.current
    val memories = remember { mutableMapOf<ShowcaseProtocol, CinemaShelvesMemory>() }
    for (filter in protocols) key(filter) {
        memories[filter] = rememberCinemaShelvesMemory()
    }
    val memory = memories.getValue(protocol)
    val allLabels = catalog.labels?.protocols ?: listOf(
        stringResource(R.string.tv_cinema_all_devices), "SMB",
        stringResource(R.string.tv_cinema_local_storage), "WebDAV", "UPnP",
    )
    val labels = protocols.map { allLabels[it.ordinal] }
    val visibleSources = remember(sources, protocol) {
        sources.filter { source ->
            protocol == ShowcaseProtocol.All || source.showcaseProtocol() == protocol ||
                (protocol == ShowcaseProtocol.Local && (source.item as? MediaWrapper)?.uri?.scheme in setOf("file", "content"))
        }
    }
    val visibleMock = mockDevices.filter { protocol == ShowcaseProtocol.All || it.protocol == protocol }
    val showDirectory = mockDevices.any { it.protocol == ShowcaseProtocol.Smb } &&
        (protocol == ShowcaseProtocol.All || protocol == ShowcaseProtocol.Smb)
    val discovered = stringResource(R.string.tv_cinema_device_discovered)
    val sectionTitles = listOf(
        stringResource(R.string.tv_cinema_local_storage),
        stringResource(R.string.network_browsing),
        stringResource(R.string.favorites),
    )
    var menu by remember { mutableStateOf<Pair<MediaLibraryItem, Int>?>(null) }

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
    val exitToNav = Modifier.onShelfDpad(Key.DirectionUp) { navFocus?.tryCinemaFocus() == true }
    CompositionLocalProvider(LocalCtxMenuContext provides CtxMenuContext(isRoot = true)) {
        BoxWithConstraints(browseFocus) {
            val cardWidth = ((maxWidth - 48.dp) / 3).coerceIn(200.dp, 282.dp)
            val shelves = buildList {
                for (kind in SourceKind.entries) {
                    val devices = visibleSources.filter { it.kind == kind }.associateBy { it.key }
                    val demo = visibleMock.filter {
                        if (kind == SourceKind.Storage) it.protocol == ShowcaseProtocol.Local
                        else kind == SourceKind.Network && it.protocol != ShowcaseProtocol.Local
                    }.associateBy { it.id }
                    val cards = demo.values.map { it.shelfCard(cardWidth) } +
                        devices.values.map { it.shelfCard(cardWidth, discovered) }
                    if (cards.isEmpty()) continue
                    add(CinemaNativeShelf(
                        key = kind.name, title = sectionTitles[kind.ordinal], cards = cards, artworkHeight = 0.dp,
                        onOptions = { key, index ->
                            devices[key]?.let { menu = it.item to (index - demo.size) } != null
                        },
                        onDetails = { key, released ->
                            devices[key]?.let { openCinemaDetails(context, it.item, released) } == true
                        },
                        onOpen = { key ->
                            devices[key]?.let { source -> host?.let { TvUtil.openMedia(it, source.item) } }
                            demo[key]?.let { catalog.showSelection(context, it.title) }
                        },
                    ))
                }
                if (showDirectory) {
                    val folders = catalog.folders.associateBy { it.id }
                    val films = catalog.directory.associateBy { it.id }
                    val cards = folders.values.map { it.shelfCard(catalog, 194.dp) } +
                        films.values.map { it.shelfCard(catalog, 194.dp) }
                    if (cards.isNotEmpty()) add(CinemaNativeShelf(
                        "directory", catalog.labels?.directory.orEmpty(), cards, 194.dp / (16f / 9f),
                    ) { key ->
                        films[key]?.let { catalog.openMedia(context, it) }
                        folders[key]?.let { catalog.showSelection(context, it.title) }
                    })
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        CinemaTextTabs(labels, protocols.indexOf(protocol), modifier = exitToNav.onFocusChanged { if (!it.hasFocus) memory.cancelPendingEntry() },
                            entryFocus = filters, up = navFocus, exitEnd = true,
                            onEnterContent = { memory.enter(firstCard = true) || addFocus.tryCinemaFocus() },
                            onSelect = { selected = protocols[it].ordinal },
                        )
                    }
                    CinemaAction(R.string.tv_cinema_add_source, Icons.Default.Add, exitToNav.focusRequester(addFocus)
                        .onFocusChanged { if (!it.isFocused) memory.cancelPendingEntry() }
                        .cinemaRowEdge(labels.size, labels.size, blockDown = shelves.isEmpty() && endFocus == null)
                        .onShelfDpad(Key.DirectionDown) { memory.enter(firstCard = true) || endFocus?.tryCinemaFocus() == true }) {
                        addServer.launch(TvUtil.addServerIntent(context))
                    }
                }
                if (shelves.isEmpty()) {
                    Text(
                        stringResource(R.string.tv_cinema_no_sources), Modifier.padding(top = 22.dp),
                        style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else key(protocol) {
                    LeanbackVerticalShelves(
                        shelves, memory, 8.dp, bottomInset, Modifier.weight(1f),
                        onFocus = { if (it) onFocusEnter() else onFocusExit() },
                        onUp = filters::tryCinemaFocus,
                    )
                }
            }
            menu?.let { (item, index) ->
                ItemOptions(item, index, MediaListEntry.BROWSER, onDismiss = { menu = null })
            }
        }
    }
}
