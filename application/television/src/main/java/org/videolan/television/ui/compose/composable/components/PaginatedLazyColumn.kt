/*
 * ************************************************************************
 *  PaginatedLazyColumn.kt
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

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.flow.collect
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.itemContentType
import androidx.paging.compose.itemKey
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.television.ui.compose.utils.homeMediaKey
import org.videolan.television.ui.compose.utils.TvGridBringIntoViewSpec

/**
 * A [FocusRequester] registered in [registry] with [key] while the caller is in the composition.
 * The registry then only contains the requesters of the composed items, which can be safely focused.
 */
@Composable
fun rememberRegisteredFocusRequester(registry: MutableMap<String, FocusRequester>, key: String): FocusRequester {
    val requester = remember { FocusRequester() }
    DisposableEffect(key) {
        registry[key] = requester
        onDispose { if (registry[key] === requester) registry.remove(key) }
    }
    return requester
}

/** Catalog providers return unique library entities. Type namespaces IDs shared by different entities. */
private fun catalogKey(item: MediaLibraryItem): String =
    if (item.id != 0L || item is MediaWrapper) item.homeMediaKey()
    else "${item.itemType}:unindexed:${System.identityHashCode(item)}"

private class CatalogFocus(
    val modifier: Modifier,
    val requesters: MutableMap<String, FocusRequester>,
    val onFocused: (String) -> Unit,
)

@Composable
private fun rememberCatalogFocus(items: LazyPagingItems<out MediaLibraryItem>): CatalogFocus {
    val requesters = remember { mutableMapOf<String, FocusRequester>() }
    val lastKey = rememberSaveable { mutableStateOf("") }
    val hasFocus = remember { mutableStateOf(false) }
    LaunchedEffect(items) {
        var restoreKey: String? = null
        snapshotFlow { items.loadState.refresh is LoadState.Loading }.collect { loading ->
            if (loading) {
                restoreKey = lastKey.value.takeIf { hasFocus.value && it.isNotEmpty() }
            } else {
                val key = restoreKey
                restoreKey = null
                if (key != null) {
                    withFrameNanos { }
                    if (hasFocus.value && lastKey.value == key) requesters[key]?.requestFocus()
                }
            }
        }
    }
    return remember {
        CatalogFocus(
            modifier = Modifier
                .onFocusChanged { hasFocus.value = it.hasFocus }
                .focusProperties { onEnter = { requesters[lastKey.value]?.requestFocus() } }
                .focusGroup(),
            requesters = requesters,
            onFocused = { lastKey.value = it },
        )
    }
}

/**
 * Paginated lazy grid
 *
 * @param modifier Modifier for the lazy grid
 * @param listState [LazyGridState] for the lazy grid
 * @param items List of items to display
 * @param refreshVersion Version counter to force recomposition
 * @param verticalArrangement Arrangement for the lazy grid
 * @param horizontalArrangement Arrangement for the lazy grid
 * @param contentPadding PaddingValues for the lazy grid
 * @param loaderAspectRatio Aspect ratio for the loader
 * @param content Composable to render each item
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PaginatedGrid(
    modifier: Modifier = Modifier,
    listState: LazyGridState,
    verticalArrangement: Arrangement.HorizontalOrVertical,
    horizontalArrangement: Arrangement.HorizontalOrVertical,
    contentPadding: PaddingValues,
    columns: GridCells = GridCells.Adaptive(150.dp),
    loaderAspectRatio: Float = 1f,
    items: LazyPagingItems<out MediaLibraryItem>,
    refreshVersion: Int = 0,
    appendPlaceholder: @Composable () -> Unit = {
        VideoItemPlaceholder(
            inCard = true,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(loaderAspectRatio)
        )
    },
    content: @Composable (item: MediaLibraryItem, index: Int,  modifier: Modifier) -> Unit
) {
    val focus = rememberCatalogFocus(items)

    CompositionLocalProvider(LocalBringIntoViewSpec provides TvGridBringIntoViewSpec) {
        LazyVerticalGrid(
            columns = columns,
            modifier = modifier.then(focus.modifier),
            verticalArrangement = verticalArrangement,
            horizontalArrangement = horizontalArrangement,
            contentPadding = contentPadding,
            state = listState
        ) {
            items(
                count = items.itemCount,
                key = items.itemKey(::catalogKey),
                contentType = items.itemContentType { it.itemType }
            ) { index ->
                items[index]?.let { video ->
                    val itemKey = catalogKey(video)
                    val requester = rememberRegisteredFocusRequester(focus.requesters, itemKey)

                    content(
                        video, index, Modifier
                            .onFocusChanged {
                                if (it.isFocused) focus.onFocused(itemKey)
                            }
                            .focusRequester(requester))
                } ?: appendPlaceholder()
            }

            if (items.loadState.append == LoadState.Loading) {
                item(key = "append", contentType = "paging-placeholder") {
                    appendPlaceholder()
                }
            }
        }
    }
}

/**
 * Paginated lazy list
 *
 * @param modifier Modifier for the lazy list
 * @param listState [LazyListState] for the lazy list
 * @param items List of items to display
 * @param refreshVersion Version counter to force recomposition
 * @param verticalArrangement Arrangement for the lazy list
 * @param contentPadding PaddingValues for the lazy list
 * @param loaderAspectRatio Aspect ratio for the loader
 * @param content Composable to render each item
 */
@Composable
fun PaginatedList(
    modifier: Modifier = Modifier,
    listState: LazyListState,
    verticalArrangement: Arrangement.HorizontalOrVertical,
    contentPadding: PaddingValues,
    items: LazyPagingItems<out MediaLibraryItem>,
    refreshVersion: Int = 0,
    appendPlaceholder: @Composable () -> Unit = {
        VideoItemPlaceholder(
            inCard = false,
            modifier = Modifier
                .padding(bottom = 16.dp)
                .fillMaxWidth()
        )
    },
    content: @Composable (item: MediaLibraryItem, index: Int, modifier: Modifier) -> Unit
) {
    val focus = rememberCatalogFocus(items)

    LazyColumn(
        modifier = modifier.then(focus.modifier),
        verticalArrangement = verticalArrangement,
        contentPadding = contentPadding,
        state = listState
    ) {
        items(
            count = items.itemCount,
            key = items.itemKey(::catalogKey),
            contentType = items.itemContentType { it.itemType }
        ) { index ->
            items[index]?.let { video ->
                val itemKey = catalogKey(video)
                val requester = rememberRegisteredFocusRequester(focus.requesters, itemKey)

                content(
                    video, index, Modifier
                        .onFocusChanged {
                            if (it.isFocused) focus.onFocused(itemKey)
                        }
                        .focusRequester(requester))
            } ?: appendPlaceholder()
        }

        if (items.loadState.append == LoadState.Loading) {
            item(key = "append", contentType = "paging-placeholder") {
                appendPlaceholder()
            }
        }
    }
}
