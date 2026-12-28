/*****************************************************************************
 * SearchActivity.kt
 *
 * Copyright © 2014-2025 VLC authors, VideoLAN and VideoLabs
 * Author: Geoffrey Métais
 *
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
 */
package org.videolan.television.ui

import org.videolan.television.ui.nativeview.installCinemaAmbient
import android.app.SearchManager
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.os.ConfigurationCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.television.showcase.TvShowcaseCatalogProvider
import org.videolan.television.ui.nativeview.SearchPage
import org.videolan.television.util.tryLaunchTvVoiceSearch
import org.videolan.television.viewmodel.SearchViewModel

@AndroidEntryPoint
class SearchActivity : DefaultTvActivity() {

    private val viewModel: SearchViewModel by viewModels()
    private lateinit var page: SearchPage

    private val voiceSearchLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
                ?.let(viewModel::setQuery)
        } else if (result.resultCode != RESULT_CANCELED) {
            page.showVoiceUnavailable(true)
        }
    }

    public override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handleIntent(intent)
        else savedInstanceState.getString(STATE_QUERY)?.let(viewModel::setQuery)

        page = SearchPage(this, viewModel::setQuery, viewModel::retry, ::startVoiceSearch, ::openMedia)
        setContentView(page.root)
        installCinemaAmbient()
        page.focusQuery()
        page.showVoiceUnavailable(savedInstanceState?.getBoolean(STATE_VOICE_UNAVAILABLE) == true)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(viewModel.query, viewModel.searchResult) { query, result -> query to result }
                    .collect { (query, result) -> page.render(query, result) }
            }
        }
        TvShowcaseCatalogProvider.create?.let { create ->
            lifecycleScope.launch {
                val language = ConfigurationCompat.getLocales(resources.configuration)[0]?.language.orEmpty()
                page.showcase = create(language)
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(STATE_QUERY, viewModel.query.value)
        outState.putBoolean(STATE_VOICE_UNAVAILABLE, page.voiceUnavailable)
        super.onSaveInstanceState(outState)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent) {
        if (Intent.ACTION_SEARCH == intent.action || "com.google.android.gms.actions.SEARCH_ACTION" == intent.action) {
            intent.getStringExtra(SearchManager.QUERY)?.let(viewModel::setQuery)
        }
    }

    private fun openMedia(item: MediaLibraryItem) {
        TvUtil.openMedia(this, item)
        finish()
    }

    private fun startVoiceSearch() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        }
        page.showVoiceUnavailable(!tryLaunchTvVoiceSearch { voiceSearchLauncher.launch(intent) })
    }

    override fun onSearchRequested(): Boolean {
        startVoiceSearch()
        return true
    }

    private companion object {
        const val STATE_QUERY = "search_query"
        const val STATE_VOICE_UNAVAILABLE = "search_voice_unavailable"
    }
}
