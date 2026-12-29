package org.videolan.vlc.gui.dialogs

import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.videolan.tools.KEY_INCOGNITO
import org.videolan.tools.KEY_INCOGNITO_PLAYBACK_SPEED_AUDIO_GLOBAL_VALUE
import org.videolan.tools.KEY_INCOGNITO_PLAYBACK_SPEED_VIDEO_GLOBAL_VALUE
import org.videolan.tools.KEY_PLAYBACK_SPEED_AUDIO_GLOBAL
import org.videolan.tools.KEY_PLAYBACK_SPEED_AUDIO_GLOBAL_VALUE
import org.videolan.tools.KEY_PLAYBACK_SPEED_VIDEO_GLOBAL
import org.videolan.tools.KEY_PLAYBACK_SPEED_VIDEO_GLOBAL_VALUE
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

internal const val MinimumPlaybackSpeed = 0.25f
internal const val MaximumPlaybackSpeed = 8f

internal val TvPlaybackSpeedPresets = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
private const val MinimumTvSpeedHundredths = 25
internal const val TvSpeedSliderMax = 775

internal fun tvPlaybackSpeedAtProgress(progress: Int): Float =
    (MinimumTvSpeedHundredths + progress.coerceIn(0, TvSpeedSliderMax)) / 100f

internal fun progressForTvPlaybackSpeed(speed: Float): Int =
    ((speed * 100).roundToInt() - MinimumTvSpeedHundredths).coerceIn(0, TvSpeedSliderMax)

internal fun matchingTvSpeedPreset(speed: Float): Float? {
    val displayedSpeed = tvPlaybackSpeedAtProgress(progressForTvPlaybackSpeed(speed))
    return TvPlaybackSpeedPresets.firstOrNull { it == displayedSpeed }
}

internal fun mobilePlaybackSpeedAtProgress(progress: Int): Float {
    val base = if (progress < 100) 4.0 else 8.0
    return base.pow(progress.coerceIn(0, 200) / 100.0 - 1).toFloat()
}

internal fun progressForMobilePlaybackSpeed(speed: Float): Int {
    val clamped = speed.coerceIn(MinimumPlaybackSpeed, MaximumPlaybackSpeed)
    val base = if (clamped < 1f) 4.0 else 8.0
    return (100 * (1 + ln(clamped.toDouble()) / ln(base))).toInt()
}

internal class PlaybackSpeedPreferences(private val settings: SharedPreferences, forVideo: Boolean) {
    private val scopeKey = if (forVideo) KEY_PLAYBACK_SPEED_VIDEO_GLOBAL else KEY_PLAYBACK_SPEED_AUDIO_GLOBAL
    private val globalRateKey = if (forVideo) KEY_PLAYBACK_SPEED_VIDEO_GLOBAL_VALUE else KEY_PLAYBACK_SPEED_AUDIO_GLOBAL_VALUE
    private val incognitoRateKey = if (forVideo) {
        KEY_INCOGNITO_PLAYBACK_SPEED_VIDEO_GLOBAL_VALUE
    } else {
        KEY_INCOGNITO_PLAYBACK_SPEED_AUDIO_GLOBAL_VALUE
    }

    val isGlobal get() = settings.getBoolean(scopeKey, false)

    suspend fun changeScope(global: Boolean, loadMediaRate: () -> String?): Float? = persist {
        if (isGlobal == global) return@persist null
        if (!settings.edit().putBoolean(scopeKey, global).commit()) return@persist null
        loadRate(loadMediaRate)
    }

    val isIncognito get() = settings.getBoolean(KEY_INCOGNITO, false)
    private val activeGlobalRateKey get() = if (isIncognito) incognitoRateKey else globalRateKey

    fun loadRate(loadMediaRate: () -> String?): Float {
        val rate = if (isGlobal) settings.getFloat(activeGlobalRateKey, 1f) else loadMediaRate()?.toFloatOrNull()
        return rate?.takeIf { it in MinimumPlaybackSpeed..MaximumPlaybackSpeed } ?: 1f
    }

    suspend fun saveRate(rate: Float, saveMediaRate: (String) -> Unit) = persist {
        if (isGlobal) settings.edit(commit = true) { putFloat(activeGlobalRateKey, rate) }
        else saveMediaRate(rate.toString())
        rate
    }

    private suspend fun <T> persist(action: () -> T): T =
        writes.withLock { withContext(Dispatchers.IO) { action() } }

    private companion object {
        val writes = Mutex()
    }
}
