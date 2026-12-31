package org.videolan.television.ui.nativeview

import org.videolan.vlc.gui.tv.infuse.tvPalette
import org.videolan.vlc.gui.tv.infuse.InfuseSurfaceDrawables
import org.videolan.vlc.gui.tv.infuse.styleInfusePanel
import org.videolan.vlc.gui.tv.infuse.InfuseTokens
import org.videolan.vlc.gui.tv.infuse.styleInfuseControl
import org.videolan.television.R as TvR
import android.app.Activity
import android.content.res.ColorStateList
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.slider.Slider
import org.videolan.vlc.R
import org.videolan.vlc.gui.view.EqualizerBar
import org.videolan.vlc.gui.view.TvEdgeDirection
import org.videolan.vlc.gui.view.VerticalSeekBarContainer
import org.videolan.vlc.interfaces.OnEqualizerBarChangeListener

internal class NativeEqualizerScreen(
    private val activity: Activity,
    private var snapEnabled: Boolean,
    private val onSnapChanged: (Boolean) -> Unit,
) {
    var onEnable: () -> Unit = {}
    var onNew: () -> Unit = {}
    var onManage: () -> Unit = {}
    var onManagePreset: (Long) -> Unit = {}
    var onSelect: (Long) -> Unit = {}
    var onEdit: () -> Unit = {}
    var onUndo: () -> Unit = {}
    var onGain: (Int, Float, Boolean) -> Unit = { _, _, _ -> }

    val view = CinemaToolPage(activity, activity.getText(R.string.equalizer))
    private val rail = EqualizerPresetRail(activity)
    private val enable = CinemaToggleRow(activity, activity.getText(R.string.enable_equalizer), infuse = true) { onEnable() }
    private val snap = CinemaToggleRow(activity, activity.getText(R.string.eq_snap_bands), infuse = true) { snapChecked(!snapEnabled) }
    private val add = activity.infuseButton(activity.getText(R.string.equalizer_new_preset_name), primary = true) { onNew() }
    private val manage = activity.infuseButton(activity.getText(TvR.string.tv_tool_manage)) { onManage() }
    private val edit = activity.infuseButton(activity.getText(R.string.edit_eq_preset)) { onEdit() }
    private val undo = activity.infuseButton(activity.getText(R.string.undo)) { onUndo() }
    private val bandStrip = LinearLayout(activity).apply {
        gravity = Gravity.CENTER
        clipChildren = false
        clipToPadding = false
    }
    private val bars = mutableListOf<EqualizerBar>()
    private var currentGains: EqualizerGains? = null

    init {
        snap.bind(snapEnabled)
        view.addHeaderAction(add)
        view.addHeaderAction(manage)
        view.addView(enable, LinearLayout.LayoutParams(MATCH_PARENT, activity.dp(46)).apply { bottomMargin = activity.dp(10) })
        view.addView(rail, LinearLayout.LayoutParams(MATCH_PARENT, activity.dp(46)))
        val controls = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            styleInfusePanel()
            allowCinemaFocusOverflow(12)
            addView(bandStrip, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
            addView(LinearLayout(activity).apply {
                gravity = Gravity.CENTER_VERTICAL
                allowCinemaFocusOverflow()
                addView(edit, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
                addView(undo, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = activity.dp(8) })
                addView(View(activity), LinearLayout.LayoutParams(0, 1, 1f))
                addView(snap, LinearLayout.LayoutParams(WRAP_CONTENT, activity.dp(40)))
            }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
        view.addView(controls, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f).apply { topMargin = activity.dp(10) })
        rail.onSelect = { onSelect(it) }
        rail.onManage = { onManagePreset(it) }
        rail.goUp = enable::requestFocus
        rail.goDown = { focusControls() || edit.requestFocus() }
        rail.isFocusable = false
        enable.isFocusableInTouchMode = true
        enable.requestFocus()
        enable.routeToolDirections { direction ->
            when (direction) {
                TvEdgeDirection.Up -> view.back.requestFocus()
                TvEdgeDirection.Down -> rail.focusPreset()
                else -> false
            }
        }
        listOf(view.back, add, manage).forEach { control ->
            control.routeToolDirections { it == TvEdgeDirection.Down && enable.requestFocus() }
        }
        listOf(edit, undo, snap).forEach { action ->
            action.routeToolDirections { it == TvEdgeDirection.Up && rail.focusPreset() }
        }
    }

    fun setFrequencies(frequencies: List<Float>) {
        if (bars.isNotEmpty() || frequencies.isEmpty()) return
        (listOf(0f) + frequencies).forEachIndexed { index, frequency ->
            val band = EqualizerBar(activity, frequency).apply { allowCinemaFocusOverflow() }
            val label = band.findViewById<TextView>(R.id.equalizer_band)
            val value = band.findViewById<TextView>(R.id.band_value)
            if (index == 0) label.setText(R.string.preamp)
            label.setTextColor(InfuseSurfaceDrawables.controlText(activity, InfuseTokens.TEXT_SECONDARY))
            value.setTextColor(InfuseSurfaceDrawables.controlText(activity, CinemaStyle.Accent))
            val slider = band.findViewById<Slider>(R.id.equalizer_seek).apply {
                useCinemaFocus()
                contentDescription = label.text
                trackActiveTintList = ColorStateList.valueOf(activity.tvPalette.ink(CinemaStyle.Accent))
                haloTintList = ColorStateList.valueOf(if (activity.tvPalette.isLight) activity.tvPalette.selected else CinemaStyle.AccentSurface)
                styleInfuseControl(normalColor = 0, cornerDp = 10f, scale = InfuseTokens.WIDE_ROW_SCALE)
                thumbTintList = InfuseSurfaceDrawables.controlText(context)
                trackInactiveTintList = InfuseSurfaceDrawables.controlText(context, InfuseTokens.TEXT_TERTIARY, InfuseTokens.TEXT_SECONDARY)
            }
            (slider.parent as VerticalSeekBarContainer).apply {
                allowCinemaFocusOverflow(8)
                layoutParams.width = MATCH_PARENT
            }
            band.setSliderId(View.generateViewId())
            band.gravity = Gravity.CENTER
            band.setListener(object : OnEqualizerBarChangeListener {
                private var changed: Float? = null

                override fun onStartTrackingTouch() { changed = null }

                override fun onProgressChanged(value: Float, fromUser: Boolean) {
                    if (fromUser) changed = value
                }

                override fun onStopTrackingTouch() {
                    val gain = changed ?: return
                    changed = null
                    onGain(index - 1, gain, snapEnabled)
                }
            })
            if (index == 0) band.nextFocusLeftId = edit.id
            if (index == frequencies.size) band.nextFocusRightId = snap.id
            bars.lastOrNull()?.let { previous ->
                previous.nextFocusRightId = slider.id
                band.nextFocusLeftId = previous.getSliderId()
            }
            bandStrip.addView(band, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f))
            bars.add(band)
        }
    }

    fun render(presets: List<EqualizerPresetChip>, enabled: Boolean, gains: EqualizerGains?, custom: Boolean, canUndo: Boolean) {
        val editable = enabled && custom && gains != null
        enable.bind(enabled)
        add.isEnabled = bars.isNotEmpty() && gains != null
        edit.isEnabled = gains != null
        undo.isEnabled = editable && canUndo
        snap.isEnabled = editable
        val wasAdjusting = bandStrip.hasFocus()
        rail.isFocusable = presets.isNotEmpty()
        rail.render(presets)
        bars.forEach { band ->
            if (band.isEnabled != editable) {
                band.isEnabled = editable
                band.findViewById<TextView>(R.id.equalizer_band).isEnabled = editable
                band.findViewById<TextView>(R.id.band_value).isEnabled = editable
            }
        }
        if (wasAdjusting && !editable) edit.requestFocus()
        if (gains != currentGains) {
            currentGains = gains
            if (gains != null) {
                bars.firstOrNull()?.setValue(gains.preamp.coerceIn(-EQUALIZER_GAIN_LIMIT, EQUALIZER_GAIN_LIMIT))
                bars.drop(1).forEachIndexed { index, band ->
                    band.setValue(gains.bands[index].coerceIn(-EQUALIZER_GAIN_LIMIT, EQUALIZER_GAIN_LIMIT))
                }
            }
        }
    }

    fun focusControls(): Boolean = bars.firstOrNull()?.let { band ->
        band.isEnabled && band.findViewById<View>(band.getSliderId()).requestFocus()
    } == true

    fun backFromControls(): Boolean = bandStrip.hasFocus() && (rail.focusPreset() || enable.requestFocus())

    private fun snapChecked(value: Boolean) {
        snapEnabled = value
        onSnapChanged(value)
        snap.bind(value)
    }
}
