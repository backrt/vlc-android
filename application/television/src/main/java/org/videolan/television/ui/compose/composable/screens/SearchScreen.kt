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

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import org.videolan.television.metadata.ArtworkPalette
import org.videolan.television.metadata.MediaArtwork
import org.videolan.television.showcase.LocalTvShowcaseCatalog
import org.videolan.television.ui.TvUtil
import org.videolan.television.ui.compose.composable.components.CinemaAction
import org.videolan.television.ui.compose.composable.components.CinemaCatalogSkeleton
import org.videolan.television.ui.compose.composable.components.CinemaSearchField
import org.videolan.television.ui.compose.composable.components.CinemaSubpageBar
import org.videolan.television.ui.compose.composable.components.CinemaSubpageInset
import org.videolan.television.ui.compose.composable.components.GlassIconButton
import org.videolan.television.ui.compose.composable.components.cinemaAtmosphere
import org.videolan.television.ui.compose.composable.components.ItemOptions
import org.videolan.television.ui.compose.composable.components.openCinemaDetails
import org.videolan.television.ui.compose.composable.items.getVideoDescription
import org.videolan.television.ui.compose.composable.lists.CinemaShelfCard
import org.videolan.television.ui.compose.composable.lists.CinemaShelfSelection
import org.videolan.television.ui.compose.composable.lists.onShelfDpad
import org.videolan.television.ui.compose.composable.lists.rememberCinemaLaneFocus
import org.videolan.television.ui.compose.composable.lists.LeanbackCinemaShelf
import org.videolan.television.ui.compose.composable.lists.LocalCinemaShelfFocusFallback
import org.videolan.television.ui.compose.composable.lists.ShowcaseMediaRow
import org.videolan.television.ui.compose.composable.lists.shelfAudioDescription
import org.videolan.television.ui.compose.theme.CinemaCopperLight
import org.videolan.television.ui.compose.theme.CinemaTextMuted
import org.videolan.television.ui.compose.theme.CinemaTextPrimary
import org.videolan.television.ui.compose.theme.VlcTVTheme
import org.videolan.television.ui.compose.utils.homeMediaKey
import org.videolan.television.viewmodel.MIN_TV_SEARCH_LENGTH
import org.videolan.television.viewmodel.SearchViewModel
import org.videolan.television.util.FAVORITE_FLAG
import org.videolan.tools.firstLetterUppercase
import org.videolan.vlc.gui.helpers.getTvIconRes
import org.videolan.vlc.util.MediaListEntry
import org.videolan.vlc.util.ThumbnailsProvider
import org.videolan.vlc.util.generateResolutionClass

@Composable
fun SearchScreen(viewModel: SearchViewModel, onBack: () -> Unit, onVoiceSearchClick: () -> Unit) {
    val query by viewModel.query.collectAsStateWithLifecycle()
    val result by viewModel.searchResult.collectAsStateWithLifecycle()
    val current = result?.takeIf { it.query == query.trim() }

    SearchScreen(
        query = query,
        searchResult = current?.matches,
        scanning = current?.scanning == true,
        onQueryChange = viewModel::setQuery,
        onBack = onBack,
        onVoiceSearchClick = onVoiceSearchClick,
    )
}

@Composable
private fun SearchScreen(
    query: String,
    searchResult: SearchAggregate?,
    onQueryChange: (String) -> Unit,
    onVoiceSearchClick: () -> Unit,
    onBack: () -> Unit = {},
    scanning: Boolean = false,
) {
    val activity = LocalActivity.current as? FragmentActivity
    val catalog = LocalTvShowcaseCatalog.current
    val field = remember { FocusRequester() }
    val back = remember { FocusRequester() }
    val voice = remember { FocusRequester() }
    val suggestions = remember { FocusRequester() }
    val scroll = rememberScrollState()
    val laneFocus = rememberCinemaLaneFocus()
    val dims = VlcTVTheme.dimens
    val initial = query.trim().length < MIN_TV_SEARCH_LENGTH
    val lanes = remember(searchResult) { searchResult?.lanes().orEmpty() }
    val loading = !initial && (searchResult == null || (lanes.isEmpty() && scanning))
    val demo = remember(catalog, query, initial, loading, lanes) {
        if (!catalog.enabled || initial || loading || lanes.isNotEmpty()) emptyList()
        else catalog.videos.filter {
            it.title.contains(query.trim(), ignoreCase = true) ||
                it.originalTitle?.contains(query.trim(), ignoreCase = true) == true
        }
    }
    val showSuggestions = query.isBlank() && catalog.enabled
    val laneKeys = if (loading) emptyList() else if (demo.isNotEmpty()) listOf("showcase") else lanes.map { it.entry.name }
    laneFocus.trackOrder(laneKeys)
    val suggestionFocus = suggestions.takeIf { showSuggestions }
    val enterResults: () -> Boolean = {
        val first = laneKeys.firstOrNull()
        first != null && laneFocus.focusLane(first)
    }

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
                    Icons.Default.Mic, R.string.tv_search_voice, down = suggestionFocus, subtle = true,
                    modifier = Modifier.focusRequester(voice).focusProperties { left = field }
                        .onShelfDpad(Key.DirectionDown, enterResults),
                    onClick = onVoiceSearchClick,
                )
            }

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
                laneKeys.isEmpty() -> Column(
                    Modifier.padding(horizontal = CinemaSubpageInset).padding(top = 72.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(stringResource(R.string.search_no_result), style = MaterialTheme.typography.displaySmall)
                    Text(
                        stringResource(R.string.tv_search_empty_hint), color = CinemaTextMuted,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
                else -> Column(
                    Modifier.weight(1f).verticalScroll(scroll).padding(top = 24.dp, bottom = dims.overscanVertical).focusGroup(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    for (lane in lanes) key(lane.entry) {
                        val laneKey = lane.entry.name
                        SearchCategory(
                            lane, laneFocus.rememberSelection(laneKey),
                            onMoveUp = { laneFocus.move(laneKeys, laneKey, -1) { laneFocus.focusControl(field) } },
                            onMoveDown = { laneFocus.move(laneKeys, laneKey, 1) { true } },
                        ) { item ->
                            activity?.let {
                                TvUtil.openMedia(it, item)
                                it.finish()
                            }
                        }
                    }
                    if (demo.isNotEmpty()) {
                        ShowcaseMediaRow(
                            stringResource(R.string.tv_search_showcase_results), demo,
                            CinemaSubpageInset, 16f / 9f, dims.cinemaVideoWidth, showDetail = true,
                            selection = laneFocus.rememberSelection("showcase"),
                            onMoveUp = { laneFocus.focusControl(field) }, onMoveDown = { true },
                        )
                    }
                }
            }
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
                for (term in ShowcaseSearchTerms) {
                    val label = stringResource(term)
                    CinemaAction(label, icon = null, modifier = Modifier.focusProperties { up = field }) { onSelect(label) }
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
private fun SearchCategory(
    lane: SearchLane,
    selection: CinemaShelfSelection,
    onMoveUp: () -> Boolean,
    onMoveDown: () -> Boolean,
    onClick: (MediaLibraryItem) -> Unit,
) {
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
    var menu by remember { mutableStateOf<Pair<MediaLibraryItem, Int>?>(null) }
    Column {
        Text(stringResource(lane.title).firstLetterUppercase(), Modifier.padding(horizontal = CinemaSubpageInset),
            style = MaterialTheme.typography.titleLarge)
        Box {
            LeanbackCinemaShelf(
                cards, CinemaSubpageInset, artworkHeight = if (wide) width / (16f / 9f) else width,
                selection = selection, onMoveUp = onMoveUp, onMoveDown = onMoveDown,
                loadArtwork = { card ->
                    items[card.key]?.let { ThumbnailsProvider.obtainBitmap(it, pixels) }
                        ?.let { MediaArtwork(it, ArtworkPalette.fallback) }
                },
                onOptions = { key, position ->
                    items[key]?.let { menu = it to position } != null
                },
                onDetails = { key, released -> items[key]?.let { openCinemaDetails(context, it, released) } == true },
                onClick = { items[it]?.let(onClick) },
            )
            menu?.let { (item, position) -> ItemOptions(item, position, lane.entry, onDismiss = { menu = null }) }
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun SearchScreenEmptyPreview() {
    VlcTVTheme(cinema = true) {
        SearchScreen(
            query = "",
            searchResult = null,
            onQueryChange = {},
            onVoiceSearchClick = {}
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
            onVoiceSearchClick = {}
        )
    }
}
