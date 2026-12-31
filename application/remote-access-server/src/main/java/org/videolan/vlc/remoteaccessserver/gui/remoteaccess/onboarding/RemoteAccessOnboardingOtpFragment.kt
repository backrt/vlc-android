/*
 * ************************************************************************
 *  RemoteAccessOnboardingOtpFragment.kt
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
import android.animation.AnimatorSet
import android.animation.ArgbEvaluator
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.android.material.color.MaterialColors
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.videolan.tools.Settings
import org.videolan.tools.dp
import org.videolan.vlc.remoteaccessserver.R
import org.videolan.vlc.remoteaccessserver.RemoteAccessOTP


class RemoteAccessOnboardingOtpFragment : RemoteAccessOnboardingFragment() {
    private lateinit var access: ImageView
    private lateinit var browserLink: View
    private lateinit var titleView: TextView
    private lateinit var deviceOTP: TextView
    private lateinit var browserOTP: TextView

    override fun getDefaultViewForTalkback() = titleView

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        return inflater.inflate(R.layout.remote_access_onboarding_otp, container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        titleView = view.findViewById(R.id.welcome_title)
        browserLink = view.findViewById(R.id.browser_link)
        deviceOTP = view.findViewById(R.id.otpDevice)
        browserOTP = view.findViewById(R.id.otpBrowser)
        access = view.findViewById(R.id.access)
        if (Settings.showTvUi)  view.findViewById<ImageView>(R.id.deviceImage).setImageDrawable(ContextCompat.getDrawable(requireActivity(), R.drawable.ic_tv))

        deviceOTP.text = RemoteAccessOTP.generateCode()

        browserLink.pivotX = 0F
        val slideHorizontalAnimator = ObjectAnimator.ofFloat(browserLink, View.SCALE_X, 0F, 1F)
        slideHorizontalAnimator.interpolator = AccelerateDecelerateInterpolator()
        slideHorizontalAnimator.duration = 1000

        val deviceOTPAnimator = ObjectAnimator.ofFloat(deviceOTP, View.ALPHA, 0F, 1F)
        deviceOTPAnimator.interpolator = AccelerateDecelerateInterpolator()
        deviceOTPAnimator.startDelay = 300
        deviceOTPAnimator.duration = 300

        val accessAnimator = ObjectAnimator.ofFloat(access, View.ALPHA, 0F, 1F)
        accessAnimator.interpolator = AccelerateDecelerateInterpolator()
        accessAnimator.duration = 500

        val accessTransAnimator = ObjectAnimator.ofFloat(access, View.TRANSLATION_Y, 16.dp.toFloat(), 0F)
        accessTransAnimator.interpolator = AccelerateDecelerateInterpolator()
        accessTransAnimator.duration = 500


        val accent = MaterialColors.getColor(browserLink, R.attr.remoteAccessArtworkAccent)
        val failure = view.context.getColor(if (Settings.showTvUi) R.color.tv_player_danger else R.color.red)
        val success = if (Settings.showTvUi) accent else view.context.getColor(R.color.green400)
        if (Settings.showTvUi) {
            listOf(deviceOTP, browserOTP).forEach { code ->
                code.setTextColor(code.context.tvPalette.ink(accent))
                code.typeface = android.graphics.Typeface.MONOSPACE
            }
        }
        val colorAnimation = ValueAnimator.ofObject(ArgbEvaluator(), accent, failure)
        colorAnimation.duration = 500

        colorAnimation.addUpdateListener { animator -> browserLink.setBackgroundColor(animator.animatedValue as Int) }

        val accessAnims = AnimatorSet().apply { playTogether(accessAnimator, accessTransAnimator, colorAnimation) }
        val reveal = AnimatorSet().apply { playSequentially(slideHorizontalAnimator, deviceOTPAnimator) }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                try {
                    var accepted = true
                    while (isActive) {
                        access.alpha = 0f
                        browserLink.setBackgroundColor(accent)
                        browserOTP.text = ""
                        reveal.start()
                        delay(reveal.totalDuration)
                        val sample = if (accepted) deviceOTP.text else RemoteAccessOTP.generateCode()
                        for (index in sample.indices) {
                            delay(400)
                            browserOTP.text = "*".repeat(index) + sample[index] + " ".repeat(sample.length - index - 1)
                        }
                        delay(400)
                        browserOTP.text = "*".repeat(sample.length)
                        delay(400)
                        browserOTP.text = ""

                        val icon = if (accepted) R.drawable.ic_remote_access_onboarding_verified
                            else R.drawable.ic_remote_access_onboarding_denied
                        access.setImageResource(icon)
                        val resultColor = if (accepted) success else failure
                        if (Settings.showTvUi) access.setColorFilter(resultColor)
                        colorAnimation.setObjectValues(accent, resultColor)
                        accessAnims.start()
                        delay(accessAnims.totalDuration + 2_000)
                        accepted = !accepted
                    }
                } finally {
                    reveal.cancel()
                    accessAnims.cancel()
                }
            }
        }
    }

    companion object {
        fun newInstance(): RemoteAccessOnboardingOtpFragment {
            return RemoteAccessOnboardingOtpFragment()
        }
    }
}