package org.videolan.vlc.gui.video

import android.app.Application
import android.view.SurfaceView
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import org.videolan.resources.AppContextProvider
import org.videolan.vlc.R
import org.videolan.vlc.gui.tvUiInflater

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE, application = Application::class, qualifiers = "en-rUS-w960dp-h540dp-land")
class PlayerLocaleTest {
    @Test fun relocalizesInflatedControlsAndPreservesTheVideoSurface() {
        AppContextProvider.init(RuntimeEnvironment.getApplication())
        // Attach a real window without starting LibVLC or binding a playback service.
        val player = Robolectric.buildActivity(VideoPlayerActivity::class.java).get()
        player.setTheme(R.style.Theme_VLC_Player_Tv)
        val container = FrameLayout(player)
        val surface = SurfaceView(player)
        container.addView(surface)
        val hud = player.tvUiInflater().inflate(R.layout.player_tv_hud, container, false) as ConstraintLayout
        container.addView(hud)
        ReflectionHelpers.setField(player.overlayDelegate, "tvHud", TvPlayerHudDelegate(player, hud))
        fun verify(audio: String, info: String) {
            assertSame(surface, container.getChildAt(0))
            assertEquals(2, container.childCount)
            assertEquals(audio, container.findViewById<TextView>(R.id.tv_hud_audio).text.toString())
            val tabs = container.findViewById<TvPlayerInfusePanel>(R.id.tv_infuse_panel).getChildAt(0) as ViewGroup
            assertEquals(info, (tabs.getChildAt(0) as TextView).text.toString())
            assertFalse(player.isFinishing)
        }
        try {
            verify("Audio", "Info")
            AppContextProvider.setLocale("zh_CN")
            ReflectionHelpers.callInstanceMethod<Unit>(player, "onAppLocaleChanged")
            verify("音轨", "信息")
            AppContextProvider.setLocale("")
            ReflectionHelpers.callInstanceMethod<Unit>(player, "onAppLocaleChanged")
            verify("Audio", "Info")
        } finally {
            AppContextProvider.setLocale("")
        }
    }
}
