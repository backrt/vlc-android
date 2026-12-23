/*
 * ************************************************************************
 *  SearchViewModel.kt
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

package org.videolan.television.viewmodel

import android.app.Application
import androidx.lifecycle.asFlow
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.videolan.medialibrary.interfaces.Medialibrary
import org.videolan.medialibrary.media.SearchAggregate
import org.videolan.resources.util.getFromMl
import org.videolan.tools.Settings
import javax.inject.Inject
import kotlin.time.Duration.Companion.milliseconds

internal fun String.isTvSearchable(): Boolean {
    val query = trim()
    if (query.isEmpty()) return false
    if (query.codePointCount(0, query.length) >= 2) return true
    // Use code points so supplementary Han works and the predicate also runs on API 23.
    return when (query.codePointAt(0)) {
        in 0x1100..0x11FF, in 0x3041..0x318F, in 0x31A0..0x31FF,
        in 0x3400..0x4DBF, in 0x4E00..0x9FFF, in 0xA960..0xA97F,
        in 0xAC00..0xD7FF, in 0xF900..0xFAFF, in 0xFF66..0xFF9F,
        in 0x1AFF0..0x1AFFF, in 0x1B000..0x1B16F, in 0x20000..0x2FA1F,
        in 0x30000..0x3347F -> true
        else -> false
    }
}

internal sealed interface TvSearchResult {
    val query: String

    data class Loading(override val query: String) : TvSearchResult
    data class Matches(override val query: String, val matches: SearchAggregate, val scanning: Boolean) : TvSearchResult
    data class Failed(override val query: String) : TvSearchResult
}

internal suspend fun loadTvSearch(
    query: String,
    scanning: Boolean,
    awaitLibrary: suspend () -> Medialibrary?,
    search: suspend Medialibrary.() -> SearchAggregate?,
): TvSearchResult = try {
    val library = withTimeoutOrNull(10_000L) { awaitLibrary() }
    if (library == null) TvSearchResult.Failed(query)
    else TvSearchResult.Matches(query, library.search() ?: SearchAggregate(), scanning)
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    TvSearchResult.Failed(query)
}

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class SearchViewModel @Inject constructor(app: Application) : TvMediaViewModel(app) {

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()
    private val retryCount = MutableStateFlow(0)

    internal val searchResult: StateFlow<TvSearchResult?> = combine(
        query.map { it.trim() }.distinctUntilChanged().debounce(500.milliseconds),
        Medialibrary.getState().asFlow().onStart { emit(false) }.distinctUntilChanged(),
        retryCount,
    ) { query, scanning, _ -> query to scanning }
        .transformLatest { (query, scanning) ->
            if (!query.isTvSearchable()) emit(null)
            else {
                emit(TvSearchResult.Loading(query))
                emit(loadTvSearch(query, scanning, awaitLibrary = { getContext().getFromMl { this } }) {
                    withContext(Dispatchers.IO) { search(query, Settings.includeMissing, false) }
                })
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun setQuery(q: String) {
        _query.value = q
    }

    fun retry() {
        retryCount.update { it + 1 }
    }
}
