package org.videolan.vlc.gui.dialogs

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Check the production entry points in addition to the window tests in TvDialogBackdropTest. */
class TvDialogRoutingTest {
    private val apps = generateSequence(File(".").canonicalFile) { it.parentFile }
        .map { it.resolve("application") }.first { it.resolve("vlc-android/src").isDirectory }
    private val sources = listOf("resources", "television", "vlc-android", "remote-access-server").flatMap { name ->
        apps.resolve(name).walkTopDown()
            .onEnter { it.name !in setOf("build", "test", "androidTest", "test-common", ".gradle") }
            .filter { it.extension == "kt" || it.extension == "java" }.toList()
    }

    @Test
    fun everyDialogFactoryUsesTheModalOrTheSharedSheetAndPreferencesHaveARecursiveObserver() {
        val factories = sources.filter { Regex("""\boverride\s+fun\s+onCreateDialog\s*\(""").containsMatchIn(it.readText()) }
        assertTrue(factories.isNotEmpty())
        for (file in factories) assertTrue(file.path, "TvModalDialog(" in file.readText())
        val base = factories.single { it.name == "VLCBottomSheetDialogFragment.kt" }.readText()
        assertTrue("final override fun onCreateDialog" in base)
        assertTrue("dialog?.applyTvDialogChrome(requireActivity(), floatingTvPanel)" in base)
        val app = apps.resolve("app/src/main/java/org/videolan/mobile/app/AppSetupDelegate.kt").readText()
        assertTrue("registerFragmentLifecycleCallbacks(TvDialogFragmentChrome, true)" in app)
        val modal = sources.single { it.name == "TvModalDialog.kt" }.readText()
        assertTrue("TvDialogBlurHelper.modalFrame(" in modal && "TvDialogBlurHelper.applyWindow(window)" in modal)
    }

    @Test
    fun directDialogsAndMenusHaveAnAuditedTvRoute() {
        val builder = Regex("""\b(?:AlertDialog\.Builder|MaterialAlertDialogBuilder|ProgressDialog\.show|PopupMenu|(?:List)?PopupWindow)\s*\(""")
        val counts = sources.mapNotNull { file ->
            val code = file.readText()
            val count = builder.findAll(code).count()
            if (count == 0) return@mapNotNull null
            when (file.nameWithoutExtension) {
                "RemoteAccessShareActivity" -> assertTrue("renderPhoneStatus(" in code && "TvRemoteAccessShareView(" in code)
                "BookmarkListDelegate" -> assertTrue("tvDrawer" in code)
                "Sortable" -> Unit // Unused phone menu interface. TV sorting goes through DisplaySettings.
                else -> assertTrue(file.path, listOf("applyTvAlertFocus(", "showTvModalMessage(", "TvModalDialog(").any { it in code })
            }
            file.nameWithoutExtension to count
        }.toMap()
        assertEquals("Review the TV presentation of new window entry points", mapOf(
            "AudioPlayerContainerActivity" to 1, "BookmarkListDelegate" to 1, "LanguageSelector" to 1,
            "MainActivity" to 2, "MediaUtils" to 1, "MLStorageBrowserFragment" to 1, "OtgAccess" to 1,
            "Permissions" to 3, "PreferencesAdvanced" to 1, "RemoteAccessShareActivity" to 1, "Sortable" to 1,
            "StorageBrowserFragment" to 1, "UiTools" to 5, "UrlUtils" to 1, "VideoPlayerActivity" to 1,
            "WriteExternalDelegate" to 2,
        ), counts)
    }

    @Test
    fun embeddedPanelsAndPinMountTheSameBackdrop() {
        for (name in listOf("TvPlayerDrawer", "TvAspectRatioDrawer", "VideoDelayDelegate", "TvPlayerHudDelegate",
            "TvPlayerOptionsLayout", "PinCodeTvActivity")) {
            val file = sources.single { it.nameWithoutExtension == name }
            assertTrue(file.path, "TvDialogBlurHelper.attach(" in file.readText())
        }
        for (name in listOf("PinCodeTvActivity", "DialogActivity")) {
            assertTrue(name, "TvDialogBlurHelper.clearWindowDim(window)" in sources.single {
                it.nameWithoutExtension == name
            }.readText())
        }
    }
}
