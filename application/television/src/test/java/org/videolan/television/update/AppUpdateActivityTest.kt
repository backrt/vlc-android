package org.videolan.television.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.videolan.television.R
import org.videolan.television.util.tvRepositoryRoot

class AppUpdateActivityTest {
    @Test
    fun checkingFailureAndLatestKeepTheirCheckAction() {
        val checking = UpdateScreenState(checking = true).presentation(authorized = true)
        assertEquals(R.string.tv_update_checking, checking.feedback)
        assertFalse(checking.primaryEnabled)
        val failed = UpdateScreenState(checkError = R.string.tv_update_check_failed).presentation(authorized = true)
        assertEquals(R.string.tv_update_check_failed, failed.feedback)
        assertEquals(R.string.tv_update_check, failed.primaryLabel)
        assertTrue(failed.primaryEnabled)
        val latest = UpdateScreenState(status = UpdateStatus(checkedAt = 1L)).presentation(authorized = true)
        assertEquals(R.string.tv_update_latest, latest.feedback)
    }

    @Test
    fun downloadVerificationCancellationAndRetryKeepTheOffer() {
        val offer = release(2)
        val state = UpdateScreenState(status = UpdateStatus(offer = offer), retryKey = offer.key)
        val download = state.copy(operation = UpdateOperation.Download, progress = 41)
        val transferring = download.presentation(authorized = true)
        assertEquals(41, transferring.percent)
        assertFalse(transferring.primaryEnabled)
        assertTrue(transferring.downloading)
        assertEquals(R.string.tv_update_verifying, download.copy(progress = null).presentation(true).feedback)
        val cancelling = download.copy(message = R.string.tv_update_cancelling).presentation(true)
        assertNull(cancelling.percent)
        assertEquals(R.string.tv_update_cancelling, cancelling.feedback)
        val retry = state.copy(message = R.string.tv_update_download_failed).presentation(true)
        assertSame(offer, retry.release)
        assertEquals(R.string.tv_update_retry, retry.primaryLabel)
        assertTrue(retry.primaryEnabled)
    }

    @Test
    fun verifiedApkNeedsAuthorizationAndYieldsToNewerOffer() {
        val ready = release(2)
        val state = UpdateScreenState(ready = ready)
        assertEquals(R.string.tv_update_install, state.presentation(true).primaryLabel)
        val permission = state.presentation(false)
        assertEquals(R.string.tv_update_authorize, permission.primaryLabel)
        assertFalse(state.copy(permissionKey = ready.key).presentation(false).primaryEnabled)
        val offer = release(3)
        val newer = state.copy(status = UpdateStatus(offer = offer)).presentation(true)
        assertSame(offer, newer.release)
        assertFalse(newer.downloaded)
        assertEquals(R.string.tv_update_download, newer.primaryLabel)
    }

    @Test
    fun activityRoutesUpdateOperationsAndPermissionResultsThroughNativePanel() {
        val directory = tvRepositoryRoot().resolve("application/television/src/main/java/org/videolan/television/update")
        val activity = directory.resolve("AppUpdateActivity.kt").readText()
        val panel = directory.resolve("AppUpdatePanel.kt").readText()
        listOf("setContentView(panel)", "registerForActivityResult", "AppInstaller.resumeAfterPermission",
            "session.refresh()", "session.download(", "session.verifyInstaller(", "AppInstaller.launch(").forEach {
            assertTrue(it, it in activity)
        }
        listOf("Gravity.CENTER", "cinevault_mark", "tv_update_mirror", "ScrollView(", "ProgressBar(").forEach {
            assertTrue(it, it in panel)
        }
    }

    private fun release(version: Long) = AppUpdateManifest(
        "v$version", installed.packageName, "certificate",
        UpdateArtifact("https://example.invalid/vlc.apk", "hash", 100L, version, 23, "arm64-v8a"),
        notes = "Release notes", required = false, json = "",
    )
}
