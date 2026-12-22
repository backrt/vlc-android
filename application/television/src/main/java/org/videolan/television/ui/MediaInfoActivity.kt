/*
 * ************************************************************************
 *  MediaInfoActivity.kt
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

package org.videolan.television.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import org.videolan.television.ui.compose.composable.components.cinemaAtmosphere
import org.videolan.television.ui.compose.composable.components.CinemaDialogAction
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import org.videolan.libvlc.interfaces.IMedia
import org.videolan.medialibrary.Tools
import org.videolan.medialibrary.interfaces.media.Album
import org.videolan.medialibrary.interfaces.media.Artist
import org.videolan.medialibrary.interfaces.media.Genre
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.medialibrary.interfaces.media.Playlist
import org.videolan.television.R
import org.videolan.television.showcase.TvShowcaseCatalogProvider
import org.videolan.television.showcase.playDemoOrShowSelection
import org.videolan.television.showcase.rememberTvShowcaseCatalog
import org.videolan.television.showcase.showSelection
import org.videolan.television.ui.compose.composable.screens.DetailHeader
import org.videolan.television.ui.compose.composable.screens.DetailTile
import org.videolan.television.ui.compose.composable.screens.MediaInfoPanel
import org.videolan.television.ui.compose.composable.screens.MediaInfoScreen
import org.videolan.television.ui.compose.theme.VlcTVTheme
import org.videolan.television.viewmodel.MediaInfoUiState
import org.videolan.television.viewmodel.MediaInfoViewModel
import org.videolan.television.viewmodel.resumeProgress
import org.videolan.vlc.PlaybackService
import org.videolan.vlc.media.MediaUtils
import java.util.Locale

@AndroidEntryPoint
class MediaInfoActivity : DefaultTvActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val showcaseId = intent.getStringExtra(EXTRA_SHOWCASE_ID)
        val itemId = intent.getLongExtra(EXTRA_ITEM_ID, -1L)
        val itemType = intent.getIntExtra(EXTRA_ITEM_TYPE, -1)

        setContent {
            VlcTVTheme(cinema = true) {
                if (showcaseId != null) ShowcaseInfoRoot(showcaseId, this)
                else if (itemId < 0 || itemType < 0) MediaInfoStatus(loading = false, onBack = ::finish)
                else MediaInfoRoot(itemId, itemType, this)
            }
        }
    }

    companion object {
        const val EXTRA_ITEM_ID = "item_id"
        const val EXTRA_ITEM_TYPE = "item_type"
        private const val EXTRA_SHOWCASE_ID = "showcase_item_id"

        fun start(context: Context, itemId: Long, itemType: Int) {
            context.startActivity(Intent(context, MediaInfoActivity::class.java)
                .putExtra(EXTRA_ITEM_ID, itemId)
                .putExtra(EXTRA_ITEM_TYPE, itemType))
        }

        internal fun startShowcase(context: Context, itemId: String) {
            context.startActivity(Intent(context, MediaInfoActivity::class.java)
                .putExtra(EXTRA_SHOWCASE_ID, itemId))
        }
    }
}

@Composable
private fun MediaInfoRoot(itemId: Long, itemType: Int, activity: MediaInfoActivity) {
    val viewModel: MediaInfoViewModel = hiltViewModel()
    LaunchedEffect(itemId, itemType) { viewModel.setup(itemId, itemType) }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    when (val state = uiState) {
        MediaInfoUiState.Loading -> MediaInfoStatus(loading = true, onBack = activity::finish)
        MediaInfoUiState.Error -> MediaInfoStatus(loading = false, onBack = activity::finish)
        is MediaInfoUiState.Success -> RealMediaInfo(state, activity, viewModel)
    }
}

@Composable
private fun RealMediaInfo(state: MediaInfoUiState.Success, activity: MediaInfoActivity, viewModel: MediaInfoViewModel) {
    val item = state.item
    val media = item as? MediaWrapper
    val service by PlaybackService.serviceFlow.collectAsStateWithLifecycle()
    val duration = state.presentation.durationMs?.let(Tools::millisToString)
    val playing = service?.takeIf { media != null && it.currentMediaWrapper?.uri == media.uri }
    val art = remember(state.cover) { state.cover?.asImageBitmap() }
    var playbackRevision by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { playbackRevision++ }
    val currentChapters = remember(playing, media?.uri, state.loadingTracks, playbackRevision) {
        playing?.getChapters(-1).orEmpty()
    }
    val chapters = currentChapters.mapIndexed { index, chapter ->
        DetailTile(
            key = "chapter:$index",
            title = chapter.name?.takeIf { it.isNotBlank() }
                ?: stringResource(R.string.tv_detail_chapter_number, index + 1),
            timestamp = DateUtils.formatElapsedTime(chapter.timeOffset.coerceAtLeast(0L) / 1000), image = art,
        )
    }
    val related = remember(state.related) {
        state.related.map { DetailTile("related:${it.id}", it.title.orEmpty(), media = it) }
    }

    val videoTrack = state.tracks.firstOrNull { it.type == IMedia.Track.Type.Video && it.width > 0 && it.height > 0 }
    val audioCodec = state.tracks.firstOrNull { it.type == IMedia.Track.Type.Audio }?.codec?.trim()
    val specs = listOfNotNull(
        state.presentation.year?.toString(),
        duration,
        when {
            videoTrack?.width == 3840 && videoTrack.height == 2160 -> "4K UHD"
            videoTrack != null -> "${videoTrack.width}×${videoTrack.height}"
            else -> state.presentation.resolution
        },
        when (audioCodec?.lowercase(Locale.ROOT)) {
            "truehd", "mlpa" -> "TrueHD"
            "a52", "ac-3", "ac3" -> "AC-3"
            "ec-3", "eac3" -> "E-AC-3"
            "dts", "dtsc" -> "DTS"
            else -> null
        },
        state.externalSubtitles.takeIf { it.isNotEmpty() }?.let {
            stringResource(R.string.tv_detail_external_subtitle, it.joinToString(" / "))
        },
    ).joinToString("  ·  ")
    val size = state.fileSize.takeIf { it > 0 }?.let { Formatter.formatShortFileSize(activity, it) }
    val breadcrumb = when (item) {
        is Artist -> stringResource(R.string.artists)
        is Album -> stringResource(R.string.albums)
        is Genre -> stringResource(R.string.genres)
        is Playlist -> stringResource(R.string.playlists)
        else -> if (media?.type == MediaWrapper.TYPE_AUDIO) stringResource(R.string.audio)
        else stringResource(R.string.tv_detail_video_library)
    }
    val section = listOfNotNull(breadcrumb, media?.genre?.takeIf { it.isNotBlank() }).joinToString("  /  ")
    val header = DetailHeader(
        title = state.presentation.title,
        breadcrumb = section,
        originalTitle = state.originalTitle,
        specifications = specs,
        synopsis = state.presentation.synopsis,
        source = listOfNotNull(state.source, size).joinToString("  ·  "),
        artwork = art,
        resume = media?.resumeProgress != null,
        favorite = state.favorite,
    )

    fun play(fromStart: Boolean = false) {
        if (media != null) {
            if (fromStart) media.addFlags(MediaWrapper.MEDIA_FROM_START)
            MediaUtils.openMedia(activity, media)
        } else MediaUtils.playTracks(activity, item, 0)
    }

    var showPanel by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val tracksFocus = remember { FocusRequester() }
    val infoFocus = remember { FocusRequester() }
    MediaInfoScreen(
        header, chapters, related,
        onBack = activity::finish,
        onPlay = { play() },
        onPlayFromStart = if (media != null) ({ play(fromStart = true) }) else null,
        onTracks = media?.let { { showPanel = true } },
        onFavorite = viewModel::toggleFavorite,
        onInfo = { showPanel = false },
        tracksFocus = tracksFocus, infoFocus = infoFocus,
        onTile = { tile ->
            val sibling = tile.media
            if (sibling != null) MediaInfoActivity.start(activity, sibling.id, sibling.itemType)
            else if (playing?.currentMediaWrapper?.uri == media?.uri && playing != null) {
                tile.key.substringAfter(':').toIntOrNull()?.let { playing.chapterIdx = it }
            }
        },
        loadArtwork = { viewModel.loadArtwork(it, pixels = 480, allowFallback = false) },
    )
    showPanel?.let { tracksOnly ->
        val counts = listOfNotNull(
            state.albumCount?.let { "${stringResource(R.string.albums)}  $it" },
            state.trackCount?.let { "${stringResource(R.string.tracks)}  $it" },
        )
        MediaInfoPanel(
            header, state.tracks, tracksOnly, state.loadingTracks, extraInfo = counts,
            playback = service?.takeIf { media != null && it.currentMediaWrapper?.uri == media.uri },
            onDismiss = { showPanel = null },
            returnFocus = if (tracksOnly) tracksFocus else infoFocus,
            onDownload = media?.takeIf { it.type == MediaWrapper.TYPE_VIDEO }?.let {
                {
                    showPanel = null
                    MediaUtils.getSubs(activity, it)
                }
            },
            onOpenPlayer = if (media?.type == MediaWrapper.TYPE_VIDEO && playing == null) {
                {
                    showPanel = null
                    play()
                }
            } else null,
        )
    }
}

@Composable
private fun ShowcaseInfoRoot(id: String, activity: MediaInfoActivity) {
    val catalog = rememberTvShowcaseCatalog()
    if (!catalog.enabled) {
        MediaInfoStatus(loading = TvShowcaseCatalogProvider.create != null, onBack = activity::finish)
        return
    }
    val detail = remember(catalog, id) { catalog.detail(id) }
    if (detail == null) {
        MediaInfoStatus(loading = false, onBack = activity::finish)
        return
    }
    val movie = detail.movie
    var favorite by rememberSaveable(id) { mutableStateOf(false) }
    var info by rememberSaveable(id) { mutableStateOf(false) }
    val header = DetailHeader(
        title = movie.title, originalTitle = movie.originalTitle?.uppercase(Locale.ROOT),
        breadcrumb = "${stringResource(R.string.tv_detail_video_library)}  /  ${detail.genre}",
        specifications = detail.specifications, synopsis = movie.synopsis,
        source = "${detail.location}  ·  ${detail.size}", artwork = catalog.artwork(movie.art, hero = true)?.image,
        resume = movie.progress != null, favorite = favorite,
    )
    val chapters = remember(detail, catalog) {
        detail.chapters.mapIndexed { index, chapter ->
            DetailTile("chapter:$index", chapter.title, timestamp = chapterTimestamp(chapter.timeMs),
                image = catalog.artwork(chapter.art)?.image)
        }
    }
    val related = remember(detail, catalog) {
        detail.related.map { DetailTile(it.id, it.title, it.detail, image = catalog.artwork(it.art)?.image) }
    }
    val scope = rememberCoroutineScope()
    MediaInfoScreen(
        header, chapters, related, onBack = activity::finish,
        onPlay = { scope.launch { catalog.playDemoOrShowSelection(activity, movie.title) } },
        onPlayFromStart = { scope.launch { catalog.playDemoOrShowSelection(activity, movie.title, fromStart = true) } },
        onTracks = { catalog.showSelection(activity, movie.title) },
        onFavorite = { favorite = !favorite }, onInfo = { info = true },
        onTile = {
            if (it.timestamp != null) catalog.showSelection(activity, it.title)
            else MediaInfoActivity.startShowcase(activity, it.key)
        },
    )
    if (info) MediaInfoPanel(header, emptyList(), tracksOnly = false, onDismiss = { info = false })
}

@Composable
private fun MediaInfoStatus(loading: Boolean, onBack: () -> Unit) {
    val back = remember { FocusRequester() }
    Box(Modifier.fillMaxSize().cinemaAtmosphere(), contentAlignment = Alignment.Center) {
        if (loading) CircularProgressIndicator()
        else Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(stringResource(R.string.tv_brand_material_unavailable), style = MaterialTheme.typography.titleLarge)
            CinemaDialogAction(stringResource(R.string.tv_detail_back), onBack, Modifier.focusRequester(back), primary = true)
        }
    }
    LaunchedEffect(loading) {
        if (!loading) back.requestFocus()
    }
}

private fun chapterTimestamp(positionMs: Long): String {
    val minutes = positionMs / 60_000L
    return String.format(Locale.ROOT, "%02d:%02d", minutes / 60, minutes % 60)
}
