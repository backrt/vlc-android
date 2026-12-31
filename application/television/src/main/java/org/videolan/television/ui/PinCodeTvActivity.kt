/*
 * ************************************************************************
 *  PinCodeTvActivity.kt
 * *************************************************************************
 * Copyright © 2026 VLC authors and VideoLAN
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

package org.videolan.television.ui

import org.videolan.vlc.gui.tv.infuse.tvPalette
import org.videolan.vlc.gui.tv.infuse.InfuseSurfaceDrawables
import org.videolan.vlc.gui.tv.infuse.styleInfusePanel
import org.videolan.vlc.gui.tv.infuse.InfuseTokens
import android.os.Bundle
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.activity.viewModels
import dagger.hilt.android.AndroidEntryPoint
import org.videolan.television.ui.nativeview.CinemaNativeRow
import org.videolan.television.ui.nativeview.CinemaNativeRowsView
import org.videolan.television.ui.nativeview.CinemaStyle
import org.videolan.television.ui.nativeview.CinemaVerticalSelection
import org.videolan.television.ui.nativeview.infuseButton
import org.videolan.television.ui.nativeview.cinemaText
import org.videolan.television.ui.nativeview.dp
import org.videolan.vlc.R
import org.videolan.vlc.gui.PIN_CODE_REASON
import org.videolan.vlc.gui.PinCodeReason
import org.videolan.vlc.gui.PinStep
import org.videolan.vlc.gui.SafeModeModel
import org.videolan.vlc.gui.applyTvInputSurface
import org.videolan.vlc.gui.tv.glass.TvDialogBlurHelper

private const val TAG = "VLC/PinCodeTvActivity"
internal const val TV_PIN_LENGTH = 4

// Keep the player's window started during the optional settings PIN check too.
class PlayerSettingsPinActivity : PinCodeTvActivity()

/** Uses the same Intent, results and SafeModeModel as the shared PIN Activity. */
@AndroidEntryPoint
open class PinCodeTvActivity : DefaultTvActivity(), TvDialogBlurHelper.TransparentHost {
    private lateinit var reason: PinCodeReason
    private val model: SafeModeModel by viewModels { SafeModeModel.Factory(this, reason) }
    private val input = TvPinInput()
    private lateinit var screen: PinPadView
    private var unlocked = false
    private var initialFocus = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        reason = PinCodeReason.entries.getOrNull(intent.getIntExtra(PIN_CODE_REASON, -1)) ?: run {
            Log.e(TAG, "No reason given")
            finish()
            return
        }
        TvDialogBlurHelper.clearWindowDim(window)
        screen = PinPadView(this, reason)
        screen.onDigit = ::addDigit
        screen.onDelete = ::deleteDigit
        setContentView(screen)
        model.step.observe(this) { step ->
            input.ready()
            when {
                step == PinStep.EXIT -> finish()
                step == PinStep.LOGIN_SUCCESS && reason == PinCodeReason.CHECK -> {
                    setResult(RESULT_OK)
                    finish()
                }
                step == PinStep.LOGIN_SUCCESS && reason == PinCodeReason.UNLOCK -> {
                    unlocked = true
                    setResult(RESULT_OK)
                    screen.showUnlocked()
                }
                step == PinStep.ENTER_NEW && reason in listOf(PinCodeReason.CHECK, PinCodeReason.UNLOCK) -> finish()
                else -> screen.render(step, input.length)
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || !::screen.isInitialized) return
        screen.post {
            if (unlocked) screen.showUnlocked()
            else if (initialFocus && screen.focusKeypad()) initialFocus = false
        }
    }

    override fun onDestroy() {
        if (::screen.isInitialized) screen.release()
        super.onDestroy()
    }

    private fun addDigit(digit: Int) {
        if (unlocked || isFinishing) return
        val code = input.add(digit)
        if (code != null) {
            val step = model.step.value
            if (step == PinStep.RE_ENTER || step == PinStep.NO_MATCH) {
                if (model.checkMatch(code)) {
                    model.savePin(code)
                    setResult(RESULT_OK)
                    finish()
                }
            } else model.nextStep(code)
        }
        screen.render(model.step.value ?: PinStep.ENTER_EXISTING, input.length)
    }

    private fun deleteDigit() {
        if (unlocked) return
        input.delete()
        screen.render(model.step.value ?: PinStep.ENTER_EXISTING, input.length)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (!::screen.isInitialized || !event.hasNoModifiers()) return super.dispatchKeyEvent(event)
        val digit = pinDigitForKey(event.keyCode)
        if (digit != null) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) addDigit(digit)
            return true
        }
        if (event.keyCode == KeyEvent.KEYCODE_DEL || event.keyCode == KeyEvent.KEYCODE_FORWARD_DEL) {
            if (event.action == KeyEvent.ACTION_DOWN) deleteDigit()
            return true
        }
        return super.dispatchKeyEvent(event)
    }
}

internal fun pinDigitForKey(keyCode: Int): Int? = when (keyCode) {
    in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> keyCode - KeyEvent.KEYCODE_0
    in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> keyCode - KeyEvent.KEYCODE_NUMPAD_0
    else -> null
}

internal class TvPinInput {
    private var digits = ""
    private var submitting = false
    val length get() = digits.length

    fun add(digit: Int): String? {
        if (submitting || digit !in 0..9) return null
        digits += digit
        if (digits.length < TV_PIN_LENGTH) return null
        val result = digits
        digits = ""
        submitting = true
        return result
    }

    fun delete() {
        if (!submitting) digits = digits.dropLast(1)
    }

    fun ready() { submitting = false }
}

private class PinPadView(activity: PinCodeTvActivity, reason: PinCodeReason) : FrameLayout(activity) {
    var onDigit: (Int) -> Unit = {}
    var onDelete: () -> Unit = {}
    private val keypad = CinemaNativeRowsView(context, infuse = true)
    private val focus = CinemaVerticalSelection()
    private val panel = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        styleInfusePanel()
        clipChildren = false
        clipToPadding = false
        val padding = context.dp(18)
        setPadding(padding, padding, padding, padding)
    }
    private val stepLabel = context.cinemaText(size = 21f).apply {
        gravity = Gravity.CENTER
        accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
    }
    private val indicators = LinearLayout(context).apply {
        gravity = Gravity.CENTER
        applyTvInputSurface()
    }
    private val dots = List(TV_PIN_LENGTH) { View(context).apply { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO } }
    private val done = context.infuseButton(context.getText(R.string.done), primary = true, onClick = activity::finish).apply {
        isFocusableInTouchMode = true
        visibility = GONE
    }

    init {
        background = InfuseSurfaceDrawables(context).canvas()
        val safeInset = context.dp(48)
        TvDialogBlurHelper.attach(activity, this)
        val reasonTitle = when (reason) {
            PinCodeReason.FIRST_CREATION -> R.string.pin_code_reason_create
            PinCodeReason.MODIFY -> R.string.pin_code_reason_modify
            else -> R.string.pin_code_reason_check
        }
        panel.addView(context.cinemaText(context.getText(reasonTitle), 15f, CinemaStyle.Muted).apply {
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        panel.addView(stepLabel, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = context.dp(8) })
        dots.forEach { dot ->
            indicators.addView(dot, LinearLayout.LayoutParams(context.dp(14), context.dp(14)).apply {
                setMargins(context.dp(6), 0, context.dp(6), 0)
            })
        }
        panel.addView(indicators, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
            topMargin = context.dp(8)
            bottomMargin = context.dp(10)
        })
        panel.addView(keypad, LinearLayout.LayoutParams(MATCH_PARENT, context.dp(178) + keypad.paddingBottom))
        panel.addView(done, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = context.dp(16) })
        addView(panel, LayoutParams(context.dp(356), WRAP_CONTENT, Gravity.CENTER).apply {
            setMargins(safeInset, safeInset, safeInset, safeInset)
        })

        val gap = context.dp(6)
        val cell = (context.dp(356) - context.dp(18) * 2 - gap * 2) / 3
        keypad.configure(3, cell, gap, gap, 0, 0)
        keypad.sizeCells(cell, context.dp(40), focusableBounds = false)
        keypad.onClick = { key ->
            when (key) {
                "delete" -> onDelete()
                "cancel" -> activity.finish()
                else -> onDigit(key.toInt())
            }
        }
        keypad.update((1..9).map { CinemaNativeRow(it.toString(), it.toString(), centered = true) } + listOf(
            CinemaNativeRow("cancel", context.getString(R.string.cancel), centered = true),
            CinemaNativeRow("0", "0", centered = true),
            CinemaNativeRow("delete", context.getString(R.string.delete), centered = true),
        ), focus)
        render(PinStep.ENTER_EXISTING, 0)
    }

    fun focusKeypad() = focus.enter()

    fun render(step: PinStep, length: Int) {
        stepLabel.setText(when (step) {
            PinStep.ENTER_NEW -> R.string.safe_mode_new_pin
            PinStep.RE_ENTER -> R.string.safe_mode_re_pin
            PinStep.NO_MATCH -> R.string.safe_mode_no_match
            PinStep.INVALID -> R.string.safe_mode_invalid_pin
            else -> R.string.safe_mode_pin
        })
        stepLabel.setTextColor(if (step == PinStep.INVALID || step == PinStep.NO_MATCH) context.tvPalette.danger else context.tvPalette.primary)
        dots.forEachIndexed { index, view ->
            view.background = InfuseSurfaceDrawables(context).ghostCircle(
                if (index < length) context.tvPalette.focusOuter else InfuseTokens.SELECTED_SUBTLE,
            )
        }
    }

    fun showUnlocked() {
        stepLabel.setText(R.string.pin_unlock_success)
        stepLabel.setTextColor(context.tvPalette.primary)
        indicators.visibility = GONE
        keypad.visibility = GONE
        done.visibility = VISIBLE
        keypad.disarmFocus()
        done.requestFocus()
    }

    fun release() = keypad.release()
}
