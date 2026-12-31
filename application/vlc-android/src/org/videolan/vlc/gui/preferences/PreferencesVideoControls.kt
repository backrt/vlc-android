/*
 * *************************************************************************
 *  PreferencesVideoControls.java
 * **************************************************************************
 *  Copyright © 2016 VLC authors and VideoLAN
 *
 *  This program is free software; you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation; either version 2 of the License, or
 *  (at your option) any later version.
 *
 *  This program is distributed in the hope that it will be useful,
 *  but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *  GNU General Public License for more details.
 *
 *  You should have received a copy of the GNU General Public License
 *  along with this program; if not, write to the Free Software
 *  Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston MA 02110-1301, USA.
 *  ***************************************************************************
 */

package org.videolan.vlc.gui.preferences

import android.content.SharedPreferences
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.widget.SwitchCompat
import androidx.core.os.bundleOf
import androidx.core.content.getSystemService
import androidx.preference.CheckBoxPreference
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceGroup
import androidx.preference.PreferenceGroupAdapter
import androidx.preference.PreferenceScreen
import androidx.preference.PreferenceViewHolder
import androidx.recyclerview.widget.RecyclerView
import org.videolan.libvlc.util.AndroidUtil
import org.videolan.resources.AndroidDevices
import org.videolan.tools.ENABLE_BRIGHTNESS_GESTURE
import org.videolan.tools.ENABLE_DOUBLE_TAP_PLAY
import org.videolan.tools.ENABLE_DOUBLE_TAP_SEEK
import org.videolan.tools.ENABLE_FASTPLAY
import org.videolan.tools.ENABLE_SCALE_GESTURE
import org.videolan.tools.ENABLE_SWIPE_SEEK
import org.videolan.tools.ENABLE_VOLUME_GESTURE
import org.videolan.tools.FASTPLAY_SPEED
import org.videolan.tools.KEY_AUDIO_BOOST
import org.videolan.tools.KEY_VIDEO_DOUBLE_TAP_JUMP_DELAY
import org.videolan.tools.KEY_VIDEO_JUMP_DELAY
import org.videolan.tools.KEY_VIDEO_LONG_JUMP_DELAY
import org.videolan.tools.LOCK_USE_SENSOR
import org.videolan.tools.POPUP_KEEPSCREEN
import org.videolan.tools.SCREENSHOT_MODE
import org.videolan.tools.Settings
import org.videolan.tools.VIDEO_HUD_TIMEOUT
import org.videolan.tools.coerceInOrDefault
import org.videolan.tools.readableString
import org.videolan.vlc.R
import org.videolan.vlc.gui.insetTvModalScroll
import org.videolan.vlc.gui.video.VideoPlayerActivity
import org.videolan.vlc.gui.tvUiConfiguration
import org.videolan.vlc.gui.view.drawerPx
import org.videolan.vlc.gui.tv.infuse.InfuseSurfaceDrawables
import org.videolan.vlc.gui.tv.infuse.InfuseTokens
import org.videolan.vlc.gui.tv.infuse.tvPalette
import org.videolan.vlc.gui.view.drawerRowChrome

class PreferencesVideoControls : BasePreferenceFragment(), SharedPreferences.OnSharedPreferenceChangeListener  {

    private val inTvDrawer get() = arguments?.getBoolean(ARG_TV_DRAWER) == true

    override fun onGetLayoutInflater(savedInstanceState: Bundle?): LayoutInflater {
        val inflater = super.onGetLayoutInflater(savedInstanceState)
        if (!inTvDrawer) return inflater
        val context = ContextThemeWrapper(inflater.context, R.style.Theme_CineVault_Tv_BottomSheet)
        context.applyOverrideConfiguration(requireActivity().tvUiConfiguration())
        return inflater.cloneInContext(context)
    }

    override fun onCreatePreferences(bundle: Bundle?, s: String?) {
        super.onCreatePreferences(bundle, s)
        if (inTvDrawer) installTvSwitches(preferenceScreen)
    }

    private fun installTvSwitches(group: PreferenceGroup) {
        for (index in 0 until group.preferenceCount) {
            when (val pref = group.getPreference(index)) {
                is PreferenceGroup -> installTvSwitches(pref)
                is CheckBoxPreference -> pref.widgetLayoutResource = R.layout.tv_drawer_preference_switch
            }
        }
    }

    override fun onCreateAdapter(preferenceScreen: PreferenceScreen): RecyclerView.Adapter<*> {
        if (!inTvDrawer) return super.onCreateAdapter(preferenceScreen)
        return TvDrawerAdapter(preferenceScreen)
    }

    internal class TvDrawerAdapter(screen: PreferenceScreen) : PreferenceGroupAdapter(screen) {
        override fun onBindViewHolder(holder: PreferenceViewHolder, position: Int) {
            super.onBindViewHolder(holder, position)
            val row = holder.itemView
            val context = row.context
            val preference = getItem(position) ?: return
            val category = preference is PreferenceCategory
            val palette = context.tvPalette
            if (!category) {
                // Re-evaluate dependencies on every AndroidX rebind, including recycled rows.
                row.isEnabled = preference.isEnabled && preference.isSelectable
                row.drawerRowChrome()
                row.isFocusable = row.isEnabled
                (row.layoutParams as? ViewGroup.MarginLayoutParams)?.bottomMargin = context.drawerPx(InfuseTokens.MENU_ROW_GAP_DP)
            }
            val title = holder.findViewById(android.R.id.title) as? TextView
            val summary = holder.findViewById(android.R.id.summary) as? TextView
            title?.textSize = if (category) 14f else 16f
            summary?.textSize = 13f
            fun updateInk(focused: Boolean) {
                title?.setTextColor(when {
                    category -> context.getColor(R.color.tv_player_copper)
                    !row.isEnabled -> palette.disabledPrimary
                    focused -> palette.focusOuter
                    else -> palette.primary
                })
                summary?.setTextColor(when {
                    !category && !row.isEnabled -> palette.disabledSecondary
                    focused -> palette.focusOuter
                    else -> palette.secondary
                })
            }
            updateInk(row.isFocused && !category)
            if (!category) {
                val lift = row.onFocusChangeListener
                row.onFocusChangeListener = View.OnFocusChangeListener { view, focused ->
                    updateInk(focused)
                    lift?.onFocusChange(view, focused)
                }
            }
            (holder.findViewById(android.R.id.checkbox) as? SwitchCompat)?.apply {
                isFocusable = false
                isEnabled = row.isEnabled
                val surfaces = InfuseSurfaceDrawables(context)
                thumbTintList = surfaces.switchThumb(context.getColor(R.color.tv_player_text_muted),
                    context.getColor(R.color.tv_player_copper))
                trackTintList = surfaces.switchTrack(context.getColor(R.color.tv_player_glass_focus),
                    context.getColor(R.color.tv_player_glass_pressed))
            }
        }
    }

    override fun getXml() = R.xml.preferences_video_controls

    override fun getTitleId() = R.string.controls_prefs_category

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val audioBoostPref = findPreference<CheckBoxPreference>(KEY_AUDIO_BOOST)
        val volumeGesturePref = findPreference<CheckBoxPreference>(ENABLE_VOLUME_GESTURE)
        findPreference<Preference>(POPUP_KEEPSCREEN)?.isVisible = !AndroidUtil.isOOrLater
        audioBoostPref?.isVisible = !AndroidDevices.isAndroidTv
        findPreference<Preference>(ENABLE_DOUBLE_TAP_SEEK)?.isVisible = !AndroidDevices.isAndroidTv
        findPreference<Preference>(ENABLE_DOUBLE_TAP_PLAY)?.isVisible = !AndroidDevices.isAndroidTv
        findPreference<Preference>(ENABLE_SCALE_GESTURE)?.isVisible = !AndroidDevices.isAndroidTv
        findPreference<Preference>(ENABLE_SWIPE_SEEK)?.isVisible = !AndroidDevices.isAndroidTv
        findPreference<Preference>(ENABLE_FASTPLAY)?.isVisible = !AndroidDevices.isAndroidTv
        findPreference<Preference>(FASTPLAY_SPEED)?.isVisible = !AndroidDevices.isAndroidTv
        findPreference<Preference>(SCREENSHOT_MODE)?.isVisible =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && !AndroidDevices.isAndroidTv
        volumeGesturePref?.isVisible = AndroidDevices.hasTsp
        findPreference<Preference>(ENABLE_BRIGHTNESS_GESTURE)?.isVisible = AndroidDevices.hasTsp
        findPreference<Preference>(POPUP_KEEPSCREEN)?.isVisible = !AndroidDevices.isAndroidTv && !AndroidUtil.isOOrLater
        findPreference<Preference>(KEY_VIDEO_DOUBLE_TAP_JUMP_DELAY)?.title = getString(if (AndroidDevices.isAndroidTv) R.string.video_key_jump_delay else R.string.video_double_tap_jump_delay)
        findPreference<Preference>(LOCK_USE_SENSOR)?.isVisible = !AndroidDevices.isAndroidTv

        updateHudTimeoutSummary()
        updateFastplaySpeedSummary()
        val audiomanager = requireActivity().getSystemService<AudioManager>()!!
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP || audiomanager.isVolumeFixed) {
            audioBoostPref?.isChecked = false
            audioBoostPref?.isEnabled = false
            audioBoostPref?.summary = getString(R.string.system_volume_disabled, audioBoostPref?.summary)
            volumeGesturePref?.isChecked = false
            volumeGesturePref?.isEnabled = false
            volumeGesturePref?.summary = getString(R.string.system_volume_disabled, volumeGesturePref?.summary)
        }

    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        if (inTvDrawer) {
            view.background = null
            listView.background = null
            listView.itemAnimator = null
            listView.insetTvModalScroll()
            setDivider(null)
        }
    }

    private fun updateHudTimeoutSummary() {
        when (Settings.videoHudDelay) {
            -1 -> findPreference<Preference>(VIDEO_HUD_TIMEOUT)?.summary = getString(R.string.timeout_infinite)
            else -> findPreference<Preference>(VIDEO_HUD_TIMEOUT)?.summary =  getString(R.string.video_hud_timeout_summary, Settings.videoHudDelay.toString())
        }
    }

    private fun updateFastplaySpeedSummary() {
        findPreference<Preference>(FASTPLAY_SPEED)?.summary = String.format("%sx", Settings.fastplaySpeed.readableString())
    }

    override fun onStart() {
        super.onStart()
        preferenceScreen.sharedPreferences!!.registerOnSharedPreferenceChangeListener(this)
    }

    override fun onStop() {
        super.onStop()
        preferenceScreen.sharedPreferences!!
                .unregisterOnSharedPreferenceChangeListener(this)
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        if (sharedPreferences == null || key == null) return
        (activity as? VideoPlayerActivity)?.onChangedControlSetting(key)
        when (key) {
            VIDEO_HUD_TIMEOUT -> {
                Settings.videoHudDelay = sharedPreferences.getInt(VIDEO_HUD_TIMEOUT, 4).coerceInOrDefault(1, 15, -1)
                updateHudTimeoutSummary()
            }
            KEY_VIDEO_JUMP_DELAY -> {
                Settings.videoJumpDelay = sharedPreferences.getInt(KEY_VIDEO_JUMP_DELAY, 10)
            }
            KEY_VIDEO_LONG_JUMP_DELAY -> {
                Settings.videoLongJumpDelay = sharedPreferences.getInt(KEY_VIDEO_LONG_JUMP_DELAY, 20)
            }
            KEY_VIDEO_DOUBLE_TAP_JUMP_DELAY -> {
                Settings.videoDoubleTapJumpDelay = sharedPreferences.getInt(KEY_VIDEO_DOUBLE_TAP_JUMP_DELAY, 20)
            }
            FASTPLAY_SPEED -> {
                Settings.fastplaySpeed = sharedPreferences.getInt(FASTPLAY_SPEED, 20) / 10f
                updateFastplaySpeedSummary()
            }
        }
    }
    companion object {
        private const val ARG_TV_DRAWER = "tv_playback_controls_drawer"

        internal fun newTvDrawerInstance() = PreferencesVideoControls().apply {
            arguments = bundleOf(ARG_TV_DRAWER to true)
        }
    }
}
