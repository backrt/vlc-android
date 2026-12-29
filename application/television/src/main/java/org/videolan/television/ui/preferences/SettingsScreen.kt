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

import android.content.Context
import android.text.InputType
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import androidx.core.widget.doAfterTextChanged
import org.videolan.television.R as TvR
import org.videolan.television.ui.nativeview.CinemaFocusAttempt
import org.videolan.television.ui.nativeview.CinemaNativeRow
import org.videolan.television.ui.nativeview.CinemaNativeRowsView
import org.videolan.television.ui.nativeview.CinemaStyle
import org.videolan.television.ui.nativeview.CinemaToolPage
import org.videolan.television.ui.nativeview.CinemaVerticalSelection
import org.videolan.television.ui.nativeview.cinemaEditText
import org.videolan.television.ui.nativeview.cinemaText
import org.videolan.television.ui.nativeview.dp
import org.videolan.television.ui.nativeview.routeToolDirections
import org.videolan.television.update.UpdateStatus
import org.videolan.vlc.R
import org.videolan.vlc.gui.view.TvEdgeDirection

internal class SettingsCategoryMemory {
    private val selections = mutableMapOf<Int, CinemaVerticalSelection>()

    fun selection(category: Int): CinemaVerticalSelection = selections.getOrPut(category) { CinemaVerticalSelection() }

    fun save(): ArrayList<String> = arrayListOf<String>().apply {
        selections.forEach { (category, selection) ->
            add(category.toString())
            add(selection.memory.key.orEmpty())
            add(selection.memory.position.toString())
            add("0") // Keep the saved-state slot for the legacy scroll offset.
        }
    }

    companion object {
        fun restore(values: List<String>) = SettingsCategoryMemory().apply {
            for (index in values.indices step 4) {
                selection(values[index].toInt()).memory.apply {
                    key = values[index + 1].ifEmpty { null }
                    position = values[index + 2].toInt()
                }
            }
        }
    }
}

internal class NativeSettingsScreen(
    private val activity: PreferencesActivity,
    private val provider: SettingsProvider,
    val memory: SettingsCategoryMemory,
    restoreDetail: Boolean,
) {
    private val title = activity.getText(TvR.string.preferences)
    val view = CinemaToolPage(activity, title, clock = true)
    private val sidebar = CinemaNativeRowsView(activity, infuse = true)
    private val detail = CinemaNativeRowsView(activity, infuse = true, grouped = true)
    private val results = CinemaNativeRowsView(activity, infuse = true, grouped = true)
    private val searchField = activity.cinemaEditText(infuse = true).apply {
        hint = activity.getText(R.string.search)
        inputType = InputType.TYPE_CLASS_TEXT
        imeOptions = EditorInfo.IME_ACTION_SEARCH
        setText(provider.searchQuery.value)
        doAfterTextChanged { provider.setSearchQuery(it.toString()) }
    }
    private val empty = activity.cinemaText(activity.getText(R.string.no_result), color = CinemaStyle.Muted)
    private val searchPane = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private val categorySelection = CinemaVerticalSelection()
    private val searchSelection = memory.selection(R.string.search)
    private var category: SettingCategory? = null
    private var focusedDetailCategory: Int? = null
    private var initialFocusPending = true
    private var enterDetailPending = restoreDetail
    private var settingUpSidebar = false
    private var updater: UpdateStatus? = null
    private var libraryFolderCount: Int? = null

    init {
        view.back.requestCinemaFocusWhenReady()
        view.back.routeToolDirections { direction ->
            when {
                direction == TvEdgeDirection.Down -> focusSidebar()
                direction == endDirection() -> enterDetail()
                else -> false
            }
        }
        sidebar.onTop = view.back::requestFocus
        sidebar.onEnd = {
            categorySelection.memory.key?.let(::selectCategory)
            enterDetail()
        }
        sidebar.onClick = { key ->
            selectCategory(key)
            enterDetail()
        }
        sidebar.onRowFocus = { key ->
            if (!settingUpSidebar) sidebar.post {
                if (sidebar.hasFocus() && categorySelection.memory.key == key) selectCategory(key)
            }
        }
        detail.onTop = view.back::requestFocus
        detail.onStart = ::focusSidebar
        detail.fallback = ::focusSidebar
        detail.onGridFocus = { focused ->
            val title = category?.title?.takeIf { focused && it == provider.selectedCategory.value?.title }
            if (focusedDetailCategory != title) {
                focusedDetailCategory = title
                if (title != null) provider.onDetailFocused(activity)
            }
        }
        detail.onClick = click@{ key ->
            val item = category?.items?.firstOrNull { it.key == key } ?: return@click
            if (!provider.isEnabled(item)) return@click
            when (item) {
                is SettingItem.Header -> Unit
                is SettingItem.Action -> provider.executeAction(activity, item)
                is SettingItem.Color -> provider.pickColor(activity, item)
                is SettingItem.Toggle, is SettingItem.Options, is SettingItem.MultiOptions,
                is SettingItem.Input, is SettingItem.Slider ->
                    activity.editSettingsItem(item, provider) { restoreEditorFocus(item.key) }
            }
        }
        results.onTop = searchField::requestFocus
        results.onStart = ::focusSidebar
        results.fallback = searchField::requestFocus
        results.onClick = click@{ key ->
            val result = provider.searchResults.value.firstOrNull { it.key == key } ?: return@click
            hideKeyboard()
            view.back.requestFocus()
            provider.init(result)
            enterDetailPending = true
            render()
        }
        searchField.routeToolDirections { direction ->
            when (direction) {
                TvEdgeDirection.Up -> view.back.requestFocus()
                TvEdgeDirection.Down -> searchSelection.enter()
                startDirection() -> if (searchField.selectionStart <= 0) {
                    hideKeyboard()
                    focusSidebar()
                } else false
                else -> false
            }
        }
        searchField.setOnEditorActionListener { _, action, _ ->
            if (action != EditorInfo.IME_ACTION_SEARCH) false
            else {
                hideKeyboard()
                searchSelection.enter()
                true
            }
        }

        searchPane.addView(searchField, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            setMargins(activity.dp(6), activity.dp(4), activity.dp(6), activity.dp(6))
        })
        searchPane.addView(empty, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = activity.dp(12) })
        searchPane.addView(results, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))

        val body = LinearLayout(activity).apply { clipChildren = false }
        val content = android.widget.FrameLayout(activity).apply { clipChildren = false; clipToPadding = false }
        content.addView(detail, android.widget.FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        content.addView(searchPane, android.widget.FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        body.addView(sidebar, LinearLayout.LayoutParams(activity.dp(248), MATCH_PARENT))
        body.addView(content, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f).apply { marginStart = activity.dp(48) })
        view.addView(body, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))

        sizeRows(sidebar, 50, 4)
        sizeRows(detail, 68, 0)
        sizeRows(results, 58, 0)
    }

    private fun sizeRows(grid: CinemaNativeRowsView, rowHeight: Int, gap: Int) {
        val inset = activity.dp(6)
        grid.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (right - left != oldRight - oldLeft) {
                val cell = (right - left - inset * 2).coerceAtLeast(1)
                grid.configure(1, cell, 0, activity.dp(gap), inset, inset)
                grid.sizeCells(cell, activity.dp(rowHeight), focusableBounds = true)
            }
        }
        grid.sizeCells(MATCH_PARENT, activity.dp(rowHeight), focusableBounds = true)
    }

    fun setLibraryFolderCount(count: Int) {
        if (libraryFolderCount == count) return
        libraryFolderCount = count
        render()
    }

    fun render(update: UpdateStatus? = updater) {
        updater = update
        val categories = provider.categories.value
        val next = provider.selectedCategory.value
        val oldTitle = category?.title
        category = next
        val index = categories.indexOfFirst { it.title == next?.title }
        val search = next?.title == R.string.search
        settingUpSidebar = true
        if (oldTitle != next?.title && index >= 0) categorySelection.select(next?.title.toString(), index)
        sidebar.update(categories.map {
            CinemaNativeRow(it.title.toString(), categoryLabel(activity, it.title), icon = it.icon ?: 0,
                category = true, highlighted = it.title == next?.title)
        }, categorySelection)
        settingUpSidebar = false

        searchPane.visibility = if (search) View.VISIBLE else View.GONE
        detail.visibility = if (next != null && !search) View.VISIBLE else View.GONE
        if (search) {
            detail.disarmFocus()
            val query = provider.searchQuery.value.trim()
            val matches = provider.searchResults.value.filter { it.matchesSettingsQuery(query) }
            empty.visibility = if (query.length >= 2 && matches.isEmpty()) View.VISIBLE else View.GONE
            val rows = if (query.length < 2) emptyList() else matches.map {
                CinemaNativeRow(it.key, it.title, subtitle = it.summary.ifBlank { it.category })
            }
            results.update(rows, searchSelection)
        } else if (next != null) {
            results.disarmFocus()
            val rows = next.items.flatMap { item ->
                val row = activity.nativeSettingsRow(item, provider)
                if (item.key == KEY_ACTION_APP_UPDATE) {
                    val version = update?.offer?.versionName ?: update?.installedVersion?.ifBlank { null }
                        ?: org.videolan.vlc.BuildConfig.VLC_VERSION_NAME
                    listOf(
                        CinemaNativeRow("app-heading", activity.getString(TvR.string.tv_settings_app_group), heading = true),
                        row.copy(subtitle = activity.getString(TvR.string.tv_settings_update_summary), value = "$version  ›"),
                    )
                } else if (item.key == KEY_ACTION_DIRECTORIES) {
                    val count = libraryFolderCount?.let {
                        activity.resources.getQuantityString(TvR.plurals.tv_settings_library_folders, it, it)
                    }
                    listOf(row.copy(value = count?.let { "$it  ›" } ?: "›"))
                } else if (item is SettingItem.Action) listOf(row.copy(value = "›"))
                else listOf(row)
            }
            val selection = memory.selection(next.title)
            val target = provider.pendingFocusKey.value
            val targetIndex = rows.indexOfFirst { it.key == target && it.enabled && !it.heading }
            if (targetIndex >= 0) selection.select(target, targetIndex)
            detail.update(rows, selection, enabled = rows.any { it.enabled && !it.heading })
            if (targetIndex >= 0) enterDetailPending = true
        }
        dispatchPendingFocus()
    }

    fun dispatchPendingFocus() {
        if (!view.hasWindowFocus() || !view.isShown) return
        if (enterDetailPending && enterDetail()) {
            enterDetailPending = false
            initialFocusPending = false
            provider.consumeFocusKey()
        } else if (initialFocusPending && focusSidebar()) {
            initialFocusPending = false
        }
    }

    private fun selectCategory(key: String) {
        val selected = provider.categories.value.firstOrNull { it.title.toString() == key } ?: return
        if (provider.selectedCategory.value?.title == selected.title) return
        provider.consumeFocusKey()
        enterDetailPending = false
        provider.selectCategory(selected)
        render()
    }

    fun isDetailFocused(): Boolean = detail.hasFocus() || searchPane.hasFocus()

    fun back(): Boolean {
        if (!isDetailFocused()) return false
        hideKeyboard()
        return focusSidebar() || view.back.requestFocus()
    }

    private fun restoreEditorFocus(key: String) {
        val shown = category ?: return
        val index = shown.items.indexOfFirst { it.key == key }
        if (index < 0) return
        memory.selection(shown.title).select(key, index)
        enterDetailPending = true
        dispatchPendingFocus()
    }

    fun release() {
        sidebar.release()
        detail.release()
        results.release()
    }

    private fun focusSidebar() = categorySelection.enter()
    private fun enterDetail(): Boolean = when (category?.title) {
        null -> false
        R.string.search -> searchField.requestFocus()
        else -> detail.enterRememberedResult(firstItem = false, onUnavailable = { focusSidebar() }) !=
            CinemaFocusAttempt.Unavailable
    }
    private fun hideKeyboard() {
        activity.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(searchField.windowToken, 0)
    }
    private fun startDirection() =
        if (view.layoutDirection == View.LAYOUT_DIRECTION_RTL) TvEdgeDirection.Right else TvEdgeDirection.Left
    private fun endDirection() =
        if (view.layoutDirection == View.LAYOUT_DIRECTION_RTL) TvEdgeDirection.Left else TvEdgeDirection.Right

    private fun View.requestCinemaFocusWhenReady() {
        isFocusableInTouchMode = true
        requestFocus()
    }
}

internal fun categoryLabel(context: Context, title: Int): String =
    context.getString(if (title == R.string.general) TvR.string.tv_settings_general else title)
