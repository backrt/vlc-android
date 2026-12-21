/*
 * ************************************************************************
 *  SettingsScreen.kt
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

package org.videolan.television.ui.preferences

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import org.videolan.television.ui.compose.composable.components.cinemaTabKeys
import org.videolan.television.ui.compose.composable.components.rememberCinemaTabSelection
import org.videolan.television.ui.compose.composable.components.CinemaSubpageBar
import org.videolan.television.ui.compose.composable.components.CinemaSubpageInset
import org.videolan.television.ui.compose.composable.components.cinemaAtmosphere
import org.videolan.television.ui.compose.composable.components.rememberRegisteredFocusRequester
import org.videolan.television.ui.compose.theme.CinemaTextMuted
import org.videolan.television.ui.compose.theme.CinemaTextPrimary
import org.videolan.television.ui.compose.theme.VlcTVTheme
import org.videolan.vlc.R

/**
 * CompositionLocal to provide a [SettingsProvider] down the UI tree.
 */
val LocalSettingsProvider = staticCompositionLocalOf<SettingsProvider> {
    error("No SettingsProvider provided")
}

/**
 * Main screen for TV settings, implementing a two-pane layout (Sidebar + Detail).
 *
 * @param viewModel The [SettingsViewModel] managing the settings state.
 */
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel = hiltViewModel(),
    onBack: () -> Unit,
) {
    CompositionLocalProvider(LocalSettingsProvider provides viewModel) {
        SettingsScreenContent(onBack)
    }
}

/**
 * Internal content for the settings screen.
 */
@Composable
private fun SettingsScreenContent(onBack: () -> Unit) {
    val category by LocalSettingsProvider.current.selectedCategory.collectAsStateWithLifecycle()
    val detailFocusRequester = remember { FocusRequester() }
    val selectedCategoryFocusRequester = remember { FocusRequester() }
    val backFocusRequester = remember { FocusRequester() }
    var isDetailFocused by remember { mutableStateOf(false) }

    BackHandler(enabled = isDetailFocused) {
        selectedCategoryFocusRequester.requestFocus()
    }

    CompositionLocalProvider(LocalContentColor provides CinemaTextPrimary) {
        Column(Modifier.fillMaxSize().cinemaAtmosphere().padding(top = VlcTVTheme.dimens.overscanVertical)) {
            CinemaSubpageBar(
                onBack = onBack,
                backModifier = Modifier.focusRequester(backFocusRequester),
                backDown = selectedCategoryFocusRequester.takeIf { category != null },
            ) {
                val title = stringResource(org.videolan.television.R.string.preferences)
                val page = category
                Row(
                    Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (page == null) {
                        Text(title, style = MaterialTheme.typography.titleLarge)
                    } else {
                        Text(title, color = CinemaTextMuted, style = MaterialTheme.typography.bodyLarge)
                        Text("/", color = CinemaTextMuted, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            stringResource(page.title), style = MaterialTheme.typography.titleLarge,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Row(
                Modifier.weight(1f).padding(top = 12.dp, start = CinemaSubpageInset, end = CinemaSubpageInset),
                horizontalArrangement = Arrangement.spacedBy(28.dp),
            ) {
                SettingsSidebar(
                    onCategoryAction = { detailFocusRequester.requestFocus() },
                    selectedCategoryFocusRequester = selectedCategoryFocusRequester,
                    detailFocusRequester = detailFocusRequester,
                    topFocusRequester = backFocusRequester,
                    modifier = Modifier.width(230.dp).fillMaxHeight(),
                )
                SettingsDetail(
                    onFocusChanged = { isDetailFocused = it },
                    focusRequester = detailFocusRequester,
                    sidebarRecallFocusRequester = selectedCategoryFocusRequester,
                    topFocusRequester = backFocusRequester,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
        }
    }
}

@Composable
fun SettingsSidebar(
    onCategoryAction: () -> Unit = {},
    modifier: Modifier = Modifier,
    selectedCategoryFocusRequester: FocusRequester = remember { FocusRequester() },
    detailFocusRequester: FocusRequester? = null,
    topFocusRequester: FocusRequester? = null,
) {
    val provider = LocalSettingsProvider.current
    val categories by provider.categories.collectAsStateWithLifecycle()
    val selectedCategory by provider.selectedCategory.collectAsStateWithLifecycle()

    val selection = rememberCinemaTabSelection(
        selectedCategory?.title,
        onSelect = { title -> categories.firstOrNull { it.title == title }?.let(provider::selectCategory) },
        onEnterContent = onCategoryAction,
    )
    val listState = rememberLazyListState()
    val categoryRequesters = remember { mutableMapOf<Int, FocusRequester>() }
    var restoreCategory by remember { mutableStateOf<Int?>(null) }
    var initialFocusDone by remember { mutableStateOf(false) }
    // Only the user moving in the sidebar selects the focused category. The other focus moves
    // (initial focus, focused item removed during a navigation, back from the detail) must not.
    var userNavigation by remember { mutableStateOf(false) }

    LaunchedEffect(restoreCategory, selectedCategory?.title) {
        val title = restoreCategory ?: return@LaunchedEffect
        if (title == selectedCategory?.title) {
            val index = categories.indexOfFirst { it.title == title }
            if (index >= 0) {
                listState.scrollToItem(index)
                snapshotFlow { listState.layoutInfo.visibleItemsInfo.any { it.key == title } }.first { it }
                withFrameNanos { }
                categoryRequesters[title]?.requestFocus()
            }
        }
        if (restoreCategory == title) restoreCategory = null
    }

    // Sync scroll when the selected category changes externally (e.g., via search or a deep link)
    LaunchedEffect(selectedCategory?.title) {
        selectedCategory?.let { sel ->
            val index = categories.indexOfFirst { it.title == sel.title }
            if (index != -1) {
                if (listState.layoutInfo.visibleItemsInfo.none { it.index == index }) {
                    listState.scrollToItem(index)
                }
                if (!initialFocusDone) {
                    // The requester is only attached once the item is composed
                    snapshotFlow { listState.layoutInfo.visibleItemsInfo.any { it.index == index } }.first { it }
                    // A pending item focus means the detail pane takes the focus
                    if (provider.pendingFocusKey.value == null) {
                        withFrameNanos { }
                        selectedCategoryFocusRequester.requestFocus()
                    }
                    initialFocusDone = true
                }
            }
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier
            .focusRequester(selectedCategoryFocusRequester)
            .onPreviewKeyEvent {
                if (it.type == KeyEventType.KeyDown && (it.key == Key.DirectionUp || it.key == Key.DirectionDown)) userNavigation = true
                false
            }
            .onFocusChanged { if (!it.hasFocus) userNavigation = false }
            .focusProperties {
                onEnter = {
                    val title = selectedCategory?.title
                    if (title != null && categories.any { it.title == title }) {
                        userNavigation = false
                        val visible = listState.layoutInfo.visibleItemsInfo.any { it.key == title }
                        if (!visible || categoryRequesters[title]?.requestFocus() != true) {
                            restoreCategory = title
                            cancelFocusChange()
                        }
                    }
                }
            }
            .selectableGroup()
            .focusGroup(),
        contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 6.dp, bottom = VlcTVTheme.dimens.overscanVertical),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        items(categories, key = { it.title }, contentType = { "category" }) { category ->
            val isSelected = category.title == selectedCategory?.title
            val itemFocusRequester = remember(category.title) { categoryRequesters.getOrPut(category.title) { FocusRequester() } }

            CategoryItem(
                category = category,
                isSelected = isSelected,
                onFocus = { focused ->
                    selection.onFocus(category.title, focused, autoSelect = userNavigation)
                    if (focused) userNavigation = false
                },
                onAction = { selection.commit(category.title, enterContent = true) },
                focusRequester = itemFocusRequester,
                modifier = Modifier.focusProperties {
                    detailFocusRequester?.let { right = it }
                    if (category.title == categories.firstOrNull()?.title) topFocusRequester?.let { up = it }
                }.cinemaTabKeys(selection, category.title, Key.DirectionRight, confirmEnters = true),
            )
        }
    }
}

@Composable
fun SettingsDetail(
    modifier: Modifier = Modifier,
    onFocusChanged: (Boolean) -> Unit = {},
    focusRequester: FocusRequester,
    sidebarRecallFocusRequester: FocusRequester? = null,
    topFocusRequester: FocusRequester? = null,
) {
    val provider = LocalSettingsProvider.current
    val category by provider.selectedCategory.collectAsStateWithLifecycle()
    val searchQuery by provider.searchQuery.collectAsStateWithLifecycle()
    val searchResults by provider.searchResults.collectAsStateWithLifecycle()
    val pendingFocusKey by provider.pendingFocusKey.collectAsStateWithLifecycle()

    var detailPaneHasFocus by remember { mutableStateOf(false) }

    // Track the last focused item key for each category
    val lastFocusedItemPerCategory = remember { mutableMapOf<Int, String?>() }
    val listState = rememberLazyListState()
    // Focus requesters of the composed items
    val itemFocusRequesters = remember { mutableStateMapOf<String, FocusRequester>() }

    // Handle scrolling to the target item when navigation happens
    LaunchedEffect(category?.title, pendingFocusKey) {
        val currentCategory = category
        if (currentCategory != null) {
            val target = pendingFocusKey
            if (target != null) {
                val index = currentCategory.items.indexOfFirst { it.key == target }
                if (index != -1) {
                    listState.scrollToItem(index)
                    // The requester is only attached once the item is composed
                    val requester = snapshotFlow { itemFocusRequesters[target] }.filterNotNull().first()
                    withFrameNanos { }
                    requester.requestFocus()
                }
                // Consumed even if the focus failed (e.g. touch mode): a pending key blocks the sidebar
                provider.consumeFocusKey()
            }
        }
    }

    // A category selected from the sidebar starts at the top. Not when navigating to one of its items.
    LaunchedEffect(category?.title) {
        val currentCategory = category ?: return@LaunchedEffect
        if (provider.pendingFocusKey.value == null && !detailPaneHasFocus) {
            listState.scrollToItem(0)
            // Reset the memory for this category since we are resetting its scroll to the top
            lastFocusedItemPerCategory.remove(currentCategory.title)
        }
    }

    Column(
        modifier = modifier
            .focusRequester(focusRequester)
            .onFocusChanged { state ->
                detailPaneHasFocus = state.hasFocus
                onFocusChanged(detailPaneHasFocus)
            }
            .focusGroup()
    ) {
        val context = LocalContext.current
        LaunchedEffect(detailPaneHasFocus) {
            if (detailPaneHasFocus) {
                provider.onDetailFocused(context)
            }
        }

        val currentCategory = category
        if (currentCategory != null) {
            val categoryId = currentCategory.title
            val firstFocusableKey = currentCategory.items.firstOrNull {
                it !is SettingItem.Header && provider.isEnabled(it)
            }?.key

            if (currentCategory.title == R.string.search) {
                val searchFocusRequester = remember { FocusRequester() }
                SearchPane(
                    query = searchQuery,
                    results = searchResults,
                    onQueryChanged = { provider.setSearchQuery(it) },
                    onResultClick = { provider.init(it) },
                    focusRequester = searchFocusRequester,
                    left = sidebarRecallFocusRequester,
                    up = topFocusRequester,
                )

                // Redirect focus to search input when detail pane gains focus
                LaunchedEffect(detailPaneHasFocus) {
                    if (detailPaneHasFocus) {
                        searchFocusRequester.requestFocus()
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 6.dp, bottom = VlcTVTheme.dimens.overscanVertical),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(currentCategory.items, key = { it.key }, contentType = { it::class }) { item ->
                        val isEnabled = provider.isEnabled(item)
                        val isHeader = item is SettingItem.Header
                        val itemFocusRequester = rememberRegisteredFocusRequester(itemFocusRequesters, item.key)

                        val itemModifier = Modifier
                            .onFocusChanged { state ->
                                if (state.hasFocus) {
                                    lastFocusedItemPerCategory[categoryId] = item.key
                                }
                            }
                            .focusProperties {
                                sidebarRecallFocusRequester?.let { left = it }
                                if (item.key == firstFocusableKey) topFocusRequester?.let { up = it }
                            }
                            .focusRequester(itemFocusRequester)

                        SettingItemContent(
                            item = item,
                            provider = provider,
                            modifier = itemModifier
                        )

                        // When the detail pane receives focus (e.g. via DPAD RIGHT from sidebar),
                        // redirect it to the last focused item in this category.
                        // A pending navigation focuses its own target.
                        LaunchedEffect(detailPaneHasFocus, category?.title, pendingFocusKey) {
                            if (detailPaneHasFocus && !isHeader && isEnabled && pendingFocusKey == null) {
                                val lastKey = lastFocusedItemPerCategory[categoryId]
                                if (lastKey == item.key || (lastKey == null && item.key == firstFocusableKey)) {
                                    itemFocusRequester.requestFocus()
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun SettingsScreenPreview() {
    val categories = listOf(
        SettingCategory(R.string.video_prefs_category, listOf(
            SettingItem.Toggle("video_toggle", R.string.auto_rescan, R.string.auto_rescan_summary),
            SettingItem.Action("video_action", R.string.medialibrary_directories, R.string.directories_summary)
        ), R.drawable.ic_pref_video),
        SettingCategory(R.string.audio_prefs_category, emptyList(), R.drawable.ic_pref_audio)
    )
    
    VlcTVTheme(cinema = true) {
        CompositionLocalProvider(LocalSettingsProvider provides MockSettingsProvider(categories)) {
            SettingsScreenContent(onBack = {})
        }
    }
}
