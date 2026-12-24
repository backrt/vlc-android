/*
 * ************************************************************************
 *  SearchScreen.kt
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
import org.videolan.television.ui.compose.composable.lists.CinemaNativeShelf
import org.videolan.television.ui.compose.composable.lists.LeanbackVerticalShelves
import org.videolan.television.ui.compose.composable.lists.rememberCinemaShelvesMemory
import org.videolan.television.ui.compose.composable.lists.tryCinemaFocus
import org.videolan.television.ui.compose.composable.lists.catalogArtwork
import org.videolan.television.ui.compose.composable.lists.shelfCard
import org.videolan.television.ui.compose.composable.lists.openMedia
import org.videolan.television.viewmodel.isTvSearchable
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.medialibrary.interfaces.media.Artist
import org.videolan.medialibrary.interfaces.media.Genre
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.medialibrary.media.SearchAggregate
import org.videolan.medialibrary.stubs.StubAlbum
import org.videolan.medialibrary.stubs.StubArtist
import org.videolan.medialibrary.stubs.StubGenre
import org.videolan.medialibrary.stubs.StubMediaWrapper
import org.videolan.television.R
import org.videolan.television.showcase.LocalTvShowcaseCatalog
import org.videolan.television.ui.TvUtil
import org.videolan.television.ui.compose.composable.components.CinemaAction
import org.videolan.television.ui.compose.composable.components.CinemaCatalogSkeleton
import org.videolan.television.ui.compose.composable.components.CinemaSearchField
import org.videolan.television.ui.compose.composable.components.CinemaSubpageBar
import org.videolan.television.ui.compose.composable.components.CinemaSubpageInset
import org.videolan.television.ui.compose.composable.components.GlassIconButton
import org.videolan.television.ui.compose.composable.components.cinemaAtmosphere
import org.videolan.television.ui.compose.composable.components.PlaybackItemOptions
import org.videolan.television.ui.compose.composable.components.hasCinemaDetails
import org.videolan.television.ui.compose.composable.components.openCinemaDetails
import org.videolan.television.ui.compose.composable.items.getVideoDescription
import org.videolan.television.ui.compose.composable.lists.CinemaShelfCard
import org.videolan.television.ui.compose.composable.lists.onShelfDpad
import org.videolan.television.ui.compose.composable.lists.LocalCinemaShelfFocusFallback
import org.videolan.television.ui.compose.composable.lists.shelfAudioDescription
import org.videolan.television.ui.compose.theme.CinemaCopperLight
import org.videolan.television.ui.compose.theme.CinemaTextMuted
import org.videolan.television.ui.compose.theme.CinemaTextPrimary
import org.videolan.television.ui.compose.theme.VlcTVTheme
import org.videolan.television.ui.compose.utils.homeMediaKey
import org.videolan.television.viewmodel.SearchViewModel
import org.videolan.television.viewmodel.TvSearchResult
import org.videolan.television.util.FAVORITE_FLAG
import org.videolan.tools.firstLetterUppercase
import org.videolan.vlc.gui.helpers.getTvIconRes
import org.videolan.vlc.media.MediaUtils
import org.videolan.vlc.util.MediaListEntry
import org.videolan.vlc.util.generateResolutionClass

@Composable
fun SearchScreen(
    viewModel: SearchViewModel,
    onBack: () -> Unit,
    onVoiceSearchClick: () -> Boolean,
    voiceSearchUnavailable: Boolean,
) {
    val query by viewModel.query.collectAsStateWithLifecycle()
    val result by viewModel.searchResult.collectAsStateWithLifecycle()
    val current = result?.takeIf { it.query == query.trim() }
    val matches = current as? TvSearchResult.Matches

    SearchScreen(
        query = query,
        searchResult = matches?.matches,
        scanning = matches?.scanning == true,
        failed = current is TvSearchResult.Failed,
        onRetry = viewModel::retry,
        onQueryChange = viewModel::setQuery,
        onBack = onBack,
        onVoiceSearchClick = onVoiceSearchClick,
        voiceSearchUnavailable = voiceSearchUnavailable,
    )
}

@Composable
private fun SearchScreen(
    query: String,
    searchResult: SearchAggregate?,
    onQueryChange: (String) -> Unit,
    onVoiceSearchClick: () -> Boolean,
    voiceSearchUnavailable: Boolean = false,
    onBack: () -> Unit = {},
    scanning: Boolean = false,
    failed: Boolean = false,
    onRetry: () -> Unit = {},
) {
    val activity = LocalActivity.current as? FragmentActivity
    val catalog = LocalTvShowcaseCatalog.current
    val field = remember { FocusRequester() }
    val back = remember { FocusRequester() }
    val voice = remember { FocusRequester() }
    val suggestions = remember { FocusRequester() }
    val retry = remember { FocusRequester() }
    val memory = rememberCinemaShelvesMemory()
    var menu by remember { mutableStateOf<MediaLibraryItem?>(null) }
    val dims = VlcTVTheme.dimens
    val initial = !query.isTvSearchable()
    val lanes = remember(searchResult) { searchResult?.lanes().orEmpty() }
    val loading = !initial && !failed && (searchResult == null || (lanes.isEmpty() && scanning))
    val demo = remember(catalog, query, initial, loading, lanes) {
        if (!catalog.enabled || initial || loading || lanes.isNotEmpty()) emptyList()
        else catalog.videos.filter {
            it.title.contains(query.trim(), ignoreCase = true) ||
                it.originalTitle?.contains(query.trim(), ignoreCase = true) == true
        }
    }
    val showSuggestions = query.isBlank() && catalog.enabled
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val open: (MediaLibraryItem) -> Unit = { item ->
        activity?.let {
            TvUtil.openMedia(it, item)
            it.finish()
        }
    }
    val shelves = if (loading) emptyList() else if (demo.isNotEmpty()) {
        val cards = remember(demo, catalog, dims.cinemaVideoWidth) {
            demo.map { it.shelfCard(catalog, dims.cinemaVideoWidth) }
        }
        listOf(CinemaNativeShelf(
            "showcase", stringResource(R.string.tv_search_showcase_results), cards,
            dims.cinemaVideoWidth / (16f / 9f),
        ) { key -> demo.firstOrNull { it.id == key }?.let { catalog.openMedia(context, it) } })
    } else lanes.map { lane -> searchShelf(lane, onMenu = { menu = it }, onClick = open) }
    val suggestionFocus = suggestions.takeIf { showSuggestions }
    val showFailure = !initial && failed && demo.isEmpty()
    val enterResults = { if (showFailure) retry.tryCinemaFocus() else shelves.isNotEmpty() && memory.enter() }

    if (!LocalInspectionMode.current) LaunchedEffect(Unit) { field.requestFocus() }

    CompositionLocalProvider(LocalContentColor provides CinemaTextPrimary, LocalCinemaShelfFocusFallback provides field) {
        Column(Modifier.fillMaxSize().cinemaAtmosphere().padding(top = dims.overscanVertical)) {
            CinemaSubpageBar(
                onBack = onBack, backDown = suggestionFocus,
                backModifier = Modifier.focusRequester(back).focusProperties { right = field }
                    .onShelfDpad(Key.DirectionDown, enterResults),
            ) {
                CinemaSearchField(
                    query, onQueryChange, stringResource(R.string.tv_search_field_hint),
                    field, Modifier.weight(1f), down = suggestionFocus, left = back, right = voice,
                    onMoveDown = enterResults,
                )
                GlassIconButton(
                    Icons.Default.Mic, R.string.tv_search_voice, down = suggestionFocus,
                    modifier = Modifier.focusRequester(voice).cinemaRowEdge(2, 2, blockUp = true).focusProperties { left = field }
                        .onShelfDpad(Key.DirectionDown, enterResults),
                    onClick = { if (!onVoiceSearchClick()) voice.tryCinemaFocus() },
                )
            }

            if (voiceSearchUnavailable) Text(
                stringResource(R.string.tv_search_voice_unavailable),
                Modifier.padding(horizontal = dims.overscanHorizontal, vertical = 6.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                color = CinemaTextPrimary,
            )

            when {
                initial -> SearchWelcome(
                    showSuggestions, field, suggestions,
                    onSelect = {
                        field.requestFocus()
                        onQueryChange(it)
                    },
                )
                loading -> Column(
                    Modifier.padding(horizontal = CinemaSubpageInset).padding(top = 34.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text(stringResource(R.string.tv_search_loading), style = MaterialTheme.typography.titleLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                        repeat(3) { CinemaCatalogSkeleton(true, Modifier.width(dims.cinemaVideoWidth)) }
                    }
                }
                showFailure -> Column(
                    Modifier.padding(horizontal = CinemaSubpageInset).padding(top = 48.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text(stringResource(R.string.tv_search_failed), style = MaterialTheme.typography.titleLarge)
                    CinemaAction(
                        org.videolan.vlc.R.string.retry, Icons.Default.Refresh,
                        Modifier.focusRequester(retry).focusProperties { up = field }, prominent = true,
                    ) {
                        field.tryCinemaFocus()
                        onRetry()
                    }
                }
                shelves.isEmpty() -> Column(
                    Modifier.padding(horizontal = CinemaSubpageInset).padding(top = 72.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(stringResource(R.string.search_no_result), style = MaterialTheme.typography.displaySmall)
                    Text(
                        stringResource(R.string.tv_search_empty_hint), color = CinemaTextMuted,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
                else -> LeanbackVerticalShelves(
                    shelves, memory, CinemaSubpageInset, dims.overscanVertical,
                    Modifier.weight(1f).padding(top = 12.dp), onFocus = {}, onUp = field::tryCinemaFocus,
                )
            }
        }
        menu?.let { item ->
            fun queue(next: Boolean) {
                scope.launch {
                    val tracks = if (item is MediaWrapper) arrayOf(item) else withContext(Dispatchers.IO) { item.tracks }
                    if (next) MediaUtils.insertNext(context, tracks) else MediaUtils.appendMedia(context, tracks)
                }
            }
            val playable = item is MediaWrapper || item.tracksCount > 0
            PlaybackItemOptions(
                item, onDismiss = { menu = null },
                onPlay = if (playable) ({
                    if (item is MediaWrapper) open(item) else MediaUtils.playTracks(context, item, 0)
                }) else null,
                onNext = if (playable) ({ queue(next = true) }) else null,
                onAppend = if (playable) ({ queue(next = false) }) else null,
                onDetails = if (item.hasCinemaDetails()) ({ openCinemaDetails(context, item, released = true) }) else null,
            )
        }
    }
}

@Composable
private fun SearchWelcome(
    showSuggestions: Boolean,
    field: FocusRequester,
    suggestions: FocusRequester,
    onSelect: (String) -> Unit,
) {
    Column(
        Modifier.padding(horizontal = CinemaSubpageInset).padding(top = 72.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(stringResource(R.string.tv_search_welcome), style = MaterialTheme.typography.displaySmall)
        Text(
            stringResource(R.string.tv_search_welcome_hint), color = CinemaTextMuted,
            style = MaterialTheme.typography.bodyLarge,
        )
        if (showSuggestions) {
            Text(
                stringResource(R.string.tv_search_suggestions), Modifier.padding(top = 16.dp),
                color = CinemaCopperLight, style = MaterialTheme.typography.labelLarge,
            )
            Row(
                Modifier.focusRequester(suggestions).focusRestorer().focusGroup(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ShowcaseSearchTerms.forEachIndexed { index, term ->
                    val label = stringResource(term)
                    CinemaAction(label, icon = null,
                        modifier = Modifier.cinemaRowEdge(index, ShowcaseSearchTerms.lastIndex, blockDown = true)
                            .focusProperties { up = field }) { onSelect(label) }
                }
            }
        }
    }
}

private val ShowcaseSearchTerms = listOf(
    R.string.tv_search_dune, R.string.tv_search_interstellar, R.string.tv_search_blade_runner, R.string.tv_search_oppenheimer,
)

private data class SearchLane(val title: Int, val entry: MediaListEntry, val media: List<MediaLibraryItem>)

private fun SearchAggregate.lanes() = listOf(
    SearchLane(R.string.videos, MediaListEntry.VIDEO, videos.orEmpty().toList()),
    SearchLane(R.string.songs, MediaListEntry.TRACKS, tracks.orEmpty().toList()),
    SearchLane(R.string.artists, MediaListEntry.ARTISTS, artists.orEmpty().toList()),
    SearchLane(R.string.albums, MediaListEntry.ALBUMS, albums.orEmpty().toList()),
    SearchLane(R.string.genres, MediaListEntry.GENRES, genres.orEmpty().toList()),
    SearchLane(R.string.playlists, MediaListEntry.ALL_PLAYLISTS, playlists.orEmpty().toList()),
).filter { it.media.isNotEmpty() }

@Composable
private fun searchShelf(
    lane: SearchLane,
    onMenu: (MediaLibraryItem) -> Unit,
    onClick: (MediaLibraryItem) -> Unit,
): CinemaNativeShelf {
    val dims = VlcTVTheme.dimens
    val context = LocalContext.current
    val wide = lane.entry == MediaListEntry.VIDEO
    val width = if (wide) dims.cinemaVideoWidth else dims.cinemaSquareWidth
    val pixels = if (wide) 480 else 320
    val items = remember(lane.media) { lane.media.associateBy { it.homeMediaKey() } }
    val cards = remember(items, width, wide, context) {
        items.map { (key, item) ->
            val media = item as? MediaWrapper
            CinemaShelfCard(
                key, item.title.orEmpty(), width, if (wide) R.drawable.ic_video else getTvIconRes(item),
                detail = if (wide) item.getVideoDescription(context, inList = false) else item.shelfAudioDescription(context),
                artKey = "search:$key:${item.artworkMrl}:${media?.isThumbnailGenerated}:$pixels",
                badge = if (wide && media != null) generateResolutionClass(media.width, media.height) else null,
                roundArtwork = item is Artist || item is Genre,
                seen = wide && (media?.seen ?: 0L) > 0L,
                favorite = item.isFavorite || media?.hasFlag(FAVORITE_FLAG) == true,
            )
        }
    }
    return CinemaNativeShelf(
        lane.entry.name, stringResource(lane.title).firstLetterUppercase(), cards,
        if (wide) width / (16f / 9f) else width,
        loadArtwork = { card -> items[card.key]?.catalogArtwork(wide) },
        onOptions = { key, _ ->
            items[key]?.takeIf { it is MediaWrapper || it.tracksCount > 0 || it.hasCinemaDetails() }
                ?.let(onMenu) != null
        },
        onDetails = { key, released -> items[key]?.let { openCinemaDetails(context, it, released) } == true },
    ) { items[it]?.let(onClick) }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun SearchScreenEmptyPreview() {
    VlcTVTheme(cinema = true) {
        SearchScreen(
            query = "",
            searchResult = null,
            onQueryChange = {},
            onVoiceSearchClick = { true }
        )
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun SearchScreenResultsPreview() {
    val videos = arrayOf(
        StubMediaWrapper(
            1,
            "file://video1.mp4",
            0,
            0f,
            1000,
            MediaWrapper.TYPE_VIDEO,
            "Video 1",
            "video1.mp4",
            0,
            0,
            "",
            "",
            0,
            "",
            "",
            1920,
            1080,
            "",
            0,
            0,
            0,
            0,
            0,
            0,
            false,
            false,
            0,
            true,
            0
        )
    )
    val tracks = arrayOf(
        StubMediaWrapper(
            2,
            "file://track1.mp3",
            0,
            0f,
            200,
            MediaWrapper.TYPE_AUDIO,
            "Track 1",
            "track1.mp3",
            1,
            1,
            "Artist 1",
            "Genre 1",
            1,
            "Album 1",
            "Artist 1",
            0,
            0,
            "",
            0,
            0,
            1,
            1,
            0,
            0,
            false,
            false,
            0,
            true,
            0
        )
    )
    val albums = arrayOf(
        StubAlbum(1, "Album 1", 2024, "", "Artist 1", 1, 10, 10, 1000, false)
    )
    val artists = arrayOf(
        StubArtist(1, "Artist 1", "Bio", "", "", 10, 5, 5, false)
    )
    val genres = arrayOf(
        StubGenre(1, "Genre 1", 20, 20, false)
    )

    val results = SearchAggregate(albums, artists, genres, videos, tracks, null)

    VlcTVTheme(cinema = true) {
        SearchScreen(
            query = "test",
            searchResult = results,
            onQueryChange = {},
            onVoiceSearchClick = { true }
        )
    }
}
