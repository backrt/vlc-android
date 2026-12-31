package org.videolan.vlc

import android.app.Application
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.Signature
import android.os.Process
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.videolan.resources.AppContextProvider
import org.videolan.vlc.util.AccessControl

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
@Suppress("DEPRECATION")
class MediaBrowserAuthorizationTest {
    private val app = RuntimeEnvironment.getApplication().also { AppContextProvider.init(it) }

    private fun install(name: String, uid: Int, cert: String) {
        shadowOf(app.packageManager).installPackage(PackageInfo().apply {
            packageName = name
            applicationInfo = ApplicationInfo().apply { packageName = name; this.uid = uid }
            signatures = arrayOf(Signature(cert.toByteArray()))
        })
    }

    @Test
    fun localSystemAndPlatformSignedClientsRemainAuthorized() {
        assertTrue(AccessControl.isAuthorized(Process.myUid(), app.packageName))
        assertTrue(AccessControl.isAuthorized(Process.SYSTEM_UID, "android"))
        install("android", Process.SYSTEM_UID, "platform")
        install("trusted.tv", 24001, "platform")
        assertTrue(AccessControl.isAuthorized(24001, "trusted.tv"))
        assertFalse(AccessControl.isAuthorized(24001, "unrelated.package"))
    }

    @Test
    fun unknownUidPackageSpoofingAndIncorrectSignatureGetNoRoot() {
        install("android", Process.SYSTEM_UID, "platform")
        val car = "com.google.android.projection.gearhead"
        install("other.app", 24002, "other")
        install(car, 24003, "wrong")
        assertFalse(AccessControl.isAuthorized(24002, "other.app"))
        assertFalse(AccessControl.isAuthorized(24002, car))
        assertFalse(AccessControl.isAuthorized(24003, car))
        assertFalse(AccessControl.isAuthorized(24004, "missing"))
        assertNull(PlaybackService().onGetRoot("other.app", 24002, null))
    }
}
