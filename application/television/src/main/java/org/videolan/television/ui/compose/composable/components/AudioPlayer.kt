/*
 * ************************************************************************
 *  AudioPlayer.kt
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

package org.videolan.television.ui.compose.composable.components

import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import org.videolan.medialibrary.Tools
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.medialibrary.stubs.StubMediaWrapper
import org.videolan.television.R
import org.videolan.television.ui.AudioPlayerActivity
import org.videolan.television.ui.compose.theme.CinemaCopper
import org.videolan.television.ui.compose.theme.CinemaDepth
import org.videolan.television.ui.compose.theme.VlcTVTheme
import org.videolan.television.ui.compose.utils.LocalMainContentFocusRequester
import org.videolan.television.ui.compose.utils.VlcPreview
import org.videolan.television.ui.compose.utils.rememberAudioCoverBitmap
import org.videolan.television.util.KEY_AUDIO_PLAYER_PINNED
import org.videolan.television.util.TvSettings
import org.videolan.television.util.tvAudioTitle
import org.videolan.tools.Settings
import org.videolan.tools.putSingle
import org.videolan.vlc.media.MediaUtils
import org.videolan.vlc.media.PlaylistManager
import org.videolan.vlc.viewmodels.PlaybackProgress
import org.videolan.vlc.viewmodels.PlayerState
import org.videolan.vlc.viewmodels.PlaylistModel

private val AudioDockWidth: Dp
    @Composable get() = VlcTVTheme.dimens.miniPlayerWidth
private val AudioDockBottom = 22.dp
private val AudioDockEnd = 36.dp
internal val AudioDockBottomInset = 64.dp
internal val AudioDockSideInset: Dp
    @Composable get() = AudioDockWidth + AudioDockEnd + 12.dp

@Composable
fun AudioPlayer(
    modifier: Modifier = Modifier,
    playlistModel: PlaylistModel = viewModel(),
    capsuleFocus: FocusRequester = remember { FocusRequester() },
    onExpandedChange: (Boolean) -> Unit = {},
) {
    val activity = LocalActivity.current
    val visible = PlaylistManager.showAudioPlayer.observeAsState()
    val progress = playlistModel.progress.observeAsState()
    val playerState = playlistModel.playerState.observeAsState()
    val currentMedia = PlaylistManager.currentPlayedMedia.observeAsState()
    val isPinned = TvSettings.audioPlayerPinned.observeAsState(false)

    AudioPlayer(
        modifier = modifier,
        visible = visible.value == true,
        isPinned = isPinned.value,
        progress = { progress.value },
        playerState = playerState.value,
        currentMedia = currentMedia.value,
        serviceCoverArt = playlistModel.service?.coverArt,
        serviceTitle = playlistModel.service?.title,
        serviceArtist = playlistModel.service?.artist,
        onStop = { MediaUtils.stop(activity!!) },
        onOpenFull = { activity?.startActivity(Intent(activity, AudioPlayerActivity::class.java)) },
        onJump = { forward -> playlistModel.jump(forward = forward, long = false, activity!!) },
        onPrevious = { playlistModel.previous() },
        onNext = { playlistModel.next() },
        onTogglePlayPause = { playlistModel.togglePlayPause() },
        onPinToggled = { pinned ->
            TvSettings.audioPlayerPinned.postValue(pinned)
            Settings.getInstance(activity!!).putSingle(KEY_AUDIO_PLAYER_PINNED, pinned)
        },
        capsuleFocus = capsuleFocus,
        onExpandedChange = onExpandedChange,
    )
}

@Composable
private fun AudioPlayer(
    modifier: Modifier = Modifier,
    visible: Boolean,
    isPinned: Boolean = false,
    progress: () -> PlaybackProgress?,
    playerState: PlayerState?,
    currentMedia: MediaWrapper?,
    serviceCoverArt: String?,
    serviceTitle: String?,
    serviceArtist: String?,
    onStop: () -> Unit,
    onOpenFull: () -> Unit,
    onJump: (Boolean) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onPinToggled: (Boolean) -> Unit,
    capsuleFocus: FocusRequester = remember { FocusRequester() },
    onExpandedChange: (Boolean) -> Unit = {},
    forceExpanded: Boolean = false,
) {
    val mainContent = LocalMainContentFocusRequester.current
    val playPause = remember { FocusRequester() }
    var open by remember(visible) { mutableStateOf(forceExpanded) }
    var panelFocused by remember { mutableStateOf(false) }
    var restoreCapsule by remember { mutableStateOf(false) }
    var focusPanel by remember { mutableStateOf(false) }
    val expanded = visible && (open || isPinned)
    val cover = rememberAudioCoverBitmap(serviceCoverArt ?: currentMedia?.artworkMrl, 512)
    val title = tvAudioTitle(currentMedia?.uri?.encodedPath, serviceTitle, playerState?.title, currentMedia?.title)

    fun collapse() {
        restoreCapsule = true
        open = false
        if (isPinned) onPinToggled(false)
    }

    SideEffect { onExpandedChange(expanded) }
    BackHandler(expanded && panelFocused) { collapse() }
    LaunchedEffect(expanded, visible) {
        withFrameNanos { }
        if (expanded && focusPanel) {
            playPause.requestFocus()
            focusPanel = false
        } else if (visible && !expanded && restoreCapsule) {
            capsuleFocus.requestFocus()
            restoreCapsule = false
        } else if (!visible && panelFocused) {
            mainContent.requestFocus()
        }
    }

    BoxWithConstraints(modifier.fillMaxSize()) {
        if (visible && !expanded) {
            CinemaButton(
                onClick = {
                    focusPanel = true
                    open = true
                },
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = AudioDockEnd, bottom = AudioDockBottom)
                    .focusRequester(capsuleFocus).widthIn(max = AudioDockWidth).height(38.dp),
            ) {
                Row(
                    Modifier.padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DockArtwork(cover, Modifier.size(27.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            title.ifBlank { stringResource(R.string.open_audio_player) },
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        LinearProgressIndicator(
                            progress = { progress().fraction() },
                            modifier = Modifier.fillMaxWidth().height(2.dp),
                            color = CinemaCopper,
                            trackColor = CinemaCopper.copy(alpha = .22f),
                            drawStopIndicator = {},
                        )
                    }
                    if (playerState?.playing == true) {
                        MiniVisualizer(color = LocalContentColor.current, isPlaying = true)
                    }
                }
            }
        }
        val coverSize = (maxHeight - 268.dp).coerceIn(44.dp, 144.dp)
        AnimatedVisibility(
            visible = expanded,
            modifier = Modifier.align(Alignment.CenterEnd).padding(top = 76.dp, end = AudioDockEnd, bottom = AudioDockBottom)
                .onFocusChanged { panelFocused = it.hasFocus }.focusGroup(),
            enter = slideInHorizontally(tween(200)) { it } + fadeIn(tween(160)),
            exit = slideOutHorizontally(tween(180)) { it } + fadeOut(tween(140)),
        ) {
            AudioPlayerExpanded(
                progress, playerState, title, serviceArtist, cover, coverSize,
                onClose = ::collapse,
                onStop = {
                    mainContent.requestFocus()
                    onStop()
                },
                onOpenFull = onOpenFull,
                onJump = onJump, onPrevious = onPrevious, onNext = onNext, onTogglePlayPause = onTogglePlayPause,
                isPinned = isPinned, onPinToggled = {
                    open = true
                    onPinToggled(it)
                },
                playPauseFocusRequester = playPause,
            )
        }
    }
}

@Composable
private fun DockArtwork(cover: Bitmap?, modifier: Modifier) {
    val clipped = modifier.clip(RoundedCornerShape(8.dp))
    if (cover != null) Image(cover.asImageBitmap(), null, clipped, contentScale = ContentScale.Crop)
    else Icon(painterResource(R.drawable.ic_song_big), null, clipped)
}

@Composable
private fun AudioPlayerExpanded(
    progress: () -> PlaybackProgress?,
    playerState: PlayerState?,
    serviceTitle: String,
    serviceArtist: String?,
    coverBitmap: Bitmap?,
    coverSize: Dp,
    onClose: () -> Unit,
    onStop: () -> Unit,
    onOpenFull: () -> Unit,
    onJump: (Boolean) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onTogglePlayPause: () -> Unit,
    isPinned: Boolean,
    onPinToggled: (Boolean) -> Unit,
    playPauseFocusRequester: FocusRequester,
) {

    GlassSurface(
        radius = 22.dp,
        modifier = Modifier.width(AudioDockWidth).fillMaxHeight(),
    ) {
        Column(
            Modifier.fillMaxSize().background(CinemaDepth.copy(alpha = .86f), RoundedCornerShape(22.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(Modifier.fillMaxWidth().focusGroup(), horizontalArrangement = Arrangement.SpaceBetween) {
                LabeledIconButton(label = stringResource(R.string.close), vectorImage = Icons.Outlined.Close,
                    focusHeight = 38.dp, onClick = onClose)
                LabeledIconButton(label = stringResource(R.string.stop), vectorImage = Icons.Filled.Stop,
                    focusHeight = 38.dp, onClick = onStop)
                LabeledIconButton(
                    label = stringResource(if (isPinned) R.string.unpin_audio_player else R.string.pin_audio_player),
                    vectorImage = if (isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                    focusHeight = 38.dp, selected = isPinned,
                ) { onPinToggled(!isPinned) }
                LabeledIconButton(label = stringResource(R.string.open_audio_player), vectorImage = Icons.Outlined.OpenInFull,
                    focusHeight = 38.dp, onClick = onOpenFull)
            }

            Spacer(Modifier.weight(1f))
            DockArtwork(coverBitmap, Modifier.size(coverSize))

            Text(
                serviceTitle,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth(),
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center
            )
            Text(
                serviceArtist.orEmpty(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth(),
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.labelMedium,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.weight(1F))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
            ) {
                Spacer(modifier = Modifier.weight(1F))
                LabeledIconButton(pluralStringResource(R.plurals.talkback_action_rewind, Settings.audioJumpDelay, Settings.audioJumpDelay), painterResource = painterResource(R.drawable.ic_player_rewind_10), customImage = {  tint ->
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painterResource(R.drawable.ic_player_rewind_10),
                            contentDescription = pluralStringResource(R.plurals.talkback_action_rewind, Settings.audioJumpDelay, Settings.audioJumpDelay),
                            tint = tint
                        )
                        Text(Settings.audioJumpDelay.toString(), fontSize = 7.sp, color = tint)
                    }
                }) {
                    onJump(false)
                }
                LabeledIconButton(
                    pluralStringResource(R.plurals.talkback_action_forward, Settings.audioJumpDelay, Settings.audioJumpDelay),
                    painterResource = painterResource(R.drawable.ic_player_forward_10),
                    focusHeight = 38.dp,
                    customImage = {  tint ->
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painterResource(R.drawable.ic_player_forward_10),
                                contentDescription = pluralStringResource(R.plurals.talkback_action_forward, Settings.audioJumpDelay, Settings.audioJumpDelay),
                                tint = tint
                            )
                            Text(Settings.audioJumpDelay.toString(), fontSize = 7.sp, color = tint)
                        }
                    }
                ) {
                    onJump(true)
                }
                Spacer(modifier = Modifier.weight(1F))
            }
            AudioPlayerTimes(progress)
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth(),
                progress = { progress().fraction() },
                drawStopIndicator = {}
            )
            Row(
                modifier = Modifier
                    .padding(bottom = 8.dp)
                    .fillMaxWidth()
            ) {
                Spacer(modifier = Modifier.weight(1F))
                LabeledIconButton(
                    label = stringResource(R.string.previous),
                    painterResource = painterResource(R.drawable.ic_previous),
                    modifier = Modifier
                        .padding(vertical = 4.dp),
                ) {
                    onPrevious()
                }

                val playPauseString = if (playerState?.playing == true) stringResource(R.string.pause) else stringResource(R.string.play)
                LabeledIconButton(
                    playPauseString,
                    painterResource = painterResource(R.drawable.ic_player_forward_10),
                    modifier = Modifier
                        .focusRequester(focusRequester = playPauseFocusRequester)
                        .padding(vertical = 4.dp),
                    customImage = { tint ->
                        PlayPause(
                            atEnd = playerState?.playing == true,
                            tint = tint
                        )
                    }) {
                    onTogglePlayPause()
                }
                LabeledIconButton(
                    label = stringResource(R.string.next),
                    painterResource = painterResource(R.drawable.ic_next),
                    modifier = Modifier
                        .padding(vertical = 4.dp),
                ) {
                    onNext()
                }
                Spacer(modifier = Modifier.weight(1F))
            }
        }
    }
}

/**
 * Elapsed and total times, in their own scope as they change on every progress update
 */
@Composable
private fun AudioPlayerTimes(progress: () -> PlaybackProgress?) {
    val current = progress()
    Row(
        modifier = Modifier
            .fillMaxWidth()
    ) {
        Text(
            Tools.millisToString(current?.time ?: 0),
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.labelMedium
        )
        Spacer(modifier = Modifier.weight(1F))
        Text(
            Tools.millisToString(current?.length ?: 0),
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.labelMedium
        )
    }
}

private fun PlaybackProgress?.fraction() = if (this != null && length > 0) (time.toFloat() / length).coerceIn(0F, 1F) else 0F

@Preview(device = "id:tv_1080p")
@Composable
private fun AudioPlayerPreview() {
    val media = StubMediaWrapper(
        1L, "file:///track.mp3", 0L, 0f, 300000L,
        MediaWrapper.TYPE_AUDIO,
        "Title", "track.mp3", 1L, 1L, "Artist", "Genre",
        1L, "Album", "Artist", 0, 0, "", 0, 0, 1, 1,
        0L, 0L, false, false, 2024, true, 0L
    )
    VlcPreview {
        Row(Modifier.fillMaxSize()) {
            AudioPlayer(
                visible = true,
                progress = { PlaybackProgress(time = 10000, length = 30000) },
                playerState = PlayerState(playing = true, title = "Title", artist = "Artist"),
                currentMedia = media,
                serviceCoverArt = null,
                serviceTitle = "Title",
                serviceArtist = "Artist",
                onStop = {},
                onOpenFull = {},
                onJump = {},
                onPrevious = {},
                onNext = {},
                onTogglePlayPause = {},
                onPinToggled = {},
                forceExpanded = true
            )
            Spacer(modifier = Modifier.weight(1f))
        }
    }
}
