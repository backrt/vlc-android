package org.videolan.television.update

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.provider.Settings
import io.mockk.mockk
import org.junit.Assert.*
import org.junit.Test

class AppInstallerTest {
    @Suppress("DEPRECATION")
    @Test fun installerIntentCarriesExactUriMimeAndOnlyReadGrant() {
        val release = AppUpdateManifest.parse(updateJson(), installed)
        val key = release.key
        val intents = AppInstaller.installIntents(installed.packageName, "production", key)
        assertEquals(listOf(Intent.ACTION_INSTALL_PACKAGE, Intent.ACTION_VIEW), intents.map(InstallerIntent::action))
        val expected = "content://org.videolan.vlc.community.updates/production/$key/vlc-tv.apk"
        for (intent in intents) {
            assertEquals(expected, intent.data)
            assertEquals(expected, intent.clipUri)
            assertEquals("application/vnd.android.package-archive", intent.type)
            assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, intent.flags)
        }
        assertFalse(intents.first().needsInstallPermission)
        assertTrue(intents.last().needsInstallPermission)
    }

    @Test fun permissionScreenAndReturnRequireAuthorizationAndMatchingVerifiedApk() {
        assertTrue(AppInstaller.authorized(25) { error("API 25 has no per-app gate") })
        assertFalse(AppInstaller.authorized(26) { false })
        assertTrue(AppInstaller.authorized(36) { true })
        val permission = AppInstaller.permissionIntent(installed.packageName)
        assertEquals(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, permission.action)
        assertEquals("package:org.videolan.vlc.community", permission.data)
        assertNull(permission.type)
        assertNull(permission.clipUri)
        assertEquals(0, permission.flags)
        assertTrue(AppInstaller.resumeAfterPermission("installed-key", "installed-key", true))
        assertFalse(AppInstaller.resumeAfterPermission("installed-key", "other-key", true))
        assertFalse(AppInstaller.resumeAfterPermission("installed-key", "installed-key", false))
        assertFalse(AppInstaller.resumeAfterPermission(null, "installed-key", true))
        assertFalse(AppInstaller.resumeAfterPermission("installed-key", null, true))
    }

    @Test fun untrustedDisabledUnexportedOrUnprivilegedHandlersAreExcluded() {
        assertTrue(AppInstaller.systemHandler(ApplicationInfo.FLAG_SYSTEM, true, true, true))
        assertTrue(AppInstaller.systemHandler(ApplicationInfo.FLAG_UPDATED_SYSTEM_APP, true, true, true))
        assertFalse(AppInstaller.systemHandler(0, true, true, true))
        assertFalse(AppInstaller.systemHandler(ApplicationInfo.FLAG_SYSTEM, false, true, true))
        assertFalse(AppInstaller.systemHandler(ApplicationInfo.FLAG_SYSTEM, true, false, true))
        assertFalse(AppInstaller.systemHandler(ApplicationInfo.FLAG_SYSTEM, true, true, false))
    }

    @Test fun onlyExplicitCandidatesAreTriedAndStopsAtFirstSuccessfulSystemHandler() {
        val visited = mutableListOf<String>()
        AppInstaller.launchFirst(listOf("disabled", "denied", "system", "unused")) {
            visited += it
            if (it == "disabled") throw mockk<ActivityNotFoundException>()
            if (it == "denied") throw SecurityException()
        }
        assertEquals(listOf("disabled", "denied", "system"), visited)
    }
}
