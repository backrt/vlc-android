package org.videolan.television.util

import android.content.SharedPreferences
import androidx.core.content.edit
import org.videolan.resources.PREF_FIRST_RUN
import org.videolan.tools.KEY_MEDIALIBRARY_SCAN
import org.videolan.tools.KEY_TV_ONBOARDING_DONE
import org.videolan.tools.ML_SCAN_ON
import org.videolan.tools.PREF_SHOW_VIDEO_SETTINGS_DISCLAIMER
import org.videolan.vlc.KEY_TV_INITIAL_SCAN_PENDING

internal class TvHomeStartup(private val settings: SharedPreferences, currentVersion: Int) {
    private val savedVersion = settings.getInt(PREF_FIRST_RUN, -1)
    val firstRun = savedVersion == -1
    val upgrade = savedVersion != currentVersion
    val removeOldDevices = savedVersion in 3028201..3028399

    init {
        val hasScanSetting = settings.contains(KEY_MEDIALIBRARY_SCAN)
        val setupIncomplete = !settings.getBoolean(KEY_TV_ONBOARDING_DONE, false)
        settings.edit {
            putInt(PREF_FIRST_RUN, currentVersion)
            putBoolean(KEY_TV_ONBOARDING_DONE, true)
            putBoolean(PREF_SHOW_VIDEO_SETTINGS_DISCLAIMER, !firstRun && savedVersion < 3060330)
            if (!hasScanSetting) putInt(KEY_MEDIALIBRARY_SCAN, ML_SCAN_ON)
            // The initial scan may have to wait until the user grants access in Settings.
            if (firstRun || (setupIncomplete && !hasScanSetting)) putBoolean(KEY_TV_INITIAL_SCAN_PENDING, true)
        }
    }

    fun needsMedialibraryStart(libraryStarted: Boolean, canReadStorage: Boolean): Boolean =
        !libraryStarted || (canReadStorage && settings.getBoolean(KEY_TV_INITIAL_SCAN_PENDING, false))
}
