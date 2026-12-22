package org.videolan.television.ui.compose.composable.screens

import org.videolan.television.ui.compose.composable.components.cinemaEdgeBoundary
import org.videolan.television.ui.compose.composable.components.cinemaHorizontalEdges
import org.videolan.television.ui.compose.composable.components.CinemaDialog
import org.videolan.television.ui.compose.composable.components.CinemaDialogAction
import androidx.compose.foundation.border
import androidx.compose.ui.text.style.TextOverflow
import org.videolan.television.ui.compose.theme.CinemaFocusRim
import org.videolan.television.ui.compose.theme.CinemaFocusGlass
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.videolan.libvlc.interfaces.IMedia
import org.videolan.television.R
import org.videolan.television.ui.compose.composable.components.CinemaAction
import org.videolan.television.ui.compose.theme.CinemaTextMuted
import org.videolan.television.viewmodel.TrackData
import org.videolan.vlc.PlaybackService
import org.videolan.vlc.util.LocaleUtil

@Composable
internal fun MediaInfoPanel(
    header: DetailHeader,
    parsed: List<TrackData>,
    tracksOnly: Boolean,
    loading: Boolean = false,
    extraInfo: List<String> = emptyList(),
    playback: PlaybackService? = null,
    onDismiss: () -> Unit,
    onDownload: (() -> Unit)? = null,
    onOpenPlayer: (() -> Unit)? = null,
    returnFocus: FocusRequester? = null,
) {
    val close = remember { FocusRequester() }
    val audio = remember(playback) { playback?.audioTracks.orEmpty() }
    val subtitles = remember(playback) { playback?.spuTracks.orEmpty() }
    var currentAudio by remember(playback) { mutableStateOf(playback?.audioTrack) }
    var currentSubtitle by remember(playback) { mutableStateOf(playback?.spuTrack) }
    val rawTracks = if (tracksOnly) parsed.filter { it.type != IMedia.Track.Type.Video } else parsed

    CinemaDialog(onDismiss, maxWidth = 580.dp, restoreFocus = returnFocus) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        stringResource(if (tracksOnly) R.string.tv_detail_tracks else R.string.info),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    LazyColumn(
                        Modifier.fillMaxWidth().heightIn(max = 275.dp),
                        contentPadding = PaddingValues(vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (!tracksOnly) item {
                            PanelEntry(header.title,
                                listOfNotNull(header.specifications, header.source).filter(String::isNotBlank) + extraInfo)
                        }
                        if (tracksOnly && playback != null) {
                            if (audio.isNotEmpty()) item {
                                Text(stringResource(R.string.track_audio), style = MaterialTheme.typography.titleMedium)
                            }
                            items(audio.toList(), key = { "audio:${it.getId()}" }) { track ->
                                CinemaAction(track.getName(), null, prominent = currentAudio == track.getId()) {
                                    playback.setAudioTrack(track.getId())
                                    currentAudio = playback.audioTrack
                                }
                            }
                            if (subtitles.isNotEmpty()) item {
                                Text(stringResource(R.string.track_text), style = MaterialTheme.typography.titleMedium)
                            }
                            items(subtitles.toList(), key = { "subtitle:${it.getId()}" }) { track ->
                                CinemaAction(track.getName(), null, prominent = currentSubtitle == track.getId()) {
                                    playback.setSpuTrack(track.getId())
                                    currentSubtitle = playback.spuTrack
                                }
                            }
                        }
                        if (!tracksOnly || playback == null || (audio.isEmpty() && subtitles.isEmpty())) {
                            items(rawTracks) { TrackEntry(it) }
                            if (tracksOnly && rawTracks.isEmpty()) item {
                                Text(stringResource(if (loading) R.string.loading else R.string.tv_detail_no_tracks),
                                    color = CinemaTextMuted, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                        if (tracksOnly && onDownload != null) CinemaAction(R.string.download_subtitles, null,
                            modifier = Modifier.cinemaHorizontalEdges(start = true, end = false, blockDown = true), onClick = onDownload)
                        if (tracksOnly && onOpenPlayer != null) CinemaAction(R.string.tv_detail_select_in_player, null,
                            modifier = Modifier.cinemaHorizontalEdges(start = onDownload == null, end = false, blockDown = true), onClick = onOpenPlayer)
                        CinemaDialogAction(stringResource(R.string.close), onDismiss, Modifier.focusRequester(close)
                            .cinemaHorizontalEdges(start = !tracksOnly || (onDownload == null && onOpenPlayer == null), end = true, blockDown = true))
                    }
                }
        LaunchedEffect(Unit) { close.requestFocus() }
    }
}

@Composable
private fun TrackEntry(track: TrackData) {
    val section = when (track.type) {
        IMedia.Track.Type.Video -> R.string.track_video
        IMedia.Track.Type.Audio -> R.string.track_audio
        IMedia.Track.Type.Text -> R.string.track_text
        else -> R.string.track_unknown
    }
    val values = buildList {
        if (track.codec.isNotBlank()) add("${stringResource(R.string.codec)}  ${track.codec}")
        if (!track.language.isNullOrBlank() && track.language != "und") {
            add("${stringResource(R.string.language)}  ${LocaleUtil.getLocaleName(track.language)}")
        }
        if (!track.description.isNullOrBlank()) add(track.description)
        if (track.bitrate > 0) add("${stringResource(R.string.bitrate)}  ${track.bitrate / 1000} kb/s")
        if (track.width > 0 && track.height > 0) {
            add("${stringResource(R.string.resolution)}  ${track.width}×${track.height}")
        }
        if (track.frameRateNum > 0 && track.frameRateDen > 0) {
            add("${stringResource(R.string.framerate)}  ${stringResource(R.string.framerate_value, track.frameRateNum / track.frameRateDen.toDouble())}")
        }
        if (track.channels > 0) add("${stringResource(R.string.channels)}  ${track.channels}")
        if (track.rate > 0) add("${stringResource(R.string.track_samplerate)}  ${track.rate} Hz")
    }
    PanelEntry(stringResource(section), values)
}

@Composable
private fun PanelEntry(title: String, values: List<String>) {
    var focused by remember { mutableStateOf(false) }
    Box(
        Modifier.fillMaxWidth().clip(PanelEntryShape)
            .onFocusChanged { focused = it.isFocused }
            .background(if (focused) PanelFocus else Color.Transparent)
            .border(if (focused) 2.5.dp else 0.dp, if (focused) CinemaFocusRim else Color.Transparent, PanelEntryShape)
            .cinemaEdgeBoundary().focusable().padding(12.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            values.forEach { Text(it, color = CinemaTextMuted, style = MaterialTheme.typography.bodyMedium,
                maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
    }
}

private val PanelEntryShape = RoundedCornerShape(10.dp)
private val PanelFocus = CinemaFocusGlass.copy(alpha = .16f)
