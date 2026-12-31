package org.videolan.vlc.gui.dialogs

import android.content.Context
import android.view.FocusFinder
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.view.isVisible
import org.videolan.vlc.R
import org.videolan.vlc.gui.tv.infuse.tvPalette
import org.videolan.vlc.gui.applyTvSliderChrome
import org.videolan.vlc.gui.tvModalPanel
import org.videolan.vlc.gui.tv.infuse.InfuseSurfaceDrawables
import org.videolan.vlc.gui.view.TvDrawerPanel
import org.videolan.vlc.gui.view.clipTvScrollViewport
import org.videolan.vlc.gui.view.drawerButton
import org.videolan.vlc.gui.view.drawerPx
import org.videolan.vlc.gui.view.drawerText
import org.videolan.vlc.gui.view.insetTvDrawerRows
import org.videolan.resources.AppContextProvider

internal class TvPlaybackSpeedView(
    context: Context,
    private val forVideo: Boolean,
    onDismiss: () -> Unit,
    onScope: (Boolean) -> Unit,
    onAdjust: (Int) -> Unit,
    onSpeed: (Float) -> Unit,
) : FrameLayout(context) {
    private val panel = TvDrawerPanel(context, context.getString(R.string.playback_speed))
    private val single = speedButton(context.getString(if (forVideo) R.string.playback_speed_this_video else R.string.playback_speed_this_track), 14f) {
        onScope(false)
    }
    private val global = speedButton(context.getString(if (forVideo) R.string.playback_speed_all_videos else R.string.playback_speed_all_tracks), 14f) {
        onScope(true)
    }
    private val explanation = context.drawerText("", 13f, R.color.tv_player_text_muted).apply { gravity = Gravity.CENTER }
    private val minus = speedButton("−", 22f) { onAdjust(-1) }.apply {
        contentDescription = context.getString(R.string.tv_speed_decrease)
    }
    private val plus = speedButton("+", 22f) { onAdjust(1) }.apply {
        contentDescription = context.getString(R.string.tv_speed_increase)
    }
    private val reset = speedButton(context.getString(R.string.tv_speed_reset), 13f) { onSpeed(1f) }
    val slider = SeekBar(context).apply {
        isFocusable = true
        layoutDirection = View.LAYOUT_DIRECTION_LTR
        max = TvSpeedSliderMax
        keyProgressIncrement = 1
        applyTvSliderChrome()
        contentDescription = context.getString(R.string.playback_speed)
    }
    private val presets = TvPlaybackSpeedPresets.associateWith { rate ->
        speedButton(formatSpeed(rate, if (rate * 10 % 1f == 0f) 1 else 2)) { onSpeed(rate) }
    }
    private val warning = context.drawerText(context.getString(R.string.warning_stream_speed), 13f, R.color.tv_player_danger).apply {
        background = InfuseSurfaceDrawables(context).groupedPanel(14f)
        visibility = View.GONE
        val padding = context.drawerPx(8)
        setPadding(padding, padding, padding, padding)
    }
    private val value: TextView
    val initialControl: View get() = presets.values.firstOrNull { it.isSelected } ?: slider

    init {
        setOnClickListener { onDismiss() }
        isFocusable = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        if (!forVideo) {
            panel.background = context.tvModalPanel()
            panel.elevation = context.drawerPx(16).toFloat()
        }

        val stepper = controlRow().apply {
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        value = LayoutInflater.from(context).inflate(R.layout.tv_playback_speed_readout, stepper, false) as TextView
        if (context.tvPalette.isLight) value.setTextColor(context.tvPalette.primary)
        stepper.addView(minus, stepButtonParams())
        stepper.addView(value)
        stepper.addView(plus, stepButtonParams())

        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
            addView(controlRow().apply {
                background = InfuseSurfaceDrawables(context).groupedPanel(14f)
                addView(single, equalWidth())
                addView(global, equalWidth().apply { marginStart = context.drawerPx(4) })
            }, fullRow())
            addView(explanation, fullRow(4))
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                background = InfuseSurfaceDrawables(context).groupedPanel(14f)
                insetTvDrawerRows(horizontalDp = 10)
                addView(stepper, fullRow())
                addView(reset, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                })
                addView(slider, fullRow(4))
                addView(LinearLayout(context).apply {
                    layoutDirection = View.LAYOUT_DIRECTION_LTR
                    addView(context.drawerText(formatSpeed(MinimumPlaybackSpeed), 12f, R.color.tv_player_text_muted), equalWidth())
                    addView(context.drawerText(formatSpeed(MaximumPlaybackSpeed), 12f, R.color.tv_player_text_muted).apply {
                        gravity = Gravity.END
                    }, equalWidth())
                })
            }, fullRow(8))
            addView(context.drawerText(context.getString(R.string.tv_speed_presets), 14f, R.color.tv_player_text_muted), fullRow(8))
            presets.values.chunked(3).forEach { presetRow ->
                addView(controlRow().apply {
                    presetRow.forEachIndexed { index, button ->
                        button.minimumHeight = context.drawerPx(38)
                        addView(button, equalWidth().apply { if (index > 0) marginStart = context.drawerPx(8) })
                    }
                }, fullRow())
            }
            addView(warning, fullRow(6))
            addView(context.drawerText(context.getString(R.string.tv_speed_keys), 12f, R.color.tv_player_text_muted).apply {
                gravity = Gravity.CENTER
            }, fullRow(8))
        }
        panel.addView(ScrollView(context).apply {
            clipTvScrollViewport()
            isFocusable = false
            descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
            addView(content)
        }, fullRow(10))
        panel.attachTo(this, widthDp = 352, marginDp = 48, height = ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun speedButton(text: CharSequence, size: Float = 16f, onClick: () -> Unit) =
        context.drawerButton(text, size, modal = !forVideo, onClick = onClick)

    private fun controlRow() = LinearLayout(context).apply { insetTvDrawerRows(horizontalDp = 8) }

    override fun focusSearch(focused: View, direction: Int): View {
        if (focused === slider && (direction == View.FOCUS_LEFT || direction == View.FOCUS_RIGHT)) return focused
        return FocusFinder.getInstance().findNextFocus(panel, focused, direction) ?: focused
    }

    fun render(rate: Float, useGlobal: Boolean, message: String, warn: Boolean) {
        single.isSelected = !useGlobal
        global.isSelected = useGlobal
        explanation.text = message
        value.text = formatSpeed(rate)
        val activePreset = matchingTvSpeedPreset(rate)
        presets.forEach { (preset, button) -> button.isSelected = preset == activePreset }
        warning.isVisible = warn
    }

    private fun stepButtonParams() = LinearLayout.LayoutParams(context.drawerPx(42), context.drawerPx(42))

    private fun fullRow(top: Int = 0) =
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = context.drawerPx(top)
        }

    private fun equalWidth() = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)

    private fun formatSpeed(rate: Float, decimals: Int = 2) =
        String.format(AppContextProvider.effectiveLocale, "%.${decimals}f×", rate)
}
