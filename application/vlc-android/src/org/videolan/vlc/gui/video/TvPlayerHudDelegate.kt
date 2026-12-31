package org.videolan.vlc.gui.video

import android.graphics.Color
import android.net.Uri
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.lifecycle.Observer
import org.videolan.libvlc.interfaces.IMedia
import org.videolan.medialibrary.Tools
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.vlc.PlaybackService
import org.videolan.vlc.R
import org.videolan.vlc.gui.tv.glass.TvDialogBlurHelper
import org.videolan.vlc.getAllTracks
import org.videolan.vlc.gui.tv.infuse.InfuseCodecBadgeRow
import org.videolan.vlc.gui.tv.infuse.InfuseSurfaceDrawables
import org.videolan.vlc.gui.tv.infuse.TvFocusRingController
import org.videolan.vlc.gui.tv.infuse.styleInfuseControl
import org.videolan.vlc.gui.view.TvEdgeBump
import org.videolan.vlc.gui.view.TvEdgeDirection
import org.videolan.vlc.gui.view.TvEdgeKeys
import org.videolan.vlc.gui.view.drawerPx
import org.videolan.vlc.gui.view.requestDrawerFocus
import org.videolan.vlc.media.Progress
import org.videolan.vlc.util.LocaleUtil
import java.text.SimpleDateFormat
import java.util.Date
import org.videolan.resources.AppContextProvider
import org.videolan.vlc.gui.tvUiInflater

internal const val TvHudControlInk = 0xD1FFFFFF.toInt()

internal class TvPlayerHudDelegate(
    private val player: VideoPlayerActivity,
    private val root: ConstraintLayout,
) {
    private val context = root.context
    private val seekBar = root.findViewById<TvPlayerSeekBar>(R.id.tv_hud_seek)
    private val play = root.findViewById<ImageButton>(R.id.tv_hud_play)
    private val rewind = root.findViewById<ImageButton>(R.id.tv_hud_rewind)
    private val forward = root.findViewById<ImageButton>(R.id.tv_hud_forward)
    private val speed = root.findViewById<TextView>(R.id.tv_hud_speed)
    private val title = root.findViewById<TextView>(R.id.tv_hud_title)
    private val specs = root.findViewById<TextView>(R.id.tv_hud_specs)
    private val badges = InfuseCodecBadgeRow(context)
    private val pauseDimVeil = root.findViewById<View>(R.id.tv_hud_pause_dim_veil)
    private val centerPlayEmblem = root.findViewById<View>(R.id.tv_hud_center_play_emblem)
    private val pausedBadge = root.findViewById<TextView>(R.id.tv_hud_paused_badge)
    private val endTime = root.findViewById<TextView>(R.id.tv_hud_end_time)
    private val elapsed = root.findViewById<TextView>(R.id.tv_hud_elapsed)
    private val remaining = root.findViewById<TextView>(R.id.tv_hud_remaining)
    private val hint = root.findViewById<TextView>(R.id.tv_hud_panel_hint)
    private val panel = root.findViewById<TvPlayerInfusePanel>(R.id.tv_infuse_panel)
    private val panelBackdrop = TvDialogBlurHelper.attach(player, root, video = true).apply { isVisible = false }
    private val chrome = intArrayOf(R.id.tv_hud_top_scrim, R.id.tv_hud_bottom_scrim, R.id.tv_hud_header, R.id.tv_hud_bottom)
        .map { root.findViewById<View>(it) }
    private val shortcuts = intArrayOf(R.id.tv_hud_audio, R.id.tv_hud_subtitles, R.id.tv_hud_speed,
        R.id.tv_hud_aspect, R.id.tv_hud_stats, R.id.tv_hud_options).map { root.findViewById<View>(it) }
    private val controls = listOf(rewind, play, forward) + shortcuts
    private val hudFocus = TvHudFocus(player.window, play, root.findViewById(R.id.tv_hud_bottom),
        canFocus = player.overlayDelegate::canFocusTvControls)
    private val edgeKeys = TvEdgeKeys()
    private val endFormatter = SimpleDateFormat("HH:mm", AppContextProvider.effectiveLocale)
    private val progressObserver = Observer<Progress> { refresh() }
    private val refreshTracks = Runnable { refresh(includeTracks = true) }
    private val fadeHint = Runnable { hint.animate().alpha(0f).setDuration(350L).start() }

    private var observedService: PlaybackService? = null
    private var mediaKey: MediaKey? = null
    private var opening = false
    private var detailsDirty = true
    private var details = TvPlaybackDetails()
    private var chapterTitle = Int.MIN_VALUE
    private var panelTrigger: View? = null
    private var showedHint = false

    val isVisible get() = root.isVisible
    val isPanelVisible get() = isVisible && panel.isOpen

    init {
        panel.bind(player)
        root.findViewById<LinearLayout>(R.id.tv_hud_metadata).addView(badges, 0,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { marginEnd = context.drawerPx(8) })
        hint.background = InfuseSurfaceDrawables(context).playbackPanel()
        seekBar.onSeekBy = ::seekBy
        seekBar.setOnClickListener { player.doPlayPause() }
        play.setOnClickListener { player.doPlayPause() }
        rewind.setOnClickListener { seekBy(-10_000L) }
        forward.setOnClickListener { seekBy(10_000L) }

        val restartTimeout = View.OnFocusChangeListener { _, focused ->
            if (focused && isVisible && !isPanelVisible) player.overlayDelegate.scheduleTvHudTimeout()
        }
        seekBar.onFocusChangeListener = View.OnFocusChangeListener { view, focused ->
            restartTimeout.onFocusChange(view, focused)
            if (focused) dismissHint()
        }
        for (control in controls) {
            control.stateListAnimator = null
            control.onFocusChangeListener = restartTimeout
            control.styleInfuseControl(normalColor = Color.TRANSPARENT, textColor = TvHudControlInk)
        }
        shortcuts.forEach { button ->
            button.setOnClickListener {
                tvInfuseShortcut(button.id)?.let { entry -> player.overlayDelegate.openTvInfusePanel(entry, button) }
            }
        }
        root.findViewById<View>(R.id.tv_hud_subtitles).setOnLongClickListener {
            player.overlayDelegate.showTracks()
            player.overlayDelegate.hideOverlay(fromUser = true, forceTalkback = true)
            true
        }
    }

    fun show(service: PlaybackService, restoreOptions: Boolean) {
        val wasVisible = isVisible
        if (!wasVisible) {
            root.isVisible = true
            hudFocus.setActive(true)
            detailsDirty = true
            chapterTitle = Int.MIN_VALUE
            // Observing progress can trigger refresh() synchronously.
            if (restoreOptions) root.findViewById<View>(R.id.tv_hud_options).requestDrawerFocus()
        }
        if (observedService !== service) {
            stopObserving()
            observedService = service
            service.playlistManager.player.progress.observe(player, progressObserver)
        }
        refresh()
        if (!wasVisible && !showedHint && !player.overlayDelegate.isTvPlaybackPaused) {
            showedHint = true
            hint.alpha = 1f
            root.postDelayed(fadeHint, 3_000L)
        }
    }

    /** The ViewStub has already been consumed. Replace only its HUD, including the tab labels. */
    fun relocalize(): TvPlayerHudDelegate {
        val parent = root.parent as ViewGroup
        val index = parent.indexOfChild(root)
        val replacement = player.tvUiInflater().inflate(R.layout.player_tv_hud, parent, false) as ConstraintLayout
        hide()
        parent.removeViewAt(index)
        parent.addView(replacement, index, root.layoutParams)
        return TvPlayerHudDelegate(player, replacement).also {
            it.showedHint = showedHint
            it.opening = opening
        }
    }

    fun hide() {
        edgeKeys.reset()
        root.findFocus()?.let(TvEdgeBump::clear)
        stopObserving()
        root.removeCallbacks(refreshTracks)
        dismissHint()
        seekBar.clearPreview()
        TvFocusRingController.suppressHandoffDrawing(root)
        root.isVisible = false
        hudFocus.setActive(false)
        setPauseVisible(false)
        panel.close(animateClose = false)
        setChromeVisible(true)
        panelTrigger = null
        invalidateMedia()
    }

    private fun stopObserving() {
        observedService?.playlistManager?.player?.progress?.removeObserver(progressObserver)
        observedService = null
    }

    fun openPanel(entry: TvInfuseEntry, trigger: View?) {
        if (!isVisible) return
        if (!isPanelVisible) panelTrigger = trigger ?: root.findFocus()?.takeIf { it in controls || it === seekBar }
        dismissHint()
        seekBar.clearPreview()
        panel.open(entry, details, opening)
        setPauseVisible(false)
        setChromeVisible(false)
    }

    fun closePanel(): Boolean {
        if (!isPanelVisible) return false
        setChromeVisible(true)
        panel.close(animateClose = true)
        panelTrigger?.takeIf(::canFocusControl)?.requestDrawerFocus()
        panelTrigger = null
        refresh()
        return true
    }

    private fun setChromeVisible(show: Boolean) {
        panelBackdrop.isVisible = !show
        chrome.forEach { it.isVisible = show }
    }

    private fun setPauseVisible(show: Boolean) {
        if (centerPlayEmblem.isVisible == show) return
        centerPlayEmblem.animate().cancel()
        pauseDimVeil.isVisible = show
        pausedBadge.isVisible = show
        centerPlayEmblem.isVisible = show
        if (show) {
            dismissHint()
            centerPlayEmblem.alpha = 0f
            centerPlayEmblem.animate().alpha(1f).setDuration(150L).start()
        }
    }

    fun ensureFocus() = hudFocus.ensureFocus()

    private fun focusControls() {
        if (!canFocusControl(play) || !play.requestDrawerFocus()) controls.firstOrNull(::canFocusControl)?.requestDrawerFocus()
    }

    fun interceptDpad(event: KeyEvent): Boolean = edgeKeys.intercept(event) { direction ->
        // The open panel owns its directions, including repeats and the matching key up.
        if (!isVisible || isPanelVisible) return@intercept false
        val focused = root.findFocus() ?: return@intercept false
        when {
            focused in controls -> {
                if (direction == TvEdgeDirection.Down) {
                    if (event.repeatCount == 0) player.overlayDelegate.openTvInfusePanel(TvInfuseEntry.Down, focused)
                    return@intercept true
                }
                val next = when (direction) {
                    TvEdgeDirection.Left, TvEdgeDirection.Right -> {
                        val rtl = root.layoutDirection == View.LAYOUT_DIRECTION_RTL
                        val advance = (direction == TvEdgeDirection.Right) != rtl
                        val index = controls.indexOf(focused)
                        val candidates = if (advance) index + 1..controls.lastIndex else index - 1 downTo 0
                        candidates.firstOrNull { canFocusControl(controls[it]) }?.let(controls::get)
                    }
                    TvEdgeDirection.Up -> seekBar.takeIf(::canFocusControl)
                    TvEdgeDirection.Down -> null
                }
                if (next?.requestDrawerFocus() != true) TvEdgeBump.play(focused, direction)
                true
            }
            focused === seekBar && !direction.horizontal -> {
                if (direction == TvEdgeDirection.Down) focusControls() else TvEdgeBump.play(seekBar, direction)
                true
            }
            else -> false
        }
    }

    private fun canFocusControl(view: View) = view.isShown && view.isEnabled && view.isFocusable

    private fun dismissHint() {
        root.removeCallbacks(fadeHint)
        hint.animate().cancel()
        hint.alpha = 0f
    }

    fun playbackOpening() {
        opening = true
        mediaKey = null
        invalidateMedia()
        refresh(includeTracks = true)
    }

    fun playbackReady() {
        opening = false
        metadataChanged()
    }

    fun tracksChanged() = metadataChanged()

    fun metadataChanged() {
        detailsDirty = true
        chapterTitle = Int.MIN_VALUE
        if (isVisible) {
            root.removeCallbacks(refreshTracks)
            root.post(refreshTracks)
        }
    }

    private fun invalidateMedia() {
        details = TvPlaybackDetails()
        detailsDirty = true
        chapterTitle = Int.MIN_VALUE
        seekBar.setChapters(emptyList())
        seekBar.clearPreview()
        badges.setBadges(emptyList())
        specs.text = ""
        endTime.isVisible = false
    }

    fun refresh(includeTracks: Boolean = false) {
        if (!isVisible || !player.overlayDelegate.canUseTvHud()) return
        val service = observedService ?: return
        val media = service.currentMediaWrapper
        val nextKey = MediaKey(service.currentMediaPosition, media?.location)
        val mediaChanged = mediaKey != nextKey
        if (mediaChanged) {
            mediaKey = nextKey
            invalidateMedia()
        }

        val length = if (opening) 0L else service.length
        val time = if (opening) 0L else service.getTime().coerceAtLeast(0L)
        val canSeek = !opening && service.isSeekable && length > 0L
        val canPreview = canSeek && media?.type != MediaWrapper.TYPE_STREAM
        val paused = !opening && player.overlayDelegate.isTvPlaybackPaused
        val playing = !paused && service.isPlaying
        setPauseVisible(paused && !isPanelVisible)
        seekBar.update(time, length, canSeek, canPreview)
        if (!opening && length > 0L && chapterTitle != service.titleIdx) {
            chapterTitle = service.titleIdx
            seekBar.setChapters(service.getChapters(-1)?.map { it.timeOffset }.orEmpty())
        }

        elapsed.setTextIfChanged(Tools.millisToString(time))
        remaining.isVisible = length > 0L
        if (length > 0L) remaining.setTextIfChanged("−" + Tools.millisToString((length - time).coerceAtLeast(0L)))
        rewind.isEnabled = canSeek
        forward.isEnabled = canSeek
        val playDescription = player.getText(if (playing) R.string.pause else R.string.play)
        if (play.contentDescription != playDescription) {
            play.setImageResource(if (playing) R.drawable.ic_pause_player else R.drawable.ic_play_player)
            play.contentDescription = playDescription
        }
        play.isEnabled = service.isPausable
        title.setTextIfChanged(media?.title.orEmpty())

        val rate = service.rate
        val speedLabel = tvRateLabel(rate)
        if (speed.text != speedLabel) {
            speed.text = speedLabel
            speed.contentDescription = "${player.getString(R.string.playback_speed)}, $speedLabel"
        }
        endTime.isVisible = playing && canPreview && time < length && rate.isFinite() && rate > 0f
        if (endTime.isVisible) {
            val finishAt = System.currentTimeMillis() + ((length - time).toDouble() / rate).toLong()
            endTime.setTextIfChanged(player.getString(R.string.tv_hud_end_time, endFormatter.format(Date(finishAt))))
        }

        val refreshDetails = detailsDirty && !opening && media != null
        if (refreshDetails) {
            detailsDirty = false
            details = readDetails(service, media)
            badges.setBadges(tvResolutionBadge(details.width, details.height), details.videoCodec)
            badges.children.filterIsInstance<TextView>().forEach {
                it.minimumHeight = pausedBadge.layoutParams.height
                it.gravity = Gravity.CENTER
            }
            val summary = listOfNotNull(details.audioFormat, details.subtitleName).joinToString(" · ")
            specs.setTextIfChanged(summary)
        }
        val snapshot = if (opening || media == null) TvPlaybackDetails(media?.title.orEmpty(), media?.uri) else details
        panel.refresh(snapshot, opening, includeTracks || mediaChanged || refreshDetails)
        ensureFocus()
    }

    private fun readDetails(service: PlaybackService, media: MediaWrapper): TvPlaybackDetails {
        val video = service.currentVideoTrack
        val width = video?.getWidth()?.takeIf { it > 0 } ?: media.width
        val height = video?.getHeight()?.takeIf { it > 0 } ?: media.height
        val audioId = service.audioTrack
        val subtitleId = service.spuTrack
        val nativeMedia = service.mediaplayer.media
        val (tracks, externalSubtitles) = try {
            nativeMedia?.getAllTracks().orEmpty() to nativeMedia?.slaves.orEmpty()
                .filter { it.type == IMedia.Slave.Type.Subtitle }
                .mapNotNull { Uri.parse(it.uri).lastPathSegment }
                .filter(String::isNotBlank)
                .toSet()
        } finally {
            nativeMedia?.release()
        }
        val videos = tracks.filterIsInstance<IMedia.VideoTrack>()
        val videoTrack = videos.firstOrNull { it.id.toString() == video?.getId() }
            ?: videos.singleOrNull()?.takeIf { it.width == width && it.height == height }
        val audios = tracks.filterIsInstance<IMedia.AudioTrack>()
        val audioTrack = audios.firstOrNull { it.id.toString() == audioId }
            ?: audios.singleOrNull()?.takeIf { audioId != "-1" }
        val subtitles = tracks.filterIsInstance<IMedia.SubtitleTrack>()
        val subtitleLanguage = subtitles.firstOrNull { it.id.toString() == subtitleId }?.language
        val subtitleName = if (subtitleId == "-1") null else {
            subtitleLanguage?.takeUnless { it.isBlank() || it == "und" }?.let {
                player.getString(R.string.tv_infuse_subtitle_summary, LocaleUtil.getLocaleName(it))
            }
                ?: service.spuTracks?.firstOrNull { it.getId() == subtitleId }?.getName()
        }
        val numerator = video?.getFrameRateNum()?.takeIf { it > 0 } ?: videoTrack?.frameRateNum ?: 0
        val denominator = video?.getFrameRateDen()?.takeIf { it > 0 } ?: videoTrack?.frameRateDen ?: 0
        return TvPlaybackDetails(
            title = media.title.orEmpty(),
            location = media.uri,
            width = width,
            height = height,
            videoCodec = tvCodecBadge(videoTrack?.codec),
            frameRate = if (numerator > 0 && denominator > 0) numerator.toDouble() / denominator else null,
            bitrate = videoTrack?.bitrate ?: 0,
            audioCodec = tvCodecBadge(audioTrack?.codec),
            audioChannels = audioTrack?.channels ?: 0,
            audioSampleRate = audioTrack?.rate ?: 0,
            audioName = service.audioTracks?.firstOrNull { it.getId() == audioId && audioId != "-1" }?.getName(),
            subtitleName = subtitleName,
            embeddedSubtitles = subtitles.mapTo(mutableSetOf()) { it.id.toString() },
            externalSubtitles = externalSubtitles,
            trackDetails = tracks.map { track -> player.statsDelegate.describeTrack(track) },
        )
    }

    private fun TextView.setTextIfChanged(value: CharSequence) {
        if (text != value) text = value
    }

    private fun seekBy(delta: Long) {
        val target = player.seekTvBy(delta) ?: return
        dismissHint()
        seekBar.showPreview(target)
        player.overlayDelegate.scheduleTvHudTimeout()
    }

    private data class MediaKey(val index: Int, val location: String?)
}
