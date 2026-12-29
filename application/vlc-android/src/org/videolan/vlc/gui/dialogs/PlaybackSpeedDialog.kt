/**
 * **************************************************************************
 * PickTimeFragment.java
 * ****************************************************************************
 * Copyright © 2015 VLC authors and VideoLAN
 *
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
 * ***************************************************************************
 */
package org.videolan.vlc.gui.dialogs

import android.annotation.SuppressLint
import android.os.Bundle
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.SeekBar
import androidx.core.view.isInvisible
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import com.google.android.material.bottomsheet.BottomSheetBehavior
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.tools.Settings
import org.videolan.tools.formatRateString
import org.videolan.vlc.R
import org.videolan.vlc.databinding.DialogPlaybackSpeedBinding
import org.videolan.vlc.gui.helpers.OnRepeatListenerKey
import org.videolan.vlc.gui.helpers.OnRepeatListenerTouch
import org.videolan.vlc.gui.video.VideoPlayerActivity
import org.videolan.vlc.media.PlaylistManager
import org.videolan.vlc.util.isSchemeStreaming

class PlaybackSpeedDialog : PlaybackBottomSheetDialogFragment() {

    private lateinit var speedPreferences: PlaybackSpeedPreferences
    private var forVideo = false
    private var phoneView: DialogPlaybackSpeedBinding? = null
    private var tvView: TvPlaybackSpeedView? = null
    private var phoneTextColor = 0

    override val cinemaTvDialog = true
    override val floatingTvPanel = true

    private val valueAccentColor: Int
        get() = TypedValue().also {
            requireActivity().theme.resolveAttribute(R.attr.colorPrimary, it, true)
        }.data

    private val seekBarListener = object : SeekBar.OnSeekBarChangeListener {
        override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
            if (!fromUser || playbackService?.currentMediaWrapper == null) return
            val rate = if (tvView != null) tvPlaybackSpeedAtProgress(progress) else mobilePlaybackSpeedAtProgress(progress)
            changeSpeedTo(rate, fromSlider = true)
        }

        override fun onStartTrackingTouch(seekBar: SeekBar) = Unit
        override fun onStopTrackingTouch(seekBar: SeekBar) = Unit
    }

    override fun initialFocusedView(): View = tvView?.initialControl ?: requireNotNull(phoneView).playbackSpeedValue

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        forVideo = if (useCinemaTvDialog) requireActivity() is VideoPlayerActivity else PlaylistManager.showAudioPlayer.value == false
        speedPreferences = PlaybackSpeedPreferences(Settings.getInstance(requireActivity()), forVideo)

        if (useCinemaTvDialog) {
            val drawer = TvPlaybackSpeedView(
                inflater.context,
                forVideo,
                onDismiss = ::dismiss,
                onScope = ::setSpeedScope,
                onAdjust = { step ->
                    playbackService?.rate?.let {
                        changeSpeedTo(tvPlaybackSpeedAtProgress(progressForTvPlaybackSpeed(it) + step))
                    }
                },
                onSpeed = { changeSpeedTo(it) },
            )
            tvView = drawer
            drawer.slider.setOnSeekBarChangeListener(seekBarListener)
            renderSpeed()
            return drawer
        }

        val binding = DialogPlaybackSpeedBinding.inflate(inflater, container, false)
        phoneView = binding
        binding.playbackSpeedSeek.setOnSeekBarChangeListener(seekBarListener)
        binding.playbackSpeedValue.setOnClickListener {
            val service = playbackService ?: return@setOnClickListener
            if (service.rate != 1f && service.currentMediaWrapper != null) {
                changeSpeedTo(1f)
            }
        }
        val speedDown = View.OnClickListener { playbackService?.rate?.let { changeSpeedTo(it - 0.01f) } }
        val speedUp = View.OnClickListener { playbackService?.rate?.let { changeSpeedTo(it + 0.01f) } }
        binding.buttonSpeedMinus.setOnTouchListener(OnRepeatListenerTouch(clickListener = speedDown, listenerLifecycle = lifecycle))
        binding.buttonSpeedPlus.setOnTouchListener(OnRepeatListenerTouch(clickListener = speedUp, listenerLifecycle = lifecycle))
        binding.buttonSpeedMinus.setOnKeyListener(OnRepeatListenerKey(clickListener = speedDown, listenerLifecycle = lifecycle))
        binding.buttonSpeedPlus.setOnKeyListener(OnRepeatListenerKey(clickListener = speedUp, listenerLifecycle = lifecycle))
        binding.buttonSpeedMinus.setOnClickListener(speedDown)
        binding.buttonSpeedPlus.setOnClickListener(speedUp)
        binding.buttonSpeed08.setOnClickListener { changeSpeedTo(0.8f) }
        binding.buttonSpeed1.setOnClickListener { changeSpeedTo(1f) }
        binding.buttonSpeed125.setOnClickListener { changeSpeedTo(1.25f) }
        binding.buttonSpeed15.setOnClickListener { changeSpeedTo(1.5f) }
        binding.buttonSpeed2.setOnClickListener { changeSpeedTo(2f) }

        binding.toggleButton.check(if (speedPreferences.isGlobal) R.id.all_media else R.id.this_media)
        binding.toggleButton.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isChecked) setSpeedScope(checkedId == R.id.all_media)
        }
        binding.thisMedia.setText(if (forVideo) R.string.playback_speed_this_video else R.string.playback_speed_this_track)
        binding.allMedia.setText(if (forVideo) R.string.playback_speed_all_videos else R.string.playback_speed_all_tracks)
        binding.speedModeExplanation.text = speedExplanation()
        phoneTextColor = binding.playbackSpeedValue.currentTextColor

        dialog?.setCancelable(true)
        dialog?.setCanceledOnTouchOutside(true)
        return binding.root
    }

    private fun setSpeedScope(global: Boolean) = persistSpeed { media ->
        speedPreferences.changeScope(global) { media()?.getMetaString(MediaWrapper.META_SPEED) }
    }

    private fun speedExplanation(): String {
        val global = speedPreferences.isGlobal
        val message = when {
            global && tvView != null && forVideo -> R.string.tv_speed_all_videos
            global && tvView != null -> R.string.tv_speed_all_tracks
            global && forVideo -> R.string.playback_speed_explanation_all_videos
            global -> R.string.playback_speed_explanation_all_tracks
            forVideo -> R.string.playback_speed_explanation_one_video
            else -> R.string.playback_speed_explanation_one_track
        }
        if (!global || !speedPreferences.isIncognito) return getString(message)
        val gap = if (tvView != null) "\n" else "\n\n"
        return getString(message) + gap + getString(R.string.playback_speed_explanation_all_incognito)
    }

    override fun onServiceAvailable() = renderSpeed()

    override fun onMediaChanged() = renderSpeed()

    private fun changeSpeedTo(rate: Float, fromSlider: Boolean = false) {
        if (rate !in MinimumPlaybackSpeed..MaximumPlaybackSpeed) return
        persistSpeed(fromSlider) { media ->
            speedPreferences.saveRate(rate) { media()?.setStringMeta(MediaWrapper.META_SPEED, it) }
        }
    }

    private fun persistSpeed(fromSlider: Boolean = false, change: suspend (() -> MediaWrapper?) -> Float?) {
        val service = playbackService ?: return
        val media = service.currentMediaWrapper ?: return
        if (view == null) return
        viewLifecycleOwner.lifecycleScope.launch {
            val rate = change { if (media.id > 0) media else service.medialibrary.getMedia(media.uri) }
            if (view?.isAttachedToWindow != true || playbackService !== service || service.currentMediaWrapper !== media) {
                return@launch
            }
            rate?.let { service.setRate(it, true) }
            renderSpeed(fromSlider)
        }
    }

    private fun renderSpeed(fromSlider: Boolean = false) {
        val rate = playbackService?.rate?.takeIf { it in MinimumPlaybackSpeed..MaximumPlaybackSpeed } ?: 1f
        val warning = rate > 1f && isSchemeStreaming(playbackService?.currentMediaLocation)
        tvView?.let { drawer ->
            if (!fromSlider) drawer.slider.progress = progressForTvPlaybackSpeed(rate)
            drawer.render(rate, speedPreferences.isGlobal, speedExplanation(), warning)
        }
        phoneView?.let { binding ->
            if (!fromSlider) binding.playbackSpeedSeek.progress = progressForMobilePlaybackSpeed(rate)
            binding.playbackSpeedValue.text = rate.formatRateString()
            binding.playbackSpeedValue.setTextColor(if (rate == 1f) phoneTextColor else valueAccentColor)
            binding.speedModeExplanation.text = speedExplanation()
            binding.streamWarning.isInvisible = !warning
        }
    }

    override fun onDestroyView() {
        tvView = null
        phoneView = null
        super.onDestroyView()
    }

    override fun getDefaultState(): Int = BottomSheetBehavior.STATE_EXPANDED
    override fun allowRemote() = true
    override fun needToManageOrientation() = true

    companion object {
        const val TAG = "VLC/PlaybackSpeedDialog"

        fun newInstance(): PlaybackSpeedDialog = PlaybackSpeedDialog()
    }
}
