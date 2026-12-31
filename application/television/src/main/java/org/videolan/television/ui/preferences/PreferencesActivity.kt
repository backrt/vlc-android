/*
 * *************************************************************************
 *  PreferencesActivity.java
 * **************************************************************************
 *  Copyright © 2015 VLC authors and VideoLAN
 *  Author: Geoffrey Métais
 *
 *  This program is free software; you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation; either version 2 of the License, or
 *  (at your option) any later version.
 *
 *  This program is distributed in the hope that it will be useful,
 *  but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *  GNU General Public License for more details.
 *
 *  You should have received a copy of the GNU General Public License
 *  along with this program; if not, write to the Free Software
 *  Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston MA 02110-1301, USA.
 *  ***************************************************************************
 */

package org.videolan.television.ui.preferences

import android.content.Intent
import android.os.Bundle
import android.view.MenuItem
import android.widget.Toast
import android.view.View
import androidx.activity.addCallback
import androidx.activity.viewModels
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import org.videolan.resources.VLCInstance
import org.videolan.resources.util.getFromMl
import org.videolan.television.ui.COLOR_PICKER_SELECTED_COLOR
import org.videolan.television.ui.DefaultTvActivity
import org.videolan.television.ui.PlayerSettingsPinActivity
import org.videolan.television.update.AppUpdater
import org.videolan.tools.*
import org.videolan.tools.Settings.isPinCodeSet
import org.videolan.vlc.R
import org.videolan.vlc.gui.PinCodeActivity
import org.videolan.vlc.gui.PinCodeReason
import org.videolan.vlc.gui.browser.EXTRA_MRL
import org.videolan.vlc.gui.showTvModalMessage
import org.videolan.vlc.gui.helpers.UiTools
import org.videolan.vlc.gui.preferences.EXTRA_PREF_END_POINT
import org.videolan.vlc.gui.preferences.search.PreferenceParser
import org.videolan.vlc.media.MediaUtils

// Resolve saved resource IDs and preference keys against the new language's categories.
internal fun SettingsViewModel.restoreNavigation(state: Bundle) {
    refreshLocale()
    categories.value.firstOrNull { it.title == state.getInt("category") }?.let(::selectCategory)
    setSearchQuery(state.getString("query").orEmpty())
    state.getString("pendingFocus")?.let(::init)
}

// This host keeps the video window started behind the same opaque settings canvas.
class PlayerPreferencesActivity : PreferencesActivity()

@AndroidEntryPoint
open class PreferencesActivity : DefaultTvActivity() {
    private val viewModel: SettingsViewModel by viewModels()

    private lateinit var screen: NativeSettingsScreen
    private var pinVerified = false
    private val tvUiPreference get() = viewModel.getBooleanValue(PREF_TV_UI)
    private var initialTvUi = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) viewModel.init(readPreferenceEndPoint())
        else viewModel.restoreNavigation(savedInstanceState)
        initialTvUi = savedInstanceState?.getBoolean(PREF_TV_UI, tvUiPreference) ?: tvUiPreference
        val requiresPin = Settings.getInstance(this).getBoolean(KEY_RESTRICT_SETTINGS, false) && isPinCodeSet()
        pinVerified = !requiresPin || savedInstanceState?.getBoolean("verified") == true
        screen = NativeSettingsScreen(
            this, viewModel,
            SettingsCategoryMemory.restore(savedInstanceState?.getStringArrayList("rowFocus").orEmpty()),
            savedInstanceState?.getBoolean("detailFocus") == true,
        )
        screen.view.visibility = if (pinVerified) View.VISIBLE else View.INVISIBLE
        setContentView(screen.view)
        onBackPressedDispatcher.addCallback(this) {
            if (!screen.back()) finish()
        }
        observeSettings()
        if (!pinVerified && savedInstanceState == null) {
            val check = PinCodeActivity.getIntent(this, PinCodeReason.CHECK)
            if (this is PlayerPreferencesActivity) check.setClass(this, PlayerSettingsPinActivity::class.java)
            startActivityForResult(check, REQUEST_CODE_PIN_CHECK)
        }
    }

    override fun onTvThemeChanged() {
        // Keep the live ViewModel, PIN authorization, category, query and remembered row.
        val old = screen
        val host = old.view.parent as android.view.ViewGroup
        old.view.descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
        old.release()
        screen = NativeSettingsScreen(this, viewModel, old.memory, restoreDetail = true)
        val next = screen.view
        next.visibility = if (pinVerified) View.VISIBLE else View.INVISIBLE
        next.alpha = 0f
        host.addView(next, old.view.layoutParams)
        screen.render(AppUpdater.session(this).status.value)
        screen.setLibraryFolderCount(libraryFolderCount)
        next.post(screen::dispatchPendingFocus)
        next.animate().alpha(1f).setDuration(160L).withEndAction { host.removeView(old.view) }.start()
    }

    private var libraryFolderCount: Int? = null

    private fun observeSettings() {
        val updater = AppUpdater.session(this)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    combine(viewModel.categories, viewModel.selectedCategory, viewModel.searchResults,
                        viewModel.pendingFocusKey, viewModel.preferenceChanges) { _, _, _, _, _ -> Unit }
                        .collect { screen.render(updater.status.value) }
                }
                launch { viewModel.searchQuery.collect { screen.render(updater.status.value) } }
                launch { updater.status.collect { screen.render(it) } }
                launch {
                    libraryFolderCount = getFromMl { foldersList.size }
                    screen.setLibraryFolderCount(libraryFolderCount)
                }
                launch {
                    try {
                        updater.initialize()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        // The installed version remains available when the persisted offer cannot be read.
                    }
                }
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && ::screen.isInitialized && pinVerified) screen.view.post(screen::dispatchPendingFocus)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        viewModel.selectedCategory.value?.let { outState.putInt("category", it.title) }
        outState.putString("query", viewModel.searchQuery.value)
        outState.putString("pendingFocus", viewModel.pendingFocusKey.value)
        outState.putBoolean("verified", pinVerified)
        outState.putBoolean(PREF_TV_UI, initialTvUi)
        outState.putStringArrayList("rowFocus", screen.memory.save())
        outState.putBoolean("detailFocus", screen.isDetailFocused())
    }

    override fun onDestroy() {
        screen.release()
        super.onDestroy()
    }

    // An endpoint can be an XML resource ID, a key, or a parcelled search result.
    @Suppress("DEPRECATION")
    private fun readPreferenceEndPoint(): Any? = intent.extras?.get(EXTRA_PREF_END_POINT)

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == REQUEST_CODE_RESTART_APP) {
            if (resultCode == 1) setRestartAppFinal()
            return
        }
        if (resultCode != RESULT_OK) {
            if (requestCode == REQUEST_CODE_PIN_CHECK) finish() // Pin code check failed
            super.onActivityResult(requestCode, resultCode, data)
            return
        }


        when (requestCode) {
            REQUEST_CODE_PIN_CHECK -> {
                pinVerified = true
                screen.view.visibility = View.VISIBLE
                screen.view.post(screen::dispatchPendingFocus)
            }
            REQUEST_CODE_PIN_MODIFY -> Toast.makeText(this, R.string.pin_code_modified, Toast.LENGTH_LONG).show()
            REQUEST_CODE_COLOR_SUBTITLES -> data?.let { viewModel.updateColorSetting(KEY_SUBTITLES_COLOR, it.getIntExtra(COLOR_PICKER_SELECTED_COLOR, 0)) }
            REQUEST_CODE_COLOR_BACKGROUND -> data?.let { viewModel.updateColorSetting(KEY_SUBTITLES_BACKGROUND_COLOR, it.getIntExtra(COLOR_PICKER_SELECTED_COLOR, 0)) }
            REQUEST_CODE_COLOR_SHADOW -> data?.let { viewModel.updateColorSetting(KEY_SUBTITLES_SHADOW_COLOR, it.getIntExtra(COLOR_PICKER_SELECTED_COLOR, 0)) }
            REQUEST_CODE_COLOR_OUTLINE -> data?.let { viewModel.updateColorSetting(KEY_SUBTITLES_OUTLINE_COLOR, it.getIntExtra(COLOR_PICKER_SELECTED_COLOR, 0)) }
            REQUEST_CODE_SETTINGS_RESTORE -> {
                data?.getStringExtra(EXTRA_MRL)?.let { mrl ->
                    lifecycleScope.launch {
                        try {
                            val localeChanged = PreferenceParser.restoreSettings(this@PreferencesActivity, mrl.toUri())
                            if (!localeChanged) {
                                VLCInstance.restart()
                                setRestartApp()
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (e: Exception) {
                            UiTools.snacker(this@PreferencesActivity, getString(R.string.invalid_settings_file))
                        }
                    }
                }
            }
            REQUEST_CODE_SOUNDFONT_PICKER -> {
                data?.getStringExtra(EXTRA_MRL)?.let { mrl ->
                    lifecycleScope.launch {
                        MediaUtils.useAsSoundFont(this@PreferencesActivity, mrl.toUri())
                        VLCInstance.restart()
                        setRestartApp()
                    }
                }
            }
        }
        super.onActivityResult(requestCode, resultCode, data)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            onBackPressedDispatcher.onBackPressed()
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    override fun finish() {
        // Keep the screen open while toggling the interface. The launcher applies the new
        // mode once the user leaves settings, even if other rows requested a lighter refresh.
        if (tvUiPreference != initialTvUi) setResult(RESULT_RESTART_APP)
        super.finish()
    }

    fun setRestart() {
        setResult(RESULT_RESTART)
    }

    fun setRestartApp() {
        showTvModalMessage(R.string.restart_vlc, R.string.restart_message,
            R.string.restart_message_OK, R.string.restart_message_Later, onConfirm = ::setRestartAppFinal)
    }

    fun setRestartAppFinal() {
        setResult(RESULT_RESTART_APP)
        finish()
    }
}
