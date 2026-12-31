/*
 * ************************************************************************
 *  VideoDelayDelegate.kt
 * *************************************************************************
 * Copyright © 2020 VLC authors and VideoLAN
 * Author: Nicolas POMEPUY
 * This program is free software; you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston MA 02110-1301, USA.
 * **************************************************************************
 *
 *
 */

package org.videolan.vlc.gui.video

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.annotation.TargetApi
import android.content.res.ColorStateList
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.widget.ViewStubCompat
import androidx.core.animation.doOnEnd
import androidx.core.content.ContextCompat
import com.google.android.material.animation.ArgbEvaluatorCompat
import com.google.android.material.button.MaterialButton
import org.videolan.tools.AUDIO_DELAY_GLOBAL
import org.videolan.tools.Settings
import org.videolan.tools.putSingle
import org.videolan.tools.setGone
import org.videolan.tools.setInvisible
import org.videolan.tools.setVisible
import org.videolan.vlc.PlaybackService
import org.videolan.vlc.R
import org.videolan.vlc.gui.TvModalAction
import org.videolan.vlc.gui.addTvModalSection
import org.videolan.vlc.gui.tvModalRowInk
import org.videolan.vlc.gui.applyTvModalButton
import org.videolan.vlc.gui.tvModalActions
import org.videolan.vlc.gui.tvModalButton
import org.videolan.vlc.gui.tvModalColumn
import org.videolan.vlc.gui.tvUiContext
import org.videolan.vlc.gui.tv.glass.TvDialogBlurHelper
import org.videolan.vlc.gui.tv.infuse.InfuseSurfaceDrawables
import org.videolan.vlc.gui.view.drawerPx
import org.videolan.vlc.gui.view.drawerText
import org.videolan.vlc.gui.helpers.OnRepeatListenerKey
import org.videolan.vlc.gui.helpers.OnRepeatListenerTouch
import org.videolan.vlc.gui.helpers.UiTools
import org.videolan.vlc.gui.video.VideoPlayerActivity.Companion.KEY_BLUETOOTH_DELAY
import org.videolan.vlc.interfaces.IPlaybackSettingsController
import org.videolan.vlc.media.DelayValues
import org.videolan.vlc.util.isTalkbackIsEnabled

private const val DELAY_DEFAULT_VALUE = 50000L

/**
 * Delegate for delay management.
 *
 * @property player the player activity instance the delegate is attached to
 */
class VideoDelayDelegate(private val player: VideoPlayerActivity) : View.OnClickListener, IPlaybackSettingsController {
    var playbackSetting: IPlaybackSettingsController.DelayState = IPlaybackSettingsController.DelayState.OFF

    private var spuDelay = 0L
    private var audioDelay = 0L

    private lateinit var playbackSettingPlus: View
    private lateinit var playbackSettingMinus: View
    private lateinit var delayFirstButton: MaterialButton
    private lateinit var delaySecondButton: MaterialButton
    private lateinit var delayResetButton: MaterialButton
    private lateinit var delayInfoContainer: View
    private lateinit var delayInfo: TextView
    private lateinit var delayTitle: TextView
    private lateinit var delayContainer: View
    private lateinit var delayApplyAll: MaterialButton
    private lateinit var delayApplyBt: MaterialButton
    private lateinit var close: View

    /**
     * Instantiate all the views, set their click listeners and shows the view.
     */
    @SuppressLint("ClickableViewAccessibility")
    fun showDelayControls() {
        if (player.service == null) {
            playbackSetting = IPlaybackSettingsController.DelayState.OFF
            return
        }
        player.touchDelegate.clearTouchAction()
        if (!player.displayManager.isPrimary) player.overlayDelegate.showOverlayTimeout(VideoPlayerActivity.OVERLAY_INFINITE)
        player.overlayDelegate.info.setInvisible()
        val vsc = player.findViewById<ViewStubCompat>(R.id.player_overlay_settings_stub)
        if (vsc != null) {
            val controls = if (player.isTv) mountTvDelayControls(vsc) else vsc.inflate()
            playbackSettingPlus = controls.findViewById(R.id.player_delay_plus)
            playbackSettingMinus = controls.findViewById(R.id.player_delay_minus)
            delayFirstButton = controls.findViewById(R.id.delay_first_button)
            delaySecondButton = controls.findViewById(R.id.delay_second_button)
            delayResetButton = controls.findViewById(R.id.delay_reset_button)
            delayInfoContainer = controls.findViewById(R.id.delay_info_container)
            delayInfo = controls.findViewById(R.id.delay_textinfo)
            delayTitle = controls.findViewById(R.id.delay_title)
            delayContainer = controls.findViewById(R.id.delay_container)
            delayApplyAll = controls.findViewById(R.id.delay_apply_all)
            delayApplyBt = controls.findViewById(R.id.delay_apply_bt)
            close = controls.findViewById(R.id.close)

        }
        delayFirstButton.text = if (playbackSetting == IPlaybackSettingsController.DelayState.AUDIO) player.getString(R.string.audio_delay_start) else player.getString(R.string.subtitle_delay_first)
        delaySecondButton.text = if (playbackSetting == IPlaybackSettingsController.DelayState.AUDIO) player.getString(R.string.audio_delay_end) else player.getString(R.string.subtitle_delay_end)
        playbackSettingMinus.setOnClickListener(this)
        playbackSettingPlus.setOnClickListener(this)
        delayFirstButton.setOnClickListener(this)
        delaySecondButton.setOnClickListener(this)
        delayResetButton.setOnClickListener(this)
        delayApplyAll.setOnClickListener(this)
        delayApplyBt.setOnClickListener(this)
        close.setOnClickListener(this)
        playbackSettingMinus.setOnTouchListener(OnRepeatListenerTouch(clickListener = this, listenerLifecycle = player.lifecycle))
        playbackSettingPlus.setOnTouchListener(OnRepeatListenerTouch(clickListener = this, listenerLifecycle = player.lifecycle))
        playbackSettingMinus.setOnKeyListener(OnRepeatListenerKey(clickListener = this, listenerLifecycle = player.lifecycle))
        playbackSettingPlus.setOnKeyListener(OnRepeatListenerKey(clickListener = this, listenerLifecycle = player.lifecycle))
        playbackSettingMinus.setVisible()
        close.setVisible()
        playbackSettingPlus.setVisible()
        delayFirstButton.setVisible()
        delaySecondButton.setVisible()
        if (playbackSetting == IPlaybackSettingsController.DelayState.AUDIO && (player.audiomanager.isBluetoothA2dpOn || player.audiomanager.isBluetoothScoOn)) delayApplyBt.setVisible() else delayApplyBt.setGone()
        initPlaybackSettingInfo()
        if (playbackSetting == IPlaybackSettingsController.DelayState.AUDIO) delayApplyAll.setVisible() else delayApplyAll.setGone()
        if (player.displayManager.isPrimary) player.overlayDelegate.hideOverlay(fromUser = true, forceTalkback = true)
        playbackSettingPlus.requestFocus()
    }

    private fun mountTvDelayControls(stub: ViewStubCompat): View {
        val context = player.tvUiContext()
        val minus = context.tvModalButton(R.string.tv_delay_less) {}.apply {
            id = R.id.player_delay_minus
            contentDescription = context.getText(R.string.talkback_decrease_delay)
        }
        val plus = context.tvModalButton(R.string.tv_delay_more) {}.apply {
            id = R.id.player_delay_plus
            contentDescription = context.getText(R.string.talkback_increase_delay)
        }
        val first = MaterialButton(context).apply {
            id = R.id.delay_first_button
            setIconResource(R.drawable.ic_delay_done)
        }
        val second = MaterialButton(context).apply {
            id = R.id.delay_second_button
            setIconResource(R.drawable.ic_delay_done)
        }
        val reset = MaterialButton(context).apply {
            id = R.id.delay_reset_button
            setText(R.string.reset)
        }
        val applyAll = MaterialButton(context).apply {
            id = R.id.delay_apply_all
            setText(R.string.apply_to_all)
        }
        val applyBluetooth = MaterialButton(context).apply {
            id = R.id.delay_apply_bt
            setText(R.string.apply_to_bt)
        }
        val done = context.tvModalButton(R.string.tv_delay_apply) {}.apply { id = R.id.close }
        val panel = context.tvModalColumn().apply {
            background = InfuseSurfaceDrawables(context).playbackPanel()
            val pad = context.drawerPx(16)
            setPadding(pad, pad, pad, pad)
            addTvModalSection(context.drawerText("", 24f).apply { id = R.id.delay_title })
            val value = context.drawerText("", 28f, R.color.tv_player_copper).apply {
                id = R.id.delay_textinfo
                typeface = android.graphics.Typeface.MONOSPACE
                gravity = Gravity.CENTER
                background = InfuseSurfaceDrawables(context).groupedPanel(14f)
                minimumHeight = context.drawerPx(50)
            }
            addTvModalSection(LinearLayout(context).apply {
                id = R.id.delay_info_container
                gravity = Gravity.CENTER_VERTICAL
                addView(minus, LinearLayout.LayoutParams(context.drawerPx(100), ViewGroup.LayoutParams.WRAP_CONTENT))
                addView(value, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = context.drawerPx(8)
                    marginEnd = context.drawerPx(8)
                })
                addView(plus, LinearLayout.LayoutParams(context.drawerPx(100), ViewGroup.LayoutParams.WRAP_CONTENT))
            }, 12)
            addTvModalSection(context.tvModalActions(first, second, reset), 10)
            addTvModalSection(context.tvModalActions(applyAll, applyBluetooth), 8)
            addTvModalSection(context.tvModalActions(done), 8)
            minus.applyTvModalButton(TvModalAction.PRIMARY)
            plus.applyTvModalButton(TvModalAction.PRIMARY)
            done.applyTvModalButton(TvModalAction.PRIMARY)
        }
        val host = stub.parent as ViewGroup
        val index = host.indexOfChild(stub)
        val overlay = FrameLayout(context).apply {
            id = R.id.delay_container
            TvDialogBlurHelper.attach(player, this, video = true)
            addView(panel, FrameLayout.LayoutParams(context.drawerPx(500), ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER_VERTICAL or Gravity.END).apply { marginEnd = context.drawerPx(48) })
        }
        host.removeViewInLayout(stub)
        host.addView(overlay, index, stub.layoutParams.apply {
            width = ViewGroup.LayoutParams.MATCH_PARENT
            height = ViewGroup.LayoutParams.MATCH_PARENT
            (this as? ViewGroup.MarginLayoutParams)?.marginEnd = 0
        })
        return overlay
    }

    /**
     * Initialize the whole delay view state
     *
     */
    private fun initPlaybackSettingInfo() {
        player.overlayDelegate.initInfoOverlay()
        delayContainer.setVisible()
        val text: String
        val title = when (playbackSetting) {
            IPlaybackSettingsController.DelayState.AUDIO -> {
                text = "${player.service!!.audioDelay / 1000L} ms"
                player.getString(R.string.audio_delay)
            }
            IPlaybackSettingsController.DelayState.SUBS -> {
                text = "${player.service!!.spuDelay / 1000L} ms"
                player.getString(R.string.spu_delay)
            }
            else -> {
                text = "0"
                ""
            }
        }
        delayTitle.text = title
        delayInfo.text = text
    }

    /**
     * Click listener for all the views
     *
     * @param v the view that has been clicked
     */
    override fun onClick(v: View?) {
        when (v?.id) {
            R.id.player_delay_minus -> delayAudioOrSpu(-DELAY_DEFAULT_VALUE, delayState = playbackSetting)
            R.id.player_delay_plus -> delayAudioOrSpu(DELAY_DEFAULT_VALUE, delayState = playbackSetting)
            R.id.delay_first_button -> if (player.service?.playlistManager?.delayValue?.value?.start ?: -1L == -1L) {
                player.service?.playlistManager?.setDelayValue(System.currentTimeMillis(), true)
                if (player.service?.playlistManager?.delayValue?.value?.stop == -1L) delaySecondButton.requestFocus()
            } else {
                player.service?.playlistManager?.setDelayValue(-1L, true)
            }
            R.id.delay_second_button -> if (player.service?.playlistManager?.delayValue?.value?.stop ?: -1L == -1L) {
                player.service?.playlistManager?.setDelayValue(System.currentTimeMillis(), false)
                if (player.service?.playlistManager?.delayValue?.value?.start == -1L) delayFirstButton.requestFocus()
            } else {
                player.service?.playlistManager?.setDelayValue(-1L, false)
            }
            R.id.delay_reset_button -> {
                if (playbackSetting == IPlaybackSettingsController.DelayState.AUDIO) player.service?.setAudioDelay(0) else player.service?.setSpuDelay(0)
                delayInfo.text = "0 ms"
                player.service?.playlistManager?.resetDelayValues()
            }
            R.id.delay_apply_all -> {
                player.service?.let {
                    Settings.getInstance(player).putSingle(AUDIO_DELAY_GLOBAL, it.audioDelay)
                    UiTools.snacker(player, player.getString(R.string.audio_delay_global, "${it.audioDelay / 1000L}"))
                }
            }
            R.id.delay_apply_bt -> {
                player.service?.let {
                    Settings.getInstance(player).putSingle(KEY_BLUETOOTH_DELAY, it.audioDelay)
                    UiTools.snacker(player, player.getString(R.string.audio_delay_bt, "${it.audioDelay / 1000L}"))
                }
            }
            R.id.close -> endPlaybackSetting()

        }
    }

    /**
     * Delay audio or spu for the video
     *
     * @param delta the delay to set
     * @param fromCustom does the delay change come from the custom buttons? If so, the delay should always be added to the previous one
     */
    fun delayAudioOrSpu(delta: Long, fromCustom: Boolean = false, delayState: IPlaybackSettingsController.DelayState) {
        if (delayState == IPlaybackSettingsController.DelayState.OFF) return
        player.service?.let { service ->
            val currentDelay = if (delayState == IPlaybackSettingsController.DelayState.SUBS) service.spuDelay else service.audioDelay
            val delay = currentDelay + when {
                // Comes from plus or minus buttons. We try to round it if needed
                !fromCustom && currentDelay % delta != 0L -> delta - (currentDelay % delta)
                else -> delta
            }
            player.overlayDelegate.initInfoOverlay()
            if (delayState == IPlaybackSettingsController.DelayState.SUBS) service.setSpuDelay(delay) else service.setAudioDelay(delay)
            if (::delayTitle.isInitialized) delayTitle.text =
                player.getString(if (delayState == IPlaybackSettingsController.DelayState.SUBS) R.string.spu_delay else R.string.audio_delay)
            if (::delayInfo.isInitialized) delayInfo.text = "${delay / 1000L} ms"
            if (delayState == IPlaybackSettingsController.DelayState.SUBS) spuDelay = delay else audioDelay = delay
            if (!player.isPlaybackSettingActive) {
                playbackSetting = delayState
                showDelayControls()
            }
        }
    }


    /**
     * Set [playbackSetting] to the right value and shows the view
     *
     */
    override fun showAudioDelaySetting() {
        playbackSetting = IPlaybackSettingsController.DelayState.AUDIO
        showDelayControls()
    }

    /**
     * Set [playbackSetting] to the right value and shows the view
     *
     */
    override fun showSubsDelaySetting() {
        playbackSetting = IPlaybackSettingsController.DelayState.SUBS
        showDelayControls()
    }

    /**
     * Close the view and remove the listeners
     *
     */
    override fun endPlaybackSetting() {
        if (playbackSetting == IPlaybackSettingsController.DelayState.OFF) return
        playbackSetting = IPlaybackSettingsController.DelayState.OFF
        player.service?.let { service ->
            service.saveMediaMeta()
            service.playlistManager.delayValue.value = DelayValues()
        }
        if (::delayContainer.isInitialized) {
            playbackSettingMinus.setOnClickListener(null)
            playbackSettingPlus.setOnClickListener(null)
            delayFirstButton.setOnClickListener(null)
            delaySecondButton.setOnClickListener(null)
            close.setOnClickListener(null)
            delayContainer.setInvisible()
            player.overlayDelegate.overlayInfo.setInvisible()
            player.overlayDelegate.focusPlayPause()
        }
        if (player.isTv || player.isTalkbackIsEnabled()) player.overlayDelegate.showOverlay()
    }

    /**
     * Setup the delay values when the livedata has changed
     *
     * @param delayValues the new values for the delay
     * @param service the playback service instance
     */
    @TargetApi(Build.VERSION_CODES.JELLY_BEAN_MR1)
    fun delayChanged(delayValues: DelayValues, service: PlaybackService) {
        var hasChanged = false
        if (delayValues.start != -1L && delayValues.stop != -1L) {
            val oldDelay = if (playbackSetting == IPlaybackSettingsController.DelayState.SUBS) service.spuDelay else service.audioDelay
            delayAudioOrSpu(delayValues.start * 1000 - delayValues.stop * 1000, fromCustom = true, delayState = playbackSetting)
            hasChanged = oldDelay != if (playbackSetting == IPlaybackSettingsController.DelayState.SUBS) service.spuDelay else service.audioDelay
            service.playlistManager.delayValue.postValue(DelayValues())
        }
        if (!::delayFirstButton.isInitialized) return
        if (player.isTv) {
            listOf(delayFirstButton to delayValues.start, delaySecondButton to delayValues.stop).forEach { (button, time) ->
                button.isSelected = time != -1L
                val color = if (button.isSelected) R.color.tv_player_copper else R.color.tv_player_text_muted
                button.iconTint = player.tvModalRowInk(ContextCompat.getColor(player, color))
            }
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            val accent = R.color.orange500
            delayFirstButton.iconTint = ColorStateList.valueOf(if (delayValues.start == -1L) ContextCompat.getColor(player, R.color.grey400transparent) else ContextCompat.getColor(player, accent))
            delaySecondButton.iconTint = ColorStateList.valueOf(if (delayValues.stop == -1L) ContextCompat.getColor(player, R.color.grey400transparent) else ContextCompat.getColor(player, accent))
            val viewToAnime = if (delayValues.start == -1L && delayValues.stop != -1L) delayFirstButton else if (delayValues.start != -1L && delayValues.stop == -1L) delaySecondButton else if (hasChanged) delayInfoContainer else null
            viewToAnime?.let { button ->
                val rest = R.color.playerbackground
                val highlight = R.color.orange500focus
                val anim = ValueAnimator.ofObject(ArgbEvaluatorCompat(), ContextCompat.getColor(player, rest),
                    ContextCompat.getColor(player, highlight), ContextCompat.getColor(player, rest))
                anim.addUpdateListener {
                    button.backgroundTintList = ColorStateList.valueOf(it.animatedValue as Int)
                    if (viewToAnime == delayInfoContainer)
                        viewToAnime.background = ContextCompat.getDrawable(player, R.drawable.video_list_length_bg_opaque)
                }
                anim.doOnEnd {
                    val tint = R.color.player_delay_button_background_tint
                    button.backgroundTintList = ContextCompat.getColorStateList(player, tint)
                }
                anim.repeatCount = 1
                anim.interpolator = AccelerateDecelerateInterpolator()
                anim.duration = 500
                anim.startDelay = 500
                anim.start()

            }
        }
    }

}
