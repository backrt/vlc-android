/*
 * ************************************************************************
 *  MainActivityViewModel.kt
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

package org.videolan.television.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.videolan.medialibrary.media.MediaLibraryItem
import javax.inject.Inject

@HiltViewModel
class FileBrowserViewModel @Inject constructor(app: Application) : AndroidViewModel(app) {
    private val _currentPathEntry: MutableStateFlow<MediaLibraryItem?> = MutableStateFlow(null)
    val currentPathEntry: StateFlow<MediaLibraryItem?> = _currentPathEntry.asStateFlow()

    private data class PreviousFolder(val item: MediaLibraryItem, val focusedKey: String)

    private val backStack = mutableListOf<PreviousFolder>()
    val focusToRestore = MutableStateFlow("")

    fun setCurrentPathEntry(item: MediaLibraryItem, lastFocusedKey: String = "") {
        _currentPathEntry.value?.let { backStack.add(PreviousFolder(it, lastFocusedKey)) }
        focusToRestore.value = ""
        _currentPathEntry.value = item
    }

    fun breadcrumbTrail(): List<MediaLibraryItem> =
        backStack.map { it.item } + listOfNotNull(_currentPathEntry.value)

    fun popBackStack(): Boolean = backToBreadcrumb(backStack.lastIndex)

    fun backToBreadcrumb(index: Int): Boolean {
        val target = backStack.getOrNull(index) ?: return false
        backStack.subList(index, backStack.size).clear()
        focusToRestore.value = target.focusedKey
        _currentPathEntry.value = target.item
        return true
    }
}
