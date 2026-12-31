package org.videolan.mobile.app

import android.app.Application
import android.os.Looper
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.videolan.resources.AppContextProvider
import org.videolan.resources.util.hasRemoteAccessWebApp
import org.videolan.resources.util.startRemoteAccess
import org.videolan.tools.KEY_ENABLE_REMOTE_ACCESS
import org.videolan.tools.KEY_REMOTE_ACCESS_LAST_STATE_STOPPED
import org.videolan.tools.Settings
import org.videolan.vlc.remoteaccessserver.RemoteAccessServer
import org.videolan.vlc.remoteaccessserver.RemoteAccessService
import org.videolan.vlc.remoteaccessserver.ServerStatus

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE, application = Application::class)
class RemoteAccessAvailabilityTest {
    @Test
    fun missingApkIndexPreventsStartupEvenWithOldSettingsAndExtractedFiles() {
        val app = RuntimeEnvironment.getApplication()
        AppContextProvider.init(app)
        val prefs = Settings.getInstance(app)
        prefs.edit().putBoolean(KEY_ENABLE_REMOTE_ACCESS, true)
            .putBoolean(KEY_REMOTE_ACCESS_LAST_STATE_STOPPED, true).apply()
        app.filesDir.resolve("server").apply { mkdirs() }.resolve("index.html").writeText("stale")
        assertFalse(app.hasRemoteAccessWebApp())
        app.startRemoteAccess()
        shadowOf(Looper.getMainLooper()).idle()
        assertNull(shadowOf(app).nextStartedService)

        val controller = Robolectric.buildService(RemoteAccessService::class.java).create()
        assertTrue(shadowOf(controller.get()).isStoppedBySelf)
        controller.destroy() // No receiver was registered.
        val server = RemoteAccessServer(app)
        server.start()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(ServerStatus.STOPPED, server.serverStatus.value)
        assertTrue(prefs.getBoolean(KEY_REMOTE_ACCESS_LAST_STATE_STOPPED, false))
    }
}
