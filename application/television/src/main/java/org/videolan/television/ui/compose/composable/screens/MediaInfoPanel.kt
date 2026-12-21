package org.videolan.television.ui.compose.composable.screens

import org.videolan.television.ui.compose.theme.CinemaGlass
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.videolan.libvlc.interfaces.IMedia
import org.videolan.television.R
import org.videolan.television.ui.compose.composable.components.CinemaAction
import org.videolan.television.ui.compose.composable.components.GlassSurface
import org.videolan.television.ui.compose.theme.CinemaTextMuted
import org.videolan.television.ui.compose.theme.CinemaTextPrimary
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
) {
    val close = remember { FocusRequester() }
    val audio = remember(playback) { playback?.audioTracks.orEmpty() }
    val subtitles = remember(playback) { playback?.spuTracks.orEmpty() }
    var currentAudio by remember(playback) { mutableStateOf(playback?.audioTrack) }
    var currentSubtitle by remember(playback) { mutableStateOf(playback?.spuTrack) }
    val rawTracks = if (tracksOnly) parsed.filter { it.type != IMedia.Track.Type.Video } else parsed

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        CompositionLocalProvider(LocalContentColor provides CinemaTextPrimary) {
            GlassSurface(radius = 20.dp, modifier = Modifier.widthIn(max = 580.dp).fillMaxWidth(.9f), subtle = true) {
                Column(Modifier.background(PanelBackground).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                        if (tracksOnly && onDownload != null) CinemaAction(R.string.download_subtitles, null, onClick = onDownload)
                        if (tracksOnly && onOpenPlayer != null) CinemaAction(R.string.tv_detail_select_in_player, null, onClick = onOpenPlayer)
                        CinemaAction(R.string.close, null, Modifier.focusRequester(close), onClick = onDismiss)
                    }
                }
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
            .focusable().padding(12.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            values.forEach { Text(it, color = CinemaTextMuted, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

private val PanelEntryShape = RoundedCornerShape(10.dp)
private val PanelFocus = CinemaFocusGlass.copy(alpha = .16f)
private val PanelBackground = CinemaGlass.copy(alpha = .90f)
