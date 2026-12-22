/*
 * ************************************************************************
 *  AudioCategoryScreen.kt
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

package org.videolan.television.ui.compose.composable.screens

import org.videolan.television.ui.compose.composable.components.cinemaRowEdge
import org.videolan.television.ui.compose.composable.components.CinemaMenu
import android.graphics.Bitmap
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.text.style.TextOverflow
import androidx.paging.LoadState
import org.videolan.television.ui.compose.composable.components.CinemaAction
import org.videolan.television.ui.compose.composable.components.CinemaFilterTabs
import org.videolan.television.ui.compose.composable.components.CinemaSubpageBar
import org.videolan.television.ui.compose.composable.components.GlassIconButton
import org.videolan.television.ui.compose.composable.components.ItemOptionsLine
import org.videolan.television.ui.compose.composable.components.cinemaAtmosphere
import org.videolan.television.ui.compose.composable.components.openCinemaDetails
import org.videolan.television.ui.compose.composable.components.hasCinemaDetails
import org.videolan.television.ui.compose.composable.lists.CinemaCatalogError
import org.videolan.television.ui.compose.composable.lists.CinemaGridItem
import org.videolan.television.ui.compose.composable.lists.LeanbackVerticalGrid
import org.videolan.television.ui.compose.composable.lists.accessCinemaItem
import org.videolan.television.ui.compose.composable.lists.catalogArtwork
import org.videolan.television.ui.compose.composable.lists.catalogCard
import org.videolan.television.ui.compose.composable.lists.onShelfDpad
import org.videolan.television.ui.compose.composable.lists.tryCinemaFocus
import org.videolan.television.ui.compose.composable.lists.rememberCinemaVerticalSelection
import org.videolan.television.ui.compose.composable.lists.rememberPagingGridItems
import org.videolan.television.ui.compose.theme.CinemaTextMuted
import org.videolan.television.ui.compose.utils.homeMediaKey
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.key
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.paging.PagingData
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import org.videolan.medialibrary.Tools
import org.videolan.medialibrary.interfaces.media.Album
import org.videolan.medialibrary.interfaces.media.Artist
import org.videolan.medialibrary.interfaces.media.Genre
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.medialibrary.interfaces.media.Playlist
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.medialibrary.stubs.StubAlbum
import org.videolan.medialibrary.stubs.StubArtist
import org.videolan.medialibrary.stubs.StubMediaWrapper
import org.videolan.medialibrary.stubs.StubPlaylist
import org.videolan.television.R
import org.videolan.television.ui.TvUtil
import org.videolan.television.ui.compose.composable.components.AudioPlayer
import org.videolan.television.ui.compose.composable.components.AudioDockBottomInset
import org.videolan.television.ui.compose.composable.components.AudioDockSideInset
import org.videolan.television.ui.compose.theme.CinemaBlack
import org.videolan.television.ui.compose.theme.VlcTVTheme
import org.videolan.television.ui.compose.theme.White
import org.videolan.television.ui.compose.theme.WhiteTransparent10
import org.videolan.television.ui.compose.utils.LocalMainContentFocusRequester
import org.videolan.vlc.media.PlaylistManager
import org.videolan.vlc.gui.dialogs.ConfirmDeleteDialog
import org.videolan.vlc.gui.dialogs.SavePlaylistDialog
import org.videolan.vlc.gui.helpers.AudioUtil
import org.videolan.vlc.gui.helpers.UiTools
import org.videolan.vlc.gui.helpers.UiTools.addToPlaylist
import org.videolan.vlc.media.MediaUtils
import org.videolan.vlc.util.ModelsHelper.getDiscNumberString
import org.videolan.vlc.util.ThumbnailsProvider
import org.videolan.vlc.viewmodels.mobile.AlbumSongsViewModel
import java.util.UUID
import org.videolan.resources.R as ResourcesR

@Serializable
sealed class CategoryDestination(@param:StringRes val titleRes: Int) : NavKey {
    @Serializable
    data object Albums : CategoryDestination(R.string.albums)

    @Serializable
    data object Songs : CategoryDestination(R.string.songs)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AudioCategoryScreen(
    item: MediaLibraryItem,
    viewModel: AlbumSongsViewModel = viewModel(factory = AlbumSongsViewModel.Factory(LocalContext.current, item)),
) {
    val albums = viewModel.albumsProvider.pager.collectAsLazyPagingItems()
    val tracksPaged = viewModel.tracksProvider.pagedList.observeAsState()
    val trackList = remember { mutableStateListOf<MediaWrapper>() }
    
    val initialDestination = if (item is Artist || item is Genre) CategoryDestination.Albums else CategoryDestination.Songs
    val backStack = rememberNavBackStack(initialDestination)
    val context = LocalContext.current
    val activity = LocalActivity.current

    var blurredCover by remember { mutableStateOf<Bitmap?>(null) }
    var coverBitmap by remember { mutableStateOf<Bitmap?>(null) }
    val playFocusRequester = remember { FocusRequester() }
    var tracksLoading by remember { mutableStateOf(true) }

    // Tracks synchronization for Playlists (to support stable IDs and animations)
    // The PagedList is only used as a change signal: it's emitted again each time the provider is refreshed.
    // All the tracks are loaded, as the PagedList only contains the first page.
    LaunchedEffect(tracksPaged.value) {
        val snapshot = withContext(Dispatchers.IO) { viewModel.tracksProvider.loadAll() }
        tracksLoading = false
        if (snapshot.isEmpty()) {
            trackList.clear()
            return@LaunchedEffect
        }

        val tagMap = trackList.asSequence()
            .filter { it.tag != null }
            .groupBy { it.id }
            .mapValues { entry -> entry.value.asSequence().map { it.tag!! }.toMutableList() }

        snapshot.forEach { newTrack ->
            val tags = tagMap[newTrack.id]
            newTrack.tag = if (!tags.isNullOrEmpty()) {
                tags.removeAt(0)
            } else {
                UUID.randomUUID().toString()
            }
        }

        if (trackList.size != snapshot.size || trackList.indices.any { i -> trackList[i].id != snapshot[i].id || trackList[i].tag != snapshot[i].tag }) {
            trackList.clear()
            trackList.addAll(snapshot)
        }
    }

    LaunchedEffect(item) {
        val bitmap = withContext(Dispatchers.IO) {
            when (item) {
                is Playlist -> ThumbnailsProvider.getPlaylistOrGenreImage("playlist:${item.id}_500", item.tracks.toList(), 500)
                is Genre -> ThumbnailsProvider.getPlaylistOrGenreImage("genre:${item.id}_500", item.tracks.toList(), 500)
                else -> item.artworkMrl?.let { mrl -> AudioUtil.readCoverBitmap(Uri.decode(mrl), 500) }
            }
        }
        coverBitmap = bitmap
        blurredCover = bitmap?.let { withContext(Dispatchers.Default) { UiTools.blurBitmap(it, 15f) } }
    }

    AudioCategoryScreenContent(
        item = item,
        albums = albums,
        trackList = trackList,
        backStack = backStack,
        coverBitmap = coverBitmap,
        blurredCover = blurredCover,
        playFocusRequester = playFocusRequester,
        tracksLoading = tracksLoading,
        onBack = { activity?.finish() },
        onShuffle = { MediaUtils.playTracks(context, item, 0, shuffle = true) },
        onAlbumClick = { album -> TvUtil.openAudioCategory(context as FragmentActivity, album) },
        onSongClick = { index ->
            if (item is Playlist || item is Album) {
                TvUtil.openMedia(context as FragmentActivity, trackList[index])
            } else {
                MediaUtils.playAll(context as FragmentActivity, viewModel.tracksProvider, index, shuffle = false)
            }
        },
        onPlay = { MediaUtils.playTracks(context, item, 0, shuffle = false) },
        onDelete = {
            if (item is Playlist) {
                ConfirmDeleteDialog.newInstance(arrayListOf(item)).apply {
                    setListener { (activity as FragmentActivity).finish() }
                }.show((activity as FragmentActivity).supportFragmentManager, ConfirmDeleteDialog::class.simpleName)
            }
        },
        onInsertNext = { MediaUtils.insertNext(context, item.tracks) },
        onAppend = { MediaUtils.appendMedia(context, item.tracks.toList()) },
        onAddToPlaylist = { (activity as FragmentActivity).addToPlaylist(item.tracks, SavePlaylistDialog.KEY_NEW_TRACKS) },
        onMoveUp = { index, _ ->
            Snapshot.withMutableSnapshot { trackList.add(index - 1, trackList.removeAt(index)) }
            viewModel.movePlaylistItem(index, index - 1)
        },
        onMoveDown = { index, _ ->
            Snapshot.withMutableSnapshot { trackList.add(index + 1, trackList.removeAt(index)) }
            viewModel.movePlaylistItem(index, index + 1)
        },
        onRemove = { index, _ ->
            trackList.removeAt(index)
            viewModel.removePlaylistItem(index)
        },

    )
}

@Composable
private fun AudioCategoryScreenContent(
    item: MediaLibraryItem,
    albums: LazyPagingItems<Album>,
    trackList: List<MediaWrapper>,
    backStack: NavBackStack<NavKey>,
    coverBitmap: Bitmap? = null,
    blurredCover: Bitmap? = null,
    playFocusRequester: FocusRequester,
    tracksLoading: Boolean = false,
    onBack: () -> Unit = {},
    onShuffle: () -> Unit = {},
    onAlbumClick: (Album) -> Unit,
    onSongClick: (Int) -> Unit,
    onPlay: () -> Unit,
    onDelete: () -> Unit,
    onInsertNext: () -> Unit,
    onAppend: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onMoveUp: (Int, MediaWrapper) -> Unit,
    onMoveDown: (Int, MediaWrapper) -> Unit,
    onRemove: (Int, MediaWrapper) -> Unit,
) {
    val context = LocalContext.current
    val activity = LocalActivity.current as? FragmentActivity
    val showTabs = item is Artist || item is Genre
    val showAlbums = backStack.lastOrNull() == CategoryDestination.Albums
    val tabs = remember { FocusRequester() }
    val empty = remember { FocusRequester() }
    val content = remember { FocusRequester() }
    val albumsSelection = rememberCinemaVerticalSelection()
    val tracksSelection = rememberCinemaVerticalSelection()
    val selection = if (showAlbums) albumsSelection else tracksSelection
    val albumCard = remember(context) { { album: Album -> album.catalogCard(context, wide = false) } }
    val albumCells = rememberPagingGridItems(albums, albumCard)
    val albumIndex = remember(albums.itemSnapshotList) { albums.itemSnapshotList.items.associateBy { it.homeMediaKey() } }
    val trackSnapshot = trackList.toList()
    val unknownAlbum = stringResource(org.videolan.vlc.R.string.unknown_album)
    val trackCells = remember(trackSnapshot, item, unknownAlbum, context) {
        val splitDiscs = item is Album && trackSnapshot.any { it.discNumber > 1 }
        trackSnapshot.mapIndexed { index, track ->
            val previous = trackSnapshot.getOrNull(index - 1)
            val section = when {
                showTabs && (index == 0 || track.albumId != previous?.albumId) -> track.albumName ?: unknownAlbum
                splitDiscs && track.discNumber != previous?.discNumber -> track.getDiscNumberString()
                else -> null
            }
            CinemaGridItem(track.catalogCard(context, wide = false, sourceKey = track.tag ?: "${track.homeMediaKey()}:$index")
                .copy(sectionTitle = section), index)
        }
    }
    val artTracks = remember(trackCells, trackSnapshot) { trackCells.associate { it.card.key to trackSnapshot[it.sourceIndex] } }
    val cells = if (showAlbums) albumCells else trackCells
    val loading = if (showAlbums) albums.loadState.refresh is LoadState.Loading else tracksLoading
    val error = showAlbums && albums.loadState.refresh is LoadState.Error
    val previousPaneLostFocus = cells.isEmpty() && selection.hasFocus
    var menuKey by remember { mutableStateOf<String?>(null) }
    var gridFocused by remember { mutableStateOf(false) }
    val showAudioPlayer by PlaylistManager.showAudioPlayer.observeAsState(false)
    var audioDrawer by remember { mutableStateOf(false) }
    val dockEnd = if (showAudioPlayer && audioDrawer) AudioDockSideInset else 0.dp
    val dockBottom = if (showAudioPlayer && !audioDrawer) AudioDockBottomInset else 0.dp
    val backDown = playFocusRequester

    fun focusHeader() = playFocusRequester.tryCinemaFocus()
    fun focusPane() = if (cells.isEmpty()) empty.tryCinemaFocus() else selection.enter()

    BackHandler(enabled = gridFocused) { focusHeader() }
    LaunchedEffect(showAlbums, cells.isEmpty()) {
        if (previousPaneLostFocus) {
            withFrameNanos { }
            focusHeader()
        }
    }
    LaunchedEffect(Unit) { focusHeader() }

    CompositionLocalProvider(LocalMainContentFocusRequester provides content) {
        Box(Modifier.fillMaxSize().cinemaAtmosphere()) {
            if (blurredCover != null) {
                Image(
                    blurredCover.asImageBitmap(), null, Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                    colorFilter = ColorFilter.tint(CinemaBlack.copy(alpha = .74f), BlendMode.SrcAtop),
                )
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(
                    CinemaBlack.copy(alpha = .42f), CinemaBlack.copy(alpha = .88f),
                ))))
            }
            Column(
                Modifier.fillMaxSize().padding(end = dockEnd, bottom = dockBottom)
                    .padding(top = VlcTVTheme.dimens.overscanVertical).focusRequester(content).focusGroup(),
            ) {
                CinemaSubpageBar(onBack, backDown = backDown) {
                    Text(
                        item.title.orEmpty(), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Column(Modifier.padding(horizontal = VlcTVTheme.dimens.overscanHorizontal)
                    .onFocusChanged { if (!it.hasFocus) selection.cancelPendingEntry() }.focusGroup()) {
                    AudioCategoryHeader(
                        item, coverBitmap, playFocusRequester, onPlay, onShuffle, onDelete,
                        onInsertNext, onAppend, onAddToPlaylist,
                    ) { if (showTabs) tabs.tryCinemaFocus() || focusPane() else focusPane() }
                    if (showTabs) {
                        val destinations = listOf(CategoryDestination.Albums, CategoryDestination.Songs)
                        CinemaFilterTabs(
                            destinations.map { it.titleRes }, selected = if (showAlbums) 0 else 1,
                            modifier = Modifier.padding(top = 12.dp), entryFocus = tabs, up = playFocusRequester,
                            onEnterContent = { focusPane() },
                        ) { index ->
                            menuKey = null
                            backStack.clear()
                            backStack.add(destinations[index])
                        }
                    }
                }
                if (cells.isEmpty()) {
                    Column(
                        Modifier.weight(1f).padding(horizontal = VlcTVTheme.dimens.overscanHorizontal, vertical = 24.dp)
                            .focusRequester(empty).focusGroup(),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (error) CinemaCatalogError(albums::retry)
                        else Text(
                            stringResource(when {
                                loading -> org.videolan.vlc.R.string.loading_medialibrary
                                showAlbums -> R.string.tv_category_no_albums
                                else -> R.string.tv_category_no_tracks
                            }),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        CinemaAction(R.string.tv_category_back_header, null, onClick = { focusHeader() })
                    }
                } else {
                    if (error || showAlbums && albums.loadState.append is LoadState.Error) CinemaCatalogError(albums::retry)
                    val cellIndex = remember(cells) { cells.associateBy { it.card.key } }
                    LeanbackVerticalGrid(
                        cells, selection, Modifier.weight(1f).padding(horizontal = 36.dp),
                        listMode = !showAlbums, minimumCardWidth = 148.dp,
                        up = { if (showTabs) tabs.requestFocus() else focusHeader() },
                        right = {
                            val focusedTrack = tracksSelection.memory.key
                            if (!showAlbums && focusedTrack in artTracks) {
                                menuKey = focusedTrack
                                true
                            } else false
                        },
                        fallback = ::focusHeader, onGridFocus = { gridFocused = it },
                        onOptions = { cell ->
                            cellIndex[cell.card.key]?.let { menuKey = it.card.key } != null
                        },
                        onDetails = { cell, released ->
                            val media = if (showAlbums) albumIndex[cell.card.key] else artTracks[cell.card.key]
                            media?.let { openCinemaDetails(context, it, released) } == true
                        },
                        onAccess = { if (showAlbums) albums.accessCinemaItem(it) },
                        loadArtwork = { card -> (if (showAlbums) albumIndex[card.key] else artTracks[card.key])?.catalogArtwork(false) },
                    ) { cell ->
                        if (showAlbums) albumIndex[cell.card.key]?.let(onAlbumClick)
                        else cellIndex[cell.card.key]?.let { onSongClick(it.sourceIndex) }
                    }
                }
            }
            AudioPlayer(onExpandedChange = { audioDrawer = it })
            val menuIndex = cells.firstOrNull { it.card.key == menuKey }?.sourceIndex
            val media = if (showAlbums) albumIndex[menuKey] else artTracks[menuKey]
            if (menuIndex != null && media != null) {
                AudioCategoryItemMenu(
                    media, anchorIndex = menuIndex, playlistSize = trackSnapshot.size.takeIf { item is Playlist && !showAlbums },
                    onDismiss = { menuKey = null },
                    onPlay = { if (showAlbums) MediaUtils.playTracks(context, media, 0) else onSongClick(menuIndex) },
                    onMoveUp = { if (media is MediaWrapper) onMoveUp(menuIndex, media) },
                    onMoveDown = { if (media is MediaWrapper) onMoveDown(menuIndex, media) },
                    onRemove = {
                        if (media is MediaWrapper) {
                            if (trackSnapshot.size == 1) focusHeader()
                            onRemove(menuIndex, media)
                        }
                    },
                    onAddToPlaylist = { activity?.addToPlaylist(media.tracks, SavePlaylistDialog.KEY_NEW_TRACKS) },
                )
            }
        }
    }
}

@Composable
private fun AudioCategoryHeader(
    item: MediaLibraryItem,
    art: Bitmap?,
    playFocus: FocusRequester,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onDelete: () -> Unit,
    onNext: () -> Unit,
    onAppend: () -> Unit,
    onAdd: () -> Unit,
    onDown: () -> Boolean,
) {
    val subtitle = when (item) {
        is Album -> item.albumArtist ?: stringResource(R.string.unknown_artist)
        is Artist, is Genre -> {
            val albums = if (item is Artist) item.albumsCount else (item as Genre).albumsCount
            listOf(
                pluralStringResource(org.videolan.vlc.R.plurals.albums_quantity, albums, albums),
                pluralStringResource(org.videolan.vlc.R.plurals.track_quantity, item.tracksCount, item.tracksCount),
            ).joinToString(" · ")
        }
        else -> stringResource(R.string.track_number, item.tracksCount)
    }
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AudioCategoryHeaderArt(item, Modifier.size(112.dp), art)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(item.title.orEmpty(), style = MaterialTheme.typography.headlineMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodyLarge, color = CinemaTextMuted)
            if (item is Album && item.duration > 0) {
                Text(Tools.millisToString(item.duration), color = CinemaTextMuted)
            }
        }
        Row(
            Modifier.onShelfDpad(Key.DirectionDown, onDown).focusGroup(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CinemaAction(R.string.play, Icons.Default.PlayArrow, Modifier.focusRequester(playFocus).cinemaRowEdge(0, 1),
                prominent = true, onClick = onPlay)
            GlassIconButton(Icons.Default.Shuffle, R.string.shuffle_title, onClick = onShuffle)
            GlassIconButton(Icons.Default.SkipNext, R.string.insert_next, onClick = onNext)
            GlassIconButton(Icons.Default.QueueMusic, R.string.append, onClick = onAppend)
            GlassIconButton(Icons.Default.PlaylistAdd, R.string.add_to_playlist,
                modifier = if (item is Playlist) Modifier else Modifier.cinemaRowEdge(1, 1), onClick = onAdd)
            if (item is Playlist) GlassIconButton(Icons.Default.Delete, R.string.delete,
                modifier = Modifier.cinemaRowEdge(1, 1), onClick = onDelete)
        }
    }
}

@Composable
private fun AudioCategoryItemMenu(
    item: MediaLibraryItem,
    anchorIndex: Int,
    playlistSize: Int?,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
    onAddToPlaylist: () -> Unit,
) {
    val context = LocalContext.current
    fun run(action: () -> Unit) {
        onDismiss()
        action()
    }
    CinemaMenu(item.title.orEmpty(), onDismiss) { initialFocus ->
        ItemOptionsLine(stringResource(R.string.play), R.drawable.ic_play_tv, modifier = Modifier.focusRequester(initialFocus)) { run(onPlay) }
        ItemOptionsLine(stringResource(R.string.insert_next), R.drawable.ic_tv_list_append) {
            run { MediaUtils.insertNext(context, item.tracks) }
        }
        ItemOptionsLine(stringResource(R.string.append), R.drawable.ic_tv_list_playnext) {
            run { MediaUtils.appendMedia(context, item.tracks) }
        }
        ItemOptionsLine(stringResource(R.string.add_to_playlist), R.drawable.ic_addtoplaylist) { run(onAddToPlaylist) }
        if (item.hasCinemaDetails()) ItemOptionsLine(stringResource(R.string.info), R.drawable.ic_information) {
            run { openCinemaDetails(context, item, released = true) }
        }
        if (playlistSize != null) {
            if (anchorIndex > 0) ItemOptionsLine(stringResource(R.string.move_up), R.drawable.ic_playlist_moveup) { run(onMoveUp) }
            if (anchorIndex < playlistSize - 1) ItemOptionsLine(stringResource(R.string.move_down), R.drawable.ic_playlist_movedown) { run(onMoveDown) }
            ItemOptionsLine(stringResource(R.string.remove), R.drawable.ic_remove_from_playlist) { run(onRemove) }
        }
    }
}

@Composable
fun AudioCategoryHeaderArt(item: MediaLibraryItem, modifier: Modifier = Modifier, bitmap: Bitmap? = null) {
    val isRound = item is Artist || item is Genre
    val shape = if (isRound) CircleShape else RoundedCornerShape(8.dp)
    
    Box(modifier = modifier.border(4.dp, WhiteTransparent10, shape)) {
        Box(modifier = Modifier.fillMaxSize().padding(4.dp).clip(shape).background(MaterialTheme.colorScheme.surfaceVariant)) {
            bitmap?.let {
                Image(bitmap = it.asImageBitmap(), contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            } ?: run {
                val iconRes = when (item) {
                    is Artist -> ResourcesR.drawable.ic_artist_big
                    is Genre -> R.drawable.ic_genre_big
                    is Playlist -> R.drawable.ic_playlist_big
                    else -> R.drawable.ic_album_big
                }
                Image(painter = painterResource(iconRes), contentDescription = null, modifier = Modifier.padding(24.dp).fillMaxSize(), colorFilter = ColorFilter.tint(White))
            }
        }
    }
}


@Preview(device = "id:tv_1080p")
@Composable
private fun ArtistCategoryPreview() {
    val context = LocalContext.current
    org.videolan.medialibrary.MLContextTools.getInstance().context = context

    val artist = StubArtist(1L, "Sample Artist", "Bio", "", "", 3, 42, 42, false)
    val albumsList = (1..5).map { StubAlbum(it.toLong(), "Album $it", 2020 + it, "", "Sample Artist", 1L, 10, 10, 3600000L, false) as Album }
    val albums = flowOf(PagingData.from(albumsList)).collectAsLazyPagingItems()
    val tracks = (1..10).map { StubMediaWrapper(it.toLong(), "file:///track$it.mp3", 0L, 0f, 300000L, MediaWrapper.TYPE_AUDIO, "Track $it", "track$it.mp3", 1L, 1L, "Sample Artist", "Genre", 1L, "Album 1", "Sample Artist", 0, 0, "", 0, 0, it, 1, 0L, 0L, false, false, 2024, true, 0L) as MediaWrapper }

    VlcTVTheme {
        AudioCategoryScreenContent(
            item = artist,
            albums = albums,
            trackList = tracks,
            backStack = rememberNavBackStack(CategoryDestination.Albums),
            playFocusRequester = remember { FocusRequester() },
            onAlbumClick = {},
            onSongClick = {},
            onPlay = {},
            onDelete = {},
            onInsertNext = {},
            onAppend = {},
            onAddToPlaylist = {},
            onMoveUp = { _, _ -> },
            onMoveDown = { _, _ -> },
            onRemove = { _, _ -> }
        )
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun AlbumCategoryPreview() {
    val context = LocalContext.current
    org.videolan.medialibrary.MLContextTools.getInstance().context = context

        val album = StubAlbum(1L, "Sample Album", 2024, "", "Sample Artist", 1L, 10, 10, 3600000L, false)
        val albums = flowOf(PagingData.from(emptyList<Album>())).collectAsLazyPagingItems()
        val tracks = (1..10).map { StubMediaWrapper(it.toLong(), "file:///track$it.mp3", 0L, 0f, 300000L, MediaWrapper.TYPE_AUDIO, "Track $it", "track$it.mp3", 1L, 1L, "Sample Artist", "Genre", 1L, "Sample Album", "Sample Artist", 0, 0, "", 0, 0, it, if (it <= 5) 1 else 2, 0L, 0L, false, false, 2024, true, 0L) as MediaWrapper }

    VlcTVTheme {
        AudioCategoryScreenContent(
            item = album,
            albums = albums,
            trackList = tracks,
            backStack = rememberNavBackStack(CategoryDestination.Songs),
            playFocusRequester = remember { FocusRequester() },
            onAlbumClick = {},
            onSongClick = {},
            onPlay = {},
            onDelete = {},
            onInsertNext = {},
            onAppend = {},
            onAddToPlaylist = {},
            onMoveUp = { _, _ -> },
            onMoveDown = { _, _ -> },
            onRemove = { _, _ -> }
        )
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun GenreCategoryPreview() {
    val context = LocalContext.current
    org.videolan.medialibrary.MLContextTools.getInstance().context = context

    val genre = org.videolan.medialibrary.stubs.StubGenre(1L, "Rock", 50, 50, false)
    val albumsList = (1..5).map { StubAlbum(it.toLong(), "Album $it", 2020 + it, "", "Various", 1L, 10, 10, 3600000L, false) as Album }
    val albums = flowOf(PagingData.from(albumsList)).collectAsLazyPagingItems()
    val tracks = (1..10).map { StubMediaWrapper(it.toLong(), "file:///track$it.mp3", 0L, 0f, 300000L, MediaWrapper.TYPE_AUDIO, "Track $it", "track$it.mp3", 1L, 1L, "Various", "Rock", 1L, "Album 1", "Various", 0, 0, "", 0, 0, it, 1, 0L, 0L, false, false, 2024, true, 0L) as MediaWrapper }

    VlcTVTheme {
        AudioCategoryScreenContent(
            item = genre,
            albums = albums,
            trackList = tracks,
            backStack = rememberNavBackStack(CategoryDestination.Albums),
            playFocusRequester = remember { FocusRequester() },
            onAlbumClick = {},
            onSongClick = {},
            onPlay = {},
            onDelete = {},
            onInsertNext = {},
            onAppend = {},
            onAddToPlaylist = {},
            onMoveUp = { _, _ -> },
            onMoveDown = { _, _ -> },
            onRemove = { _, _ -> }
        )
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun PlaylistCategoryPreview() {
    val context = LocalContext.current
    org.videolan.medialibrary.MLContextTools.getInstance().context = context

    val playlist = StubPlaylist(1L, "Sample Playlist", 5, 1800000L, 0, 5, 0, 0, false)
    val tracks = (1..5).map { StubMediaWrapper(it.toLong(), "file:///track$it.mp3", 0L, 0f, 300000L, MediaWrapper.TYPE_AUDIO, "Playlist Track $it", "track$it.mp3", 1L, 1L, "Various Artists", "Genre", 1L, "Various Albums", "Various Artists", 0, 0, "", 0, 0, it, 1, 0L, 0L, false, false, 2024, true, 0L).apply { tag = "tag_$it" } as MediaWrapper }
    val albums = flowOf(PagingData.from(emptyList<Album>())).collectAsLazyPagingItems()

    VlcTVTheme {
        AudioCategoryScreenContent(
            item = playlist,
            albums = albums,
            trackList = tracks,
            backStack = rememberNavBackStack(CategoryDestination.Songs),
            playFocusRequester = remember { FocusRequester() },
            onAlbumClick = {},
            onSongClick = {},
            onPlay = {},
            onDelete = {},
            onInsertNext = {},
            onAppend = {},
            onAddToPlaylist = {},
            onMoveUp = { _, _ -> },
            onMoveDown = { _, _ -> },
            onRemove = { _, _ -> }
        )
    }
}
