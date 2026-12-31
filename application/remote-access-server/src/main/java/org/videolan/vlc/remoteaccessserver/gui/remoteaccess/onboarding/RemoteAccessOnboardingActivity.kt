/*
 * ************************************************************************
 *  RemoteAccessOnboardingActivity.kt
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

import org.videolan.vlc.gui.tv.infuse.InfuseSurfaceDrawables
import org.videolan.vlc.gui.tv.infuse.tvPalette
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.widget.AppCompatButton
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import org.videolan.resources.LocalizedActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.commit
import org.videolan.tools.Settings
import org.videolan.vlc.R
import org.videolan.vlc.gui.TvModalAction
import org.videolan.vlc.gui.applyTvModalButton
import org.videolan.vlc.gui.tvModalPanel
import org.videolan.vlc.gui.tvUiInflater
import org.videolan.vlc.remoteaccessserver.R as RemoteAccessR
import org.videolan.vlc.remoteaccessserver.viewmodels.RemoteAccessOnboardingViewModel


class RemoteAccessOnboardingActivity : LocalizedActivity(), OnboardingFragmentListener {
    private lateinit var nextButton: Button
    private lateinit var skipButton: Button
    private var backButton: Button? = null
    private var progress: TextView? = null
    private val viewModel: RemoteAccessOnboardingViewModel by viewModels()
    override fun onCreate(savedInstanceState: Bundle?) {
        if (Settings.showTvUi) setTheme(RemoteAccessR.style.Theme_RemoteAccess_Onboarding_Tv)
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content)) { v, windowInsets ->
            val bars = windowInsets.getInsets(
                WindowInsetsCompat.Type.systemBars()
                        or WindowInsetsCompat.Type.displayCutout()
            )
            v.updatePadding(
                left = bars.left,
                top = bars.top,
                right = bars.right,
                bottom = bars.bottom,
            )
            WindowInsetsCompat.CONSUMED
        }
        if (Settings.showTvUi) {
            setContentView(createTvOnboarding())
            onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (viewModel.currentFragment == FragmentName.WELCOME) finish() else previousStep()
                }
            })
        } else setContentView(R.layout.activity_onboarding)
        val restored = supportFragmentManager.findFragmentById(R.id.fragment_onboarding_placeholder)
                as? RemoteAccessOnboardingFragment
        val step = restored?.tag?.let { tag -> FragmentName.entries.find { it.name == tag } }
        if (restored != null && step != null) {
            restored.onboardingFragmentListener = this
            viewModel.currentFragment = step
            updateActions()
        } else showFragment(viewModel.currentFragment)
    }

    private fun createTvOnboarding(): View {
        val context = tvUiInflater().context
        fun px(dp: Int) = (dp * context.resources.displayMetrics.density + 0.5f).toInt()
        fun button(id: Int, label: Int) = AppCompatButton(context).apply {
            this.id = id
            setText(label)
            applyTvModalButton()
        }
        val step = TextView(context).apply {
            setTextColor(context.tvPalette.ink(context.getColor(R.color.tv_player_copper)))
            textSize = 17f
            gravity = Gravity.CENTER_VERTICAL
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        progress = step
        val back = button(View.generateViewId(), RemoteAccessR.string.tv_remote_onboarding_back)
        backButton = back
        back.setOnClickListener { previousStep() }
        val skip = button(R.id.skip_button, R.string.skip)
        val next = button(R.id.next_button, R.string.next)
        next.applyTvModalButton(TvModalAction.PRIMARY)
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
            setPadding(px(48), px(48), px(48), px(48))
            background = InfuseSurfaceDrawables(context).canvas()
            addView(FrameLayout(context).apply {
                id = R.id.fragment_onboarding_placeholder
                background = context.tvModalPanel()
                setPadding(px(12), px(8), px(12), px(8))
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            addView(LinearLayout(context).apply {
                gravity = Gravity.CENTER_VERTICAL
                clipChildren = false
                clipToPadding = false
                setPadding(px(8), px(8), px(8), px(8))
                addView(step, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                listOf(back, skip, next).forEach {
                    addView(it, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        marginStart = px(10)
                    })
                }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = px(6)
            })
        }
    }

    fun showFragment(fragmentName: FragmentName, backward: Boolean = false) {
        val fragment = when (fragmentName) {
            FragmentName.WELCOME -> RemoteAccessOnboardingWelcomeFragment.newInstance()
            FragmentName.HOW -> RemoteAccessOnboardingHowFragment.newInstance()
            FragmentName.SSL -> RemoteAccessOnboardingSslFragment.newInstance()
            FragmentName.OTP -> RemoteAccessOnboardingOtpFragment.newInstance()
            FragmentName.CONTENT -> RemoteAccessOnboardingContentFragment.newInstance()
        }
        fragment.onboardingFragmentListener = this
        supportFragmentManager.commit {
            if (!backward) setCustomAnimations(
                 R.anim.anim_enter_right,
                 R.anim.anim_leave_left,
                 android.R.anim.fade_in,
                 android.R.anim.fade_out
            ) else setCustomAnimations(
                    R.anim.anim_enter_left,
                    R.anim.anim_leave_right,
                    android.R.anim.fade_in,
                    android.R.anim.fade_out
            )
            replace(R.id.fragment_onboarding_placeholder, fragment, fragmentName.name)
        }
        viewModel.currentFragment = fragmentName
        updateActions()
    }

    private fun updateActions() {
        val step = viewModel.currentFragment
        val last = step == FragmentName.CONTENT
        skipButton = findViewById(R.id.skip_button)
        skipButton.setOnClickListener { onDone() }
        skipButton.visibility = if (last) View.GONE else View.VISIBLE
        nextButton = findViewById(R.id.next_button)
        nextButton.setOnClickListener { onNext() }
        nextButton.setText(if (last) R.string.done else R.string.next)
        backButton?.visibility = if (step == FragmentName.WELCOME) View.GONE else View.VISIBLE
        progress?.text = getString(RemoteAccessR.string.tv_remote_onboarding_step, step.ordinal + 1, FragmentName.entries.size)
        if (Settings.showTvUi) {
            nextButton.isFocusableInTouchMode = true
            nextButton.requestFocus()
        }
    }

    private fun previousStep() {
        val previous = FragmentName.entries.getOrNull(viewModel.currentFragment.ordinal - 1) ?: return
        showFragment(previous, backward = true)
    }


    override fun onDone() {
        finish()
    }

    override fun onNext() {
        when(viewModel.currentFragment) {
            FragmentName.WELCOME -> showFragment(FragmentName.HOW)
            FragmentName.HOW -> showFragment(FragmentName.SSL)
            FragmentName.SSL -> showFragment(FragmentName.OTP)
            FragmentName.OTP -> showFragment(FragmentName.CONTENT)
            else ->  onDone()
        }
    }

}

enum class FragmentName {
    WELCOME,
    HOW,
    SSL,
    OTP,
    CONTENT
}
