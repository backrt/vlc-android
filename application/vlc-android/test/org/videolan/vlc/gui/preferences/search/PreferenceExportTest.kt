package org.videolan.vlc.gui.preferences.search

import android.app.Application
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkObject
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.videolan.tools.*
import org.videolan.vlc.util.EqualizerExport
import org.videolan.vlc.util.EqualizerUtil

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class PreferenceExportTest {
    @Test
    fun serializedBackupNeverIncludesSecrets() {
        val app = RuntimeEnvironment.getApplication()
        Settings.getInstance(app).edit()
            .putString(KEY_SAFE_MODE_PIN, "secret-hash")
            .putString(KEY_OPEN_SUBTITLES_USER, """{"password":"secret-password","token":"secret-token"}""")
            .putString(KEY_CUSTOM_LIBVLC_OPTIONS, "--http-password=secret-option")
            .putString(KEY_SET_LOCALE, "zh-TW").apply()
        mockkObject(EqualizerUtil)
        try {
            every { EqualizerUtil.getEqualizerExport(app) } returns EqualizerExport(emptyList(), "", emptyList())
            val json = PreferenceParser.getChangedPrefsJson(app)
            assertFalse("secret-" in json)
            val entries = JSONObject(json).getJSONArray("settings")
            val values = (0 until entries.length()).map { entries.getJSONObject(it) }
            assertEquals("zh-TW", values.single { it.getString("key") == KEY_SET_LOCALE }.getString("value"))
        } finally {
            unmockkObject(EqualizerUtil)
        }
    }

    @Test
    fun onlyKnownNonSensitivePreferencesCanLeaveTheDevice() {
        val settings = mapOf(
            KEY_SET_LOCALE to "zh-TW", AUDIO_DELAY_GLOBAL to 120L,
            KEY_SAFE_MODE_PIN to "pin-digest", "safe_mode_pin_hash" to "private-hash",
            KEY_OPEN_SUBTITLES_USER to """{"username":"user","password":"pass","token":"secret"}""",
            KEY_OPEN_SUBTITLES_LIMIT to "account-data", "opensubtitles_token" to "token",
            KEY_CUSTOM_LIBVLC_OPTIONS to "--http-password=private", HTTP_USER_AGENT to "private-agent",
            KEY_COOKIE_SIGN_KEY to "secret", KEYSTORE_PASSWORD to "key", KEY_MEDIA_LAST_PLAYLIST to "history",
            "poster_tmdb_api_base" to "private-url", "unknown_future_key" to "private-value"
        )
        val keys = PreferenceParser.parsePreferences(RuntimeEnvironment.getApplication(), true).map { it.key }.toSet()
        val entries = PreferenceParser.exportEntries(settings, keys)
        assertEquals(mapOf(KEY_SET_LOCALE to "zh-TW", AUDIO_DELAY_GLOBAL to 120L), entries.associate { it.key to it.value })
        val sensitive = setOf(KEY_SAFE_MODE_PIN, KEY_OPEN_SUBTITLES_USER, KEY_CUSTOM_LIBVLC_OPTIONS, HTTP_USER_AGENT)
        assertFalse(PreferenceParser.exportEntries(settings, sensitive).any { it.key in sensitive })
    }
}
