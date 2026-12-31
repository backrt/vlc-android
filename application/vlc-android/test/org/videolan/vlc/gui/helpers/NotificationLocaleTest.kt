package org.videolan.vlc.gui.helpers

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.videolan.resources.AppContextProvider
import org.videolan.tools.KEY_SET_LOCALE
import org.videolan.vlc.DebugLogService

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE, application = Application::class, qualifiers = "en-rUS")
class NotificationLocaleTest {
    @Test
    fun loggerRefreshIsLimitedToRegisteredReceiversInThisPackage() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        AppContextProvider.init(app)
        try {
            AppContextProvider.setLocale("zh-CN")
            DebugLogService.notifyLocaleChanged(AppContextProvider.appContext)
            val broadcast = shadowOf(app).broadcastIntents.last()
            assertEquals(app.packageName, broadcast.`package`)
            assertEquals(Intent.FLAG_RECEIVER_REGISTERED_ONLY, broadcast.flags and Intent.FLAG_RECEIVER_REGISTERED_ONLY)
            assertEquals("zh-CN", broadcast.getStringExtra(KEY_SET_LOCALE))
            assertNull(shadowOf(app).nextStartedService)
        } finally {
            AppContextProvider.setLocale("")
        }
    }

    @Test
    fun relocalizesExistingChannelsWithoutReplacingUserSettings() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        AppContextProvider.init(app)
        val manager = requireNotNull(app.getSystemService(NotificationManager::class.java))
        val id = "vlc_playback"
        manager.createNotificationChannel(NotificationChannel(id, "Old", NotificationManager.IMPORTANCE_HIGH))
        try {
            NotificationHelper.createNotificationChannels(AppContextProvider.appContext)
            val ids = manager.notificationChannels.map { it.id }.toSet()
            assertEquals("Playback", requireNotNull(manager.getNotificationChannel(id)).name.toString())

            AppContextProvider.setLocale("zh-CN")
            NotificationHelper.createNotificationChannels(AppContextProvider.appContext)
            val updated = requireNotNull(manager.getNotificationChannel(id))
            assertEquals("播放", updated.name.toString())
            assertEquals("播放控制按钮", updated.description)
            assertEquals(NotificationManager.IMPORTANCE_HIGH, updated.importance)
            assertEquals(ids, manager.notificationChannels.map { it.id }.toSet())
        } finally {
            AppContextProvider.setLocale("")
        }
        NotificationHelper.createNotificationChannels(AppContextProvider.appContext)
        assertEquals("Playback", requireNotNull(manager.getNotificationChannel(id)).name.toString())
    }
}
