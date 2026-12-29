package org.videolan.vlc.gui.video

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.text.TextUtils
import android.util.AttributeSet
import android.view.FocusFinder
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.CheckedTextView
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.widget.SwitchCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.videolan.libvlc.MediaPlayer.ScaleType
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.resources.TV_PREFERENCE_ACTIVITY
import org.videolan.vlc.PlaybackService
import org.videolan.vlc.isVLC4
import org.videolan.vlc.R
import org.videolan.vlc.gui.TvModalDialog
import org.videolan.vlc.gui.addTvModalSection
import org.videolan.vlc.gui.applyTvModalBody
import org.videolan.vlc.gui.dialogs.PlaybackSpeedPreferences
import org.videolan.vlc.gui.dialogs.TvPlaybackSpeedPresets
import org.videolan.vlc.gui.dialogs.VideoTracksDialog.TrackType
import org.videolan.vlc.gui.dialogs.matchingTvSpeedPreset
import org.videolan.vlc.gui.helpers.UiTools
import org.videolan.vlc.gui.preferences.EXTRA_PREF_END_POINT
import org.videolan.vlc.gui.tv.infuse.InfuseFocusAnimator
import org.videolan.vlc.gui.tv.infuse.InfuseSurfaceDrawables
import org.videolan.vlc.gui.tv.infuse.InfuseTokens
import org.videolan.vlc.gui.tv.infuse.styleInfuseControl
import org.videolan.vlc.gui.tvModalActions
import org.videolan.vlc.gui.tvModalButton
import org.videolan.vlc.gui.tvModalColumn
import org.videolan.vlc.gui.tvModalTitle
import org.videolan.vlc.gui.view.TvEdgeDirection
import org.videolan.vlc.gui.view.TvEdgeKeys
import org.videolan.vlc.gui.view.drawerPx
import org.videolan.vlc.gui.view.requestDrawerFocus
import org.videolan.vlc.util.isSchemeStreaming

internal enum class TvInfuseSection(val label: Int) {
    Info(R.string.tv_infuse_info), Audio(R.string.tv_infuse_audio),
    Subtitles(R.string.subtitles), Video(R.string.video);

    fun adjacent(right: Boolean, rtl: Boolean): TvInfuseSection? =
        entries.getOrNull(ordinal + if (right != rtl) 1 else -1)
}

internal enum class TvInfuseEntry(val section: TvInfuseSection) {
    Down(TvInfuseSection.Info), Menu(TvInfuseSection.Info), Stats(TvInfuseSection.Info),
    Audio(TvInfuseSection.Audio), Subtitles(TvInfuseSection.Subtitles),
    Speed(TvInfuseSection.Video), Aspect(TvInfuseSection.Video), More(TvInfuseSection.Video),
}

internal fun tvInfuseShortcut(viewId: Int): TvInfuseEntry? = when (viewId) {
    R.id.tv_hud_audio -> TvInfuseEntry.Audio
    R.id.tv_hud_subtitles -> TvInfuseEntry.Subtitles
    R.id.tv_hud_speed -> TvInfuseEntry.Speed
    R.id.tv_hud_aspect -> TvInfuseEntry.Aspect
    R.id.tv_hud_stats -> TvInfuseEntry.Stats
    R.id.tv_hud_options -> TvInfuseEntry.More
    else -> null
}

internal fun tvInfuseRemoteShortcut(keyCode: Int): TvInfuseEntry? = when (keyCode) {
    KeyEvent.KEYCODE_MENU -> TvInfuseEntry.Menu
    KeyEvent.KEYCODE_MEDIA_AUDIO_TRACK -> TvInfuseEntry.Audio
    KeyEvent.KEYCODE_CAPTIONS -> TvInfuseEntry.Subtitles
    else -> null
}

internal class TvPlayerInfusePanel(context: Context, attrs: AttributeSet? = null) : LinearLayout(context, attrs) {
    private val surfaces = InfuseSurfaceDrawables(context)
    private val panelKeys = TvEdgeKeys()
    private val tabs: Map<TvInfuseSection, TextView>
    private val content = column()
    private val scroll = ScrollView(context).apply {
        isFocusable = false
        descendantFocusability = FOCUS_AFTER_DESCENDANTS
        outlineProvider = ViewOutlineProvider.BOUNDS
        clipToOutline = true
        clipChildren = false
        clipToPadding = false
        setPaddingRelative(px(18), px(8), px(18), px(8))
        isVerticalScrollBarEnabled = false
        addView(content)
    }
    private val tracks = column()
    private val trackRows = linkedMapOf<TrackEntry, CheckedTextView>()
    private var trackOwner: Pair<TrackType, String?>? = null
    private var stats: SwitchCompat? = null
    private var mediaTitle: TextView? = null
    private var mediaPath: TextView? = null
    private var format: TextView? = null
    private var trackDetails: LinearLayout? = null
    private var shownTrackDetails = emptyList<String>()
    private var delayLabel: TextView? = null
    private var delayButtons: List<View> = emptyList()
    private var speedButtons: Map<Float, TextView> = emptyMap()
    private var scopeButtons: Map<Boolean, TextView> = emptyMap()
    private var aspectButtons: Map<ScaleType, TextView> = emptyMap()
    private var streamWarning: TextView? = null
    private var chapters: TextView? = null
    private var queue: TextView? = null
    private var repeat: TextView? = null
    private var more: TextView? = null
    private var section = TvInfuseSection.Info
    private var entry = TvInfuseEntry.Down
    private var details = TvPlaybackDetails()
    private var opening = false
    private var isClosing = false
    private var panelSession = 0
    private var styleDialog: TvModalDialog? = null
    private var player: VideoPlayerActivity? = null
    private val service: PlaybackService? get() = player?.service
    private val speedPreferences by lazy { PlaybackSpeedPreferences(requireNotNull(player).settings, forVideo = true) }
    val isOpen get() = isVisible && !isClosing

    init {
        orientation = VERTICAL
        clipChildren = false
        clipToPadding = false
        isClickable = true
        background = surfaces.playbackPanel()
        setPaddingRelative(px(18), px(10), px(18), px(10))
        val tabRail = row()
        tabs = TvInfuseSection.entries.associateWith { tab ->
            pill(context.getText(tab.label)) { select(tab) }.apply {
                background = surfaces.playbackSegment()
                setOnFocusChangeListener { view, focused ->
                    InfuseFocusAnimator.applyPillLift(view, focused)
                    if (focused && section != tab) {
                        entry = TvInfuseEntry.Down
                        select(tab)
                    }
                }
                tabRail.addView(this, LayoutParams(0, px(36), 1f).apply { marginEnd = px(6) })
            }
        }
        // The rail stays outside the weighted scrolling viewport, even when Info fills it.
        addView(tabRail, LayoutParams(LayoutParams.MATCH_PARENT, px(36)))
        addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = px(6) })
    }

    fun bind(player: VideoPlayerActivity) {
        this.player = player
    }

    fun open(target: TvInfuseEntry, snapshot: TvPlaybackDetails, loading: Boolean) {
        val wasOpen = isOpen
        animate().cancel()
        if (!isVisible) alpha = 0f
        isClosing = false
        descendantFocusability = FOCUS_AFTER_DESCENDANTS
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_AUTO
        isVisible = true
        details = snapshot
        opening = loading
        entry = target
        select(target.section, rebuild = !wasOpen)
        tabs.getValue(section).requestDrawerFocus()
        if (alpha < 1f) animate().alpha(1f).setDuration(180L).start()
    }

    fun close(animateClose: Boolean) {
        if (!isVisible) return
        animate().cancel()
        isClosing = true
        panelKeys.reset()
        panelSession++
        styleDialog?.dismiss()
        descendantFocusability = FOCUS_BLOCK_DESCENDANTS
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        if (animateClose) {
            animate().alpha(0f).setDuration(150L)
                .withEndAction { if (isClosing) hide() }.start()
        } else hide()
    }

    private fun hide() {
        isVisible = false
        isClosing = false
        details = TvPlaybackDetails()
    }

    fun refresh(snapshot: TvPlaybackDetails, loading: Boolean, updateTracks: Boolean) {
        if (!isOpen) return
        details = snapshot
        opening = loading
        render(updateTracks)
    }

    private fun handleDirection(direction: TvEdgeDirection, firstPress: Boolean): Boolean {
        val focused = findFocus() ?: return false
        val activeTab = tabs.getValue(section)
        if (focused !== activeTab) {
            if (direction != TvEdgeDirection.Up || focusSearch(focused, FOCUS_UP) !== activeTab) return false
            activeTab.requestDrawerFocus()
            return true
        }
        when (direction) {
            TvEdgeDirection.Up -> Unit // The segment rail is the upper edge of the panel.
            TvEdgeDirection.Down -> if (firstPress) entryFocus()?.requestDrawerFocus()
            TvEdgeDirection.Left, TvEdgeDirection.Right -> {
                section.adjacent(direction == TvEdgeDirection.Right, layoutDirection == LAYOUT_DIRECTION_RTL)
                    ?.let { tabs.getValue(it).requestDrawerFocus() }
            }
        }
        return true
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (isOpen && panelKeys.intercept(event) { handleDirection(it, event.repeatCount == 0) }) return true
        if (isOpen && event.keyCode == KeyEvent.KEYCODE_TAB &&
            (event.hasNoModifiers() || event.hasModifiers(KeyEvent.META_SHIFT_ON))) {
            findFocus()?.takeIf { it !== this }?.let { focused ->
                if (event.action == KeyEvent.ACTION_DOWN) {
                    focusSearch(focused, if (event.isShiftPressed) FOCUS_BACKWARD else FOCUS_FORWARD)
                        ?.requestDrawerFocus()
                }
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun focusSearch(focused: View, direction: Int): View? {
        val activeTab = tabs.getValue(section)
        val onTab = focused === activeTab
        var parent = focused.parent
        while (parent is View && parent !== scroll) parent = parent.parent
        if (!onTab && parent !== scroll) return super.focusSearch(focused, direction)

        if (direction == FOCUS_FORWARD || direction == FOCUS_BACKWARD) {
            // Left and right choose the segment. Tab traverses the selected segment's controls.
            val forward = direction == FOCUS_FORWARD
            val controls = content.getFocusables(direction).filter(View::isEnabled)
            if (onTab) return (if (forward) controls.firstOrNull() else controls.lastOrNull()) ?: activeTab
            val index = controls.indexOf(focused)
            return controls.getOrNull(index + if (forward) 1 else -1) ?: activeTab
        }

        if (onTab) return if (direction == FOCUS_DOWN) entryFocus() ?: focused else focused
        return FocusFinder.getInstance().findNextFocus(scroll, focused, direction)
            ?: if (direction == FOCUS_UP) activeTab else focused
    }

    private fun entryFocus(): View? = when (entry) {
        TvInfuseEntry.Speed -> speedButtons.values.firstOrNull { it.isSelected } ?: speedButtons.values.firstOrNull()
        TvInfuseEntry.Aspect -> aspectButtons.values.firstOrNull { it.isSelected } ?: aspectButtons.values.firstOrNull()
        TvInfuseEntry.More -> more
        else -> null
    }?.takeIf { it.isEnabled } ?: trackRows.values.firstOrNull { it.isChecked }
        ?: content.getFocusables(FOCUS_DOWN).firstOrNull { it.isEnabled }

    private fun select(target: TvInfuseSection, rebuild: Boolean = false) {
        if (!rebuild && section == target && content.childCount > 0) {
            render(updateTracks = true)
            return
        }
        section = target
        tabs.forEach { (tab, button) -> button.isSelected = tab == target }
        content.removeAllViews()
        scroll.scrollTo(0, 0)
        resetSectionViews()
        when (target) {
            TvInfuseSection.Info -> buildInfo()
            TvInfuseSection.Audio -> buildTracks(TrackType.AUDIO)
            TvInfuseSection.Subtitles -> buildTracks(TrackType.SPU)
            TvInfuseSection.Video -> buildVideo()
        }
        render(updateTracks = true)
    }

    private fun resetSectionViews() {
        tracks.removeAllViews()
        trackRows.clear()
        trackOwner = null
        stats = null
        mediaTitle = null
        mediaPath = null
        format = null
        trackDetails = null
        shownTrackDetails = emptyList()
        delayLabel = null
        delayButtons = emptyList()
        speedButtons = emptyMap()
        scopeButtons = emptyMap()
        aspectButtons = emptyMap()
        streamWarning = null
        chapters = null
        queue = null
        repeat = null
        more = null
    }

    private fun buildInfo() {
        stats = SwitchCompat(context).apply {
            setText(R.string.tv_infuse_stats_switch)
            showText = false
            textSize = 15f
            minimumHeight = px(40)
            setPaddingRelative(px(12), 0, px(12), 0)
            switchPadding = px(16)
            thumbTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(InfuseTokens.ACCENT_BLUE, InfuseTokens.TEXT_PRIMARY),
            )
            trackTintList = InfuseSurfaceDrawables.controlText(InfuseTokens.SWITCH_OFF)
            isFocusable = true
            styleInfuseControl(normalColor = Color.TRANSPARENT, cornerDp = 14f, scale = 1.018f)
            setOnClickListener { service?.playlistManager?.toggleStats() }
        }.also { content.addView(it, fullRow()) }
        mediaTitle = label("").apply { textSize = 19f }.also { content.addView(it, fullRow(4)) }
        mediaPath = label("").apply {
            setSingleLine(true)
            ellipsize = TextUtils.TruncateAt.MIDDLE
        }.also { content.addView(it, fullRow(3)) }
        format = label("").also { content.addView(it, fullRow(5)) }
        trackDetails = column().also { content.addView(it, fullRow(8)) }
    }

    private fun buildTracks(type: TrackType) {
        val audio = type == TrackType.AUDIO
        content.addView(tracks, fullRow())
        delayLabel = label("").also { content.addView(it, fullRow(5)) }
        delayButtons = listOf(
            pill(R.string.tv_infuse_delay_minus) { adjustDelay(type, -50_000L) },
            pill(R.string.tv_infuse_delay_reset) { adjustDelay(type, null) },
            pill(R.string.tv_infuse_delay_plus) { adjustDelay(type, 50_000L) },
        )
        addRail(delayButtons)
        addRail(if (audio) listOf(
            pill(R.string.equalizer) { player?.showEqualizer() },
            pill(R.string.audio_delay) { leavePanel { delayDelegate.showAudioDelaySetting() } },
        ) else listOf(
            pill(R.string.tv_infuse_download) { player?.overlayDelegate?.downloadSubtitles() },
            pill(R.string.tv_infuse_local_subs) { player?.overlayDelegate?.pickSubtitles() },
            pill(R.string.tv_hud_subtitle_style, ::showSubtitleStyle),
            pill(R.string.spu_delay) { leavePanel { delayDelegate.showSubsDelaySetting() } },
        ))
    }

    private fun buildVideo() {
        content.addView(label(context.getText(R.string.playback_speed)), fullRow())
        speedButtons = TvPlaybackSpeedPresets.associateWith { rate ->
            pill(tvRateLabel(rate)) { setSpeed(rate) }
        }
        scopeButtons = linkedMapOf(
            false to pill(R.string.playback_speed_this_video) { setScope(false) },
            true to pill(R.string.playback_speed_all_videos) { setScope(true) },
        )
        addRail(speedButtons.values + scopeButtons.values)
        streamWarning = label(context.getText(R.string.warning_stream_speed)).apply { isVisible = false }
            .also { content.addView(it, fullRow(4)) }

        content.addView(label(context.getText(R.string.aspect_ratio)), fullRow(7))
        val primary = listOf(ScaleType.SURFACE_BEST_FIT, ScaleType.SURFACE_FIT_SCREEN, ScaleType.SURFACE_FILL,
            ScaleType.SURFACE_16_9, ScaleType.SURFACE_4_3, ScaleType.SURFACE_235_1)
        val order = primary + TvAspectRatioOrder.filterNot(primary::contains)
        aspectButtons = order.associateWith { scale ->
            pill(scale.aspectRatioLabel(context)) {
                if (!opening) player?.setTvPanelScale(scale)
                render(updateTracks = false)
            }
        }
        addRail(aspectButtons.values)

        chapters = pill(R.string.chapters) { player?.showTvPanelChapters() }
        queue = pill(R.string.tv_infuse_queue) { leavePanel { overlayDelegate.togglePlaylist() } }
        repeat = pill(R.string.ab_repeat) { leavePanel { overlayDelegate.startTvAbRepeat() } }
        more = pill(R.string.tv_infuse_more) { leavePanel { showAdvancedOptions() } }
        addRail(listOfNotNull(chapters, pill(R.string.tv_infuse_video_bookmarks) { player?.showTvVideoBookmarks() },
            queue, repeat, more, pill(R.string.tv_infuse_fine_speed) { player?.showTvPanelSpeed() },
            pill(R.string.track_video) { player?.overlayDelegate?.showTracks(TrackType.VIDEO) }))
    }

    private fun showSubtitleStyle() {
        val host = player ?: return
        if (styleDialog?.isShowing == true) return
        val origin = findFocus()
        val intent = Intent(Intent.ACTION_VIEW).setClassName(host, TV_PREFERENCE_ACTIVITY)
            .putExtra(EXTRA_PREF_END_POINT, R.xml.preferences_subtitles)
        val dialog = TvModalDialog(host, 620)
        val dialogContext = dialog.contentInflater.context
        val cancel = dialogContext.tvModalButton(android.R.string.cancel) { dialog.dismiss() }
        val settings = dialogContext.tvModalButton(R.string.tv_hud_open_settings) {
            dialog.dismiss()
            try {
                host.startActivity(intent)
            } catch (_: ActivityNotFoundException) {
                UiTools.snacker(host, R.string.tv_hud_settings_unavailable)
            }
        }
        dialog.setContentView(dialogContext.tvModalColumn().apply {
            addTvModalSection(dialogContext.tvModalTitle(dialogContext.getText(R.string.tv_hud_subtitle_style)))
            addTvModalSection(TextView(dialogContext).apply {
                setText(R.string.tv_hud_subtitle_style_message)
                applyTvModalBody()
            }, 12)
            addTvModalSection(dialogContext.tvModalActions(cancel, settings), 16)
        })
        styleDialog = dialog
        dialog.showWithFocus(cancel) {
            styleDialog = null
            if (isOpen) origin?.requestDrawerFocus()
        }
    }

    private fun leavePanel(action: VideoPlayerActivity.() -> Unit) {
        val host = player ?: return
        host.overlayDelegate.hideOverlay(fromUser = true, forceTalkback = true)
        host.action()
    }

    private fun render(updateTracks: Boolean) {
        val playback = service
        when (section) {
            TvInfuseSection.Info -> {
                stats?.isChecked = playback?.playlistManager?.videoStatsOn?.value == true
                mediaTitle?.updateText(details.title)
                mediaPath?.updateText(details.path)
                mediaPath?.contentDescription = "${context.getString(R.string.tv_infuse_media_path)} · ${details.path}"
                format?.updateText(listOfNotNull(
                    if (details.width > 0 && details.height > 0) "${details.width}×${details.height}" else null,
                    details.videoCodec,
                    details.frameRate?.let { String.format("%.3f fps", it) },
                    details.bitrate.takeIf { it > 0 }?.let { context.getString(R.string.tv_hud_bitrate, it / 1_000_000.0) },
                    details.audioFormat,
                    details.audioSampleRate.takeIf { it > 0 }?.let { "$it Hz" },
                ).joinToString(" · "))
                if (shownTrackDetails != details.trackDetails) {
                    shownTrackDetails = details.trackDetails
                    trackDetails?.apply {
                        removeAllViews()
                        shownTrackDetails.forEach { description ->
                            addView(label(description).apply {
                                isFocusable = true
                                setPaddingRelative(px(8), px(5), px(8), px(5))
                                styleInfuseControl(normalColor = Color.TRANSPARENT, cornerDp = 14f, scale = 1.018f)
                            }, fullRow())
                        }
                    }
                }
            }
            TvInfuseSection.Audio, TvInfuseSection.Subtitles -> {
                playback ?: return
                val audio = section == TvInfuseSection.Audio
                if (updateTracks) renderTracks(playback, if (audio) TrackType.AUDIO else TrackType.SPU)
                val delay = if (opening) 0L else if (audio) playback.audioDelay else playback.spuDelay
                delayLabel?.updateText(context.getString(
                    if (audio) R.string.tv_infuse_audio_delay else R.string.tv_infuse_sub_delay, delay / 1000L,
                ))
                val hasSelectedTrack = if (audio) playback.audioTrack != "-1" else playback.spuTrack != "-1"
                delayButtons.forEach { it.isEnabled = !opening && hasSelectedTrack }
            }
            TvInfuseSection.Video -> {
                playback ?: return
                val preset = matchingTvSpeedPreset(playback.rate)
                speedButtons.forEach { (rate, button) -> button.isSelected = rate == preset }
                scopeButtons.forEach { (global, button) -> button.isSelected = global == speedPreferences.isGlobal }
                val scale = playback.mediaplayer.videoScale
                aspectButtons.forEach { (ratio, button) -> button.isSelected = ratio == scale }
                streamWarning?.isVisible = playback.rate > 1f && isSchemeStreaming(playback.currentMediaLocation)
                if (updateTracks) chapters?.isEnabled = !opening && (playback.getChapters(-1)?.size ?: 0) > 1
                queue?.isEnabled = playback.hasPlaylist()
                repeat?.isEnabled = !opening && playback.isSeekable
            }
        }
    }

    private fun renderTracks(playback: PlaybackService, type: TrackType) {
        val audio = type == TrackType.AUDIO
        val owner = type to playback.currentMediaLocation
        val selected = if (audio) playback.audioTrack else playback.spuTrack
        val entries = if (opening) emptyList() else buildList {
            val available = if (audio) playback.audioTracks else playback.spuTracks
            if (!audio) add(TrackEntry("-1", context.getString(R.string.tv_hud_disable_subtitles)))
            else if (!available.isNullOrEmpty() && (isVLC4() || available.any { it.getId() == "-1" })) {
                add(TrackEntry("-1", context.getString(R.string.disable_track)))
            }
            available.orEmpty().filterNot { it.getId() == "-1" }.forEach { track ->
                val id = track.getId()
                val name = track.getName()
                val title = when {
                    audio -> name
                    id in details.embeddedSubtitles -> context.getString(R.string.tv_infuse_embedded, name)
                    details.externalSubtitles.any { name.contains(it, ignoreCase = true) } ||
                        details.embeddedSubtitles.isNotEmpty() -> context.getString(R.string.tv_infuse_external, name)
                    else -> name
                }
                add(TrackEntry(id, title))
            }
        }
        if (trackOwner != owner || trackRows.keys.toList() != entries || tracks.childCount == 0) {
            val focusedId = trackRows.entries.firstOrNull { it.value.hasFocus() }?.key?.id
            tracks.removeAllViews()
            trackRows.clear()
            trackOwner = owner
            entries.forEachIndexed { index, item ->
                if (index > 0) tracks.addView(View(context).apply {
                    setBackgroundColor(InfuseTokens.DIVIDER_HAIRLINE)
                }, LayoutParams(LayoutParams.MATCH_PARENT, 1).apply {
                    marginStart = px(InfuseTokens.DIVIDER_INSET_DP)
                    marginEnd = marginStart
                })
                CheckedTextView(context).apply {
                    text = item.label
                    textSize = 15f
                    gravity = Gravity.CENTER_VERTICAL
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                    minHeight = px(34)
                    setPaddingRelative(px(12), px(3), px(12), px(3))
                    checkMarkDrawable = context.getDrawable(R.drawable.tv_player_track_check)
                    checkMarkTintList = InfuseSurfaceDrawables.controlText()
                    isFocusable = true
                    background = surfaces.groupedRow()
                    setTextColor(InfuseSurfaceDrawables.controlText())
                    setOnFocusChangeListener { view, focused -> InfuseFocusAnimator.applyGroupedRowLift(view, focused) }
                    setOnClickListener {
                        if (isOpen && !opening && service === playback && trackOwner == owner &&
                            playback.currentMediaLocation == owner.second) {
                            player?.overlayDelegate?.selectTrack(item.id, type)
                            renderTracks(playback, type)
                        }
                    }
                    tracks.addView(this, fullRow())
                    trackRows[item] = this
                }
            }
            if (entries.isEmpty() && !opening && audio) {
                tracks.addView(label(context.getText(R.string.tv_hud_no_tracks)), fullRow())
            }
            if (focusedId != null) {
                (trackRows.entries.firstOrNull { it.key.id == focusedId }?.value ?: tabs.getValue(section)).requestDrawerFocus()
            }
        }
        trackRows.forEach { (item, button) -> button.isChecked = item.id == selected }
    }

    private fun adjustDelay(type: TrackType, change: Long?) {
        val playback = service ?: return
        if (opening || trackOwner != (type to playback.currentMediaLocation)) return
        if (type == TrackType.AUDIO) playback.setAudioDelay(change?.let { playback.audioDelay + it } ?: 0L)
        else if (playback.spuTrack != "-1") playback.setSpuDelay(change?.let { playback.spuDelay + it } ?: 0L)
        render(updateTracks = false)
    }

    private fun setSpeed(rate: Float) = persistSpeed { media ->
        speedPreferences.saveRate(rate) { media()?.setStringMeta(MediaWrapper.META_SPEED, it) }
    }

    private fun setScope(global: Boolean) = persistSpeed { media ->
        speedPreferences.changeScope(global) { media()?.getMetaString(MediaWrapper.META_SPEED) }
    }

    private fun persistSpeed(change: suspend (() -> MediaWrapper?) -> Float?) {
        val owner = player ?: return
        val playback = service ?: return
        val media = playback.currentMediaWrapper ?: return
        if (opening || !isOpen) return
        val session = panelSession
        owner.lifecycleScope.launch {
            val rate = change { if (media.id > 0) media else playback.medialibrary.getMedia(media.uri) }
            if (!isAttachedToWindow || !isOpen || panelSession != session || player !== owner ||
                service !== playback || playback.currentMediaWrapper !== media) return@launch
            rate?.let { playback.setRate(it, true) }
            render(updateTracks = false)
        }
    }

    override fun onDetachedFromWindow() {
        panelKeys.reset()
        panelSession++
        super.onDetachedFromWindow()
    }

    private fun addRail(views: Collection<View>) {
        val rail = row().apply {
            setPaddingRelative(px(3), px(2), px(3), px(2))
            views.forEachIndexed { index, view ->
                addView(view, LayoutParams(LayoutParams.WRAP_CONTENT, px(36)).apply {
                    if (index > 0) marginStart = px(6)
                })
            }
        }
        content.addView(HorizontalScrollView(context).apply {
            isFocusable = false
            descendantFocusability = FOCUS_AFTER_DESCENDANTS
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            addView(rail)
        }, fullRow(3))
    }

    private fun pill(id: Int, action: () -> Unit) = pill(context.getText(id), action)

    private fun pill(title: CharSequence, action: () -> Unit) = TextView(context).apply {
        text = title
        gravity = Gravity.CENTER
        textSize = 14f
        setPaddingRelative(px(13), 0, px(13), 0)
        isFocusable = true
        styleInfuseControl(normalColor = InfuseTokens.TOOL_SURFACE)
        setOnClickListener { if (isOpen) action() }
    }

    private fun label(title: CharSequence) = TextView(context).apply {
        text = title
        textSize = 14f
        setTextColor(InfuseTokens.TEXT_SECONDARY)
    }

    private fun column() = row().apply { orientation = VERTICAL }
    private fun row() = LinearLayout(context).apply {
        clipChildren = false
        clipToPadding = false
    }

    private fun TextView.updateText(value: CharSequence) {
        if (text != value) text = value
    }
    private fun fullRow(top: Int = 0) = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        .apply { topMargin = px(top) }
    private fun px(dp: Int) = context.drawerPx(dp)

    private data class TrackEntry(val id: String, val label: String)
}
