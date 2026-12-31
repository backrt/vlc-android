/*
 * ************************************************************************
 *  SettingsViewModelTest.kt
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

package org.videolan.television.ui.preferences

import android.app.Application
import android.content.Context
import android.content.res.Resources
import android.os.Bundle
import androidx.lifecycle.viewModelScope
import io.mockk.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.test.runCurrent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.videolan.resources.AppContextProvider
import org.videolan.tools.LocaleUtils
import org.videolan.tools.AUDIO_RESUME_PLAYBACK
import org.videolan.tools.KEY_AUDIO_LAST_PLAYLIST
import org.videolan.tools.KEY_INCLUDE_MISSING
import org.videolan.tools.KEY_SET_LOCALE
import org.videolan.tools.KEY_SUBTITLES_BACKGROUND
import org.videolan.tools.KEY_SUBTITLES_BACKGROUND_COLOR
import org.videolan.tools.KEY_SUBTITLES_BACKGROUND_COLOR_OPACITY
import org.videolan.tools.PLAYBACK_HISTORY
import org.videolan.tools.PREF_TV_UI
import org.videolan.tools.VIDEO_RESUME_PLAYBACK
import org.videolan.tools.Settings
import org.videolan.television.R as TvR
import org.videolan.television.metadata.PosterScraperPreferences
import org.videolan.television.metadata.PosterScraperSettings
import org.videolan.vlc.R
import org.videolan.vlc.gui.preferences.PreferenceVisibilityManager
import org.videolan.vlc.gui.preferences.search.PreferenceItem
import org.videolan.vlc.gui.preferences.search.PreferenceParser
import java.util.Locale

/**
 * Unit tests for [SettingsViewModel].
 *
 * These tests verify the core logic of settings management, reactive search results,
 * and navigation identity within the TV settings module.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val application: Application = mockk(relaxed = true)
    private val localizedContext: Context = mockk(relaxed = true)
    private var currentContext = localizedContext
    private val localeVersions = MutableStateFlow(0L)
    private val settings = FakeSharedPreferences()
    private val resources: Resources = mockk(relaxed = true)
    private val actionHandler: SettingsActionHandler = mockk(relaxed = true)

    private val posterPreferences = mockk<PosterScraperPreferences>()
    private var posterValues = PosterScraperSettings()
    private lateinit var viewModel: SettingsViewModel

    /**
     * Sets up the test environment by mocking necessary dependencies and static objects.
     */
    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        
        // Mock static objects to isolate ViewModel logic from Android framework side effects
        mockkObject(SettingsFactory)
        mockkObject(PreferenceParser)
        mockkObject(LocaleUtils)
        mockkObject(PreferenceVisibilityManager)
        mockkObject(AppContextProvider)
        every { AppContextProvider.localeVersions } returns localeVersions
        every { AppContextProvider.localeVersion } answers { localeVersions.value }
        
        every { application.resources } returns resources
        every { application.applicationContext } returns application
        every { application.getString(any()) } returns "mock_string"
        
        // Mock locale-specific extensions to prevent crashes during init
        with(LocaleUtils) {
            every { application.getLocales() } returns emptyList<Locale>()
        }

        every { localizedContext.resources } returns resources
        every { localizedContext.getString(any()) } returns "mock_string"
        
        // Provide a predictable set of categories for testing
        every { SettingsFactory.createSettings(any()) } returns listOf(
            SettingCategory(org.videolan.vlc.R.string.general, listOf(
                SettingItem.Toggle("auto_rescan", org.videolan.vlc.R.string.auto_rescan)
            ), 0),
            SettingCategory(org.videolan.vlc.R.string.audio_prefs_category, listOf(
                SettingItem.Toggle("audio_preferred_language", org.videolan.vlc.R.string.audio_preferred_language)
            ), 0)
        )

        // Mock PreferenceParser to return an empty list by default
        every { PreferenceParser.parsePreferences(any()) } returns arrayListOf<PreferenceItem>()
        
        // Mock visibility manager to show everything by default
        every { PreferenceVisibilityManager.isPreferenceVisible(any(), any(), any()) } returns true

        coEvery { posterPreferences.read() } answers { posterValues }
        coEvery { posterPreferences.change(any()) } answers {
            posterValues = firstArg<(PosterScraperSettings) -> PosterScraperSettings>()(posterValues)
            posterValues
        }
        coEvery { posterPreferences.setTmdbCredentials(any(), any()) } answers {
            posterValues = posterValues.copy(hasTmdbCredentials = args.any { !it?.toString().isNullOrBlank() })
        }
        viewModel = SettingsViewModel(application, { currentContext }, settings, actionHandler, posterPreferences)
    }

    /**
     * Cleans up mocks after each test.
     */
    @After
    fun tearDown() {
        viewModel.viewModelScope.cancel()
        Dispatchers.resetMain()
        unmockkAll()
    }

    @Test
    fun changingLocaleRefreshesRetainedOptionsAndSearchWhileKeepingNavigation() = runTest {
        val chinese = mockk<Context>(relaxed = true)
        every { chinese.getString(any()) } returns "中文"
        every { chinese.getString(R.string.device_default) } returns "跟随系统"
        every { localizedContext.getString(R.string.device_default) } returns "Device default"
        fun category() = SettingCategory(R.string.interface_prefs_screen, listOf(
            SettingItem.Options(KEY_SET_LOCALE, R.string.language, defaultValue = "")
        ))
        every { SettingsFactory.createSettings(any()) } answers { listOf(category()) }
        fun parsed(title: String) = arrayListOf(
            PreferenceItem(KEY_SET_LOCALE, 0, title, "", "VLC language", "", "UI", "UI", "")
        )
        every { PreferenceParser.parsePreferences(localizedContext) } returns parsed("VLC language")
        every { PreferenceParser.parsePreferences(chinese) } returns parsed("VLC 语言")
        every { AppContextProvider.setLocale("zh-CN") } answers {
            assertEquals("zh-CN", settings.getString(KEY_SET_LOCALE, null))
            currentContext = chinese
            localeVersions.value++
        }
        viewModel.setCategories(listOf(category()))
        viewModel.init(KEY_SET_LOCALE)
        viewModel.setSearchQuery("VLC")
        assertEquals("VLC language", viewModel.searchResults.first { it.isNotEmpty() }.single().title)

        fun language() = viewModel.selectedCategory.value!!.items.single() as SettingItem.Options
        viewModel.updateStringSetting(application, language(), "zh-CN")
        runCurrent()
        assertEquals("跟随系统", language().entries.first())
        val zhLabel = language().entries[language().entryValues.indexOf("zh-CN")]
        assertEquals(zhLabel, chinese.nativeSettingsRow(language(), viewModel).subtitle)
        settings.edit().putString(KEY_SET_LOCALE, "zh_CN").apply()
        assertEquals(zhLabel, viewModel.getSummary(language()))
        assertEquals("VLC 语言", viewModel.searchResults.first { it.firstOrNull()?.title == "VLC 语言" }.single().title)
        assertEquals(R.string.interface_prefs_screen, viewModel.selectedCategory.value?.title)
        assertEquals(KEY_SET_LOCALE, viewModel.pendingFocusKey.value)
        assertEquals("VLC", viewModel.searchQuery.value)
        verify(exactly = 1) { PreferenceParser.parsePreferences(chinese) }

        // An import can recreate PreferencesActivity before the version collector runs.
        settings.edit().putString(KEY_SET_LOCALE, "").apply()
        currentContext = localizedContext
        localeVersions.value++
        val savedState = mockk<Bundle>()
        every { savedState.getInt("category") } returns R.string.interface_prefs_screen
        every { savedState.getString("query") } returns "VLC"
        every { savedState.getString("pendingFocus") } returns KEY_SET_LOCALE
        viewModel.setSearchQuery("")
        viewModel.consumeFocusKey()
        viewModel.restoreNavigation(savedState)
        assertEquals(KEY_SET_LOCALE, viewModel.pendingFocusKey.value)
        assertEquals("VLC", viewModel.searchQuery.value)
        assertTrue(viewModel.searchResults.value.isEmpty())
        assertEquals("Device default", localizedContext.nativeSettingsRow(language(), viewModel).subtitle)
        assertEquals("VLC language", viewModel.searchResults.first { it.isNotEmpty() }.single().title)
        verify(exactly = 2) { PreferenceParser.parsePreferences(localizedContext) }
    }

    /**
     * Verifies that the search query must meet a minimum length (2 characters)
     * before returning results.
     */
    @Test
    fun whenSearchQueryIsShort_resultsAreEmpty() = runTest {
        viewModel.setSearchQuery("a")
        // We expect the flow to eventually emit an empty list for a short query.
        val results = viewModel.searchResults.first()
        assertTrue(results.isEmpty())
    }

    /**
     * Verifies that search correctly filters settings items based on a match
     * with the title or summary.
     */
    @Test
    fun whenSearchQueryMatches_resultsAreFiltered() = runTest {
        val mockItems = arrayListOf(
            PreferenceItem("auto_rescan", 0, "Auto Rescan", "Summary", "Auto Rescan Eng", "Summary Eng", "General", "General Eng", "true"),
            PreferenceItem("other", 0, "Other", "Summary", "Other Eng", "Summary Eng", "General", "General Eng", "false")
        )
        // Mock PreferenceParser to return our test items.
        every { PreferenceParser.parsePreferences(any()) } returns mockItems

        // Set the query
        viewModel.setSearchQuery("Auto")
        
        // Trigger the search by forcing categories to emit.
        viewModel.setCategories(listOf(
            SettingCategory(org.videolan.vlc.R.string.general, listOf(
                SettingItem.Toggle("auto_rescan", org.videolan.vlc.R.string.auto_rescan)
            ), 0)
        ))
        
        // Use first { ... } to wait for the expected emission.
        val results = viewModel.searchResults.first { it.isNotEmpty() }
        
        assertEquals(1, results.size)
        assertEquals("auto_rescan", results[0].key)
    }

    @Test
    fun nativeOnlySettingsCanBeSearchedAndOpenedAtTheirRow() = runTest {
        val update = SettingItem.Action(KEY_ACTION_APP_UPDATE, org.videolan.television.R.string.tv_update_title)
        every { localizedContext.getString(update.title) } returns "App update"
        val general = SettingCategory(org.videolan.vlc.R.string.general, listOf(update))
        val search = SettingCategory(org.videolan.vlc.R.string.search, emptyList())
        viewModel.setCategories(listOf(search, general))
        viewModel.selectCategory(search)
        viewModel.setSearchQuery(" update ")

        val result = viewModel.searchResults.first { it.isNotEmpty() }.single()
        viewModel.init(result)

        assertEquals(general.title, viewModel.selectedCategory.value?.title)
        assertEquals(KEY_ACTION_APP_UPDATE, viewModel.pendingFocusKey.value)
        viewModel.consumeFocusKey()
        assertEquals(null, viewModel.pendingFocusKey.value)
    }

    @Test
    fun posterSettingsWriteThroughAndKeepWifiDependencyAndCredentialsMasked() = runTest {
        viewModel.setCategories(listOf(SettingCategory(org.videolan.vlc.R.string.general, posterSettingsItems())))
        val items = posterSettingsItems().associateBy { it.key }
        val wifi = items.getValue(PosterSettingKey.WifiOnly) as SettingItem.Toggle
        val online = items.getValue(PosterSettingKey.Online) as SettingItem.Toggle
        val credential = items.getValue(PosterSettingKey.Credentials) as SettingItem.Input
        val mirror = items.getValue(PosterSettingKey.ApiMirror)
        every { localizedContext.getString(TvR.string.tv_poster_tmdb_configured) } returns "••••••••"
        every { localizedContext.getString(TvR.string.tv_poster_tmdb_unconfigured) } returns "未配置"
        runCurrent()
        assertTrue(viewModel.isEnabled(wifi))
        assertTrue(viewModel.getBooleanValue(wifi))
        viewModel.updateBooleanSetting(localizedContext, online, false)
        runCurrent()
        assertEquals(false, viewModel.isEnabled(wifi))
        assertEquals(false, settings.getBoolean(online.key, true))
        coVerify(exactly = 1) { actionHandler.onPosterPreferencesChanged() }

        assertEquals("未配置", viewModel.getSummary(credential))
        viewModel.updateStringSetting(localizedContext, credential, "test-private-key")
        runCurrent()
        assertEquals("••••••••", viewModel.getSummary(credential))
        assertEquals("", viewModel.getStringValue(credential))
        assertTrue(settings.all.values.none { it == "test-private-key" })
        coVerify { posterPreferences.setTmdbCredentials(apiKey = "test-private-key") }

        viewModel.updateStringSetting(localizedContext, mirror, "https://mirror.example")
        runCurrent()
        assertEquals("https://mirror.example", viewModel.getStringValue(mirror))
        viewModel.updateStringSetting(localizedContext, mirror, "")
        runCurrent()
        assertEquals(PosterScraperSettings.DEFAULT_TMDB_API, viewModel.getStringValue(mirror))
        assertEquals(TvR.string.tv_poster_https_required, validatePosterInput(mirror.key, "http://mirror.example"))
    }

    @Test
    fun posterSwitchesPersistOnEveryClickWithoutOpeningAnEditorOrWaitingForArtwork() = runTest {
        val items = posterSettingsItems()
        viewModel.setCategories(listOf(SettingCategory(org.videolan.vlc.R.string.general, items)))
        val switches = items.filterIsInstance<SettingItem.Toggle>()
        assertEquals(3, switches.size)
        var dialogs = 0
        switches.forEach { item ->
            for (expected in listOf(false, true)) {
                viewModel.activateSetting(localizedContext, item) { dialogs++ }
                assertEquals(expected, settings.getBoolean(item.key, !expected))
                assertEquals(expected, localizedContext.nativeSettingsRow(item, viewModel).checked)
            }
        }
        assertEquals(0, dialogs)
        runCurrent()
        coVerify(exactly = 6) { actionHandler.onPosterPreferencesChanged() }
    }

    @Test
    fun historyLocksBothCheckedQueueRowsUntilTheParentIsReleased() {
        val parent = SettingItem.Toggle(PLAYBACK_HISTORY, 0)
        val children = listOf(VIDEO_RESUME_PLAYBACK, AUDIO_RESUME_PLAYBACK).map {
            SettingItem.Toggle(it, 0, dependencyKey = parent.key, disableIfDependencyIsSet = true)
        }
        viewModel.setCategories(listOf(SettingCategory(0, children + parent)))
        settings.edit().putBoolean(parent.key, false)
            .putBoolean(VIDEO_RESUME_PLAYBACK, false).putBoolean(AUDIO_RESUME_PLAYBACK, false).apply()
        val version = viewModel.preferenceChanges.value
        settings.registerOnSharedPreferenceChangeListener { _, key ->
            if (key == parent.key && viewModel.getBooleanValue(parent)) {
                assertTrue(children.all { viewModel.getBooleanValue(it) && !viewModel.isEnabled(it) })
            }
        }
        viewModel.activateSetting(localizedContext, parent) { error("Unexpected editor") }
        assertTrue(viewModel.preferenceChanges.value > version)
        children.forEach {
            val row = localizedContext.nativeSettingsRow(it, viewModel)
            assertEquals(true, row.checked)
            assertEquals(false, row.enabled)
            viewModel.activateSetting(localizedContext, it) { error("Disabled editor") }
            assertTrue(viewModel.getBooleanValue(it))
        }
        settings.edit().putBoolean(parent.key, false).apply()
        assertTrue(children.all { localizedContext.nativeSettingsRow(it, viewModel).enabled })
    }

    @Test
    fun subtitleDependentsStayVisibleAndFollowTheirParentOnEveryPreferenceChange() {
        val parent = SettingItem.Toggle(KEY_SUBTITLES_BACKGROUND, 0, defaultValue = false)
        val color = SettingItem.Color(KEY_SUBTITLES_BACKGROUND_COLOR, 0, dependencyKey = parent.key)
        val opacity = SettingItem.Slider(KEY_SUBTITLES_BACKGROUND_COLOR_OPACITY, 0, dependencyKey = parent.key)
        val group = SettingCategory(0, listOf(parent, color, opacity))
        every { PreferenceVisibilityManager.isPreferenceVisible(color.key, settings, true) } returns false
        every { PreferenceVisibilityManager.isPreferenceVisible(opacity.key, settings, true) } returns false
        viewModel.setCategories(listOf(group))
        for (enabled in listOf(false, true, false)) {
            val version = viewModel.preferenceChanges.value
            settings.edit().putBoolean(parent.key, enabled).apply()
            assertTrue(viewModel.preferenceChanges.value > version)
            assertEquals(group.items, viewModel.selectedCategory.value?.items)
            assertEquals(enabled, viewModel.isEnabled(color))
            assertEquals(enabled, viewModel.isEnabled(opacity))
        }
    }

    @Test
    fun disabledSwitchDoesNothingAndAudioResumeStillCleansTheSavedQueueWithoutADialog() = runTest {
        val disabled = SettingItem.Toggle("dependent", 0, dependencyKey = "disabled")
        val audio = SettingItem.Toggle(AUDIO_RESUME_PLAYBACK, 0)
        settings.edit().putString(KEY_AUDIO_LAST_PLAYLIST, "track").apply()
        var dialogs = 0
        viewModel.activateSetting(localizedContext, disabled) { dialogs++ }
        assertEquals(false, settings.contains(disabled.key))
        viewModel.activateSetting(localizedContext, audio) { dialogs++ }
        assertEquals(false, settings.getBoolean(audio.key, true))
        assertEquals(false, settings.contains(KEY_AUDIO_LAST_PLAYLIST))
        assertEquals(0, dialogs)
    }

    @Test
    fun interfaceAndMissingMediaFlagsMatchTheRowsImmediatelyAndAfterReverting() = runTest {
        val originalTv = Settings.tvUI
        val originalMissing = Settings.includeMissing
        val tv = SettingItem.Toggle(PREF_TV_UI, 0, defaultValue = true)
        val missing = SettingItem.Toggle(KEY_INCLUDE_MISSING, 0, defaultValue = true)
        viewModel.setCategories(listOf(SettingCategory(org.videolan.vlc.R.string.general, listOf(tv, missing))))
        try {
            val initial = viewModel.getBooleanValue(PREF_TV_UI)
            assertEquals(viewModel.getBooleanValue(tv), initial)
            for (expected in listOf(!initial, initial)) {
                viewModel.activateSetting(localizedContext, tv) { error("Unexpected TV mode dialog") }
                viewModel.activateSetting(localizedContext, missing) { error("Unexpected missing-media dialog") }
                assertEquals(expected, viewModel.getBooleanValue(PREF_TV_UI))
                assertEquals(expected, Settings.tvUI)
                assertEquals(expected, viewModel.getBooleanValue(missing))
                assertEquals(expected, Settings.includeMissing)
            }
        } finally {
            Settings.tvUI = originalTv
            Settings.includeMissing = originalMissing
        }
    }

    @Test
    fun posterAndTmdbSearchLocateGeneralMediaLibraryRows() = runTest {
        val items = posterSettingsItems()
        every { localizedContext.getString(TvR.string.tv_poster_group) } returns "海报与影片刮削"
        every { localizedContext.getString(TvR.string.tv_poster_tmdb_credentials) } returns "TMDB API Key"
        val general = SettingCategory(org.videolan.vlc.R.string.general, items)
        viewModel.setCategories(listOf(general))
        for (query in listOf("海报", "刮削", "TMDB")) {
            viewModel.setSearchQuery(query)
            val row = viewModel.searchResults.first { results ->
                results.any { it.key == PosterSettingKey.Credentials && it.matchesSettingsQuery(query) }
            }.first { it.key == PosterSettingKey.Credentials }
            viewModel.init(row)
            assertEquals(general.title, viewModel.selectedCategory.value?.title)
            assertEquals(PosterSettingKey.Credentials, viewModel.pendingFocusKey.value)
        }
    }

    @Test
    fun nativeRowsObservePreferenceChangesWithoutChangingCategories() = runTest {
        val previous = viewModel.preferenceChanges.value
        val category = viewModel.selectedCategory.value

        settings.edit().putBoolean("auto_rescan", false).apply()

        assertTrue(viewModel.preferenceChanges.value > previous)
        assertEquals(category, viewModel.selectedCategory.value)
    }

    /**
     * Verifies that deep-linking to a specific preference key correctly identifies
     * and selects its parent category.
     */
    @Test
    fun whenInitWithPreferenceKey_correctCategoryIsSelected() = runTest {
        // Mock categories for init
        viewModel.setCategories(listOf(
            SettingCategory(org.videolan.vlc.R.string.audio_prefs_category, listOf(
                SettingItem.Toggle("audio_preferred_language", org.videolan.vlc.R.string.audio_preferred_language)
            ), 0)
        ))

        viewModel.init("audio_preferred_language")
        
        val selected = viewModel.selectedCategory.value
        assertEquals(org.videolan.vlc.R.string.audio_prefs_category, selected?.title)
        assertEquals("audio_preferred_language", viewModel.pendingFocusKey.value)
    }

    /**
     * Verifies that deep-linking to a disabled preference selects its category without waiting
     * for a focus that can't happen (it would block the sidebar).
     */
    @Test
    fun whenInitWithDisabledPreference_noFocusIsPending() = runTest {
        viewModel.setCategories(listOf(
            SettingCategory(org.videolan.vlc.R.string.audio_prefs_category, listOf(
                SettingItem.Toggle("parent", 0, defaultValue = false),
                SettingItem.Toggle("dependent", 0, dependencyKey = "parent")
            ), 0)
        ))

        viewModel.init("dependent")

        assertEquals(org.videolan.vlc.R.string.audio_prefs_category, viewModel.selectedCategory.value?.title)
        assertEquals(null, viewModel.pendingFocusKey.value)
    }

    /**
     * Verifies that updateBooleanSetting persists the value and reads it back.
     */
    @Test
    fun whenBooleanSettingIsUpdated_itIsPersisted() = runTest {
        val item = SettingItem.Toggle("test_key", 0, defaultValue = false)

        viewModel.updateBooleanSetting(application, item, true)

        assertTrue(settings.getBoolean("test_key", false))
        assertTrue(viewModel.getBooleanValue(item))
    }

    /**
     * Verifies that updateIntSetting persists the value and reads it back.
     */
    @Test
    fun whenIntSettingIsUpdated_itIsPersisted() = runTest {
        val item = SettingItem.Slider("test_key", 0)

        viewModel.updateIntSetting(item, 123)

        assertEquals(123, settings.getInt("test_key", 0))
        assertEquals(123, viewModel.getIntValue(item))
    }

    /**
     * Verifies that updateStringSetting persists the value and reads it back.
     */
    @Test
    fun whenStringSettingIsUpdated_itIsPersisted() = runTest {
        val item = SettingItem.Options("test_key", 0)

        viewModel.updateStringSetting(application, item, "test_value")

        assertEquals("test_value", settings.getString("test_key", null))
        assertEquals("test_value", viewModel.getStringValue(item))
    }

    /**
     * Verifies that a preference written outside of the ViewModel (presets, dialogs) is read back,
     * instead of a stale cached value.
     */
    @Test
    fun whenPreferenceIsChangedElsewhere_newValueIsRead() = runTest {
        val item = SettingItem.Toggle("test_key", 0, defaultValue = false)
        viewModel.updateBooleanSetting(application, item, true)

        settings.edit().putBoolean("test_key", false).apply()

        assertEquals(false, viewModel.getBooleanValue(item))
    }

    /**
     * Verifies that the restrictions can only be enabled once a PIN exists (its creation can be cancelled).
     */
    @Test
    fun whenNoPinIsSet_restrictionsAreDisabled() = runTest {
        val restrictSettings = SettingItem.Toggle(org.videolan.tools.KEY_RESTRICT_SETTINGS, 0, defaultValue = false)
        val safeMode = SettingItem.Toggle(org.videolan.tools.KEY_SAFE_MODE, 0, defaultValue = false)
        assertEquals(false, viewModel.isEnabled(restrictSettings))
        assertEquals(false, viewModel.isEnabled(safeMode))

        settings.edit().putString(org.videolan.tools.KEY_SAFE_MODE_PIN, "1234").apply()

        assertTrue(viewModel.isEnabled(restrictSettings))
        assertTrue(viewModel.isEnabled(safeMode))
    }

    /**
     * Verifies that the visibility is refreshed when a preference changes outside of the ViewModel.
     */
    @Test
    fun whenPreferenceIsChangedElsewhere_visibilityIsRefreshed() = runTest {
        val dependentItem = SettingItem.Toggle("dependent", 0)
        every { PreferenceVisibilityManager.isPreferenceVisible("dependent", any(), any()) } answers { settings.getBoolean("parent", false) }
        viewModel.setCategories(listOf(
            SettingCategory(org.videolan.vlc.R.string.general, listOf(SettingItem.Toggle("other", 0), dependentItem), 0)
        ))
        assertEquals(1, viewModel.categories.value[0].items.size)

        settings.edit().putBoolean("parent", true).apply()

        assertEquals(2, viewModel.categories.value[0].items.size)
    }

    /**
     * Verifies that refreshCategories correctly filters out invisible preferences.
     */
    @Test
    fun whenPreferencesAreInvisible_theyAreFilteredOut() = runTest {
        val visibleItem = SettingItem.Toggle("visible", 0)
        val invisibleItem = SettingItem.Toggle("invisible", 0)
        
        every { PreferenceVisibilityManager.isPreferenceVisible("visible", any(), any()) } returns true
        every { PreferenceVisibilityManager.isPreferenceVisible("invisible", any(), any()) } returns false
        
        viewModel.setCategories(listOf(
            SettingCategory(org.videolan.vlc.R.string.general, listOf(visibleItem, invisibleItem), 0)
        ))
        
        val categories = viewModel.categories.value
        assertEquals(1, categories.size)
        assertEquals(1, categories[0].items.size)
        assertEquals("visible", categories[0].items[0].key)
    }

    /**
     * Verifies that categories with no visible items are filtered out entirely.
     */
    @Test
    fun whenCategoryHasNoVisibleItems_itIsFilteredOut() = runTest {
        val invisibleItem = SettingItem.Toggle("invisible", 0)
        every { PreferenceVisibilityManager.isPreferenceVisible("invisible", any(), any()) } returns false
        
        viewModel.setCategories(listOf(
            SettingCategory(org.videolan.vlc.R.string.general, listOf(invisibleItem), 0)
        ))
        
        val categories = viewModel.categories.value
        assertTrue(categories.isEmpty())
    }
}
