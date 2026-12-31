package org.videolan.vlc.gui.video

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.text.TextUtils
import android.util.AttributeSet
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.CheckedTextView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.widget.SwitchCompat
import androidx.core.view.descendants
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.videolan.libvlc.MediaPlayer.ScaleType
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.resources.TV_PLAYER_PREFERENCE_ACTIVITY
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
import org.videolan.vlc.gui.tv.infuse.InfuseCodecBadgeRow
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
import org.videolan.vlc.gui.view.clipTvScrollViewport
import org.videolan.vlc.gui.view.drawerPx
import org.videolan.vlc.gui.view.requestDrawerFocus
import org.videolan.vlc.util.isSchemeStreaming
import kotlin.math.abs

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
    private val leftColumn = column()
    private val rightColumn = column()
    private val leftScroll = viewport(leftColumn)
    private val rightScroll = viewport(rightColumn)
    private var lastLeftFocus: View? = null
    private val tracks = column()
    private val trackRows = linkedMapOf<TrackEntry, CheckedTextView>()
    private var trackOwner: Pair<TrackType, String?>? = null
    private var stats: SwitchCompat? = null
    private var mediaTitle: TextView? = null
    private var mediaPath: TextView? = null
    private var videoBadges: InfuseCodecBadgeRow? = null
    private var audioBadges: InfuseCodecBadgeRow? = null
    private var trackDetails: LinearLayout? = null
    private var renderedInfo: TvPlaybackDetails? = null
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
        background = glass(24, 0xE6111622.toInt(), 0x24FFFFFF)
        setPaddingRelative(px(22), px(16), px(22), px(16))
        val tabRail = row().apply {
            background = glass(24, 0x12FFFFFF, 0x24FFFFFF)
            setPadding(px(4), px(4), px(4), px(4))
        }
        tabs = TvInfuseSection.entries.associateWith { tab ->
            pill(tab.label) { focusTab(tab) }.apply {
                background = choiceBackground(transparent = true)
                setOnFocusChangeListener { view, focused ->
                    InfuseFocusAnimator.applyPillLift(view, focused, scale = InfuseTokens.TAB_SCALE)
                    if (focused && section != tab) {
                        entry = TvInfuseEntry.Down
                        select(tab)
                    }
                }
                tabRail.addView(this, LayoutParams(px(96), px(36)))
            }
        }
        addView(tabRail, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        })
        addView(View(context).apply { setBackgroundColor(0x18FFFFFF) },
            LayoutParams(LayoutParams.MATCH_PARENT, px(1)).apply { topMargin = px(10) })
        addView(row().apply {
            // Clip each viewport to its own bounds even on software-rendered TV windows.
            clipChildren = true
            addView(leftScroll, LayoutParams(0, LayoutParams.MATCH_PARENT, 54f))
            addView(rightScroll, LayoutParams(0, LayoutParams.MATCH_PARENT, 42f).apply { marginStart = px(20) })
        }, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = px(4) })
    }

    private fun focusTab(tab: TvInfuseSection) {
        tabs.getValue(tab).requestDrawerFocus()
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
        renderedInfo = null
    }

    fun refresh(snapshot: TvPlaybackDetails, loading: Boolean, updateTracks: Boolean) {
        if (!isOpen) return
        val loadingChanged = opening != loading
        if (loadingChanged) {
            trackOwner = null
            renderedInfo = null
        }
        details = snapshot
        opening = loading
        render(updateTracks || loadingChanged)
    }

    private fun handleDirection(direction: TvEdgeDirection, firstPress: Boolean): Boolean {
        val focused = findFocus() ?: return false
        // Holding Down to open the panel must not immediately enter its content.
        if (!firstPress && focused === tabs.getValue(section) && direction == TvEdgeDirection.Down) return true
        val axis = when (direction) {
            TvEdgeDirection.Left -> FOCUS_LEFT
            TvEdgeDirection.Right -> FOCUS_RIGHT
            TvEdgeDirection.Up -> FOCUS_UP
            TvEdgeDirection.Down -> FOCUS_DOWN
        }
        val next = focusSearch(focused, axis) ?: return false
        if (next !== focused) next.requestDrawerFocus()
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

    override fun requestChildFocus(child: View, focused: View) {
        super.requestChildFocus(child, focused)
        if (leftColumn.findFocus() === focused) lastLeftFocus = focused
    }

    // Use the actual row order even before layout and when the next row is outside its viewport.
    private fun LinearLayout.controls() = descendants.filter { it.isFocusable && it.isEnabled && it.isVisible }.toList()

    // Keep the original grid slots when a button is disabled or the final row is incomplete.
    private fun View.rowCenter(): Float {
        val row = parent as? LinearLayout ?: return .5f
        if (row.orientation != HORIZONTAL) return .5f
        if (row.width > 0 && width > 0) return (left + right) * .5f / row.width
        return (row.indexOfChild(this) + .5f) / maxOf(row.weightSum, row.childCount.toFloat())
    }

    override fun focusSearch(focused: View, direction: Int): View? {
        val activeTab = tabs.getValue(section)
        val onTab = focused === activeTab
        val rtl = layoutDirection == LAYOUT_DIRECTION_RTL
        if (onTab && (direction == FOCUS_LEFT || direction == FOCUS_RIGHT)) {
            return section.adjacent(direction == FOCUS_RIGHT, rtl)?.let(tabs::getValue) ?: activeTab
        }
        if (onTab && direction == FOCUS_UP) return activeTab

        val left = leftColumn.controls()
        val right = rightColumn.controls()
        if (direction == FOCUS_FORWARD || direction == FOCUS_BACKWARD) {
            val controls = left + right
            val forward = direction == FOCUS_FORWARD
            if (onTab) return (if (forward) controls.firstOrNull() else controls.lastOrNull()) ?: activeTab
            return controls.getOrNull(controls.indexOf(focused) + if (forward) 1 else -1) ?: activeTab
        }
        if (onTab) return entryFocus() ?: left.firstOrNull() ?: right.firstOrNull() ?: activeTab

        val inLeft = focused in left
        val controls = if (inLeft) left else right
        val rows = controls.groupBy { view ->
            (view.parent as? LinearLayout)?.takeIf { it.orientation == HORIZONTAL } ?: view
        }.values.toList()
        val y = rows.indexOfFirst { focused in it }
        if (y < 0) return activeTab
        val row = rows[y]
        val x = row.indexOf(focused)
        if (direction == FOCUS_UP || direction == FOCUS_DOWN) {
            val next = rows.getOrNull(y + if (direction == FOCUS_UP) -1 else 1)
                ?: return if (direction == FOCUS_UP) activeTab else focused
            val center = focused.rowCenter()
            return next.minBy { abs(it.rowCenter() - center) }
        }
        val advance = (direction == FOCUS_RIGHT) != rtl
        row.getOrNull(x + if (advance) 1 else -1)?.let { return it }
        return when {
            inLeft && advance -> right.firstOrNull()
            !inLeft && !advance -> lastLeftFocus?.takeIf { it in left }
                ?: entryFocus()?.takeIf { it in left }
                ?: speedButtons.values.firstOrNull { it.isSelected } ?: left.firstOrNull()
            else -> null
        } ?: focused
    }

    private fun entryFocus(): View? = when (section) {
        TvInfuseSection.Info -> stats
        TvInfuseSection.Audio, TvInfuseSection.Subtitles -> trackRows.values.firstOrNull { it.isChecked }
        TvInfuseSection.Video -> when (entry) {
            TvInfuseEntry.More -> more
            TvInfuseEntry.Aspect -> aspectButtons.values.firstOrNull { it.isSelected } ?: aspectButtons.values.firstOrNull()
            else -> speedButtons.values.firstOrNull { it.isSelected } ?: speedButtons.values.firstOrNull()
        }
    }?.takeIf { it.isEnabled }

    private fun select(target: TvInfuseSection, rebuild: Boolean = false) {
        if (!rebuild && section == target && leftColumn.childCount > 0) {
            render(updateTracks = true)
            return
        }
        section = target
        if (leftColumn.hasFocus() || rightColumn.hasFocus()) focusTab(target)
        tabs.forEach { (tab, button) ->
            button.isSelected = tab == target
            button.typeface = if (button.isSelected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            button.setTextColor(if (button.isSelected) Color.WHITE else TvHudControlInk)
        }
        lastLeftFocus = null
        leftColumn.removeAllViews()
        rightColumn.removeAllViews()
        leftScroll.scrollTo(0, 0)
        rightScroll.scrollTo(0, 0)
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
        videoBadges = null
        audioBadges = null
        trackDetails = null
        renderedInfo = null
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
        val summary = column().apply {
            isFocusable = true
            styleInfuseControl(normalColor = Color.TRANSPARENT, cornerDp = 16f, scale = InfuseTokens.WIDE_ROW_SCALE)
            setPaddingRelative(px(10), px(10), px(10), px(10))
        }
        leftColumn.addView(summary, fullRow())
        mediaTitle = label("").apply {
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }.also { summary.addView(it, fullRow()) }
        videoBadges = InfuseCodecBadgeRow(context).also { summary.addView(it, fullRow(14)) }
        audioBadges = InfuseCodecBadgeRow(context).also { summary.addView(it, fullRow(8)) }
        mediaPath = label("").apply {
            setSingleLine(true)
            ellipsize = TextUtils.TruncateAt.MIDDLE
        }.also { summary.addView(it, fullRow(14)) }

        val statsCard = rightColumn.addCard()
        stats = SwitchCompat(context).apply {
            setText(R.string.tv_infuse_stats_switch)
            showText = false
            textSize = 15f
            minimumHeight = px(40)
            setPaddingRelative(px(8), 0, px(8), 0)
            switchPadding = px(12)
            thumbTintList = surfaces.switchThumb(InfuseTokens.TEXT_PRIMARY, InfuseTokens.ACCENT_BLUE)
            trackTintList = surfaces.switchTrack(
                InfuseTokens.SWITCH_OFF, InfuseTokens.SWITCH_OFF,
                InfuseTokens.SWITCH_OFF_FOCUSED, InfuseTokens.SWITCH_OFF_FOCUSED,
            )
            isFocusable = true
            styleInfuseControl(normalColor = Color.TRANSPARENT, cornerDp = 14f, scale = InfuseTokens.WIDE_ROW_SCALE)
            setOnClickListener { service?.playlistManager?.toggleStats() }
        }.also { statsCard.addView(it, fullRow()) }
        val detailsCard = rightColumn.addCard(R.string.tv_infuse_track_details)
        trackDetails = column().also { detailsCard.addView(it, fullRow(6)) }
    }

    private fun buildTracks(type: TrackType) {
        val audio = type == TrackType.AUDIO
        leftColumn.addView(heading(if (audio) R.string.tv_infuse_audio_tracks else R.string.tv_infuse_subtitle_tracks), fullRow())
        leftColumn.addView(tracks, fullRow(10))

        val delayCard = rightColumn.addCard()
        val header = row().apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(heading(if (audio) R.string.audio_delay else R.string.spu_delay),
                LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            delayLabel = label("").apply {
                typeface = Typeface.MONOSPACE
                setTextColor(InfuseTokens.ACCENT_ICE)
                background = glass(14, 0x267EB6FF)
                gravity = Gravity.CENTER
                minWidth = px(86)
                setPaddingRelative(px(10), px(3), px(10), px(3))
            }.also { addView(it) }
        }
        delayCard.addView(header, fullRow())
        delayButtons = listOf(
            pill(R.string.tv_infuse_delay_minus) { adjustDelay(type, -50_000L) },
            pill(R.string.tv_infuse_delay_reset) { adjustDelay(type, null) },
            pill(R.string.tv_infuse_delay_plus) { adjustDelay(type, 50_000L) },
        )
        delayCard.addButtons(delayButtons)
        val tools = rightColumn.addCard(if (audio) R.string.tv_infuse_audio_tools else R.string.tv_infuse_more_actions)
        tools.addButtons(if (audio) listOf(
            pill(R.string.equalizer) { player?.showEqualizer() },
            pill(R.string.tv_infuse_sync_calibration) { leavePanel { delayDelegate.showAudioDelaySetting() } },
        ) else listOf(
            pill(R.string.tv_infuse_download) { player?.overlayDelegate?.downloadSubtitles() },
            pill(R.string.tv_infuse_local_subs) { player?.overlayDelegate?.pickSubtitles() },
            pill(R.string.tv_hud_subtitle_style, ::showSubtitleStyle),
        ))
    }

    private fun buildVideo() {
        val speedCard = leftColumn.addCard()
        speedButtons = TvPlaybackSpeedPresets.associateWith { rate ->
            pill(tvRateLabel(rate)) { setSpeed(rate) }
        }
        scopeButtons = linkedMapOf(
            false to pill(R.string.playback_speed_this_video) { setScope(false) },
            true to pill(R.string.playback_speed_all_videos) { setScope(true) },
        )
        speedCard.addView(row().apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(heading(R.string.tv_infuse_speed), LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            scopeButtons.values.forEach { button ->
                addView(button, LayoutParams(px(94), px(26)).apply { marginStart = px(8) })
            }
        }, fullRow())
        speedCard.addButtons(speedButtons.values)
        streamWarning = label(context.getText(R.string.warning_stream_speed)).apply { isVisible = false }
            .also { speedCard.addView(it, fullRow(6)) }

        val aspectCard = leftColumn.addCard(R.string.tv_hud_aspect_description)
        val primary = listOf(ScaleType.SURFACE_BEST_FIT, ScaleType.SURFACE_FIT_SCREEN, ScaleType.SURFACE_FILL,
            ScaleType.SURFACE_16_9, ScaleType.SURFACE_4_3, ScaleType.SURFACE_235_1)
        val order = primary + TvAspectRatioOrder.filterNot(primary::contains)
        aspectButtons = order.associateWith { scale ->
            pill(scale.aspectRatioLabel(context)) {
                if (!opening) player?.setTvPanelScale(scale)
                render(updateTracks = false)
            }
        }
        aspectButtons.values.chunked(6).forEach { aspectCard.addButtons(it) }

        val controls = rightColumn.addCard(R.string.tv_infuse_playback_controls)
        chapters = pill(R.string.chapters) { player?.showTvPanelChapters() }
        queue = pill(R.string.tv_infuse_queue) { leavePanel { overlayDelegate.togglePlaylist() } }
        repeat = pill(R.string.ab_repeat) { leavePanel { overlayDelegate.startTvAbRepeat() } }
        more = pill(R.string.tv_infuse_more) { leavePanel { showAdvancedOptions() } }
        val actions = listOfNotNull(
            chapters, pill(R.string.tv_infuse_video_bookmarks) { player?.showTvVideoBookmarks() },
            queue, repeat,
            pill(R.string.tv_infuse_fine_speed) { player?.showTvPanelSpeed() },
            pill(R.string.track_video) { player?.overlayDelegate?.showTracks(TrackType.VIDEO) },
            more,
        )
        actions.chunked(2).forEach { controls.addButtons(it, columns = 2) }
    }

    private fun showSubtitleStyle() {
        val host = player ?: return
        if (styleDialog?.isShowing == true) return
        val origin = findFocus()
        val intent = Intent(Intent.ACTION_VIEW).setClassName(host, TV_PLAYER_PREFERENCE_ACTIVITY)
            .addFlags(Intent.FLAG_ACTIVITY_NO_USER_ACTION)
            .putExtra(EXTRA_PREF_END_POINT, R.xml.preferences_subtitles)
        val dialog = TvModalDialog(host, 620)
        val dialogContext = dialog.contentInflater.context
        val cancel = dialogContext.tvModalButton(android.R.string.cancel) { dialog.dismiss() }
        val settings = dialogContext.tvModalButton(R.string.tv_hud_open_settings) {
            dialog.dismiss()
            try {
                host.openPlayerSettings(intent)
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
                renderInfo()
            }
            TvInfuseSection.Audio, TvInfuseSection.Subtitles -> {
                val audio = section == TvInfuseSection.Audio
                val type = if (audio) TrackType.AUDIO else TrackType.SPU
                val selected = if (audio) playback?.audioTrack else playback?.spuTrack
                if (updateTracks || trackOwner != (type to playback?.currentMediaLocation)) {
                    renderTracks(playback, type)
                }
                trackRows.forEach { (item, button) ->
                    button.isChecked = item.id == selected
                    button.isSelected = button.isChecked
                }
                val delay = if (opening || playback == null) 0L else if (audio) playback.audioDelay else playback.spuDelay
                delayLabel?.updateText(context.getString(R.string.tv_infuse_delay_value, delay / 1000L))
                val enabled = !opening && selected != "-1" && trackRows.values.any { it.isChecked }
                delayButtons.forEach { it.setAvailable(enabled) }
            }
            TvInfuseSection.Video -> {
                val preset = playback?.let { matchingTvSpeedPreset(it.rate) }
                speedButtons.forEach { (rate, button) -> button.isSelected = rate == preset }
                val globalScope = playback?.let { speedPreferences.isGlobal }
                scopeButtons.forEach { (global, button) -> button.isSelected = global == globalScope }
                val scale = playback?.mediaplayer?.videoScale
                aspectButtons.forEach { (ratio, button) -> button.isSelected = ratio == scale }
                streamWarning?.isVisible = playback != null && playback.rate > 1f && isSchemeStreaming(playback.currentMediaLocation)
                if (updateTracks || opening) chapters?.setAvailable(!opening && (playback?.getChapters(-1)?.size ?: 0) > 1)
                queue?.setAvailable(playback?.hasPlaylist() == true)
                repeat?.setAvailable(!opening && playback?.isSeekable == true)
            }
        }
    }

    private fun View.setAvailable(available: Boolean) {
        if (!available && hasFocus()) focusTab(section)
        isEnabled = available
        isFocusable = available
    }

    private fun renderInfo() {
        val previous = renderedInfo
        if (previous === details) return
        renderedInfo = details
        mediaTitle?.updateText(details.title)
        mediaPath?.updateText(details.path)
        mediaPath?.contentDescription = "${context.getString(R.string.tv_infuse_media_path)} · ${details.path}"
        videoBadges?.setBadges(
            if (details.width > 0 && details.height > 0) "${details.width}×${details.height}" else null,
            details.videoCodec,
            details.frameRate?.let { String.format("%.3f fps", it) },
            details.bitrate.takeIf { it > 0 }?.let { context.getString(R.string.tv_hud_bitrate, it / 1_000_000.0) },
        )
        audioBadges?.setBadges(details.audioFormat, details.audioSampleRate.takeIf { it > 0 }?.let { "$it Hz" })
        if (previous?.trackDetails == details.trackDetails) return
        trackDetails?.apply {
            val focusedIndex = indexOfChild(focusedChild)
            if (focusedIndex >= 0) stats?.requestDrawerFocus()
            removeAllViews()
            if (details.trackDetails.isEmpty()) {
                addView(label(context.getText(if (opening) R.string.loading else R.string.tv_tracks_empty)), fullRow())
            }
            details.trackDetails.forEachIndexed { index, description ->
                if (index > 0) addView(View(context).apply { setBackgroundColor(0x18FFFFFF) },
                    LayoutParams(LayoutParams.MATCH_PARENT, px(1)))
                addView(label(description).apply {
                    isFocusable = true
                    textSize = 13f
                    setPaddingRelative(px(6), px(7), px(6), px(7))
                    styleInfuseControl(normalColor = Color.TRANSPARENT, cornerDp = 12f, scale = InfuseTokens.WIDE_ROW_SCALE)
                }, fullRow())
            }
            if (focusedIndex >= 0) getChildAt(focusedIndex)?.takeIf { it.isFocusable }?.requestDrawerFocus()
        }
    }

    private fun renderTracks(playback: PlaybackService?, type: TrackType) {
        val audio = type == TrackType.AUDIO
        val owner = type to playback?.currentMediaLocation
        val entries = if (opening || playback == null) emptyList() else buildList {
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
            if (focusedId != null) focusTab(section)
            tracks.removeAllViews()
            trackRows.clear()
            trackOwner = owner
            entries.forEachIndexed { index, item ->
                CheckedTextView(context).apply {
                    text = item.label
                    textSize = 15f
                    gravity = Gravity.CENTER_VERTICAL
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                    setPaddingRelative(px(12), px(3), px(12), px(3))
                    checkMarkDrawable = context.getDrawable(R.drawable.tv_player_track_check)
                    // The check and its disc use distinct colors in the vector.
                    checkMarkTintList = null
                    minHeight = px(42)
                    isFocusable = true
                    background = choiceBackground(corner = 14)
                    setTextColor(InfuseSurfaceDrawables.controlText())
                    InfuseFocusAnimator.bindControlLift(this, row = true, scale = InfuseTokens.WIDE_ROW_SCALE)
                    setOnClickListener {
                        val current = service
                        if (isOpen && !opening && current != null && trackRows[item] === this && trackOwner == owner &&
                            current.currentMediaLocation == owner.second) {
                            player?.overlayDelegate?.selectTrack(item.id, type)
                            render(updateTracks = true)
                        }
                    }
                    tracks.addView(this, fullRow(if (index > 0) 8 else 0))
                    trackRows[item] = this
                }
            }
            if (entries.isEmpty()) {
                val message = when {
                    opening -> R.string.loading
                    audio -> R.string.tv_hud_no_tracks
                    else -> R.string.tv_tracks_empty
                }
                tracks.addView(label(context.getText(message)), fullRow())
            }
            if (focusedId != null) {
                (trackRows.entries.firstOrNull { it.key.id == focusedId }?.value ?: tabs.getValue(section)).requestDrawerFocus()
            }
        }
    }

    private fun adjustDelay(type: TrackType, change: Long?) {
        val playback = service ?: return
        if (opening || trackOwner != (type to playback.currentMediaLocation)) return
        if (type == TrackType.AUDIO) {
            if (playback.audioTrack != "-1") playback.setAudioDelay(change?.let { playback.audioDelay + it } ?: 0L)
        } else if (playback.spuTrack != "-1") playback.setSpuDelay(change?.let { playback.spuDelay + it } ?: 0L)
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

    private fun viewport(content: LinearLayout) = object : ScrollView(context) {
        init {
            isFocusable = false
            descendantFocusability = FOCUS_AFTER_DESCENDANTS
            isVerticalScrollBarEnabled = false
            clipTvScrollViewport()
            setPaddingRelative(px(8), px(8), px(8), px(8))
            addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }

        override fun computeScrollDeltaToGetChildRectOnScreen(rect: Rect): Int {
            // ScrollView normally reveals only the text bounds, cutting off the lifted focus ring.
            val top = rect.top - paddingTop
            val bottom = rect.bottom + paddingBottom
            return when {
                top < scrollY || bottom - top > height -> top - scrollY
                bottom > scrollY + height -> bottom - scrollY - height
                else -> 0
            }
        }
    }

    private fun glass(corner: Int, fill: Int, border: Int = Color.TRANSPARENT) = GradientDrawable().apply {
        cornerRadius = px(corner).toFloat()
        setColor(fill)
        if (border != Color.TRANSPARENT) setStroke(px(1), border)
    }

    private fun choiceBackground(corner: Int = 24, transparent: Boolean = false) = StateListDrawable().apply {
        addState(intArrayOf(-android.R.attr.state_enabled), surfaces.disabledSurface(corner.toFloat()))
        addState(intArrayOf(android.R.attr.state_focused, android.R.attr.state_selected),
            surfaces.focusBar(corner.toFloat()).apply { setStroke(px(1), 0x807EB6FF.toInt()) })
        addState(intArrayOf(android.R.attr.state_focused), surfaces.focusBar(corner.toFloat()))
        addState(intArrayOf(android.R.attr.state_selected), glass(corner, 0x387EB6FF, 0x807EB6FF.toInt()))
        addState(intArrayOf(), glass(corner, if (transparent) Color.TRANSPARENT else 0x12FFFFFF))
    }

    private fun heading(id: Int) = label(context.getText(id)).apply {
        textSize = 15f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(Color.WHITE)
        includeFontPadding = false
    }

    private fun LinearLayout.addCard(title: Int? = null) = column().also { card ->
        card.background = glass(16, 0x10FFFFFF, 0x1CFFFFFF)
        val vertical = px(if (section == TvInfuseSection.Video) 7 else 9)
        card.setPaddingRelative(px(12), vertical, px(12), vertical)
        if (title != null) card.addView(heading(title), fullRow())
        addView(card, fullRow(if (childCount == 0) 0 else 8))
    }

    private fun LinearLayout.addButtons(views: Collection<View>, columns: Int = views.size) {
        val compact = section == TvInfuseSection.Video
        val rail = row().apply {
            isBaselineAligned = false
            weightSum = columns.toFloat()
            views.forEachIndexed { index, view ->
                addView(view, LayoutParams(0, px(if (compact) 32 else 36), 1f).apply {
                    if (index > 0) marginStart = px(8)
                    if (index == views.size - 1 && views.size < columns) marginEnd = px(8)
                })
            }
        }
        addView(rail, fullRow(if (compact) 6 else 8))
    }

    private fun pill(id: Int, action: () -> Unit) = pill(context.getText(id), action)

    private fun pill(title: CharSequence, action: () -> Unit) = TextView(context).apply {
        text = title
        gravity = Gravity.CENTER
        textSize = 13f
        includeFontPadding = false
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
        setPaddingRelative(px(3), 0, px(3), 0)
        isFocusable = true
        background = choiceBackground()
        setTextColor(InfuseSurfaceDrawables.controlText())
        InfuseFocusAnimator.bindControlLift(this)
        setOnClickListener { if (isOpen && isEnabled) action() }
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
