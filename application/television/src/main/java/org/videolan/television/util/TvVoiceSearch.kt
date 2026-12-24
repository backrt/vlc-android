package org.videolan.television.util

import android.content.ActivityNotFoundException

internal fun tryLaunchTvVoiceSearch(launch: () -> Unit): Boolean =
    try {
        launch()
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
