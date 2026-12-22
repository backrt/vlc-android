/*
 * ************************************************************************
 *  MediaInfoScreen.kt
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
import org.videolan.television.ui.compose.theme.CinemaBlack
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.television.R
import org.videolan.television.ui.compose.composable.components.CinemaAction
import org.videolan.television.ui.compose.composable.components.CinemaFilterTabs
import org.videolan.television.ui.compose.composable.components.GlassIconButton
import org.videolan.television.ui.compose.composable.components.TvClock
import org.videolan.television.metadata.ArtworkPalette
import org.videolan.television.metadata.MediaArtwork
import org.videolan.television.ui.compose.composable.lists.CinemaShelfCard
import org.videolan.television.ui.compose.composable.lists.LeanbackCinemaShelf
import org.videolan.television.ui.compose.composable.lists.LocalCinemaShelfFocusFallback
import org.videolan.television.ui.compose.composable.lists.onShelfDpad
import org.videolan.television.ui.compose.composable.lists.rememberCinemaLaneFocus
import org.videolan.television.ui.compose.composable.lists.rememberCinemaShelfSelection
import org.videolan.television.ui.compose.theme.CinemaTextMuted
import org.videolan.television.ui.compose.theme.CinemaTextPrimary
import org.videolan.television.ui.compose.theme.VlcTVTheme

internal data class DetailHeader(
    val title: String,
    val breadcrumb: String,
    val originalTitle: String? = null,
    val specifications: String? = null,
    val synopsis: String? = null,
    val source: String? = null,
    val artwork: ImageBitmap? = null,
    val resume: Boolean = false,
    val favorite: Boolean? = null,
)

internal data class DetailTile(
    val key: String,
    val title: String,
    val subtitle: String? = null,
    val timestamp: String? = null,
    val image: ImageBitmap? = null,
    val media: MediaWrapper? = null,
)

@Composable
internal fun MediaInfoScreen(
    header: DetailHeader,
    chapters: List<DetailTile>,
    related: List<DetailTile>,
    onBack: () -> Unit,
    onPlay: () -> Unit,
    onPlayFromStart: (() -> Unit)?,
    onTracks: (() -> Unit)?,
    onFavorite: () -> Unit,
    onInfo: () -> Unit,
    onTile: (DetailTile) -> Unit,
    loadArtwork: (suspend (MediaWrapper) -> Bitmap?)? = null,
    tracksFocus: FocusRequester? = null,
    infoFocus: FocusRequester? = null,
) {
    val backFocus = remember { FocusRequester() }
    val playFocus = remember { FocusRequester() }
    val tabsFocus = remember { FocusRequester() }
    val scroll = rememberScrollState()
    val laneFocus = rememberCinemaLaneFocus()
    val laneKey = "detail-lane"
    val chapterScroll = rememberCinemaShelfSelection()
    val relatedScroll = rememberCinemaShelfSelection()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val cards = if (tab == 0) chapters else related
    LaunchedEffect(Unit) { playFocus.requestFocus() }

    val overscan = VlcTVTheme.dimens.cinemaOverscanFraction
    CompositionLocalProvider(LocalContentColor provides CinemaTextPrimary, LocalCinemaShelfFocusFallback provides tabsFocus) {
        BoxWithConstraints(Modifier.fillMaxSize().background(DetailBlack)) {
            val inset = maxWidth * overscan
            val top = maxHeight * overscan
            val stageHeight = (maxHeight * .62f - top - 36.dp).coerceAtLeast(225.dp)
            val cardWidth = (maxWidth * .205f).coerceIn(160.dp, 228.dp)

            DetailBackdrop(header.artwork, Modifier.matchParentSize())
            Column(Modifier.fillMaxSize().padding(top = top)) {
                Row(
                    Modifier.fillMaxWidth().height(36.dp).padding(horizontal = inset),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlassIconButton(Icons.AutoMirrored.Filled.ArrowBack, R.string.tv_detail_back,
                        down = playFocus, modifier = Modifier.focusRequester(backFocus).cinemaRowEdge(0, 0, blockUp = true),
                        size = 34.dp, onClick = onBack)
                    Text(header.breadcrumb, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                        color = CinemaTextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    TvClock()
                }
                Column(Modifier.weight(1f).verticalScroll(scroll).padding(bottom = top)) {
                    DetailStage(
                        header, inset, stageHeight, playFocus, backFocus,
                        { laneFocus.focusControl(tabsFocus) },
                        onPlay, onPlayFromStart, onTracks, onFavorite, onInfo, tracksFocus, infoFocus,
                    )
                    CinemaFilterTabs(
                        DetailTabs, tab,
                        Modifier.padding(horizontal = inset)
                            .onShelfDpad(Key.DirectionUp) { laneFocus.focusControl(playFocus) },
                        entryFocus = tabsFocus,
                        canEnterContent = { index -> if (index == 0) chapters.isNotEmpty() else related.isNotEmpty() },
                        onEnterContent = { cards.isNotEmpty() && laneFocus.focusLane(laneKey) },
                        onSelect = { tab = it },
                    )
                    if (cards.isEmpty()) {
                        Text(
                            stringResource(if (tab == 0) R.string.tv_detail_no_chapters else R.string.tv_detail_no_related),
                            Modifier.padding(horizontal = inset, vertical = 15.dp),
                            color = CinemaTextMuted, style = MaterialTheme.typography.bodyMedium,
                        )
                    } else {
                        val tiles = remember(cards) { cards.associateBy { it.key } }
                        val nativeCards = remember(tiles, cardWidth) {
                            tiles.values.map { tile ->
                                CinemaShelfCard(
                                    tile.key, tile.title, cardWidth, R.drawable.ic_video,
                                    detail = tile.subtitle, timestamp = tile.timestamp,
                                    image = tile.image?.asAndroidBitmap(),
                                    artKey = tile.media?.let { "detail:${tile.key}:${it.artworkMrl}" },
                                )
                            }
                        }
                        LeanbackCinemaShelf(
                            nativeCards, inset,
                            selection = laneFocus.rememberSelection(laneKey, if (tab == 0) chapterScroll else relatedScroll),
                            artworkHeight = cardWidth / (16f / 9f), verticalInset = 8.dp,
                            onMoveUp = { laneFocus.focusControl(tabsFocus) },
                            loadArtwork = { card ->
                                tiles[card.key]?.media?.let { loadArtwork?.invoke(it) }
                                    ?.let { MediaArtwork(it, ArtworkPalette.fallback) }
                            },
                            onClick = { tiles[it]?.let(onTile) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailStage(
    header: DetailHeader,
    inset: Dp,
    height: Dp,
    playFocus: FocusRequester,
    backFocus: FocusRequester,
    onMoveDown: () -> Boolean,
    onPlay: () -> Unit,
    onPlayFromStart: (() -> Unit)?,
    onTracks: (() -> Unit)?,
    onFavorite: () -> Unit,
    onInfo: () -> Unit,
    tracksFocus: FocusRequester?,
    infoFocus: FocusRequester?,
) {
    Column(
        Modifier.fillMaxWidth().height(height).padding(start = inset, end = inset, top = 10.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(Modifier.fillMaxWidth(.55f).weight(1f)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.Bottom)) {
                Text(header.title, style = MaterialTheme.typography.displaySmall, color = CinemaTextPrimary,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                DetailLine(header.originalTitle, MaterialTheme.typography.bodyLarge)
                DetailLine(header.specifications, MaterialTheme.typography.bodyMedium, maxLines = 2)
                if (!header.synopsis.isNullOrBlank()) {
                    val style = MaterialTheme.typography.bodyMedium
                    val lineHeight = with(LocalDensity.current) { style.lineHeight.toDp() }
                    BoxWithConstraints {
                        val lines = (maxHeight / lineHeight).toInt().coerceIn(0, 2)
                        if (lines > 0) Text(header.synopsis, style = style,
                            color = DetailSynopsis, maxLines = lines, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            if (!header.source.isNullOrBlank()) {
                Text(header.source, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodySmall,
                    color = CinemaTextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }

        val directions = Modifier.focusProperties {
            up = backFocus
        }
        Row(
            Modifier.onShelfDpad(Key.DirectionDown, onMoveDown).focusGroup(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CinemaAction(
                if (header.resume) R.string.tv_cinema_continue_playing else R.string.tv_detail_play_now,
                Icons.Default.PlayArrow, Modifier.focusRequester(playFocus).cinemaRowEdge(0, 1).then(directions),
                prominent = true, onClick = onPlay,
            )
            if (onPlayFromStart != null) CinemaAction(R.string.play_from_start, null, directions, onClick = onPlayFromStart)
            if (onTracks != null) CinemaAction(
                R.string.tv_detail_tracks, null,
                if (tracksFocus != null) directions.focusRequester(tracksFocus) else directions, onClick = onTracks,
            )
            if (header.favorite != null) GlassIconButton(
                if (header.favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                if (header.favorite) R.string.tv_detail_favorite_remove else R.string.tv_detail_favorite_add,
                modifier = directions, selected = header.favorite, onClick = onFavorite,
            )
            GlassIconButton(Icons.Default.Info, R.string.info,
                modifier = directions.cinemaRowEdge(1, 1)
                    .then(if (infoFocus != null) Modifier.focusRequester(infoFocus) else Modifier), onClick = onInfo)
        }
    }
}

@Composable
private fun DetailLine(text: String?, style: TextStyle, maxLines: Int = 1) {
    if (!text.isNullOrBlank()) Text(text, style = style, color = CinemaTextMuted,
        maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun DetailBackdrop(artwork: ImageBitmap?, modifier: Modifier) {
    Box(modifier) {
        if (artwork != null) {
            Image(artwork, null, Modifier.fillMaxSize(), alignment = Alignment.CenterEnd, contentScale = ContentScale.Crop)
        }
        Box(Modifier.matchParentSize().drawWithCache {
            val left = Brush.horizontalGradient(
                0f to DetailBlack, .25f to DetailBlack.copy(alpha = .94f),
                .61f to DetailBlack.copy(alpha = .28f), 1f to Color.Transparent,
            )
            val bottom = Brush.verticalGradient(
                0f to DetailBlack.copy(alpha = .18f), .39f to Color.Transparent,
                .69f to DetailBlack.copy(alpha = .62f), .83f to DetailBlack,
            )
            onDrawBehind {
                drawRect(left)
                drawRect(bottom)
            }
        })
    }
}

private val DetailBlack = CinemaBlack
private val DetailSynopsis = CinemaTextPrimary.copy(alpha = .86f)

private val DetailTabs = listOf(R.string.tv_detail_chapter_preview, R.string.tv_detail_same_folder)
