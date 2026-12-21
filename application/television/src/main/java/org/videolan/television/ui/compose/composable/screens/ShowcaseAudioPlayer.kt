package org.videolan.television.ui.compose.composable.screens

import android.net.Uri
import android.support.v4.media.session.PlaybackStateCompat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.videolan.television.R
import org.videolan.television.metadata.ArtworkPalette
import org.videolan.television.showcase.ShowcaseAudio
import org.videolan.television.showcase.TvShowcaseCatalog
import org.videolan.television.showcase.TvShowcaseCatalogProvider
import org.videolan.television.showcase.rememberTvShowcaseCatalog
import org.videolan.television.ui.compose.theme.CinemaTextPrimary

@Composable
internal fun ShowcaseAudioPlayer(id: String, onBack: () -> Unit, onPlayFile: (Uri) -> Unit) {
    val catalog = rememberTvShowcaseCatalog()
    val context = LocalContext.current
    val audio = remember(catalog, id) { catalog.audio(id) }
    var checked by rememberSaveable(id) { mutableStateOf(false) }

    LaunchedEffect(audio) {
        if (audio != null && !checked) {
            val source = catalog.audioDemoUri(context)
            checked = true
            if (source != null) onPlayFile(source)
        }
    }
    if (audio == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (!catalog.enabled && TvShowcaseCatalogProvider.create != null) CircularProgressIndicator()
            else Text(stringResource(R.string.unknown_error), color = CinemaTextPrimary)
        }
        return
    }
    ShowcaseAudioContent(id, audio, catalog, onBack)
}

@Composable
private fun ShowcaseAudioContent(id: String, audio: ShowcaseAudio, catalog: TvShowcaseCatalog, onBack: () -> Unit) {
    var selected by rememberSaveable(id) { mutableIntStateOf(audio.initialIndex) }
    var position by rememberSaveable(id) { mutableLongStateOf(if (audio.initialIndex == 0) 138_000 else 0) }
    var playing by rememberSaveable(id) { mutableStateOf(true) }
    var shuffle by rememberSaveable(id) { mutableStateOf(false) }
    var repeat by rememberSaveable(id) { mutableIntStateOf(PlaybackStateCompat.REPEAT_MODE_NONE) }
    var tab by rememberSaveable(id) { mutableStateOf(AudioTab.Queue) }
    var equalizer by rememberSaveable(id) { mutableStateOf(false) }
    var preset by rememberSaveable(id) { mutableLongStateOf(0L) }
    val tracks = audio.tracks
    val track = tracks[selected]
    val artwork = catalog.artwork(track.art, hero = true)
    val queue = rememberLazyListState()

    fun select(index: Int) {
        selected = index
        position = 0
        playing = true
    }

    fun advance(delta: Int, manual: Boolean) {
        val candidate = selected + delta
        when {
            !manual && repeat == PlaybackStateCompat.REPEAT_MODE_ONE -> position = 0
            shuffle && tracks.size > 1 -> select((tracks.indices - selected).random())
            candidate in tracks.indices -> select(candidate)
            manual || repeat == PlaybackStateCompat.REPEAT_MODE_ALL -> select(if (delta > 0) 0 else tracks.lastIndex)
            else -> playing = false
        }
    }

    LaunchedEffect(playing, selected) {
        val startedTrack = selected
        while (playing && selected == startedTrack) {
            delay(1_000L)
            position = (position + 1_000L).coerceAtMost(track.lengthMs)
            if (position >= track.lengthMs) advance(1, false)
        }
    }
    LaunchedEffect(tab, selected) {
        if (tab == AudioTab.Queue && queue.layoutInfo.visibleItemsInfo.none { it.index == selected }) {
            queue.scrollToItem(selected.coerceAtMost(tracks.lastIndex))
        }
    }

    CinemaAudioPlayer(
        track.title, "${track.artist} · ${track.album}", "FLAC · 24-bit / 96kHz", artwork?.image,
        artwork?.lighting ?: ArtworkPalette.defaultLighting,
        CinemaAudioTransport(
            playing, shuffle, repeat, { shuffle = !shuffle }, { advance(-1, true) },
            {
                if (!playing && position >= track.lengthMs) position = 0
                playing = !playing
            },
            { advance(1, true) }, { repeat = nextAudioRepeat(repeat) },
        ),
        tab, { tab = it }, onBack,
        progress = { AudioTimeline(position, track.lengthMs, it, onSeek = { position = it }) },
        panel = { tabs, pane, play ->
            when (tab) {
                AudioTab.Queue -> LazyColumn(
                    Modifier.fillMaxSize().focusRequester(pane).focusRestorer().focusGroup(), state = queue,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 5.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    itemsIndexed(tracks, key = { _, item -> item.id }, contentType = { _, _ -> "audio-track" }) { index, item ->
                        CinemaAudioQueueRow(
                            item.title, item.artist, item.lengthMs, catalog.artwork(item.art)?.image,
                            current = selected == index,
                            modifier = Modifier.fillMaxWidth().focusProperties {
                                if (index == 0) up = tabs
                                left = play
                            },
                        ) { select(index) }
                    }
                }
                AudioTab.Lyrics -> AudioLyricsPanel(track.lyrics, track.title, track.album, tabs, pane, play)
                AudioTab.Equalizer -> AudioEqualizerPanel(equalizer, listOf(
                    AudioPreset(0, stringResource(R.string.tv_audio_eq_flat)),
                    AudioPreset(1, stringResource(R.string.tv_audio_eq_warm)),
                    AudioPreset(2, stringResource(R.string.tv_audio_eq_vocal)),
                ), preset, tabs, pane, play, onToggle = { equalizer = !equalizer }, onSelect = { preset = it })
            }
        },
    )
}
