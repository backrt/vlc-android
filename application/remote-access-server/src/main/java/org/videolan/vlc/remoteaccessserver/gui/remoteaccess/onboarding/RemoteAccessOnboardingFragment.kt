/*
 * ************************************************************************
 *  RemoteAccessOnboardingFragment.kt
 * *************************************************************************
 * Copyright © 2025 VLC authors and VideoLAN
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

package org.videolan.vlc.remoteaccessserver.gui.remoteaccess.onboarding

import org.videolan.vlc.gui.tv.infuse.tvPalette
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.TextView
import android.view.accessibility.AccessibilityEvent
import androidx.fragment.app.Fragment
import androidx.core.view.allViews
import org.videolan.tools.Settings
import org.videolan.vlc.gui.applyTvModalAction
import org.videolan.vlc.gui.tvUiInflater
import org.videolan.vlc.gui.tv.infuse.styleInfusePanel
import org.videolan.vlc.remoteaccessserver.R
import org.videolan.vlc.util.isTalkbackIsEnabled

abstract class RemoteAccessOnboardingFragment: Fragment() {
    lateinit var onboardingFragmentListener: OnboardingFragmentListener
    abstract fun getDefaultViewForTalkback(): View

    override fun onGetLayoutInflater(savedInstanceState: Bundle?): LayoutInflater {
        val inflater = super.onGetLayoutInflater(savedInstanceState)
        return if (Settings.showTvUi) requireActivity().tvUiInflater(inflater) else inflater
    }

    override fun onStart() {
        super.onStart()
        if (!Settings.showTvUi) return
        val body = requireView()
        body.background = null
        val palette = body.context.tvPalette
        if (palette.isLight) body.allViews.filterIsInstance<TextView>().forEach {
            if (it.id != R.id.otpDevice && it.id != R.id.otpBrowser) it.setTextColor(palette.primary)
        }
        (getDefaultViewForTalkback() as TextView).apply {
            textSize = 30f
            setTextColor(palette.primary)
        }
        body.findViewById<TextView>(R.id.textView)?.apply {
            textSize = 17f
            setTextColor(palette.ink(context.getColor(R.color.tv_player_text_muted)))
        }
        body.findViewById<View>(R.id.browser_link)?.let { if (it.isClickable) it.applyTvModalAction() }
        listOf(R.id.medialibrary, R.id.files, R.id.playback).forEach {
            body.findViewById<View>(it)?.styleInfusePanel(14f)
        }
    }

    override fun onResume() {
        super.onResume()
        if (requireActivity().isTalkbackIsEnabled()) getDefaultViewForTalkback().sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_FOCUSED)
    }
}

interface OnboardingFragmentListener {
    fun onNext()
    fun onDone()
}