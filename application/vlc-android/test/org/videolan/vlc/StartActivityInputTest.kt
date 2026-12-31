package org.videolan.vlc

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.BadParcelableException
import android.os.Bundle
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.videolan.medialibrary.MLServiceLocator
import org.videolan.resources.EXTRA_PATH
import org.videolan.resources.PLAY_EXTRA_ITEM_LOCATION
import org.videolan.tools.BETA_WELCOME
import org.videolan.tools.Settings
import org.videolan.vlc.gui.video.playerLocation

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class StartActivityInputTest {
    @Test
    fun releaseNeverReadsOrAppliesTheTestSwitch() {
        val intent = Intent().putExtra(MLServiceLocator.EXTRA_TEST_STUBS, true)
        assertFalse(intent.requestsTestLibrary(debug = false))
        assertTrue(intent.requestsTestLibrary(debug = true))
        assertFalse(Intent().requestsTestLibrary(debug = true))
    }

    @Test
    fun tvLinksAndMediaShortcutsRequireAnUnambiguousPositiveId() {
        val app = BuildConfig.APP_ID
        val base = "vlclauncher://$app/video"
        for (id in listOf("", "NaN", "0", "-1", "+14", "1/2", "9223372036854775808")) {
            assertNull(Uri.parse("$base?contentId=$id").tvChannelVideoId(app))
            assertNull(parseMediaShortcut("vlc.mediashortcut:album:$id"))
        }
        for (link in listOf(base, "vlclauncher:video", "$base?contentId=2&contentId=3",
            "vlclauncher://other/video?contentId=3", "vlclauncher://$app/other?contentId=3")) {
            assertNull(Uri.parse(link).tvChannelVideoId(app))
        }
        assertEquals(14L, Uri.parse("$base?contentId=14").tvChannelVideoId(app))
        for (suffix in listOf("typo:2", "media:4:2", "album", "")) {
            assertNull(parseMediaShortcut("vlc.mediashortcut:$suffix"))
        }
        assertEquals("playlist" to 14L, parseMediaShortcut("vlc.mediashortcut:playlist:14"))
    }

    @Test
    fun invalidExternalRequestsFinishWithoutLaunchingPlayback() {
        val app = RuntimeEnvironment.getApplication()
        Settings.getInstance(app).edit().putBoolean(BETA_WELCOME, true).apply()
        for (intent in listOf(
            Intent(Intent.ACTION_VIEW),
            Intent(Intent.ACTION_VIEW, Uri.parse("vlclauncher://${app.packageName}/video?contentId=bad")),
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, Bundle()),
            Intent("vlc.mediashortcut:media:bad"),
            Intent(Intent.ACTION_MAIN).putExtra(EXTRA_PATH, "../")
        )) {
            val controller = Robolectric.buildActivity(StartActivity::class.java, intent).create()
            assertTrue(intent.toString(), controller.get().isFinishing)
            controller.destroy()
        }
    }

    @Test
    fun searchProviderAcceptsOnlyKnownPathsAndIds() {
        for (path in listOf("wrong/media_2", "media_database/bad_2", "media_database/album_-2",
            "media_database/artist_", "media_database/content_episode_", "media_database/media_1/extra"))
            assertFalse(path, Uri.parse("content://app.tv/$path").isTvSearchResult())
        for (id in listOf("media_1", "album_24", "artist_3", "content_episode_abc"))
            assertTrue(id, Uri.parse("content://app.tv/media_database/$id").isTvSearchResult())
    }

    @Test
    fun missingOpaqueAndMalformedLocationsAreRejected() {
        assertFalse(null.isExternalMediaUri())
        assertFalse(null.isAbsoluteMediaPath())
        for (path in listOf("", "   ", "relative", "/x/../y", "/bad\u0000path"))
            assertFalse(path.isAbsoluteMediaPath())
        for (uri in listOf("", "relative", "https:", "content:broken", "content://", "file:///../etc",
            "file:///bad%00file", "javascript:alert(1)", "intent://malformed", "https:///path"))
            assertFalse(uri, Uri.parse(uri).isExternalMediaUri())
        for (uri in listOf("/sdcard/a b.mp4", "file:///sdcard/a.mp4", "content://media/video/1",
            "https://example.org/stream", "rtsp://192.168.0.1/live", "udp://@:1234"))
            assertTrue(uri, Uri.parse(uri).isExternalMediaUri())
    }

    @Test
    fun badPlayerExtrasCannotReplaceTheCurrentVideo() {
        val uri = Uri.parse("file:///sdcard/a.mp4")
        assertEquals(uri, Intent(Intent.ACTION_VIEW, uri).playerLocation())
        assertEquals(uri, Intent().putExtra(PLAY_EXTRA_ITEM_LOCATION, uri).playerLocation())
        assertNull(Intent().putExtra(PLAY_EXTRA_ITEM_LOCATION, Bundle()).playerLocation())
        assertNull(object : Intent() {
            override fun hasExtra(name: String): Boolean = throw BadParcelableException("bad input")
        }.playerLocation())
    }
}
