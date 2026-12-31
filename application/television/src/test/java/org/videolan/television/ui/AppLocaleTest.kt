package org.videolan.television.ui

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.os.Bundle
import android.os.Looper
import android.view.View
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.videolan.resources.AppContextProvider
import org.videolan.television.R
import org.videolan.television.util.sanitizeTvQuery
import org.videolan.tools.KEY_SET_LOCALE
import org.videolan.tools.LocaleUtils
import org.videolan.tools.getContextWithLocale
import org.videolan.tools.wrap
import org.videolan.vlc.gui.preferences.search.PreferenceParser
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class, manifest = Config.NONE, qualifiers = "en-rUS")
@LooperMode(LooperMode.Mode.PAUSED)
class AppLocaleTest {
    private val app = RuntimeEnvironment.getApplication()

    @Before fun init() = AppContextProvider.init(app)
    @After fun reset() = AppContextProvider.setLocale("")

    @Test fun parsesRegionAndScriptAndDoesNotPublishAnIndexLocale() {
        assertEquals(Locale.US, LocaleUtils.getLocaleFromString(""))
        for (tag in listOf("zh-CN", "zh_CN", "zh-TW", "zh-Hant-TW", "pt-BR")) {
            assertEquals(tag.replace('_', '-'), LocaleUtils.getLocaleFromString(tag).toLanguageTag())
        }
        AppContextProvider.setLocale("zh_CN")
        val version = AppContextProvider.localeVersion
        val english = AppContextProvider.appContext.getContextWithLocale("en")
        assertEquals("Settings", english.getString(R.string.preferences))
        assertEquals("設定", ContextWrapper(app).wrap("zh-TW").getString(R.string.preferences))
        assertEquals(Locale.CHINA, Locale.getDefault())
        assertEquals(version, AppContextProvider.localeVersion)
        assertEquals("设置", AppContextProvider.appContext.getString(R.string.preferences))
        assertEquals(Locale.US, LocaleUtils.getLocaleFromString(""))
    }

    @Test fun buildingTheBilingualPreferenceIndexKeepsTheEffectiveLocale() {
        AppContextProvider.setLocale("zh-CN")
        val version = AppContextProvider.localeVersion
        val entry = PreferenceParser.parsePreferences(AppContextProvider.appContext).first { it.key == KEY_SET_LOCALE }
        assertEquals(AppContextProvider.appContext.getString(R.string.set_locale), entry.title)
        assertEquals(app.getString(R.string.set_locale), entry.titleEng)
        assertNotEquals(entry.title, entry.titleEng)
        assertEquals(Locale.CHINA, Locale.getDefault())
        assertEquals(version, AppContextProvider.localeVersion)
    }

    @Test fun repeatedSwitchesAlwaysStartFromTheOriginalApplication() {
        val start = AppContextProvider.localeVersion
        listOf("en", "zh-CN", "zh-TW", "").forEachIndexed { index, language ->
            AppContextProvider.setLocale(language)
            val expected = LocaleUtils.getLocaleFromString(language)
            assertEquals(expected, AppContextProvider.appResources.configuration.locales[0])
            assertEquals(expected, Locale.getDefault())
            assertEquals(start + index + 1, AppContextProvider.localeVersion)
            AppContextProvider.updateContext()
            assertEquals(start + index + 1, AppContextProvider.localeVersion)
            assertEquals(Locale.US, app.resources.configuration.locales[0])
        }
        assertSame(app, AppContextProvider.appContext)
        assertSame(app.resources, AppContextProvider.appResources)
        assertEquals(Locale.US, Locale.getDefault())
    }

    @Test fun voiceSearchRetainsChineseAndUsesTheActiveCasingRules() {
        AppContextProvider.setLocale("tr-TR")
        assertEquals("电影𠀀 ı e\u0301", sanitizeTvQuery(" 电影𠀀% I E\u0301! "))
        AppContextProvider.setLocale("")
        assertEquals("电影 i", sanitizeTvQuery("电影 I"))
    }

    @Test fun followsSystemChangesOnlyWhenNoOverrideIsPinned() {
        AppContextProvider.setLocale("pt-BR")
        val pinned = AppContextProvider.localeVersion
        RuntimeEnvironment.setQualifiers("zh-rTW")
        AppContextProvider.updateContext()
        assertEquals("pt-BR", Locale.getDefault().toLanguageTag())
        assertEquals(pinned, AppContextProvider.localeVersion)
        AppContextProvider.setLocale("")
        assertEquals(Locale.TAIWAN, Locale.getDefault())
        RuntimeEnvironment.setQualifiers("zh-rCN")
        AppContextProvider.updateContext()
        assertEquals(Locale.CHINA, Locale.getDefault())
        assertEquals(pinned + 2, AppContextProvider.localeVersion)
    }

    @Test fun singleTvOverrideIncludesLanguageDirectionAndDesignDimensions() {
        var calls = 0
        val base = object : ContextWrapper(app) {
            override fun createConfigurationContext(overrideConfiguration: Configuration): Context {
                calls++
                return super.createConfigurationContext(overrideConfiguration)
            }
        }
        for (tag in listOf("zh-Hant-TW", "ar-EG")) {
            AppContextProvider.setLocale(tag)
            calls = 0
            val context = base.withTvResourceConfiguration()
            assertEquals(1, calls)
            val config = context.resources.configuration
            assertEquals(tag, config.locales[0].toLanguageTag())
            assertEquals(if (tag == "ar-EG") View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR, config.layoutDirection)
            assertEquals(960, config.screenWidthDp)
            assertEquals(540, config.screenHeightDp)
            assertEquals(1f, config.fontScale, 0f)
        }
    }

    open class RecreatingHost : TvAutoSizeActivity() {
        override fun onCreate(savedInstanceState: Bundle?) {
            setTheme(R.style.Theme_AppCompat_NoActionBar)
            super.onCreate(savedInstanceState)
        }
    }

    @Test fun visibleTvActivityRecreatesIntoTheNewLanguage() {
        val controller = Robolectric.buildActivity(RecreatingHost::class.java).setup()
        val previous = controller.get()
        assertEquals("Settings", previous.getString(R.string.preferences))
        AppContextProvider.setLocale("zh-CN")
        shadowOf(Looper.getMainLooper()).idle()
        assertNotSame(previous, controller.get())
        assertEquals("设置", controller.get().getString(R.string.preferences))
        controller.pause().stop().destroy()
    }

    class Host : RecreatingHost() {
        var changes = 0
        override fun onAppLocaleChanged() { changes++ }
    }

    @Test fun startedWindowRefreshesImmediatelyAndStoppedWindowCatchesUpOnce() {
        AppContextProvider.setLocale("zh-CN")
        val controller = Robolectric.buildActivity(Host::class.java).setup()
        val host = controller.get()
        val main = shadowOf(Looper.getMainLooper())
        assertEquals("设置", host.getString(R.string.preferences))
        AppContextProvider.setLocale("zh_CN")
        main.idle()
        assertEquals(0, host.changes)
        AppContextProvider.setLocale("zh-TW")
        main.idle()
        assertEquals(1, host.changes)
        controller.pause().stop()
        AppContextProvider.setLocale("pt-BR")
        AppContextProvider.setLocale("")
        main.idle()
        assertEquals(1, host.changes)
        controller.restart().start().resume()
        main.idle()
        assertEquals(2, host.changes)
        controller.pause().stop().destroy()
    }

    @Test fun bothChineseConfigurationsResolveAllSevenQuantities() {
        for (tag in listOf("zh-CN", "zh-TW")) {
            val res = app.getContextWithLocale(tag).resources
            for (id in listOf(R.plurals.confirm_delete_several_media, R.plurals.confirm_delete_folders,
                R.plurals.confirm_delete_files, R.plurals.seek_backward_content_description,
                R.plurals.seek_forward_content_description, R.plurals.talkback_action_rewind,
                R.plurals.talkback_action_forward)) {
                val text = res.getQuantityString(id, 3, 3)
                assertTrue(text, "3" in text && text.any { it in '\u4e00'..'\u9fff' })
            }
        }
    }
}
