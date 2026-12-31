package org.videolan.television.util

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.videolan.resources.PREF_FIRST_RUN
import org.videolan.television.ui.preferences.FakeSharedPreferences
import org.videolan.tools.KEY_MEDIALIBRARY_SCAN
import org.videolan.tools.KEY_TV_ONBOARDING_DONE
import org.videolan.tools.ML_SCAN_OFF
import org.videolan.tools.ML_SCAN_ON
import org.videolan.vlc.KEY_TV_INITIAL_SCAN_PENDING
import org.w3c.dom.Element

class TvStartupTest {
    private val application = generateSequence(File(".").canonicalFile) { it.parentFile }
        .map { it.resolve("application") }
        .first { it.resolve("television/src/main").isDirectory }
    private val tv = application.resolve("television/src/main")
    private val shared = application.resolve("vlc-android")
    private val tvCode = tv.resolve("java/org/videolan/television")
    private val main = xml(tv.resolve("AndroidManifest.xml")).elements("activity")
        .single { it.android("name") == ".ui.MainActivity" }
    private val router = xml(shared.resolve("AndroidManifest.xml")).elements("activity")
        .single { it.android("name") == ".StartActivity" }

    @Test
    fun settingsAndPinOpenedByThePlayerKeepItsWindowStarted() {
        val activities = xml(tv.resolve("AndroidManifest.xml")).elements("activity")
        val styles = xml(tv.resolve("res/values/tv_cinema_styles.xml")).elements("style")
        for (entry in listOf(".ui.preferences.PlayerPreferencesActivity", ".ui.PlayerSettingsPinActivity")) {
            val activity = activities.single { it.android("name") == entry }
            assertEquals("false", activity.android("exported"))
            assertEquals("", activity.android("screenOrientation"))
            val style = styles.single { it.getAttribute("name") == activity.android("theme").removePrefix("@style/") }
            assertEquals("Theme.VLC.TV.Copper", style.getAttribute("parent"))
            assertEquals("true", style.resources("item")["android:windowIsTranslucent"])
        }
        val player = xml(shared.resolve("AndroidManifest.xml")).elements("activity")
            .single { it.android("name") == ".gui.video.VideoPlayerActivity" }
        assertTrue(player.android("configChanges").split('|').containsAll(listOf("locale", "layoutDirection")))
    }

    @Test
    fun leanbackLauncherOpensTheTvMainActivityDirectly() {
        val launcher = main.elements("intent-filter").single()
        assertEquals("true", main.android("exported"))
        assertEquals(listOf("android.intent.action.MAIN"), launcher.names("action"))
        assertEquals(listOf("android.intent.category.LEANBACK_LAUNCHER"), launcher.names("category"))
        assertFalse("android.intent.category.LEANBACK_LAUNCHER" in router.names("category"))
        assertTrue("android.intent.category.LAUNCHER" in router.names("category"))
        assertFalse(xml(application.resolve("app/src/main/AndroidManifest.xml")).names("category")
            .any { it.endsWith("LAUNCHER") })
        val activity = tvCode.resolve("ui/MainActivity.kt").readText()
        assertTrue("intentRoute = intent.sectionRoute()" in activity)
        assertFalse("startOnHome" in activity)
    }

    @Test
    fun tvHomeAndLegacyTvRouterHaveAnObsidianWindowWithoutAnIcon() {
        val tvResources = xml(tv.resolve("res/values/tv_cinema_styles.xml"))
        val styles = tvResources.elements("style").associateBy { it.getAttribute("name") }
        val home = styles.getValue(main.android("theme").removePrefix("@style/"))
        val homeTheme = home.resources("item")
        val parent = styles.getValue(home.getAttribute("parent")).resources("item")
        assertEquals("@color/tv_cinema_window", parent["android:windowBackground"])
        assertEquals(parent["android:windowBackground"], homeTheme["android:windowSplashScreenBackground"])
        assertEquals("@android:color/transparent", homeTheme["android:windowSplashScreenAnimatedIcon"])
        assertEquals("@null", homeTheme["android:windowAnimationStyle"])
        assertEquals("#080A0F", tvResources.resources("color")["tv_cinema_window"])
        assertEquals("#080A0F", xml(shared.resolve("res/values/tv_player_palette.xml")).resources("color")["tv_player_onyx"])

        val aliases = xml(shared.resolve("res/values-television/launch_window.xml")).resources("item")
        assertEquals("@color/tv_player_onyx", aliases["vlc_splash_window"])
        assertEquals("@android:color/transparent", aliases["vlc_splash_icon"])
        val sharedTheme = xml(shared.resolve("res/values/styles.xml")).elements("style")
            .single { it.getAttribute("name") == router.android("theme").removePrefix("@style/") }
            .resources("item")
        assertEquals("@drawable/vlc_splash_window", sharedTheme["android:windowBackground"])
        assertEquals("@drawable/vlc_splash_icon", sharedTheme["android:windowSplashScreenAnimatedIcon"])
    }

    @Test
    fun tvHomeUsesNativeViewsWithoutALogoSplashWelcomePageOrAutomaticAnnouncement() {
        val activities = xml(tv.resolve("AndroidManifest.xml")).names("activity")
        assertFalse(activities.any { it.endsWith("OnboardingActivity") })
        val screen = tvCode.resolve("ui/nativeview/TvMainView.kt").readText()
        assertTrue("show(initialTvRoute(saved?.getString(RouteKey), intentRoute))" in screen)
        assertFalse("TvSettings.initialRoute" in screen)
        val activity = tvCode.resolve("ui/MainActivity.kt").readText()
        assertTrue("setContentView(mainView)" in activity)
        assertTrue("intentRoute = intent.sectionRoute()" in activity)
        assertTrue("override fun onNewIntent(intent: Intent)" in activity)
        assertTrue("mainView.navigate(intent.sectionRoute() ?: TvRoute.Home)" in activity)
        assertTrue("mainView.back.dispatchKeyEvent(event)" in activity)
        assertFalse("SplashScreen" in screen)
        assertFalse("WhatsNewDialog" in screen)
        val model = tvCode.resolve("viewmodel/MainActivityViewModel.kt").readText()
        assertFalse("pendingAnnouncement" in model)
        assertTrue("WhatsNewManager.show" in tvCode.resolve("ui/AboutActivity.kt").readText())
    }

    @Test
    fun externalViewStillRoutesFromTheSharedActivityToTheVideoPlayer() {
        val externalVideoFilters = router.elements("intent-filter").filter { filter ->
            "android.intent.action.VIEW" in filter.names("action") &&
                filter.elements("data").any { it.android("mimeType").startsWith("video/") }
        }
        assertTrue(externalVideoFilters.isNotEmpty())
        assertFalse("android.intent.action.VIEW" in main.names("action"))
        val source = shared.resolve("src/org/videolan/vlc/StartActivity.kt").readText()
        assertTrue("Intent.ACTION_VIEW == action || ACTION_VIEW_ARC == action" in source)
        assertTrue("TV_CHANNEL_SCHEME != intent.data?.scheme" in source)
        assertTrue("startPlaybackFromApp(intent)" in source)
        assertTrue("intent.setClass(this@StartActivity, VideoPlayerActivity::class.java)" in source)
        assertTrue("putExtra(VideoPlayerActivity.FROM_EXTERNAL, true)" in source)
        assertTrue("overridePendingTransition(0, 0)" in source)
        assertTrue("!AndroidDevices.isAndroidTv && !Settings.showTvUi && BuildConfig.BETA" in source)
    }

    @Test
    fun freshInstallationInitializesSilentlyAndStartsScanningAfterPermissionIsGranted() {
        val settings = FakeSharedPreferences()
        val startup = TvHomeStartup(settings, 3068000)
        assertTrue(startup.firstRun)
        assertTrue(settings.getBoolean(KEY_TV_ONBOARDING_DONE, false))
        assertEquals(ML_SCAN_ON, settings.getInt(KEY_MEDIALIBRARY_SCAN, -1))
        assertTrue(startup.needsMedialibraryStart(libraryStarted = false, canReadStorage = false))
        assertFalse(startup.needsMedialibraryStart(libraryStarted = true, canReadStorage = false))
        assertTrue(startup.needsMedialibraryStart(libraryStarted = true, canReadStorage = true))
        settings.edit().remove(KEY_TV_INITIAL_SCAN_PENDING).apply()
        val nextLaunch = TvHomeStartup(settings, 3068000)
        assertFalse(nextLaunch.firstRun)
        assertFalse(nextLaunch.needsMedialibraryStart(libraryStarted = true, canReadStorage = true))
    }

    @Test
    fun upgradeRetainsScanPreferencesAndRunsTheExistingDeviceMigration() {
        val settings = FakeSharedPreferences().apply {
            edit().putInt(PREF_FIRST_RUN, 3028201).putInt(KEY_MEDIALIBRARY_SCAN, ML_SCAN_OFF).apply()
        }
        val startup = TvHomeStartup(settings, 3068000)
        assertTrue(startup.upgrade)
        assertTrue(startup.removeOldDevices)
        assertTrue(settings.getBoolean(KEY_TV_ONBOARDING_DONE, false))
        assertEquals(ML_SCAN_OFF, settings.getInt(KEY_MEDIALIBRARY_SCAN, -1))
        assertFalse(settings.getBoolean(KEY_TV_INITIAL_SCAN_PENDING, false))
    }

    private fun xml(file: File): Element = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
    }.newDocumentBuilder().parse(file).documentElement

    private fun Element.elements(tag: String) = getElementsByTagName(tag).let { nodes ->
        List(nodes.length) { nodes.item(it) as Element }
    }

    private fun Element.names(tag: String) = elements(tag).map { it.android("name") }

    private fun Element.resources(tag: String) = elements(tag).associate {
        it.getAttribute("name") to it.textContent.trim()
    }

    private fun Element.android(name: String) = getAttributeNS("http://schemas.android.com/apk/res/android", name)
}
