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

import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import org.videolan.television.ui.compose.composable.components.cinemaEdgeBoundary
import org.videolan.television.ui.compose.composable.lists.CinemaCatalogEntry
import org.videolan.television.ui.compose.composable.lists.CinemaCatalogEntryEffect
import org.videolan.television.ui.compose.composable.lists.CinemaVerticalSelection
import org.videolan.television.ui.compose.composable.lists.LocalCinemaCatalogEntry
import org.videolan.television.ui.compose.composable.lists.LeanbackNativeRows
import org.videolan.television.ui.compose.composable.lists.onShelfDpad
import org.videolan.television.ui.compose.composable.lists.tryCinemaFocus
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
import androidx.compose.ui.platform.LocalInspectionMode
import kotlinx.coroutines.CancellationException
import org.videolan.television.update.AppUpdater
import org.videolan.television.R as TvR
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
import kotlinx.coroutines.flow.first
import org.videolan.television.ui.compose.composable.components.cinemaTabKeys
import org.videolan.television.ui.compose.composable.components.rememberCinemaTabSelection
import org.videolan.television.ui.compose.composable.components.CinemaSubpageBar
import org.videolan.television.ui.compose.composable.components.CinemaSubpageInset
import org.videolan.television.ui.compose.composable.components.cinemaAtmosphere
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
    val current = LocalSettingsProvider.current.selectedCategory.collectAsStateWithLifecycle().value
    val detail = remember { CinemaCatalogEntry() }
    val selectedCategoryFocusRequester = remember { FocusRequester() }
    val backFocusRequester = remember { FocusRequester() }
    val memory = rememberSaveable(saver = listSaver(save = { it.save() }, restore = SettingsCategoryMemory::restore)) {
        SettingsCategoryMemory()
    }
    val detailSelection = current?.let { memory.selection(it.title) }
    var searchFocused by remember(current?.title) { mutableStateOf(false) }

    CompositionLocalProvider(LocalContentColor provides CinemaTextPrimary) {
        Column(Modifier.fillMaxSize().cinemaAtmosphere().padding(top = VlcTVTheme.dimens.overscanVertical)) {
            CinemaSubpageBar(
                onBack = onBack,
                backModifier = Modifier.focusRequester(backFocusRequester)
                    .onShelfDpad(Key.DirectionRight, detail::requestFocus),
                backDown = selectedCategoryFocusRequester.takeIf { current != null },
            ) {
                val title = stringResource(org.videolan.television.R.string.preferences)
                Row(
                    Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (current == null) {
                        Text(title, style = MaterialTheme.typography.titleLarge)
                    } else {
                        Text(title, color = CinemaTextMuted, style = MaterialTheme.typography.bodyLarge)
                        Text("/", color = CinemaTextMuted, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            settingCategoryLabel(current.title), style = MaterialTheme.typography.titleLarge,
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
                    onCategoryAction = detail::requestFocus,
                    selectedCategoryFocusRequester = selectedCategoryFocusRequester,
                    topFocusRequester = backFocusRequester,
                    modifier = Modifier.width(220.dp).fillMaxHeight().padding(bottom = 20.dp),
                    detailHasFocus = { searchFocused || detailSelection?.hasFocus == true },
                    onBack = onBack,
                )
                if (current != null && detailSelection != null) {
                    SettingsDetail(
                        current = current,
                        selection = detailSelection,
                        onSearchFocusChanged = { searchFocused = it },
                        entry = detail,
                        sidebarRecallFocusRequester = selectedCategoryFocusRequester,
                        topFocusRequester = backFocusRequester,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsSidebar(
    onCategoryAction: () -> Boolean,
    modifier: Modifier,
    selectedCategoryFocusRequester: FocusRequester,
    topFocusRequester: FocusRequester,
    detailHasFocus: () -> Boolean,
    onBack: () -> Unit,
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

    fun restoreSelectedCategory(): Boolean {
        val title = provider.selectedCategory.value?.title ?: return false
        userNavigation = false
        val visible = listState.layoutInfo.visibleItemsInfo.any { it.key == title }
        if (visible && categoryRequesters[title]?.tryCinemaFocus() == true) return true
        restoreCategory = title
        return false
    }

    BackHandler {
        // A native row can lose focus without its grid receiving clearChildFocus.
        if (detailHasFocus()) restoreSelectedCategory() else onBack()
    }

    LaunchedEffect(restoreCategory, selectedCategory?.title, categories) {
        val title = restoreCategory ?: return@LaunchedEffect
        if (title == selectedCategory?.title) {
            val index = categories.indexOfFirst { it.title == title }
            if (index >= 0) {
                if (listState.layoutInfo.visibleItemsInfo.none { it.key == title }) listState.scrollToItem(index)
                snapshotFlow { listState.layoutInfo.visibleItemsInfo.any { it.key == title } }.first { it }
                withFrameNanos { }
                categoryRequesters[title]?.tryCinemaFocus()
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
                        restoreSelectedCategory()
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
                    if (!restoreSelectedCategory()) cancelFocusChange()
                }
            }
            .selectableGroup()
            .focusGroup(),
        contentPadding = PaddingValues(horizontal = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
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
                modifier = Modifier.cinemaEdgeBoundary(
                    blockLeft = true, blockDown = category.title == categories.lastOrNull()?.title,
                ).focusProperties {
                    if (category.title == categories.firstOrNull()?.title) up = topFocusRequester
                }.cinemaTabKeys(selection, category.title, Key.DirectionRight, onCategoryAction),
            )
        }
    }
}

internal class SettingsCategoryMemory {
    private val selections = mutableMapOf<Int, CinemaVerticalSelection>()

    fun selection(category: Int): CinemaVerticalSelection =
        selections.getOrPut(category) { CinemaVerticalSelection() }

    fun save(): List<Any> = buildList {
        selections.forEach { (category, selection) ->
            add(category)
            add(selection.memory.key.orEmpty())
            add(selection.memory.position)
            add(selection.memory.scrollOffset)
        }
    }

    companion object {
        fun restore(values: List<Any>) = SettingsCategoryMemory().apply {
            for (index in values.indices step 4) {
                selection(values[index] as Int).memory.apply {
                    key = (values[index + 1] as String).ifEmpty { null }
                    position = values[index + 2] as Int
                    scrollOffset = values[index + 3] as Int
                }
            }
        }
    }
}

@Composable
private fun SettingsDetail(
    current: SettingCategory,
    selection: CinemaVerticalSelection,
    modifier: Modifier = Modifier,
    onSearchFocusChanged: (Boolean) -> Unit,
    entry: CinemaCatalogEntry,
    sidebarRecallFocusRequester: FocusRequester,
    topFocusRequester: FocusRequester,
) {
    val provider = LocalSettingsProvider.current
    val searchQuery by provider.searchQuery.collectAsStateWithLifecycle()
    val searchResults by provider.searchResults.collectAsStateWithLifecycle()
    val pendingFocusKey by provider.pendingFocusKey.collectAsStateWithLifecycle()
    val search = remember { FocusRequester() }
    val context = LocalContext.current
    val isSearch = current.title == R.string.search
    val sidebar = sidebarRecallFocusRequester::tryCinemaFocus

    CompositionLocalProvider(LocalCinemaCatalogEntry provides entry) {
        CinemaCatalogEntryEffect { if (isSearch) search.tryCinemaFocus() else selection.enter() }
    }
    key(current.title) {
        Box(modifier) {
            if (isSearch) {
                SearchPane(
                    query = searchQuery, results = searchResults, onQueryChanged = provider::setSearchQuery,
                    onResultClick = provider::init, focusRequester = search, resultFocus = selection,
                    left = sidebarRecallFocusRequester, up = topFocusRequester, onFieldFocus = onSearchFocusChanged,
                )
            } else {
                val inspection = LocalInspectionMode.current
                val hasUpdateRow = current.items.any { it.key == KEY_ACTION_APP_UPDATE }
                val updater = remember(context, inspection, hasUpdateRow) {
                    if (!inspection && hasUpdateRow) AppUpdater.session(context) else null
                }
                val update = updater?.status?.collectAsStateWithLifecycle()?.value
                LaunchedEffect(updater) {
                    try {
                        updater?.initialize()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        // Keep the installed-version label if persisted update state is unavailable.
                    }
                }
                val rows = current.items.map { item ->
                    val row = nativeSettingRow(item, provider)
                    if (item.key != KEY_ACTION_APP_UPDATE) row else {
                        val offered = update?.offer
                        row.copy(subtitle = if (offered != null)
                            stringResource(TvR.string.tv_update_found_version, offered.versionName)
                        else stringResource(TvR.string.tv_update_current,
                            update?.installedVersion?.ifBlank { null } ?: org.videolan.vlc.BuildConfig.VLC_VERSION_NAME))
                    }
                }
                val items = current.items.associateBy { it.key }
                var openDialog by remember { mutableStateOf<String?>(null) }
                var nativeDetailFocused by remember { mutableStateOf(false) }
                LaunchedEffect(nativeDetailFocused) {
                    if (nativeDetailFocused && selection.hasFocus) provider.onDetailFocused(context)
                }
                LeanbackNativeRows(
                    rows, selection, modifier = Modifier.fillMaxSize(), rowHeight = 64.dp,
                    rememberScrollOffset = true,
                    bottom = VlcTVTheme.dimens.overscanVertical,
                    up = topFocusRequester::tryCinemaFocus, left = sidebar, fallback = sidebar,
                    onFocus = { nativeDetailFocused = it },
                    onClick = { key ->
                        val item = items[key]
                        if (item != null && provider.isEnabled(item)) {
                            when (item) {
                                is SettingItem.Toggle -> provider.updateBooleanSetting(context, item, !provider.getBooleanValue(item))
                                is SettingItem.Action -> provider.executeAction(context, item)
                                is SettingItem.Color -> provider.pickColor(context, item)
                                is SettingItem.Header -> Unit
                                else -> openDialog = item.key
                            }
                        }
                    },
                )
                openDialog?.let(items::get)?.let { SettingItemDialog(it, provider) { openDialog = null } }
                LaunchedEffect(pendingFocusKey) {
                    val target = pendingFocusKey ?: return@LaunchedEffect
                    val index = rows.indexOfFirst { it.key == target && it.enabled && !it.heading }
                    if (index >= 0) {
                        selection.select(target, index)
                        withFrameNanos { }
                        selection.enter()
                    }
                    provider.consumeFocusKey()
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
