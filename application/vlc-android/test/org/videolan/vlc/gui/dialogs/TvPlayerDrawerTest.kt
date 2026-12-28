package org.videolan.vlc.gui.dialogs

import android.content.SharedPreferences
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.videolan.libvlc.MediaPlayer.ScaleType
import org.videolan.tools.KEY_INCOGNITO
import org.videolan.tools.KEY_INCOGNITO_PLAYBACK_SPEED_AUDIO_GLOBAL_VALUE
import org.videolan.tools.KEY_INCOGNITO_PLAYBACK_SPEED_VIDEO_GLOBAL_VALUE
import org.videolan.tools.KEY_PLAYBACK_SPEED_AUDIO_GLOBAL
import org.videolan.tools.KEY_PLAYBACK_SPEED_AUDIO_GLOBAL_VALUE
import org.videolan.tools.KEY_PLAYBACK_SPEED_VIDEO_GLOBAL
import org.videolan.tools.KEY_PLAYBACK_SPEED_VIDEO_GLOBAL_VALUE
import org.videolan.vlc.gui.video.TvAspectRatioOrder

class TvPlayerDrawerTest {
    @Test
    fun tvRatioOrderKeepsEachPlayerScaleExactlyOnce() {
        assertEquals(ScaleType.SURFACE_BEST_FIT, TvAspectRatioOrder.first())
        assertEquals(ScaleType.SURFACE_16_9, TvAspectRatioOrder[1])
        assertEquals(ScaleType.entries.size, TvAspectRatioOrder.size)
        assertEquals(ScaleType.entries.toSet(), TvAspectRatioOrder.toSet())
    }

    @Test
    fun tvSliderStepsInHundredthsAcrossTheWholeRange() {
        assertEquals(.25f, tvPlaybackSpeedAtProgress(-1), 0f)
        assertEquals(8f, tvPlaybackSpeedAtProgress(TvSpeedSliderMax + 1), 0f)
        assertEquals(.26f, tvPlaybackSpeedAtProgress(1), 0f)
        assertEquals(7.99f, tvPlaybackSpeedAtProgress(TvSpeedSliderMax - 1), 0f)
        (0..TvSpeedSliderMax).forEach { progress ->
            assertEquals(progress, progressForTvPlaybackSpeed(tvPlaybackSpeedAtProgress(progress)))
        }
    }

    @Test
    fun tvPresetSelectionMatchesTheDisplayedRate() {
        assertEquals(listOf(.5f, .75f, 1f, 1.25f, 1.5f, 2f), TvPlaybackSpeedPresets)
        TvPlaybackSpeedPresets.forEach { rate ->
            assertEquals(rate, matchingTvSpeedPreset(tvPlaybackSpeedAtProgress(progressForTvPlaybackSpeed(rate))))
        }
        assertEquals(.75f, matchingTvSpeedPreset(.754f))
        assertNull(matchingTvSpeedPreset(.76f))
    }

    @Test
    fun phoneSliderKeepsTheLogarithmicScaleAndItsNormalSpeedAtTheCenter() {
        assertEquals(.25f, mobilePlaybackSpeedAtProgress(0), 0f)
        assertEquals(1f, mobilePlaybackSpeedAtProgress(100), 0f)
        assertEquals(8f, mobilePlaybackSpeedAtProgress(200), 0f)
        assertTrue((0 until 200).all { mobilePlaybackSpeedAtProgress(it) < mobilePlaybackSpeedAtProgress(it + 1) })
        assertEquals(100, progressForMobilePlaybackSpeed(1f))
    }

    @Test
    fun scopeSwitchRestoresEachSavedRateWithoutOverwritingTheOtherScope() {
        val editor = mockk<SharedPreferences.Editor>(relaxed = true)
        var global = false
        val settings = mockk<SharedPreferences> {
            every { edit() } returns editor
            every { getBoolean(KEY_PLAYBACK_SPEED_VIDEO_GLOBAL, false) } answers { global }
            every { getBoolean(KEY_INCOGNITO, false) } returns false
            every { getFloat(KEY_PLAYBACK_SPEED_VIDEO_GLOBAL_VALUE, 1f) } returns 1.25f
        }
        every { editor.putBoolean(KEY_PLAYBACK_SPEED_VIDEO_GLOBAL, any()) } answers {
            global = secondArg()
            editor
        }
        val scope = PlaybackSpeedPreferences(settings, forVideo = true)
        var mediaRate = "0.75"
        assertEquals(.75f, scope.loadRate { mediaRate }, 0f)
        scope.isGlobal = true
        assertEquals(1.25f, scope.loadRate { error("Global should read the global rate") }, 0f)
        scope.saveRate(1.5f) { error("Global should not write metadata") }
        verify { editor.putFloat(KEY_PLAYBACK_SPEED_VIDEO_GLOBAL_VALUE, 1.5f) }
        scope.isGlobal = false
        assertEquals(.75f, scope.loadRate { mediaRate }, 0f)
        scope.saveRate(1f) { mediaRate = it }
        assertEquals("1.0", mediaRate)
        verify(exactly = 1) { editor.putFloat(any(), any()) }
    }

    @Test
    fun audioAndVideoHaveSeparateRegularAndIncognitoRates() {
        val rateKeys = listOf(
            KEY_PLAYBACK_SPEED_AUDIO_GLOBAL_VALUE, KEY_INCOGNITO_PLAYBACK_SPEED_AUDIO_GLOBAL_VALUE,
            KEY_PLAYBACK_SPEED_VIDEO_GLOBAL_VALUE, KEY_INCOGNITO_PLAYBACK_SPEED_VIDEO_GLOBAL_VALUE,
        )
        var incognito = false
        val editor = mockk<SharedPreferences.Editor>(relaxed = true)
        val settings = mockk<SharedPreferences> {
            every { edit() } returns editor
            every { getBoolean(KEY_PLAYBACK_SPEED_AUDIO_GLOBAL, false) } returns true
            every { getBoolean(KEY_PLAYBACK_SPEED_VIDEO_GLOBAL, false) } returns true
            every { getBoolean(KEY_INCOGNITO, false) } answers { incognito }
            rateKeys.forEachIndexed { index, key -> every { getFloat(key, 1f) } returns index + 1f }
        }
        rateKeys.forEachIndexed { index, key ->
            incognito = index % 2 == 1
            val scope = PlaybackSpeedPreferences(settings, forVideo = index >= 2)
            assertEquals(index + 1f, scope.loadRate { null }, 0f)
            scope.saveRate(index + 1.5f) { error("Global should not write metadata") }
            verify(exactly = 1) { editor.putFloat(key, index + 1.5f) }
        }
    }

    @Test
    fun invalidOrMissingSavedRatesFallBackToNormal() {
        val settings = mockk<SharedPreferences> {
            every { getBoolean(KEY_PLAYBACK_SPEED_AUDIO_GLOBAL, false) } returns false
        }
        val scope = PlaybackSpeedPreferences(settings, forVideo = false)
        listOf(null, "", "NaN", "Infinity", "0", "9").forEach { stored ->
            assertEquals(1f, scope.loadRate { stored }, 0f)
        }
    }
}
