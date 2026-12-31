package org.videolan.vlc.gui.video

import android.app.Activity
import android.app.Application
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.view.KeyEvent
import android.view.View
import android.widget.CheckedTextView
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.widget.SwitchCompat
import androidx.core.view.descendants
import androidx.core.view.isVisible
import androidx.lifecycle.MutableLiveData
import androidx.preference.CheckBoxPreference
import androidx.preference.PreferenceManager
import androidx.preference.PreferenceViewHolder
import androidx.recyclerview.widget.RecyclerView
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.MediaPlayer.ScaleType
import org.videolan.vlc.PlaybackService
import org.videolan.vlc.R
import org.videolan.vlc.gui.TvModalDialog
import org.videolan.vlc.gui.dialogs.TvPlaybackSpeedPresets
import org.videolan.vlc.gui.dialogs.VideoTracksDialog.TrackType
import org.videolan.vlc.gui.dialogs.adapters.VlcTrack
import org.videolan.vlc.gui.preferences.PreferencesVideoControls
import org.videolan.vlc.gui.tv.infuse.InfuseTokens
import org.videolan.vlc.gui.tv.infuse.TvTheme
import org.videolan.vlc.gui.tv.infuse.TvThemeManager
import org.videolan.vlc.gui.tv.infuse.tvPalette
import org.videolan.vlc.gui.view.drawerPx
import org.videolan.vlc.media.PlaylistManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class, qualifiers = "w960dp-h540dp-land-xhdpi")
class TvPlayerInfuseFocusTest {
    @Test
    fun checkedDrawerPreferenceUpdatesWithItsParentAndRestoresBothThemes() {
        val prefs = TvThemeManager.preferences(activity)
        try {
            for (theme in TvTheme.entries) {
                TvThemeManager.setTheme(prefs, theme)
                val context = TvModalDialog(activity, 620).contentInflater.context
                val palette = context.tvPalette
                val manager = PreferenceManager(context)
                val screen = manager.createPreferenceScreen(context)
                manager.setPreferences(screen)
                val parent = CheckBoxPreference(context).apply {
                    key = "parent"
                    isPersistent = false
                }
                val child = CheckBoxPreference(context).apply {
                    key = "child"
                    isPersistent = false
                    title = "Save queue"
                    summary = "Restore later"
                }
                screen.addPreference(parent)
                screen.addPreference(child)
                parent.isChecked = true
                child.isChecked = true
                child.dependency = parent.key
                val adapter = PreferencesVideoControls.TvDrawerAdapter(screen)
                val title = TextView(context).apply { id = android.R.id.title }
                val summary = TextView(context).apply { id = android.R.id.summary }
                val toggle = SwitchCompat(context).apply { id = android.R.id.checkbox }
                val row = LinearLayout(context).apply {
                    addView(title)
                    addView(summary)
                    addView(toggle)
                }
                val holder = PreferenceViewHolder.createInstanceForTests(row)
                adapter.registerAdapterDataObserver(object : RecyclerView.AdapterDataObserver() {
                    override fun onItemRangeChanged(positionStart: Int, itemCount: Int) {
                        if (positionStart == 1) adapter.onBindViewHolder(holder, 1)
                    }
                })
                adapter.onBindViewHolder(holder, 1)
                fun track() = toggle.trackTintList!!.getColorForState(toggle.drawableState, 0)
                fun thumb() = toggle.thumbTintList!!.getColorForState(toggle.drawableState, 0)
                val enabledTrack = track()
                val enabledThumb = thumb()
                parent.isChecked = false
                assertFalse(row.isEnabled)
                assertFalse(row.isFocusable)
                assertFalse(toggle.isEnabled)
                assertTrue(toggle.isChecked)
                assertEquals(palette.disabledSurface, (row.background.current as GradientDrawable).color?.defaultColor)
                assertEquals(palette.disabledPrimary, title.currentTextColor)
                assertEquals(palette.disabledSecondary, summary.currentTextColor)
                assertEquals(palette.disabledTrack, track())
                assertEquals(palette.disabledThumb, thumb())
                parent.isChecked = true
                assertTrue(row.isEnabled && row.isFocusable && toggle.isEnabled && toggle.isChecked)
                assertEquals(palette.primary, title.currentTextColor)
                assertEquals(palette.secondary, summary.currentTextColor)
                assertEquals(enabledTrack, track())
                assertEquals(enabledThumb, thumb())
            }
        } finally {
            prefs.edit().remove(TvThemeManager.KEY).commit()
        }
    }

    private val controller = Robolectric.buildActivity(Activity::class.java).setup()
    private val activity = controller.get()
    private val panel = TvPlayerInfusePanel(activity)
    private val outside = View(activity).apply { isFocusable = true }
    private val root = FrameLayout(activity).apply {
        addView(outside, FrameLayout.LayoutParams(120, 80))
        addView(panel, FrameLayout.LayoutParams(activity.drawerPx(876), activity.drawerPx(302)))
    }
    private val rail = panel.getChildAt(0) as LinearLayout
    private val columns = panel.getChildAt(2) as LinearLayout
    private val left = columns.getChildAt(0) as ScrollView
    private val right = columns.getChildAt(1) as ScrollView
    private val playback by lazy { mockk<PlaybackService>(relaxUnitFun = true) }
    private val overlay by lazy { mockk<VideoPlayerOverlayDelegate>(relaxUnitFun = true) }
    private val player by lazy {
        mockk<VideoPlayerActivity>(relaxUnitFun = true).also { host ->
            every { host.service } returns playback
            every { host.overlayDelegate } returns overlay
            every { host.settings } returns activity.getSharedPreferences("panel", 0)
            every { playback.currentMediaLocation } returns "https://example.org/movie"
        }
    }

    init {
        activity.setContentView(root)
        assertTrue(outside.requestFocus())
    }

    @After fun destroy() { controller.pause().stop().destroy() }

    private fun show(entry: TvInfuseEntry, details: TvPlaybackDetails = TvPlaybackDetails(), loading: Boolean = false) {
        panel.open(entry, details, loading)
        root.measure(View.MeasureSpec.makeMeasureSpec(activity.drawerPx(960), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(activity.drawerPx(540), View.MeasureSpec.EXACTLY))
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        assertSame(rail.getChildAt(entry.section.ordinal), root.findFocus())
    }

    private fun press(key: Int, repeats: Int = 0, modifiers: Int = 0): View {
        for (repeat in 0..repeats) {
            assertTrue(root.dispatchKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, key, repeat, modifiers)))
        }
        assertTrue(root.dispatchKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_UP, key, 0, modifiers)))
        return requireNotNull(root.findFocus())
    }

    private fun ScrollView.text(id: Int) = descendants.filterIsInstance<TextView>().single { it.text == activity.getText(id) }
    private fun track(id: String, name: String) = mockk<VlcTrack> {
        every { getId() } returns id
        every { getName() } returns name
    }

    @Test fun disabledStatsSwitchAndDelayButtonUseOpaqueDisabledColors() {
        show(TvInfuseEntry.Down)
        val stats = right.descendants.filterIsInstance<SwitchCompat>().single()
        stats.isChecked = true
        stats.isEnabled = false
        assertEquals(0xFF334155.toInt(), stats.trackTintList!!.getColorForState(stats.drawableState, 0))
        assertEquals(0xFF64748B.toInt(), stats.thumbTintList!!.getColorForState(stats.drawableState, 0))
        show(TvInfuseEntry.Audio, loading = true)
        val button = right.text(R.string.tv_infuse_delay_minus)
        assertFalse(button.isEnabled)
        assertEquals(0xFF0B1018.toInt(), (button.background.current as GradientDrawable).color?.defaultColor)
        assertEquals(0xFF5E6B80.toInt(), button.currentTextColor)
        assertEquals(1f, button.alpha, 0f)
    }

    @Test fun repeatedUpStaysOnEachSelectedTabAboveTheOsd() {
        show(TvInfuseEntry.Down, TvPlaybackDetails(trackDetails = List(12) { "Track $it" }))
        val stats = press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertTrue(stats is SwitchCompat)
        val summary = press(KeyEvent.KEYCODE_DPAD_LEFT)
        assertTrue(left.hasFocus())
        assertSame(stats, press(KeyEvent.KEYCODE_DPAD_RIGHT))
        assertSame(summary, press(KeyEvent.KEYCODE_DPAD_LEFT))
        press(KeyEvent.KEYCODE_DPAD_UP)
        for (tab in TvInfuseSection.entries) {
            if (tab != TvInfuseSection.Info) press(KeyEvent.KEYCODE_DPAD_RIGHT)
            val segment = rail.getChildAt(tab.ordinal) as TextView
            assertSame(segment, root.findFocus())
            assertEquals(Color.WHITE, segment.currentTextColor)
            assertEquals(InfuseTokens.FOCUS_SURFACE, (segment.background.current as GradientDrawable).color?.defaultColor)
            repeat(5) {
                assertSame(segment, press(KeyEvent.KEYCODE_DPAD_UP, repeats = 2))
                assertTrue(panel.isOpen && segment.isSelected)
                assertSame(segment, segment.focusSearch(View.FOCUS_UP))
            }
        }
        assertSame(rail.getChildAt(3), press(KeyEvent.KEYCODE_DPAD_RIGHT))
    }

    @Test fun rtlMirrorsSegmentAndColumnDirections() {
        panel.layoutDirection = View.LAYOUT_DIRECTION_RTL
        show(TvInfuseEntry.Down)
        assertSame(rail.getChildAt(0), press(KeyEvent.KEYCODE_DPAD_RIGHT))
        assertSame(rail.getChildAt(1), press(KeyEvent.KEYCODE_DPAD_LEFT))
        assertTrue(rail.getChildAt(1).isSelected)
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        val stats = press(KeyEvent.KEYCODE_DPAD_DOWN)
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertTrue(left.hasFocus())
        assertSame(stats, press(KeyEvent.KEYCODE_DPAD_LEFT))
        assertSame(rail.getChildAt(0), press(KeyEvent.KEYCODE_DPAD_UP))
    }

    @Test fun tabAndShiftTabCycleThroughBothColumnsSkippingDisabledControls() {
        for (entry in listOf(TvInfuseEntry.Down, TvInfuseEntry.Audio, TvInfuseEntry.Subtitles, TvInfuseEntry.Speed)) {
            show(entry)
            val segment = rail.getChildAt(entry.section.ordinal)
            val controls = listOf(left, right).flatMap { it.getChildAt(0).getFocusables(View.FOCUS_FORWARD) }
                .filter { it.isEnabled }
            assertTrue(controls.isNotEmpty())
            assertSame(segment, controls.first().focusSearch(View.FOCUS_UP))
            assertSame(controls.first(), segment.focusSearch(View.FOCUS_FORWARD))
            assertSame(controls.last(), segment.focusSearch(View.FOCUS_BACKWARD))
            for (control in controls) assertSame(control, press(KeyEvent.KEYCODE_TAB))
            assertSame(segment, press(KeyEvent.KEYCODE_TAB))
            for (control in controls.asReversed()) {
                assertSame(control, press(KeyEvent.KEYCODE_TAB, modifiers = KeyEvent.META_SHIFT_ON))
            }
            assertSame(segment, press(KeyEvent.KEYCODE_TAB, modifiers = KeyEvent.META_SHIFT_ON))
        }
    }

    @Test fun streamAddressIsRedactedInThePanelTextAndAccessibilityDescription() {
        val raw = Uri.parse("https://alex:s%40cret@[2001:db8::1]:8443/live/index.m3u8?token=secret#session")
        val expected = "https://[2001:db8::1]:8443/live/index.m3u8"
        show(TvInfuseEntry.Down, TvPlaybackDetails(location = raw), loading = true)
        val path = left.descendants.filterIsInstance<TextView>().single { it.text.toString() == expected }
        assertEquals("${activity.getString(R.string.tv_infuse_media_path)} · $expected", path.contentDescription.toString())
        assertEquals("rtsp://example.org/movie", TvPlaybackDetails(
            location = Uri.parse("rtsp://example.org/movie?token=abc#cue")).path)
    }

    @Test fun audioTracksKeepTheirCheckAndReturnFocusWhenCrossingColumns() {
        panel.bind(player)
        val tracks = arrayOf(track("-1", "Off"), track("1", "Spanish"), track("2", "English"))
        every { playback.audioTracks } returns tracks
        every { playback.audioTrack } returns "2"
        every { playback.audioDelay } returns 50_000L
        show(TvInfuseEntry.Audio)
        val rows = left.descendants.filterIsInstance<CheckedTextView>().toList()
        assertEquals(listOf(activity.getString(R.string.disable_track), "Spanish", "English"), rows.map { it.text.toString() })
        val current = rows.last()
        assertSame(current, rows.single { it.isChecked && it.isSelected })
        assertNull(current.checkMarkTintList)
        assertNotSame(current.checkMarkDrawable.current.javaClass, rows.first().checkMarkDrawable.current.javaClass)
        assertSame(current, press(KeyEvent.KEYCODE_DPAD_DOWN))
        val minus = right.text(R.string.tv_infuse_delay_minus)
        assertSame(minus, press(KeyEvent.KEYCODE_DPAD_RIGHT))
        assertSame(current, press(KeyEvent.KEYCODE_DPAD_LEFT))
        assertSame(rows[1], press(KeyEvent.KEYCODE_DPAD_UP))
        assertSame(minus, press(KeyEvent.KEYCODE_DPAD_RIGHT))
        assertSame(rows[1], press(KeyEvent.KEYCODE_DPAD_LEFT))
        assertSame(rows.first(), press(KeyEvent.KEYCODE_DPAD_UP))
        assertSame(rail.getChildAt(1), press(KeyEvent.KEYCODE_DPAD_UP))
        assertSame(current, press(KeyEvent.KEYCODE_DPAD_DOWN))
        assertSame(minus, press(KeyEvent.KEYCODE_DPAD_RIGHT))
        assertSame(rail.getChildAt(1), press(KeyEvent.KEYCODE_DPAD_UP))
        minus.performClick()
        verify { playback.setAudioDelay(0L) }
        right.text(R.string.equalizer).performClick()
        verify { player.showEqualizer() }
        val calibration = mockk<VideoDelayDelegate>(relaxUnitFun = true)
        every { player.delayDelegate } returns calibration
        right.text(R.string.tv_infuse_sync_calibration).performClick()
        verify { calibration.showAudioDelaySetting() }
        every { playback.audioTrack } returns "-1"
        rows.first().performClick()
        verify { overlay.selectTrack("-1", TrackType.AUDIO) }
        assertTrue(rows.first().isChecked && !current.isChecked)
        assertFalse(minus.isEnabled)
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertSame(right.text(R.string.equalizer), press(KeyEvent.KEYCODE_DPAD_RIGHT))
    }

    @Test fun statsShortcutTogglesInPlaceAndTrackRefreshKeepsFocusInsideInfo() {
        panel.bind(player)
        val state = MutableLiveData(false)
        val playlist = mockk<PlaylistManager> {
            every { videoStatsOn } returns state
            every { toggleStats() } answers { state.value = state.value != true }
        }
        every { playback.playlistManager } returns playlist
        show(TvInfuseEntry.Stats, TvPlaybackDetails(trackDetails = listOf("Video", "Audio")))
        val stats = press(KeyEvent.KEYCODE_DPAD_DOWN) as SwitchCompat
        stats.performClick()
        verify(exactly = 1) { playlist.toggleStats() }
        assertTrue(stats.isChecked && panel.isOpen && stats.hasFocus())
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        panel.refresh(TvPlaybackDetails(trackDetails = listOf("Updated")), loading = false, updateTracks = true)
        assertEquals("Updated", (root.findFocus() as TextView).text.toString())
        assertSame(stats, press(KeyEvent.KEYCODE_DPAD_UP))
        assertSame(rail.getChildAt(0), press(KeyEvent.KEYCODE_DPAD_UP))
    }

    @Test fun lastTrackKeepsItsFocusGutterAndSurvivesReordering() {
        panel.bind(player)
        val tracks = Array(15) { track("$it", "Track $it") }
        every { playback.audioTracks } returns tracks
        every { playback.audioTrack } returns "14"
        every { playback.audioDelay } returns 0L
        show(TvInfuseEntry.Audio)
        val last = press(KeyEvent.KEYCODE_DPAD_DOWN)
        assertEquals("Track 14", (last as CheckedTextView).text.toString())
        val rect = Rect()
        last.getDrawingRect(rect)
        left.offsetDescendantRectToMyCoords(last, rect)
        assertTrue(left.scrollY > 0)
        assertTrue(rect.bottom - left.scrollY <= left.height - left.paddingBottom)
        assertEquals(0, right.scrollY)
        every { playback.audioTracks } returns tracks.reversedArray()
        panel.refresh(TvPlaybackDetails(), loading = false, updateTracks = true)
        assertEquals("Track 14", (root.findFocus() as CheckedTextView).text.toString())
        assertSame(rail.getChildAt(1), press(KeyEvent.KEYCODE_DPAD_UP))
        every { playback.audioTracks } returns emptyArray()
        every { playback.audioTrack } returns "-1"
        panel.refresh(TvPlaybackDetails(), loading = false, updateTracks = true)
        assertTrue(left.text(R.string.tv_hud_no_tracks).isVisible)
        assertSame(right.text(R.string.equalizer), press(KeyEvent.KEYCODE_DPAD_DOWN))
    }

    @Test fun subtitlesHaveOneDelayHeaderThreeToolsAndAnOffRowThatDisablesStepping() {
        panel.bind(player)
        val details = TvPlaybackDetails(embeddedSubtitles = setOf("1"), externalSubtitles = setOf("French.srt"))
        val tracks = arrayOf(track("-1", "Off"), track("1", "English"), track("2", "French.srt"))
        every { playback.spuTracks } returns tracks
        every { playback.spuTrack } returns "2"
        every { playback.spuDelay } returns -50_000L
        show(TvInfuseEntry.Subtitles, details)
        val rows = left.descendants.filterIsInstance<CheckedTextView>().toList()
        assertEquals(listOf(activity.getString(R.string.tv_hud_disable_subtitles),
            activity.getString(R.string.tv_infuse_embedded, "English"), activity.getString(R.string.tv_infuse_external, "French.srt")),
            rows.map { it.text.toString() })
        assertFalse(right.text(R.string.spu_delay).isClickable)
        val buttons = right.descendants.filterIsInstance<TextView>().filter { it.isClickable }.toList()
        assertEquals(listOf(R.string.tv_infuse_delay_minus, R.string.tv_infuse_delay_reset, R.string.tv_infuse_delay_plus,
            R.string.tv_infuse_download, R.string.tv_infuse_local_subs, R.string.tv_hud_subtitle_style).map(activity::getString),
            buttons.map { it.text.toString() })
        assertTrue(buttons.take(3).all { it.isEnabled })
        assertEquals(1, buttons.takeLast(3).map { it.parent }.distinct().size)
        assertTrue(rows.last().isChecked && rows.last().isSelected)
        assertNull(rows.last().checkMarkTintList)
        assertSame(rows.last(), press(KeyEvent.KEYCODE_DPAD_DOWN))
        assertSame(buttons.first(), press(KeyEvent.KEYCODE_DPAD_RIGHT))
        assertSame(buttons[1], press(KeyEvent.KEYCODE_DPAD_RIGHT))
        assertSame(buttons[2], press(KeyEvent.KEYCODE_DPAD_RIGHT))
        buttons.take(3).forEach { it.performClick() }
        verify { playback.setSpuDelay(-100_000L) }
        verify(exactly = 2) { playback.setSpuDelay(0L) }
        every { overlay.downloadSubtitles() } returns Unit
        buttons[3].performClick()
        buttons[4].performClick()
        verify { overlay.downloadSubtitles() }
        verify { overlay.pickSubtitles() }
        every { playback.spuTrack } returns "-1"
        rows.first().performClick()
        verify { overlay.selectTrack("-1", TrackType.SPU) }
        assertTrue(buttons.take(3).none { it.isEnabled || it.isFocusable })
        assertSame(rail.getChildAt(2), root.findFocus())
        assertSame(rows.first(), press(KeyEvent.KEYCODE_DPAD_DOWN))
        assertTrue(rows.first().isChecked && !rows.last().isChecked)
        assertSame(buttons[3], press(KeyEvent.KEYCODE_DPAD_RIGHT))
        assertSame(rail.getChildAt(2), press(KeyEvent.KEYCODE_DPAD_UP))
        every { playback.spuTrack } returns "1"
        panel.refresh(details, loading = true, updateTracks = true)
        assertTrue(buttons.take(3).none { it.isEnabled || it.isFocusable })
        assertSame(buttons[3], press(KeyEvent.KEYCODE_DPAD_DOWN))
    }

    private fun bindVideo() {
        panel.bind(player)
        val media = mockk<MediaPlayer>()
        every { playback.mediaplayer } returns media
        every { media.videoScale } returns ScaleType.SURFACE_4_3
        every { playback.rate } returns 1.25f
        every { playback.hasPlaylist() } returns true
        every { playback.isSeekable } returns true
        val chapters = Array(2) { mockk<MediaPlayer.Chapter>() }
        every { playback.getChapters(-1) } returns chapters
    }

    @Test fun videoPresetsAspectOrderAndSevenActionsKeepTheirShortcutsAndCallbacks() {
        bindVideo()
        show(TvInfuseEntry.Speed)
        val choices = left.descendants.filterIsInstance<TextView>().filter { it.isClickable }.toList()
        val primary = listOf(ScaleType.SURFACE_BEST_FIT, ScaleType.SURFACE_FIT_SCREEN, ScaleType.SURFACE_FILL,
            ScaleType.SURFACE_16_9, ScaleType.SURFACE_4_3, ScaleType.SURFACE_235_1)
        val order = primary + TvAspectRatioOrder.filterNot(primary::contains)
        assertEquals(12, order.size)
        assertEquals(listOf(R.string.playback_speed_this_video, R.string.playback_speed_all_videos).map(activity::getString) +
            TvPlaybackSpeedPresets.map(::tvRateLabel) + order.map { it.aspectRatioLabel(activity) },
            choices.map { it.text.toString() })
        val scope = choices.take(2)
        val speeds = choices.drop(2).take(6)
        val ratios = choices.drop(8)
        assertEquals(listOf(scope[0], speeds[3], ratios[4]), choices.filter { it.isSelected })
        assertTrue(left.text(R.string.warning_stream_speed).isVisible)
        assertSame(speeds[3], press(KeyEvent.KEYCODE_DPAD_DOWN))
        assertSame(speeds[4], press(KeyEvent.KEYCODE_DPAD_RIGHT))
        assertSame(speeds[5], press(KeyEvent.KEYCODE_DPAD_RIGHT))
        val actions = right.descendants.filterIsInstance<TextView>().filter { it.isClickable }.toList()
        val ids = listOf(R.string.chapters, R.string.tv_infuse_video_bookmarks, R.string.tv_infuse_queue,
            R.string.ab_repeat, R.string.tv_infuse_fine_speed, R.string.track_video, R.string.tv_infuse_more)
        assertEquals(ids.map(activity::getString), actions.map { it.text.toString() })
        assertEquals(listOf(2, 2, 2, 1), actions.groupBy { it.parent }.values.map { it.size })
        assertTrue(actions.all { it.isEnabled && it.isFocusable })
        assertSame(actions.first(), press(KeyEvent.KEYCODE_DPAD_RIGHT))
        assertSame(speeds[5], press(KeyEvent.KEYCODE_DPAD_LEFT))
        assertSame(scope[1], press(KeyEvent.KEYCODE_DPAD_UP))
        assertSame(rail.getChildAt(3), press(KeyEvent.KEYCODE_DPAD_UP))
        show(TvInfuseEntry.Aspect)
        assertSame(ratios[4], press(KeyEvent.KEYCODE_DPAD_DOWN))
        assertSame(ratios[10], press(KeyEvent.KEYCODE_DPAD_DOWN))
        assertTrue(left.scrollY > 0)
        ratios[0].performClick()
        verify { player.setTvPanelScale(ScaleType.SURFACE_BEST_FIT) }
        show(TvInfuseEntry.More)
        assertSame(actions[6], press(KeyEvent.KEYCODE_DPAD_DOWN))
        assertSame(actions[4], press(KeyEvent.KEYCODE_DPAD_UP))
        assertSame(actions[2], press(KeyEvent.KEYCODE_DPAD_UP))
        assertSame(actions[0], press(KeyEvent.KEYCODE_DPAD_UP))
        assertSame(rail.getChildAt(3), press(KeyEvent.KEYCODE_DPAD_UP))
        actions.forEach { it.performClick() }
        verify { player.showTvPanelChapters() }
        verify { player.showTvVideoBookmarks() }
        verify { overlay.togglePlaylist() }
        verify { overlay.startTvAbRepeat() }
        verify { player.showTvPanelSpeed() }
        verify { overlay.showTracks(TrackType.VIDEO) }
        verify { player.showAdvancedOptions() }
    }

    @Test fun videoAvailabilitySkipsMissingChaptersQueueAndUnseekableRepeat() {
        bindVideo()
        every { playback.hasPlaylist() } returns false
        every { playback.isSeekable } returns false
        every { playback.getChapters(-1) } returns emptyArray()
        show(TvInfuseEntry.Speed)
        val actions = right.descendants.filterIsInstance<TextView>().filter { it.isClickable }.toList()
        assertEquals(listOf(false, true, false, false, true, true, true), actions.map { it.isEnabled })
        for (button in actions.filterNot { it.isEnabled }) {
            assertFalse(button.isFocusable)
            assertEquals(0xFF5E6B80.toInt(), button.currentTextColor)
            button.performClick()
        }
        verify(exactly = 0) { player.showTvPanelChapters() }
        verify(exactly = 0) { overlay.togglePlaylist() }
        verify(exactly = 0) { overlay.startTvAbRepeat() }
        val lastPreset = left.descendants.filterIsInstance<TextView>().single { it.text == tvRateLabel(2f) }
        assertTrue(lastPreset.requestFocus())
        assertSame(actions[1], press(KeyEvent.KEYCODE_DPAD_RIGHT))
        assertSame(actions[5], press(KeyEvent.KEYCODE_DPAD_DOWN))
        assertSame(actions[1], press(KeyEvent.KEYCODE_DPAD_UP))
        assertSame(lastPreset, press(KeyEvent.KEYCODE_DPAD_LEFT))
        every { playback.hasPlaylist() } returns true
        every { playback.isSeekable } returns true
        every { playback.rate } returns 1f
        panel.refresh(TvPlaybackDetails(), loading = true, updateTracks = true)
        assertEquals(listOf(false, true, true, false, true, true, true), actions.map { it.isEnabled })
        assertFalse(left.text(R.string.warning_stream_speed).isVisible)
    }
}
