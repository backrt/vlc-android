package org.videolan.vlc.gui.video

import android.view.KeyEvent
import org.videolan.vlc.gui.applyTvDialogChrome
import org.videolan.vlc.gui.tvUiContext
import android.content.ActivityNotFoundException
import android.content.DialogInterface
import android.content.Intent
import android.view.FocusFinder
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckedTextView
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.constraintlayout.widget.ConstraintSet
import androidx.core.view.isVisible
import androidx.core.view.doOnNextLayout
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.Observer
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import org.videolan.libvlc.interfaces.IMedia
import org.videolan.medialibrary.Tools
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.resources.TV_PREFERENCE_ACTIVITY
import org.videolan.vlc.PlaybackService
import org.videolan.vlc.R
import org.videolan.vlc.getAllTracks
import org.videolan.vlc.gui.dialogs.PlaybackSpeedDialog
import org.videolan.vlc.gui.dialogs.VideoTracksDialog.TrackType
import org.videolan.vlc.gui.helpers.UiTools
import org.videolan.vlc.gui.preferences.EXTRA_PREF_END_POINT
import org.videolan.vlc.gui.view.TvEdgeBump
import org.videolan.vlc.gui.view.TvEdgeDirection
import org.videolan.vlc.gui.view.TvEdgeKeys
import org.videolan.vlc.gui.view.TvFocusFrameLayout
import org.videolan.vlc.media.Progress
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal class TvPlayerHudDelegate(
    private val player: VideoPlayerActivity,
    private val root: ConstraintLayout
) {
    private val seekBar = root.findViewById<TvPlayerSeekBar>(R.id.tv_hud_seek)
    private val play = root.findViewById<ImageButton>(R.id.tv_hud_play)
    private val rewind = root.findViewById<ImageButton>(R.id.tv_hud_rewind)
    private val forward = root.findViewById<ImageButton>(R.id.tv_hud_forward)
    private val audio = root.findViewById<TextView>(R.id.tv_hud_audio)
    private val subtitles = root.findViewById<TextView>(R.id.tv_hud_subtitles)
    private val speed = root.findViewById<TextView>(R.id.tv_hud_speed)
    private val queue = root.findViewById<View>(R.id.tv_hud_queue)
    private val title = root.findViewById<TextView>(R.id.tv_hud_title)
    private val specs = root.findViewById<TextView>(R.id.tv_hud_specs)
    private val clockGroup = root.findViewById<LinearLayout>(R.id.tv_hud_clock_group)
    private val clock = root.findViewById<TextClock>(R.id.tv_hud_clock)
    private val endTime = root.findViewById<TextView>(R.id.tv_hud_end_time)
    private val elapsed = root.findViewById<TextView>(R.id.tv_hud_elapsed)
    private val remaining = root.findViewById<TextView>(R.id.tv_hud_remaining)
    private val bottom = root.findViewById<ViewGroup>(R.id.tv_hud_bottom)
    private val panel = root.findViewById<TvFocusFrameLayout>(R.id.tv_hud_panel)
    private val audioTab = panel.findViewById<TextView>(R.id.tv_hud_audio_tab)
    private val subtitleTab = panel.findViewById<TextView>(R.id.tv_hud_subtitle_tab)
    private val tracks = panel.findViewById<RecyclerView>(R.id.tv_hud_tracks)
    private val emptyTracks = panel.findViewById<TextView>(R.id.tv_hud_tracks_empty)
    private val actions = panel.findViewById<View>(R.id.tv_hud_subtitle_actions)
    private val sync = panel.findViewById<TextView>(R.id.tv_hud_sync)
    private val syncControls = panel.findViewById<View>(R.id.tv_hud_sync_controls)
    private val adapter = TracksAdapter(::selectTrack)
    private val trackLayout = LinearLayoutManager(root.context)
    private val trackMemory = mutableMapOf<TrackType, TrackPosition>()
    private var restoreTracks = false
    private var enterTracks = false
    private var tabPending: TrackType? = null
    private val switchTab = Runnable {
        val target = tabPending
        tabPending = null
        if (isPanelVisible && target != null && tabButton(target).hasFocus()) changeTab(target)
    }
    private val edgeKeys = TvEdgeKeys()
    private val auxiliary = listOf(R.id.tv_hud_aspect, R.id.tv_hud_queue, R.id.tv_hud_options)
        .map { root.findViewById<View>(it) }
    private val controls = listOf(rewind, play, forward, audio, subtitles, speed) + auxiliary
    private val subtitleStyle = panel.findViewById<View>(R.id.tv_hud_subtitle_style)
    private val endFormatter = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val progressObserver = Observer<Progress> { refresh() }
    private val refreshTracks = Runnable { refresh(includeTracks = true) }
    private val restartTimeout = View.OnFocusChangeListener { view, focused ->
        val label = when (view) {
            rewind -> R.id.tv_hud_rewind_label
            forward -> R.id.tv_hud_forward_label
            else -> View.NO_ID
        }
        if (label != View.NO_ID) root.findViewById<TextView>(label).setTextColor(
            root.context.getColor(if (focused) R.color.tv_player_ink else R.color.tv_player_text),
        )
        if (focused && isVisible && !isPanelVisible)
            player.overlayDelegate.scheduleTvHudTimeout()
    }

    private var observedService: PlaybackService? = null
    private var mediaKey: MediaKey? = null
    private var generation = 0
    private var opening = false
    private var specsDirty = true
    private var chapterTitle = Int.MIN_VALUE
    private var tab = TrackType.SPU
    private var panelTrigger: View? = null
    private var returnFocusId = View.NO_ID
    private var styleDialog: AlertDialog? = null

    val isVisible get() = root.isVisible
    val isPanelVisible get() = isVisible && panel.isVisible

    init {
        clockGroup.removeView(clock)
        tracks.layoutManager = trackLayout
        tracks.isSaveEnabled = false
        tracks.adapter = adapter
        tracks.itemAnimator = null
        panel.onFocusSearchListener = object : TvFocusFrameLayout.OnFocusSearchListener {
            override fun onFocusSearch(focused: View, direction: Int): View =
                FocusFinder.getInstance().findNextFocus(panel, focused, direction) ?: focused
        }

        seekBar.onSeekBy = ::seekBy
        play.setOnClickListener { player.doPlayPause() }
        seekBar.setOnClickListener { player.doPlayPause() }
        rewind.setOnClickListener { seekBy(-10_000L) }
        forward.setOnClickListener { seekBy(10_000L) }
        audio.setOnClickListener { player.overlayDelegate.openTvTracks(TrackType.AUDIO, audio) }
        subtitles.setOnClickListener { player.overlayDelegate.openTvTracks(TrackType.SPU, subtitles) }
        subtitles.setOnLongClickListener {
            player.overlayDelegate.showTracks()
            player.overlayDelegate.hideOverlay(true)
            true
        }
        installTrackTab(audioTab, TrackType.AUDIO)
        installTrackTab(subtitleTab, TrackType.SPU)
        speed.setOnClickListener { showSpeed() }
        root.findViewById<View>(R.id.tv_hud_aspect).setOnClickListener {
            returnFocusId = it.id
            player.displayResize()
        }
        queue.setOnClickListener {
            returnFocusId = it.id
            player.overlayDelegate.togglePlaylist()
        }
        root.findViewById<View>(R.id.tv_hud_options).setOnClickListener {
            returnFocusId = it.id
            player.showAdvancedOptions()
        }
        sync.setOnClickListener {
            syncControls.isVisible = !syncControls.isVisible
            if (syncControls.isVisible) panel.findViewById<View>(R.id.tv_hud_sync_minus).requestFocus()
        }
        panel.findViewById<View>(R.id.tv_hud_sync_minus).setOnClickListener { adjustSubtitleDelay(-100_000L) }
        panel.findViewById<View>(R.id.tv_hud_sync_reset).setOnClickListener { adjustSubtitleDelay(null) }
        panel.findViewById<View>(R.id.tv_hud_sync_plus).setOnClickListener { adjustSubtitleDelay(100_000L) }
        subtitleStyle.setOnClickListener { showSubtitleStyle() }

        for (id in intArrayOf(R.id.tv_hud_seek, R.id.tv_hud_play, R.id.tv_hud_rewind, R.id.tv_hud_forward,
            R.id.tv_hud_audio, R.id.tv_hud_subtitles, R.id.tv_hud_speed, R.id.tv_hud_aspect,
            R.id.tv_hud_queue, R.id.tv_hud_options))
            root.findViewById<View>(id).onFocusChangeListener = restartTimeout
    }

    fun returnToOptions() {
        returnFocusId = R.id.tv_hud_options
    }

    fun show(service: PlaybackService) {
        val wasVisible = isVisible
        if (!wasVisible) {
            root.isVisible = true
            clockGroup.addView(clock, 0)
            specsDirty = true
            chapterTitle = Int.MIN_VALUE
        }
        if (observedService !== service) {
            stopObserving()
            observedService = service
            service.playlistManager.player.progress.observe(player, progressObserver)
        }
        refresh()
        if (!wasVisible) {
            val preferred = root.findViewById<View>(returnFocusId)
            val focused = preferred?.let { if (it.isInTouchMode) it.requestFocusFromTouch() else it.requestFocus() }
            if (focused != true) focusControls()
            returnFocusId = View.NO_ID
        }
    }

    fun hide() {
        edgeKeys.reset()
        root.findFocus()?.let { TvEdgeBump.clear(controlVisual(it)) }
        stopObserving()
        root.removeCallbacks(refreshTracks)
        cancelTabSwitch()
        seekBar.clearPreview()
        root.isVisible = false
        if (clock.parent != null) clockGroup.removeView(clock)
        styleDialog?.dismiss()
        closePanel(restoreFocus = false)
        invalidateMedia()
    }

    private fun stopObserving() {
        observedService?.playlistManager?.player?.progress?.removeObserver(progressObserver)
        observedService = null
    }

    fun openPanel(trackType: TrackType, trigger: View?) {
        if (!isVisible) return
        if (!isPanelVisible) {
            panelTrigger = trigger ?: root.findFocus()?.takeIf { it !== root }
            setPanelVisible(true)
        } else if (trigger != null) {
            panelTrigger = trigger
        }
        restoreTracks = true
        changeTab(trackType)
        tabButton(tab).requestFocus()
    }

    fun closePanel(restoreFocus: Boolean = true): Boolean {
        if (!panel.isVisible) return false
        rememberTracks()
        cancelTabSwitch()
        enterTracks = false
        restoreTracks = false
        if (restoreFocus) {
            bottom.descendantFocusability = ViewGroup.FOCUS_BEFORE_DESCENDANTS
            (panelTrigger ?: play).requestFocus()
        }
        setPanelVisible(false)
        syncControls.isVisible = false
        adapter.submitList(emptyList())
        if (restoreFocus && panelTrigger?.requestFocus() != true) focusControls()
        panelTrigger = null
        if (restoreFocus) refresh()
        return true
    }

    fun focusControls() {
        if (!isPanelVisible && !play.requestFocus()) audio.requestFocus()
    }

    fun interceptDpad(event: KeyEvent): Boolean = edgeKeys.intercept(event) { direction ->
        val focused = root.findFocus()?.takeIf { isVisible } ?: return@intercept false
        when {
            isPanelVisible && panel.hasFocus() -> handlePanelDpad(focused, direction, event.repeatCount == 0)
            focused in controls -> {
                val next = when (direction) {
                    TvEdgeDirection.Left, TvEdgeDirection.Right -> {
                        val rtl = bottom.layoutDirection == View.LAYOUT_DIRECTION_RTL
                        val forward = (direction == TvEdgeDirection.Right) != rtl
                        val index = controls.indexOf(focused)
                        val candidates = if (forward) index + 1..controls.lastIndex else index - 1 downTo 0
                        candidates.firstOrNull { canFocusControl(controls[it]) }?.let(controls::get)
                    }
                    TvEdgeDirection.Up -> seekBar.takeIf(::canFocusControl)
                    TvEdgeDirection.Down -> null
                }
                if (next?.requestFocus() != true) TvEdgeBump.play(controlVisual(focused), direction)
                true
            }
            focused === seekBar && !direction.horizontal -> {
                val next = if (direction == TvEdgeDirection.Down) {
                    play.takeIf(::canFocusControl) ?: controls.firstOrNull(::canFocusControl)
                } else null
                if (next?.requestFocus() != true) TvEdgeBump.play(seekBar, direction)
                true
            }
            else -> false
        }
    }

    private fun canFocusControl(view: View) = view.isShown && view.isEnabled && view.isFocusable

    private fun controlVisual(view: View): View =
        if (view === rewind || view === forward) view.parent as View else view

    private fun enterSubtitleActions(): Boolean =
        canFocusControl(sync) && sync.requestFocus() || canFocusControl(subtitleStyle) && subtitleStyle.requestFocus()

    private fun handlePanelDpad(focused: View, direction: TvEdgeDirection, firstPress: Boolean): Boolean {
        if (focused === audioTab || focused === subtitleTab) {
            if (direction == TvEdgeDirection.Down) {
                val type = if (focused === audioTab) TrackType.AUDIO else TrackType.SPU
                if (firstPress) {
                    cancelTabSwitch()
                    enterTracks = true
                    changeTab(type)
                } else if (tab == type && tracks.isVisible && adapter.itemCount == 0 &&
                    !opening && !enterSubtitleActions()
                ) TvEdgeBump.play(focused, direction)
                return true
            }
            val edge = direction == TvEdgeDirection.Up ||
                (direction == TvEdgeDirection.Left && focused === audioTab) ||
                (direction == TvEdgeDirection.Right && focused === subtitleTab)
            if (edge) TvEdgeBump.play(focused, direction)
            return edge
        }

        val position = tracks.findContainingViewHolder(focused)?.bindingAdapterPosition
        if (position != null && position != RecyclerView.NO_POSITION) {
            when {
                direction == TvEdgeDirection.Up && position == 0 -> {
                    if (!tabButton(tab).requestFocus()) TvEdgeBump.play(focused, direction)
                }
                direction == TvEdgeDirection.Down && position == adapter.itemCount - 1 -> {
                    if (!enterSubtitleActions()) TvEdgeBump.play(focused, direction)
                }
                direction.horizontal -> TvEdgeBump.play(focused, direction)
                else -> return false
            }
            return true
        }

        val androidDirection = when (direction) {
            TvEdgeDirection.Left -> View.FOCUS_LEFT
            TvEdgeDirection.Right -> View.FOCUS_RIGHT
            TvEdgeDirection.Up -> View.FOCUS_UP
            TvEdgeDirection.Down -> View.FOCUS_DOWN
        }
        val next = FocusFinder.getInstance().findNextFocus(panel, focused, androidDirection)
        if (next != null && next !== focused) return false
        TvEdgeBump.play(focused, direction)
        return true
    }

    private fun setPanelVisible(show: Boolean) {
        panel.isVisible = show
        auxiliary.forEach { it.isVisible = !show }
        bottom.descendantFocusability = if (show) ViewGroup.FOCUS_BLOCK_DESCENDANTS else ViewGroup.FOCUS_BEFORE_DESCENDANTS
        bottom.importantForAccessibility = if (show) View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        else View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        bottom.layoutParams = (bottom.layoutParams as ConstraintLayout.LayoutParams).apply {
            endToStart = if (show) R.id.tv_hud_panel_start else ConstraintSet.UNSET
            endToEnd = if (show) ConstraintSet.UNSET else ConstraintSet.PARENT_ID
            marginEnd = if (show) (8 * root.resources.displayMetrics.density).toInt()
            else root.resources.getDimensionPixelSize(R.dimen.tv_overscan_horizontal_progressbar)
        }
        audio.isActivated = show && tab == TrackType.AUDIO
        subtitles.isActivated = show && tab == TrackType.SPU
    }

    fun playbackOpening() {
        opening = true
        mediaKey = null
        trackMemory.clear()
        restoreTracks = isPanelVisible
        enterTracks = false
        invalidateMedia()
        refresh()
    }

    fun playbackReady() {
        opening = false
        specsDirty = true
        chapterTitle = Int.MIN_VALUE
        scheduleRefresh()
    }

    fun tracksChanged(video: Boolean) {
        if (video) specsDirty = true
        if (video || isPanelVisible) scheduleRefresh()
    }

    fun metadataChanged() {
        specsDirty = true
        chapterTitle = Int.MIN_VALUE
        scheduleRefresh()
    }

    private fun scheduleRefresh() {
        if (!isVisible) return
        root.removeCallbacks(refreshTracks)
        root.post(refreshTracks)
    }

    private fun invalidateMedia() {
        generation++
        specsDirty = true
        chapterTitle = Int.MIN_VALUE
        seekBar.setChapters(emptyList())
        seekBar.clearPreview()
        specs.isVisible = false
        endTime.isVisible = false
        tracks.visibility = View.INVISIBLE
        adapter.submitList(emptyList())
    }

    fun refresh(includeTracks: Boolean = false) {
        if (!isVisible || !player.overlayDelegate.canUseTvHud()) return
        val service = observedService ?: return
        val media = service.currentMediaWrapper
        val nextKey = MediaKey(service.currentMediaPosition, media?.location)
        val mediaChanged = mediaKey != nextKey
        if (mediaChanged) {
            trackMemory.clear()
            restoreTracks = isPanelVisible
            mediaKey = nextKey
            invalidateMedia()
        }

        val length = if (opening) 0L else service.length
        val time = if (opening) 0L else service.getTime().coerceAtLeast(0L)
        val canSeek = service.isSeekable && length > 0L
        // The playback API has no distinct DVR/live flag. Suppress VOD-only labels for stream items.
        val canPreview = canSeek && media?.type != MediaWrapper.TYPE_STREAM
        val playing = service.isPlaying
        seekBar.update(time, length, canSeek, canPreview)
        if (!opening && (chapterTitle != service.titleIdx) && length > 0) {
            chapterTitle = service.titleIdx
            seekBar.setChapters(service.getChapters(-1)?.map { it.timeOffset }.orEmpty())
        }

        elapsed.setTextIfChanged(Tools.millisToString(time))
        remaining.isVisible = length > 0
        if (length > 0) remaining.setTextIfChanged("−" + Tools.millisToString((length - time).coerceAtLeast(0L)))
        rewind.isEnabled = canSeek
        forward.isEnabled = canSeek
        val seekButtonAlpha = if (canSeek) 1f else .4f
        (rewind.parent as View).alpha = seekButtonAlpha
        (forward.parent as View).alpha = seekButtonAlpha
        val playDescription = player.getText(if (playing) R.string.pause else R.string.play)
        if (play.contentDescription != playDescription) {
            play.setImageResource(if (playing) R.drawable.ic_pause_player else R.drawable.ic_play_player)
            play.contentDescription = playDescription
        }
        play.isEnabled = service.isPausable
        play.alpha = if (play.isEnabled) 1f else .4f
        queue.isVisible = service.hasPlaylist()
        title.setTextIfChanged(media?.title)
        if (!isPanelVisible) subtitles.isActivated = !opening && service.spuTrack != "-1"

        val rate = service.rate
        val speedLabel = if (rate * 10f % 1f < .001f) "%.1f×" else "%.2f×"
        val newSpeedText = String.format(Locale.getDefault(), speedLabel, rate)
        if (speed.text != newSpeedText) {
            speed.text = newSpeedText
            speed.contentDescription = "${player.getString(R.string.playback_speed)}, $newSpeedText"
        }
        endTime.isVisible = playing && canPreview && time < length && rate.isFinite() && rate > 0f
        if (endTime.isVisible) {
            val finishAt = System.currentTimeMillis() + ((length - time).toDouble() / rate).toLong()
            val label = player.getString(R.string.tv_hud_end_time, endFormatter.format(Date(finishAt)))
            endTime.setTextIfChanged(label)
        }
        if (specsDirty && !opening && media != null) {
            specsDirty = false
            refreshSpecs(service)
        }
        if ((includeTracks || mediaChanged) && isPanelVisible) renderTracks()
    }

    private fun TextView.setTextIfChanged(value: CharSequence?) {
        val label = value ?: ""
        if (text != label) text = label
    }

    private fun refreshSpecs(service: PlaybackService) {
        val video = service.currentVideoTrack
        val width = video?.getWidth() ?: 0
        val height = video?.getHeight() ?: 0
        val fields = mutableListOf<String>()
        if (width > 0 && height > 0) fields.add("${width}×$height")
        val media = service.mediaplayer.media
        if (media != null) try {
            val videoTracks = media.getAllTracks().filterIsInstance<IMedia.VideoTrack>()
            val selected = videoTracks.firstOrNull { it.id.toString() == video?.getId() }
                ?: videoTracks.singleOrNull()?.takeIf {
                    video != null && it.width == width && it.height == height
                }
            selected?.codec?.trim()?.uppercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }?.let { codec ->
                fields.add(when (codec) {
                    "HVC1", "HEV1" -> "HEVC"
                    "AVC1", "H264" -> "H.264"
                    "AV01" -> "AV1"
                    "VP09" -> "VP9"
                    else -> codec
                })
            }
            selected?.bitrate?.takeIf { it > 0 }?.let {
                fields.add(player.getString(R.string.tv_hud_bitrate, it / 1_000_000.0))
            }
        } finally {
            media.release()
        }
        specs.text = fields.joinToString(" · ")
        specs.isVisible = fields.isNotEmpty()
    }

    private fun seekBy(delta: Long) {
        val target = player.seekTvBy(delta) ?: return
        seekBar.showPreview(target)
        player.overlayDelegate.scheduleTvHudTimeout()
    }

    private fun tabButton(type: TrackType) = if (type == TrackType.AUDIO) audioTab else subtitleTab

    private fun cancelTabSwitch() {
        root.removeCallbacks(switchTab)
        tabPending = null
    }

    private fun installTrackTab(button: TextView, type: TrackType) {
        button.setOnFocusChangeListener { _, focused ->
            alignTrackTabLabel(button)
            if (focused) {
                cancelTabSwitch()
                if (type != tab) {
                    tabPending = type
                    root.postDelayed(switchTab, 90L)
                }
            } else if (tabPending == type) cancelTabSwitch()
        }
        button.setOnClickListener {
            cancelTabSwitch()
            changeTab(type)
        }
    }

    private fun alignTrackTabLabel(button: TextView) {
        val padding = button.resources.getDimensionPixelSize(R.dimen.tv_player_tab_label_padding)
        val lift = if (button.isSelected && !button.isFocused) {
            button.resources.getDimensionPixelSize(R.dimen.tv_player_tab_label_lift)
        } else 0
        val top = padding - lift
        val bottom = padding + lift
        if (button.paddingTop != top || button.paddingBottom != bottom) {
            button.setPaddingRelative(button.paddingStart, top, button.paddingEnd, bottom)
        }
    }

    private fun rememberTracks() {
        if (!tracks.isVisible || tracks.hasPendingAdapterUpdates()) return
        val visible = trackLayout.findFirstVisibleItemPosition()
        val row = adapter.currentList.getOrNull(visible)?.takeIf { it.tab == tab && it.generation == generation } ?: return
        val view = trackLayout.findViewByPosition(visible) ?: return
        val selected = adapter.currentList.firstOrNull { it.checked }?.id
        val position = tracks.findFocus()?.let(tracks::findContainingViewHolder)?.bindingAdapterPosition
        val focused = position?.let(adapter.currentList::getOrNull)?.id
        trackMemory[tab] = TrackPosition(selected, row.id, view.top - tracks.paddingTop,
            focused ?: trackMemory[tab]?.takeIf { it.selected == selected }?.focused)
    }

    private fun changeTab(trackType: TrackType) {
        if (tab != trackType) {
            rememberTracks()
            tab = trackType
            syncControls.isVisible = false
            tracks.visibility = View.INVISIBLE
            restoreTracks = true
        }
        audioTab.isSelected = tab == TrackType.AUDIO
        subtitleTab.isSelected = tab == TrackType.SPU
        alignTrackTabLabel(audioTab)
        alignTrackTabLabel(subtitleTab)
        audio.isActivated = audioTab.isSelected
        subtitles.isActivated = subtitleTab.isSelected
        actions.isVisible = subtitleTab.isSelected
        renderTracks()
    }

    private fun renderTracks() {
        val service = observedService ?: return
        val entries = if (opening) emptyList() else {
            val all = if (tab == TrackType.AUDIO) service.audioTracks else service.spuTracks
            val selected = if (tab == TrackType.AUDIO) service.audioTrack else service.spuTrack
            buildList {
                if (tab == TrackType.SPU) add(TrackRow(generation, tab, "-1",
                    player.getString(R.string.tv_hud_disable_subtitles), selected == "-1"))
                for (track in all.orEmpty()) {
                    val id = track.getId()
                    if (id != "-1") add(TrackRow(generation, tab, id, track.getName(), id == selected))
                }
            }
        }
        emptyTracks.isVisible = !opening && entries.isEmpty() && tab == TrackType.AUDIO
        sync.isEnabled = !opening && service.spuTrack != "-1"
        if (!sync.isEnabled) syncControls.isVisible = false
        sync.text = player.getString(R.string.tv_hud_sync, if (opening) 0.0 else service.spuDelay / 1_000_000.0)

        val requestedTab = tab
        val requestedGeneration = generation
        adapter.submitList(entries) {
            if (!isPanelVisible || opening || requestedTab != tab || requestedGeneration != generation) return@submitList
            tracks.visibility = View.VISIBLE
            val selected = entries.indexOfFirst { it.checked }
            val saved = trackMemory[tab]?.takeIf { it.selected == entries.getOrNull(selected)?.id }
            if (restoreTracks) {
                restoreTracks = false
                val anchor = saved?.let { memory -> entries.indexOfFirst { it.id == memory.anchor } } ?: -1
                val target = if (anchor >= 0) anchor else selected.coerceAtLeast(0)
                if (entries.isNotEmpty()) trackLayout.scrollToPositionWithOffset(target, if (anchor >= 0) saved?.offset ?: 0 else 0)
            }
            if (enterTracks) {
                enterTracks = false
                val savedRow = saved?.let { memory -> entries.indexOfFirst { it.id == memory.focused } } ?: -1
                val target = if (savedRow >= 0) savedRow else selected.coerceAtLeast(0)
                if (entries.isEmpty()) {
                    val button = tabButton(tab)
                    if (button.isFocused && !enterSubtitleActions()) TvEdgeBump.play(button, TvEdgeDirection.Down)
                } else if (target in entries.indices) {
                    val owner = root.findFocus()
                    val child = trackLayout.findViewByPosition(target)
                    if (child?.isLaidOut == true && !tracks.isLayoutRequested && child.requestFocus()) return@submitList
                    trackLayout.scrollToPositionWithOffset(target, 0)
                    tracks.doOnNextLayout {
                        if (isPanelVisible && requestedTab == tab && requestedGeneration == generation && root.findFocus() === owner) {
                            trackLayout.findViewByPosition(target)?.requestFocus()
                        }
                    }
                }
            }
        }
    }

    private fun selectTrack(row: TrackRow) {
        val service = observedService ?: return
        if (!isPanelVisible || opening || row.generation != generation || row.tab != tab ||
            mediaKey != MediaKey(service.currentMediaPosition, service.currentMediaLocation)) return
        player.overlayDelegate.selectTrack(row.id, row.tab)
        renderTracks()
    }

    private fun adjustSubtitleDelay(delta: Long?) {
        val service = observedService ?: return
        if (!isPanelVisible || opening || service.spuTrack == "-1" ||
            mediaKey != MediaKey(service.currentMediaPosition, service.currentMediaLocation)) return
        service.setSpuDelay(delta?.let { service.spuDelay + it } ?: 0L)
        renderTracks()
    }

    private fun showSpeed() {
        if (player.supportFragmentManager.isStateSaved) return
        returnFocusId = speed.id
        player.overlayDelegate.hideOverlay(true)
        PlaybackSpeedDialog.newInstance().apply {
            onDismissListener = DialogInterface.OnDismissListener {
                if (player.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
                    player.overlayDelegate.showOverlay()
            }
        }.show(player.supportFragmentManager, "playback_speed")
    }

    private fun showSubtitleStyle() {
        val intent = Intent(Intent.ACTION_VIEW).setClassName(player, TV_PREFERENCE_ACTIVITY)
            .putExtra(EXTRA_PREF_END_POINT, R.xml.preferences_subtitles)
        if (styleDialog?.isShowing == true) return
        val origin = root.findFocus()
        styleDialog = AlertDialog.Builder(player.tvUiContext())
            .setTitle(R.string.tv_hud_subtitle_style)
            .setMessage(R.string.tv_hud_subtitle_style_message)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.tv_hud_open_settings) { _, _ ->
                try {
                    player.startActivity(intent)
                } catch (_: ActivityNotFoundException) {
                    UiTools.snacker(player, R.string.tv_hud_settings_unavailable)
                }
            }
            .show().also { dialog ->
                dialog.applyTvDialogChrome(player)
                dialog.getButton(DialogInterface.BUTTON_NEGATIVE).requestFocus()
                dialog.setOnDismissListener {
                    styleDialog = null
                    if (isPanelVisible) origin?.requestFocus()
                }
            }
    }

    private data class TrackPosition(val selected: String?, val anchor: String, val offset: Int, val focused: String?)

    private data class MediaKey(val index: Int, val location: String?)

    private data class TrackRow(val generation: Int, val tab: TrackType, val id: String, val label: String, val checked: Boolean)

    private class TracksAdapter(private val onSelect: (TrackRow) -> Unit) :
        ListAdapter<TrackRow, TracksAdapter.Holder>(object : DiffUtil.ItemCallback<TrackRow>() {
            override fun areItemsTheSame(oldItem: TrackRow, newItem: TrackRow) =
                oldItem.generation == newItem.generation && oldItem.tab == newItem.tab && oldItem.id == newItem.id

            override fun areContentsTheSame(oldItem: TrackRow, newItem: TrackRow) = oldItem == newItem
        }) {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val row = LayoutInflater.from(parent.context).inflate(R.layout.player_tv_track_row, parent, false) as CheckedTextView
            return Holder(row).also { holder ->
                row.setOnClickListener {
                    val position = holder.bindingAdapterPosition
                    if (position != RecyclerView.NO_POSITION) onSelect(getItem(position))
                }
            }
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val item = getItem(position)
            holder.row.text = item.label
            holder.row.isChecked = item.checked
            holder.row.isActivated = item.checked
        }

        override fun onViewRecycled(holder: Holder) {
            TvEdgeBump.clear(holder.row)
        }

        class Holder(val row: CheckedTextView) : RecyclerView.ViewHolder(row)
    }
}
