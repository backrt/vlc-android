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

import android.app.SearchManager
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import dagger.hilt.android.AndroidEntryPoint
import org.videolan.television.showcase.LocalTvShowcaseCatalog
import org.videolan.television.showcase.rememberTvShowcaseCatalog
import org.videolan.television.ui.compose.composable.screens.SearchScreen
import org.videolan.television.ui.compose.theme.VlcTVTheme
import org.videolan.television.util.tryLaunchTvVoiceSearch
import org.videolan.television.viewmodel.SearchViewModel

@AndroidEntryPoint
class SearchActivity : DefaultTvActivity() {

    private val viewModel: SearchViewModel by viewModels()
    private val voiceSearchUnavailable = mutableStateOf(false)

    private val voiceSearchLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            val spokenText: String? =
                result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            spokenText?.let { viewModel.setQuery(it) }
        } else if (result.resultCode != RESULT_CANCELED) {
            voiceSearchUnavailable.value = true
        }
    }

    public override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIntent(intent)
        setContent {
            VlcTVTheme(cinema = true) {
                CompositionLocalProvider(LocalTvShowcaseCatalog provides rememberTvShowcaseCatalog()) {
                    SearchScreen(
                        viewModel = viewModel,
                        onBack = { onBackPressedDispatcher.onBackPressed() },
                        onVoiceSearchClick = ::startVoiceSearch,
                        voiceSearchUnavailable = voiceSearchUnavailable.value,
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent) {
        if (Intent.ACTION_SEARCH == intent.action || "com.google.android.gms.actions.SEARCH_ACTION" == intent.action) {
            intent.getStringExtra(SearchManager.QUERY)?.let { query ->
                viewModel.setQuery(query)
            }
        }
    }

    private fun startVoiceSearch(): Boolean {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        }
        val launched = tryLaunchTvVoiceSearch { voiceSearchLauncher.launch(intent) }
        voiceSearchUnavailable.value = !launched
        return launched
    }

    override fun onSearchRequested(): Boolean {
        startVoiceSearch()
        return true
    }
}
