/*
 * ************************************************************************
 *  MainActivity.kt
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

package org.videolan.television.ui

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.addCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import org.videolan.television.ui.nativeview.TvMainView
import org.videolan.television.viewmodel.MainActivityViewModel
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.videolan.medialibrary.interfaces.Medialibrary
import org.videolan.resources.ACTION_INIT
import org.videolan.television.update.AppUpdater
import org.videolan.resources.ACTIVITY_RESULT_PREFERENCES
import org.videolan.resources.AndroidDevices
import org.videolan.resources.EXTRA_PARSE
import org.videolan.resources.EXTRA_REMOVE_DEVICE
import org.videolan.resources.EXTRA_TARGET
import org.videolan.resources.EXTRA_UPGRADE
import org.videolan.resources.util.canReadStorage
import org.videolan.resources.util.launchForeground
import org.videolan.television.ui.preferences.PreferencesActivity
import org.videolan.television.util.TvHomeStartup
import org.videolan.television.util.TvSettings
import org.videolan.tools.PREF_TV_UI
import org.videolan.tools.RESULT_RESCAN
import org.videolan.tools.RESULT_RESTART
import org.videolan.tools.RESULT_RESTART_APP
import org.videolan.tools.Settings
import org.videolan.tools.putSingle
import org.videolan.vlc.BuildConfig
import org.videolan.vlc.MediaParsingService
import org.videolan.vlc.enableStorageMonitoring
import org.videolan.vlc.gentv.OPEN_SHORTCUT
import org.videolan.vlc.reloadLibrary
import org.videolan.vlc.util.FileUtils
import org.videolan.vlc.util.Util


@AndroidEntryPoint
class MainActivity : DefaultTvActivity() {
    override val limitDpadRepeats = false
    override val startsMedialibraryOnCreate = false
    private lateinit var startup: TvHomeStartup
    private lateinit var mainView: TvMainView
    private val model by viewModels<MainActivityViewModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            splashScreen.setOnExitAnimationListener { it.remove() }
        }
        Util.checkCpuCompatibility(this)
        val settings = Settings.getInstance(this)
        startup = TvHomeStartup(settings, BuildConfig.VLC_VERSION_CODE)
        Settings.firstRun = startup.firstRun
        if (startup.firstRun && AndroidDevices.hasToForceTV()) {
            settings.putSingle(PREF_TV_UI, true)
            Settings.tvUI = true
        }
        TvSettings.applyPlaybackActionDefaults(settings)
        FileUtils.copyLua(applicationContext, startup.upgrade)
        FileUtils.copyHrtfs(applicationContext, startup.upgrade)
        if (AndroidDevices.watchDevices) enableStorageMonitoring()
        enableEdgeToEdge()
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
        }
        AppUpdater.configureDebugIntent(this, intent)
        val updater = AppUpdater.session(this)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        mainView = TvMainView(
            this, model, saved = savedInstanceState,
            intentRoute = intent.sectionRoute(),
            openPreferences = ::openPreferences,
        )
        if (savedInstanceState == null && intent.action == OPEN_SHORTCUT) mainView.selectShortcutTab()
        setContentView(mainView)
        onBackPressedDispatcher.addCallback(this) { mainView.back.handleBack() }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                updater.status.collect { mainView.updateAvailable(it.offer != null) }
            }
        }

        lifecycleScope.launch {
            delay(3_000)
            try {
                updater.refresh(background = true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // A manual check in Settings reports network and compatibility errors.
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        mainView.navigate(intent.sectionRoute() ?: TvRoute.Home)
        if (intent.action == OPEN_SHORTCUT) mainView.selectShortcutTab()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        (::mainView.isInitialized && mainView.back.dispatchKeyEvent(event)) || super.dispatchKeyEvent(event)

    private fun Intent.sectionRoute() = tvIntentRoute(getStringExtra(EXTRA_TV_SECTION), getIntExtra(EXTRA_TARGET, 0))

    override fun onPostResume() {
        super.onPostResume()
        // The Activity is in the foreground. Check again after a user-initiated grant.
        val canScan = canReadStorage(this)
        if (startup.needsMedialibraryStart(Medialibrary.getInstance().isStarted, canScan)) {
            launchForeground(Intent(ACTION_INIT, null, this, MediaParsingService::class.java)
                .putExtra(EXTRA_PARSE, canScan)
                .putExtra(EXTRA_UPGRADE, startup.upgrade)
                .putExtra(EXTRA_REMOVE_DEVICE, startup.removeOldDevices))
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        mainView.saveState(outState)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        // Release all localized panes after onSaveInstanceState has captured the active route.
        mainView.release()
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    private fun openPreferences() {
        startActivityForResult(Intent(this, PreferencesActivity::class.java), ACTIVITY_RESULT_PREFERENCES)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == ACTIVITY_RESULT_PREFERENCES) {
            when (resultCode) {
                RESULT_RESCAN -> this.reloadLibrary()
                RESULT_RESTART, RESULT_RESTART_APP -> {
                    val intent = Intent(this, if (resultCode == RESULT_RESTART_APP) org.videolan.vlc.StartActivity::class.java else MainActivity::class.java)
                    if (resultCode == RESULT_RESTART_APP) {
                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    }
                    finish()
                    startActivity(intent)
                }
            }
        }
    }

}
