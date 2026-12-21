/*
 * ************************************************************************
 *  TVAudioPlayer.kt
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

import android.support.v4.media.session.PlaybackStateCompat
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.medialibrary.stubs.StubMediaWrapper
import org.videolan.resources.VLCOptions
import org.videolan.television.R as TvR
import org.videolan.television.metadata.ArtworkPalette
import org.videolan.television.metadata.AudioTrackDetails
import org.videolan.television.metadata.inspectAudioTrack
import org.videolan.television.ui.MediaInfoActivity
import org.videolan.television.ui.TvUtil
import org.videolan.television.ui.compose.composable.components.AudioControlsBottomSheet
import org.videolan.television.ui.compose.composable.components.GlassIconButton
import org.videolan.television.ui.compose.composable.components.InvalidationComposable
import org.videolan.television.ui.compose.composable.components.ItemOptionsLine
import org.videolan.television.ui.compose.composable.components.LabeledIconButton
import org.videolan.television.ui.compose.composable.items.BookmarkItem
import org.videolan.television.ui.compose.theme.Black
import org.videolan.television.ui.compose.theme.BlackTransparent90
import org.videolan.television.ui.compose.theme.CinemaCopperLight
import org.videolan.television.ui.compose.theme.CinemaTextMuted
import org.videolan.television.ui.compose.theme.CinemaTextPrimary
import org.videolan.television.ui.compose.theme.White
import org.videolan.television.ui.compose.utils.VlcPreview
import org.videolan.television.ui.compose.utils.rememberAudioCoverBitmap
import org.videolan.television.ui.compose.utils.rememberThumbnail
import org.videolan.television.ui.compose.utils.rememberVlcSnackbarHostState
import org.videolan.television.util.showParent
import org.videolan.television.viewmodel.MainActivityViewModel
import org.videolan.tools.KEY_AOUT
import org.videolan.tools.KEY_AUDIO_SHOW_CHAPTER_BUTTONS
import org.videolan.tools.KEY_AUDIO_SHOW_BOOKMARK_BUTTONS
import org.videolan.tools.KEY_AUDIO_SHOW_BOOKMARK_MARKERS
import org.videolan.tools.KEY_BLURRED_COVER_BACKGROUND
import org.videolan.tools.Settings
import org.videolan.vlc.PlaybackService
import org.videolan.vlc.R
import org.videolan.vlc.gui.dialogs.EqualizerFragmentDialog
import org.videolan.vlc.gui.dialogs.JumpToTimeDialog
import org.videolan.vlc.gui.dialogs.PlaybackSpeedDialog
import org.videolan.vlc.gui.dialogs.SavePlaylistDialog
import org.videolan.vlc.gui.dialogs.SelectChapterDialog
import org.videolan.vlc.gui.dialogs.SleepTimerDialog
import org.videolan.vlc.gui.helpers.UiTools.addToPlaylist
import org.videolan.vlc.media.MediaUtils
import org.videolan.vlc.media.PlaylistManager
import org.videolan.vlc.viewmodels.BookmarkModel
import org.videolan.vlc.viewmodels.EqualizerViewModel
import org.videolan.vlc.viewmodels.PlaybackProgress
import org.videolan.vlc.viewmodels.PlayerState
import org.videolan.vlc.viewmodels.PlaylistModel


@Composable
fun TVAudioPlayer(
    viewModel: MainActivityViewModel? = if (LocalInspectionMode.current) null else hiltViewModel(),
    playlistModel: PlaylistModel = viewModel(),
    bookmarkModel: BookmarkModel = viewModel(),
    equalizerModel: EqualizerViewModel? = null,
    onBack: () -> Unit = {},
) {
    val context = LocalContext.current
    val settings = remember(context) { Settings.getInstance(context) }
    val service by PlaybackService.serviceFlow.collectAsStateWithLifecycle()
    val player by playlistModel.playerState.observeAsState()
    val current by PlaylistManager.currentPlayedMedia.observeAsState()
    val media = current ?: playlistModel.currentMediaWrapper
    val coverPath = media?.artworkURL
    val bitmap = rememberAudioCoverBitmap(coverPath, 560)
    val artwork = remember(bitmap) { bitmap?.asImageBitmap() }
    val lighting by produceState(ArtworkPalette.defaultLighting, bitmap, coverPath) {
        value = bitmap?.let {
            ArtworkPalette.lighting(AudioArtworkKey(coverPath, System.identityHashCode(it), it.generationId), it)
        } ?: ArtworkPalette.defaultLighting
    }
    val useCoverColors by produceState(settings.getBoolean(KEY_BLURRED_COVER_BACKGROUND, true), settings) {
        Settings.audioControlsChanges.collect {
            value = settings.getBoolean(KEY_BLURRED_COVER_BACKGROUND, true)
        }
    }
    val uri = media?.uri
    val selectedId = service?.audioTrack
    val metadata = key(uri) {
        val extras by produceState(AudioTrackDetails(), uri, service, selectedId, player?.playing) {
            if (uri != null) value = inspectAudioTrack(context, service, uri, selectedId)
        }
        extras
    }
    val title = player?.title?.takeIf(String::isNotBlank) ?: media?.title.orEmpty()
    val subtitle = listOfNotNull(playlistModel.artist, playlistModel.album)
        .filter(String::isNotBlank).distinct().joinToString(" · ")
    val year = media?.releaseYear?.takeIf { it > 0 }
    val repeat by PlaylistManager.repeating.collectAsStateWithLifecycle()
    val shuffled by PlaylistManager.shuffling.collectAsStateWithLifecycle()
    val editing = viewModel?.editAudioQueue?.collectAsStateWithLifecycle()?.value ?: false
    var tab by rememberSaveable { mutableStateOf(AudioTab.Queue) }
    var showAudioControls by remember { mutableStateOf(false) }
    BackHandler(enabled = editing) { viewModel?.toggleEditAudioQueue() }
    LaunchedEffect(editing) { if (editing) tab = AudioTab.Queue }

    val snackbarContent = viewModel?.snackBarFlow?.collectAsStateWithLifecycle()?.value
    val snackbar = rememberVlcSnackbarHostState(snackbarContent) { viewModel?.showSnackbar(null) }
    Box(Modifier.fillMaxSize()) {
        CinemaAudioPlayer(
            title, subtitle, metadata.format, artwork,
            if (useCoverColors) lighting else ArtworkPalette.defaultLighting,
            CinemaAudioTransport(
                playing = player?.playing == true, shuffled = shuffled, repeat = repeat,
                onShuffle = { playlistModel.shuffle() }, onPrevious = { playlistModel.previous() },
                onPlayPause = { playlistModel.togglePlayPause() }, onNext = { playlistModel.next() },
                onRepeat = { playlistModel.repeatType = nextAudioRepeat(playlistModel.repeatType) },
            ),
            tab, { tab = it }, onBack,
            progress = { modifier ->
                val progress by playlistModel.progress.observeAsState()
                AudioTimeline(progress?.time ?: 0, progress?.length ?: 0, modifier,
                    onSeek = { playlistModel.setTime(it) }, stepMs = Settings.audioJumpDelay.toLong() * 1000)
            },
            panel = { tabs, pane, play ->
                when (tab) {
                    AudioTab.Queue -> AudioPlayQueue(playlistModel, editing, tabs, pane, play)
                    AudioTab.Lyrics -> AudioLyricsPanel(metadata.lyrics, title,
                        listOfNotNull(subtitle.takeIf(String::isNotBlank), year?.toString()).joinToString(" · "), tabs, pane, play)
                    AudioTab.Equalizer -> if (equalizerModel != null) RealAudioEqualizer(equalizerModel, tabs, pane, play)
                    else AudioEqualizerPanel(false, emptyList(), -1, tabs, pane, play, {}, {})
                }
            },
            options = { modifier -> AudioAdvancedOptions(playlistModel, viewModel, modifier) { showAudioControls = true } },
        )
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
        CompositionLocalProvider(LocalContentColor provides CinemaTextPrimary) {
            Bookmarks(bookmarkModel, playlistModel)
        }
        if (showAudioControls) AudioControlsBottomSheet(onDismissRequest = { showAudioControls = false })
    }
}

internal fun nextAudioRepeat(value: Int): Int = when (value) {
    PlaybackStateCompat.REPEAT_MODE_NONE -> PlaybackStateCompat.REPEAT_MODE_ALL
    PlaybackStateCompat.REPEAT_MODE_ALL -> PlaybackStateCompat.REPEAT_MODE_ONE
    else -> PlaybackStateCompat.REPEAT_MODE_NONE
}

private data class AudioArtworkKey(val path: String?, val identity: Int, val generation: Int)

@Composable
fun Bookmarks(bookmarkModel: BookmarkModel = viewModel(), viewModel: PlaylistModel = viewModel()) {
    val context = LocalContext.current
    val settings = remember { Settings.getInstance(context) }
    val showBookmarks = viewModel.showBookmarks.observeAsState()
    val bookmarkList = bookmarkModel.dataset.observeAsState()

    val showBookmarkButtons by produceState(initialValue = settings.getBoolean(KEY_AUDIO_SHOW_BOOKMARK_BUTTONS, true)) {
        Settings.audioControlsChanges.collect {
            value = settings.getBoolean(KEY_AUDIO_SHOW_BOOKMARK_BUTTONS, true)
        }
    }
    val showBookmarkMarkers by produceState(initialValue = settings.getBoolean(KEY_AUDIO_SHOW_BOOKMARK_MARKERS, true)) {
        Settings.audioControlsChanges.collect {
            value = settings.getBoolean(KEY_AUDIO_SHOW_BOOKMARK_MARKERS, true)
        }
    }

    if (showBookmarks.value == true) {
        BackHandler { viewModel.showBookmarks.value = false }
        val closeFocusRequester = remember { FocusRequester() }
        LaunchedEffect(Unit) { closeFocusRequester.requestFocus() }
        Column(modifier = Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(
                modifier = Modifier
                    .padding(top = 32.dp)
                    .fillMaxWidth(0.6F)
                    .weight(1f)
                    .focusGroup()
                    .background(BlackTransparent90)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp)
                        .background(Black),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LabeledIconButton(
                        stringResource(R.string.close),
                        painterResource = painterResource(R.drawable.ic_close_up),
                        onClick = {
                            viewModel.showBookmarks.value = false
                        },
                        modifier = Modifier
                            .padding(horizontal = 4.dp)
                            .focusRequester(closeFocusRequester),
                    )
                    Text(stringResource(R.string.bookmarks), modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    LabeledIconButton(
                        stringResource(R.string.add_bookmark),
                        painterResource = painterResource(R.drawable.ic_add),
                        onClick = {
                            bookmarkModel.addBookmark(context)
                        },
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }

                bookmarkList.value?.let { bookmarks ->
                    LazyColumn(modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)) {
                        items(count = bookmarks.size) { index ->
                            BookmarkItem(bookmarks[index])
                        }
                    }
                }
                if (showBookmarkButtons) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        LabeledIconButton(
                            stringResource(R.string.previous_bookmark),
                            painterResource = painterResource(R.drawable.ic_player_bookmark_previous),
                            onClick = {
                                bookmarkModel.findPrevious()?.let {
                                    bookmarkModel.service?.setTime(it.time)
                                }
                            },
                            modifier = Modifier.padding(horizontal = 4.dp),
                            tint = White
                        )
                        AudioJumpButton(forward = false, viewModel = viewModel)

                        AudioJumpButton(forward = true, viewModel = viewModel)

                        LabeledIconButton(
                            stringResource(R.string.next_bookmark),
                            painterResource = painterResource(R.drawable.ic_player_bookmark_next),
                            onClick = {
                                bookmarkModel.findNext()?.let {
                                    bookmarkModel.service?.setTime(it.time)
                                }
                            },
                            modifier = Modifier.padding(horizontal = 4.dp),
                            tint = White
                        )
                    }
                }
            }
            if (showBookmarkMarkers) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(16.dp),
                    contentAlignment = Alignment.Center
                ) {

                    //background
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.6F)
                            .fillMaxHeight()
                            .background(BlackTransparent90)
                    )
                    BoxWithConstraints (
                        modifier = Modifier
                            .padding(horizontal = 32.dp)
                            .fillMaxWidth()
                            .fillMaxHeight()
                    ) {
                        val boxWithConstraintsScope = this
                        val containerWidth = boxWithConstraintsScope.maxWidth.value - 16
                        viewModel.service?.currentMediaWrapper?.length?.let { mediaLength ->
                            bookmarkList.value?.forEach { bookmark ->
                                Icon(
                                    painterResource(R.drawable.ic_bookmark_marker),
                                    contentDescription = null,
                                    tint = White,
                                    modifier = Modifier
                                        .offset(x = (bookmark.time.toFloat() * containerWidth / mediaLength.toFloat()).dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AudioPlayQueue(
    model: PlaylistModel,
    editing: Boolean,
    tabs: FocusRequester,
    pane: FocusRequester,
    play: FocusRequester,
) {
    val queue by model.dataset.observeAsState(emptyList())
    val current by PlaylistManager.currentPlayedMedia.observeAsState()
    val activeIndex = current?.let { model.currentMediaPosition } ?: -1
    val listState = rememberLazyListState()
    var queueFocused by remember { mutableStateOf(false) }
    LaunchedEffect(activeIndex, queue.size) {
        if (activeIndex in queue.indices && (!queueFocused || listState.layoutInfo.visibleItemsInfo.isEmpty()) &&
            listState.layoutInfo.visibleItemsInfo.none { it.index == activeIndex }
        ) {
            listState.scrollToItem(activeIndex)
        }
    }
    val keys = remember(queue) {
        val counts = mutableMapOf<String, Int>()
        queue.map { item ->
            val tag = item.tag ?: item.uri.toString()
            val occurrence = (counts[tag] ?: 0) + 1
            counts[tag] = occurrence
            "$tag#$occurrence"
        }
    }
    val modifier = Modifier.fillMaxSize().focusRequester(pane)
        .onFocusChanged { queueFocused = it.hasFocus }.focusRestorer().focusGroup()
    if (queue.isEmpty()) {
        Box(modifier.focusProperties { up = tabs; left = play }.focusable(), contentAlignment = Alignment.Center) {
            Text(stringResource(TvR.string.tv_audio_queue_empty), color = CinemaTextMuted)
        }
        return
    }

    LazyColumn(
        modifier = modifier,
        state = listState,
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 5.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        items(
            count = queue.size, key = { keys[it] }, contentType = { "audio-track" },
        ) { index ->
            val media = queue[index]
            val frame = rememberThumbnail(media, 144)
            val image = remember(frame) { frame?.asImageBitmap() }
            var expanded by remember { mutableStateOf(false) }
            val showTrackNumbers by Settings.audioShowTrackNumbers.observeAsState(false)
            val invalidation by model.itemInvalidation.collectAsStateWithLifecycle()
            InvalidationComposable(invalidation?.takeIf { index in it.positions }?.version) {
                val prefix = if (showTrackNumbers && media.trackNumber > 0) "${media.trackNumber}. " else ""
                CinemaAudioQueueRow(
                    prefix + media.title.orEmpty(), media.artistName.orEmpty(), media.length, image,
                    current = index == activeIndex,
                    modifier = Modifier.focusProperties {
                        if (index == 0) up = tabs
                        left = play
                    },
                    onLongClick = { expanded = true },
                    editing = editing,
                    trailing = {
                        if (editing) {
                            if (index > 0) LabeledIconButton(
                                stringResource(R.string.move_up), painterResource = painterResource(R.drawable.ic_playlist_moveup),
                            ) { model.move(index, index - 1) }
                            if (index < queue.lastIndex) LabeledIconButton(
                                stringResource(R.string.move_down), painterResource = painterResource(R.drawable.ic_playlist_movedown),
                            ) { model.move(index, index + 1) }
                            LabeledIconButton(stringResource(R.string.remove), painterResource = painterResource(R.drawable.ic_delete)) {
                                model.remove(index)
                            }
                        } else {
                            if (media.isFavorite) Icon(painterResource(R.drawable.ic_favorite),
                                stringResource(R.string.favorite), Modifier.size(14.dp), tint = CinemaCopperLight)
                            if (model.service?.playlistManager?.stopAfter == index)
                                Icon(painterResource(R.drawable.ic_stop_after_this),
                                    stringResource(R.string.stop_after_this), Modifier.size(14.dp))
                        }
                    },
                    onClick = { model.play(index) },
                )
            }
            AudioPlayerQueueItemDropdown(expanded, media, index, { expanded = false }, model)
        }
    }
}

@Composable
private fun AudioPlayerQueueItemDropdown(expanded: Boolean, item: MediaWrapper, index: Int, onDismiss: () -> Unit, viewModel: PlaylistModel = viewModel()) {
    val activity = LocalActivity.current
    val coroutineScope = rememberCoroutineScope()
    if (expanded) DropdownMenu(
        expanded = true,
        onDismissRequest = {
            onDismiss()
        }
    ) {
        Text(
            item.title,
            maxLines = 2,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .widthIn(0.dp, 250.dp)
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .focusable()
        )

        ItemOptionsLine(stringResource(R.string.info), R.drawable.ic_information) {
            MediaInfoActivity.start(activity!!, item.id, item.itemType)
            onDismiss()
        }
        // Streams and media not in the medialibrary have no album
        if (item.albumId > 0L) {
            ItemOptionsLine(stringResource(R.string.go_to_album), R.drawable.ic_album) {
                coroutineScope.launch(Dispatchers.IO) { item.album?.let { TvUtil.openAudioCategory(activity!!, it) } }
                onDismiss()
            }
            ItemOptionsLine(stringResource(R.string.go_to_artist), R.drawable.ic_no_artist) {
                coroutineScope.launch(Dispatchers.IO) { item.album?.retrieveAlbumArtist()?.let { TvUtil.openAudioCategory(activity!!, it) } }
                onDismiss()
            }
        }
        ItemOptionsLine(stringResource(R.string.add_to_playlist), R.drawable.ic_addtoplaylist) {
            (activity as FragmentActivity).addToPlaylist(item.tracks, SavePlaylistDialog.KEY_NEW_TRACKS)
            onDismiss()
        }
        if (!item.isFavorite)
            ItemOptionsLine(stringResource(R.string.favorites_add), R.drawable.ic_fav_add) {
                coroutineScope.launch { withContext(Dispatchers.IO) {
                    item.isFavorite = true
                    viewModel.invalidateItem(index)
                } }
                onDismiss()
            }
        else
            ItemOptionsLine(stringResource(R.string.favorites_remove), R.drawable.ic_fav_remove) {
                coroutineScope.launch { withContext(Dispatchers.IO) {
                    item.isFavorite = false
                    viewModel.invalidateItem(index)
                } }
                onDismiss()
            }
        ItemOptionsLine(stringResource(R.string.remove), R.drawable.ic_remove_from_playlist) {
            viewModel.remove(index)
            onDismiss()
        }
        ItemOptionsLine(stringResource(R.string.stop_after_this), R.drawable.ic_stop_after_this) {
            if (viewModel.service?.playlistManager?.stopAfter != index)
                viewModel.stopAfter(index)
            else
                viewModel.stopAfter(-1)
            onDismiss()
        }
        ItemOptionsLine(stringResource(R.string.browse_folder), R.drawable.ic_browse_parent) {
            (activity as FragmentActivity).showParent(item)
            onDismiss()
        }
    }
}

@Composable
fun AudioJumpButton(forward: Boolean, viewModel: PlaylistModel) {
    val activity = LocalActivity.current
    val jumpDelay by produceState(initialValue = Settings.audioJumpDelay) {
        Settings.audioControlsChanges.collect {
            value = Settings.audioJumpDelay
        }
    }
    LabeledIconButton(
        pluralStringResource(if (forward) R.plurals.talkback_action_forward else R.plurals.talkback_action_rewind, jumpDelay, jumpDelay),
        painterResource = painterResource(if (forward) R.drawable.ic_player_forward_10 else R.drawable.ic_player_rewind_10),
        tint = White,
        modifier = Modifier.padding(horizontal = 4.dp)
    ) {
        viewModel.jump(forward = forward, long = false, activity!!)
    }
}

@Composable
private fun AudioAdvancedOptions(
    viewModel: PlaylistModel,
    mainViewModel: MainActivityViewModel?,
    modifier: Modifier,
    onShowAudioControls: () -> Unit,
) {
    // Hoisted in the viewmodel so that the activity can open it from a key event
    var previewExpanded by remember { mutableStateOf(false) }
    val expanded = mainViewModel?.showAudioOptions?.collectAsStateWithLifecycle()?.value ?: previewExpanded
    val setExpanded: (Boolean) -> Unit = { show ->
        if (mainViewModel != null) mainViewModel.setShowAudioOptions(show) else previewExpanded = show
    }
    val activity = LocalActivity.current
    val context = LocalContext.current
    val settings = Settings.getInstance(context)
    Box {
        GlassIconButton(Icons.Default.MoreHoriz, R.string.advanced_options, modifier = modifier, size = 32.dp) {
            setExpanded(true)
        }

        if (expanded)
            DropdownMenu(
                expanded = true,
                onDismissRequest = { setExpanded(false) }
            ) {

                ItemOptionsLine(stringResource(R.string.edit_play_queue), R.drawable.ic_tv_browser_jumptoheader) {
                    mainViewModel?.toggleEditAudioQueue()
                    setExpanded(false)
                }
                ItemOptionsLine(stringResource(R.string.sleep_title), R.drawable.ic_sleep) {
                    SleepTimerDialog.newInstance().show((activity as FragmentActivity).supportFragmentManager, "sleep")
                    setExpanded(false)
                }
                ItemOptionsLine(stringResource(R.string.playback_speed), R.drawable.ic_speed) {
                    PlaybackSpeedDialog.newInstance().show((activity as FragmentActivity).supportFragmentManager, "playback_speed")
                    setExpanded(false)
                }
                ItemOptionsLine(stringResource(R.string.jump_to_time), R.drawable.ic_jumpto) {
                    JumpToTimeDialog.newInstance().show((activity as FragmentActivity).supportFragmentManager, "time")
                    setExpanded(false)
                }
                ItemOptionsLine(stringResource(R.string.equalizer), R.drawable.ic_equalizer) {
                    EqualizerFragmentDialog.newInstance().show((activity as FragmentActivity).supportFragmentManager, "equalizer")
                    setExpanded(false)
                }
                ItemOptionsLine(stringResource(R.string.bookmarks), R.drawable.ic_bookmark) {
                    viewModel.showBookmarks.value = true
                    setExpanded(false)
                }
                ItemOptionsLine(stringResource(R.string.playlist_save), R.drawable.ic_addtoplaylist) {
                    viewModel.service?.let {
                        (activity as FragmentActivity).addToPlaylist(it.media)
                    }
                    setExpanded(false)
                }
                val playback = viewModel.service
                val chapters = playback?.getChapters(-1).orEmpty()
                if (playback != null && chapters.size > 1) {
                    if (settings.getBoolean(KEY_AUDIO_SHOW_CHAPTER_BUTTONS, true)) {
                        ItemOptionsLine(stringResource(R.string.previous_chapter), R.drawable.ic_previous_chapter) {
                            val index = playback.chapterIdx
                            val chapter = chapters.getOrNull(index)
                            if (chapter != null) {
                                playback.chapterIdx = if (chapter.timeOffset + 5_000 > playback.getTime())
                                    (index - 1).coerceAtLeast(0) else index
                            }
                            setExpanded(false)
                        }
                        ItemOptionsLine(stringResource(R.string.next_chapter), R.drawable.ic_next_chapter) {
                            if (playback.chapterIdx < chapters.lastIndex) playback.chapterIdx++
                            setExpanded(false)
                        }
                    }
                    ItemOptionsLine(stringResource(R.string.go_to_chapter), R.drawable.ic_chapter) {
                        SelectChapterDialog.newInstance().show((activity as FragmentActivity).supportFragmentManager, "select_chapter")
                        setExpanded(false)
                    }
                }
                if (viewModel.service?.playlistManager?.player?.canDoPassthrough() == true && settings.getString(KEY_AOUT, "0") != "2") {
                    val enabled = VLCOptions.isAudioDigitalOutputEnabled(settings)
                    ItemOptionsLine(
                        stringResource(R.string.audio_digital_title),
                        if (enabled) R.drawable.ic_passthrough_on else R.drawable.ic_passthrough,
                        enabled = enabled
                    ) {
                        val enabled = !VLCOptions.isAudioDigitalOutputEnabled(settings)
                        val toast by lazy(LazyThreadSafetyMode.NONE) { Toast.makeText(activity, "", Toast.LENGTH_SHORT) }
                        if (viewModel.service?.setAudioDigitalOutputEnabled(enabled) == true) {
                            VLCOptions.setAudioDigitalOutputEnabled(settings, enabled)
                            toast.setText(if (enabled) R.string.audio_digital_output_enabled else R.string.audio_digital_output_disabled)
                        } else
                            toast.setText(R.string.audio_digital_failed)
                        toast.show()
                        setExpanded(false)
                    }
                }
                ItemOptionsLine(stringResource(R.string.controls_setting), R.drawable.ic_audio_controls) {
                    onShowAudioControls()
                    setExpanded(false)
                }
            }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
fun TVAudioPlayerPreview() {
    VlcPreview { context ->
        org.videolan.medialibrary.MLContextTools.getInstance().setContext(context)
        val tracks = (1..5).map {
            StubMediaWrapper(
                it.toLong(), "file:///track$it.mp3", 0L, 0f, 300000L,
                MediaWrapper.TYPE_AUDIO,
                "Track $it", "track$it.mp3", 1L, 1L, "Sample Artist", "Genre",
                1L, "Sample Album", "Sample Artist", 0, 0, "", 0, 0, it, 1,
                0L, 0L, false, false, 2024, true, 0L
            ).apply { tag = "tag_$it" }
        }

        val mockPlaylistModel = remember {
            object : PlaylistModel() {
                override val artist: String = "Sample Artist"
                override val album: String = "Sample Album"
                override val currentMediaWrapper: MediaWrapper = tracks[0]
            }.apply {
                dataset.value = tracks.toMutableList()
                progress.value = PlaybackProgress(30000L, 300000L, "00:30", "05:00")
                speed.value = 1.0f
                playerState.value = PlayerState(true, "Track 1", "Sample Artist")
            }
        }

        TVAudioPlayer(playlistModel = mockPlaylistModel)
    }
}
