package org.videolan.vlc.gui.dialogs

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TvNativeLegacySurfacesTest {
    private val module = generateSequence(File(".").canonicalFile) { it.parentFile }
        .map { it.resolve("application/vlc-android") }
        .first { it.resolve("res").isDirectory }

    @Test
    fun completeTracksAndDelayUseTvSurfacesAndPreserveRemoteActions() {
        val tracks = gui("dialogs/VideoTracksDialog")
        val panel = gui("dialogs/TvVideoTracksView")
        val longPress = gui("video/TvPlayerHudDelegate")
            .substringAfter("R.id.tv_hud_subtitles).setOnLongClickListener")
            .substringBefore("fun returnToOptions")
        val infuse = gui("video/TvPlayerInfusePanel")
        assertTrue("override val floatingTvPanel = true" in tracks && "override fun allowRemote() = true" in tracks)
        assertTrue("player.overlayDelegate.showTracks()" in longPress)
        assertTrue("showTracks(TrackType.VIDEO)" in infuse)
        for (action in listOf("AUDIO_DELAY", "SUB_DELAY", "SUB_DOWNLOAD", "SUB_PICK")) {
            assertTrue(action, "VideoTrackOption.$action" in panel)
        }
        assertTrue("TvPlayerDrawerRow" in panel && "trackSelectionListener(id, type)" in tracks)
        val delay = gui("video/VideoDelayDelegate")
        assertTrue("if (player.isTv) mountTvDelayControls(vsc) else vsc.inflate()" in delay)
        assertTrue("tvModalActions(first, second, reset)" in delay && "tvModalActions(applyAll, applyBluetooth)" in delay)
        assertTrue("R.id.close -> endPlaybackSetting()" in delay)
        assertTrue("delayDelegate.endPlaybackSetting()" in gui("video/VideoPlayerActivity"))
    }

    @Test
    fun networkProtocolSelectionUsesTheActivityOwnedModalAndExistingPortRules() {
        val server = gui("dialogs/NetworkServerDialog")
        assertTrue("requireActivity().showTvModalChoice(" in server)
        assertTrue("if (!useTvModal) spinnerProtocol.adapter" in server)
        assertTrue("explicitPort ?: defaultNetworkServerPort(protocol)" in server)
        assertTrue("includeNetworkServerPort(protocol, editPort.text.toString())" in server)
        assertTrue("showTvModalChoice" in gui("TvModalDialog") && "TvModalDialog(this, 480)" in gui("TvModalDialog"))
    }

    @Test
    fun warningsUseSharedModalWithKeyboardSafeConfirmation() {
        listOf("FeatureFlagWarningDialog", "ConfirmPreferenceChangeDialog", "PermissionListDialog").forEach {
            assertTrue(it, "override val tvModalWidth" in gui("dialogs/$it"))
        }
        assertTrue("if (useTvModal) cancelButton else title" in gui("dialogs/ConfirmPreferenceChangeDialog"))
        assertTrue("isDPADAllowed = false" in gui("dialogs/FeatureTouchOnlyWarningDialog"))
        assertTrue("activity.showTvModalMessage(R.string.restart_vlc" in gui("helpers/UiTools"))
        val permissions = module.resolve("src/org/videolan/vlc/util/Permissions.kt").readText()
        assertTrue("R.string.allow_storage_access_title, R.string.allow_storage_access_description" in permissions)
        assertTrue("activity.showTvModalMessage(titleId, textId" in permissions)
    }

    @Test
    fun logAndAboutScreensKeepTheirExistingActions() {
        for (name in listOf("DebugLogActivity", "AuthorsActivity", "LibrariesActivity", "FeedbackActivity")) {
            assertTrue(name, "setTvDocumentContent(" in gui(name))
        }
        val log = gui("DebugLogActivity")
        assertTrue("Typeface.MONOSPACE" in log && "TRANSCRIPT_MODE_NORMAL" in log)
        assertTrue("tvModalActions(*actions)" in log && "binding.startLog, binding.copyToClipboard, binding.clearLog" in log)
        assertTrue("drawerPx(48)" in gui("TvDocumentChrome") && "TvAmbientBackdropView.install(this)" in gui("TvDocumentChrome"))
        for (name in listOf("LicenseDialog", "WhatsNewDialog")) {
            assertTrue(name, "override val tvModalWidth" in gui("dialogs/$name"))
        }
    }

    @Test
    fun playerAlertsAndLicenseShareInfuseFocusSurfaces() {
        val styles = module.resolve("res/values/tv_dialog_styles.xml").readText()
        val player = styles.substringAfter("name=\"Theme.VLC.Player.Tv\"").substringBefore("</style>")
        assertTrue("@style/ThemeOverlay.CineVault.Tv.Alert" in player)
        assertTrue("@style/Theme.CineVault.Tv.PlatformAlert" in player)
        assertTrue("@drawable/tv_infuse_modal_button" in styles)
        val license = gui("dialogs/LicenseDialog")
        assertTrue("styleInfuseControl(" in license)
        assertFalse("drawerFocusRing()" in license)
    }

    @Test
    fun screenshotEntryDoesNotReachPixelCopyOrControlsOnMarshmallow() {
        val player = gui("video/VideoPlayerActivity")
        val screenshot = player.substringAfter("fun takeScreenshot()").substringBefore("PixelCopy.request")
        assertTrue("if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return" in screenshot)
        assertTrue("""Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && settings.getString(SCREENSHOT_MODE""" in player)
        val buttons = gui("video/VideoPlayerOverlayDelegate")
        assertEquals(2, Regex("playerScreenshot.visibility = +if \\(Build.VERSION.SDK_INT >= Build.VERSION_CODES.N")
            .findAll(buttons).count())
    }

    private fun gui(file: String): String = module.resolve("src/org/videolan/vlc/gui/$file.kt").readText()
}
