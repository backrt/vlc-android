package org.videolan.vlc.gui

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.DialogInterface
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import android.widget.RadioButton
import android.widget.Button
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.SeekBar
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.AppCompatButton
import androidx.appcompat.widget.AppCompatCheckBox
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.button.MaterialButton
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.slider.Slider
import com.google.android.material.textfield.TextInputLayout
import org.videolan.vlc.R
import org.videolan.vlc.gui.view.drawerPx
import org.videolan.vlc.gui.tv.glass.TvFrostedGlass
import org.videolan.vlc.gui.tv.glass.TvGlassLevel
import org.videolan.vlc.gui.tv.glass.TvGlassTone
import org.videolan.vlc.gui.view.TvGlassChip
import org.videolan.vlc.gui.view.drawerText
import kotlin.math.roundToInt

fun Dialog.applyTvDialogChrome(activity: Activity, floatingPanel: Boolean = false) {
    val density = activity.tvUiContext().resources.displayMetrics.density
    val sheet = findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
    window?.apply {
        val width = if (floatingPanel) ViewGroup.LayoutParams.MATCH_PARENT else (620 * density).roundToInt()
        val height = if (sheet == null) ViewGroup.LayoutParams.WRAP_CONTENT else ViewGroup.LayoutParams.MATCH_PARENT
        setLayout(width, height)
        setDimAmount(if (floatingPanel) .28f else .62f)
        if (sheet == null) setBackgroundDrawableResource(R.drawable.tv_player_glass_panel)
    }
    sheet?.let {
        if (floatingPanel) {
            it.layoutParams = it.layoutParams.apply { height = ViewGroup.LayoutParams.MATCH_PARENT }
            it.backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
            it.setBackgroundColor(Color.TRANSPARENT)
        } else {
            it.backgroundTintList = null
            it.setBackgroundResource(R.drawable.tv_player_glass_panel)
        }
        BottomSheetBehavior.from(it).apply {
            isDraggable = false
            state = BottomSheetBehavior.STATE_EXPANDED
        }
    }
    if (this is AlertDialog) {
        listOf(DialogInterface.BUTTON_POSITIVE, DialogInterface.BUTTON_NEGATIVE, DialogInterface.BUTTON_NEUTRAL).forEach {
            getButton(it)?.applyTvActionChrome()
        }
    }
}

internal fun View.tvCopperTint(): ColorStateList =
    ColorStateList.valueOf(ContextCompat.getColor(context, R.color.tv_player_copper))

internal fun View.applyTvFocusRing() {
    if (android.os.Build.VERSION.SDK_INT >= 26) defaultFocusHighlightEnabled = false
    foreground = ContextCompat.getDrawable(context, R.drawable.tv_dialog_focus)
}

internal fun View.applyTvActionChrome() {
    if (android.os.Build.VERSION.SDK_INT >= 26) defaultFocusHighlightEnabled = false
    if (this is TvGlassChip) {
        useTvGlass()
    } else {
        setBackgroundResource(R.drawable.tv_player_glass_control)
        backgroundTintList = null
        if (this is TextView) setTextColor(context.getColorStateList(R.color.tv_player_control_text))
        if (this is ImageView) imageTintList = context.getColorStateList(R.color.tv_player_icon_text)
        if (this is MaterialButton) iconTint = textColors
    }
    stateListAnimator = android.animation.AnimatorInflater.loadStateListAnimator(context, R.animator.tv_player_control_scale)
}

internal fun SeekBar.applyTvSliderChrome() {
    thumbTintList = tvCopperTint()
    progressDrawable = context.getDrawable(R.drawable.tv_player_legacy_seek_track)
    progressTintList = null
    applyTvFocusRing()
}

internal fun Slider.applyTvSliderChrome() {
    thumbTintList = tvCopperTint()
    trackActiveTintList = tvCopperTint()
    haloTintList = ColorStateList.valueOf(ContextCompat.getColor(context, R.color.tv_player_glass_activated))
    applyTvFocusRing()
}

internal fun View.applyTvFocusableChrome() {
    when (this) {
        is Slider -> applyTvSliderChrome()
        is SeekBar -> applyTvSliderChrome()
        else -> if (isFocusable && !isFocusableInTouchMode) applyTvFocusRing()
    }
    if (this is ViewGroup) for (index in 0 until childCount) getChildAt(index).applyTvFocusableChrome()
}

enum class TvModalAction { SECONDARY, PRIMARY, DANGER }

private val focused = intArrayOf(android.R.attr.state_focused)
private val disabled = intArrayOf(-android.R.attr.state_enabled)

internal fun View.applyTvModalRow(action: TvModalAction = TvModalAction.SECONDARY) {
    applyTvModalSurface(TvGlassLevel.CARD, action)
}

private fun View.applyTvModalSurface(level: TvGlassLevel, action: TvModalAction) {
    val tone = when (action) {
        TvModalAction.SECONDARY -> TvGlassTone.NEUTRAL
        TvModalAction.PRIMARY -> TvGlassTone.ACCENT
        TvModalAction.DANGER -> TvGlassTone.DANGER
    }
    background = TvFrostedGlass.drawable(context, level, tone = tone, focusable = true)
    backgroundTintList = null
    if (android.os.Build.VERSION.SDK_INT >= 26) defaultFocusHighlightEnabled = false
}

internal fun View.applyTvModalListRow() {
    applyTvModalRow()
    (layoutParams as? ViewGroup.MarginLayoutParams)?.apply {
        topMargin = context.drawerPx(3)
        bottomMargin = context.drawerPx(3)
    }
}

fun Button.applyTvModalButton(action: TvModalAction = TvModalAction.SECONDARY) {
    applyTvModalSurface(TvGlassLevel.BUTTON, action)
    stateListAnimator = null
    val ink = when (action) {
        TvModalAction.SECONDARY -> R.color.tv_player_text
        TvModalAction.PRIMARY -> R.color.tv_player_copper
        TvModalAction.DANGER -> R.color.tv_player_danger
    }
    setTextColor(ColorStateList(
        arrayOf(disabled, focused, intArrayOf()),
        intArrayOf(context.getColor(R.color.tv_player_text_weak),
            TvFrostedGlass.INK, context.getColor(ink)),
    ))
    isAllCaps = false
    textSize = 17f
    minHeight = context.drawerPx(50)
    minWidth = context.drawerPx(90)
    gravity = Gravity.CENTER
    val inset = context.drawerPx(14)
    val vertical = context.drawerPx(6)
    setPadding(inset, vertical, inset, vertical)
    if (this is MaterialButton) iconTint = textColors
}

internal fun Context.tvModalButton(@StringRes label: Int, onClick: (View) -> Unit): Button =
    AppCompatButton(this).apply {
        setText(label)
        setOnClickListener(onClick)
    }

internal fun Context.tvModalActions(vararg buttons: Button): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    val gap = drawerPx(10)
    buttons.forEachIndexed { index, button ->
        button.applyTvModalButton()
        addView(button, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            if (index > 0) marginStart = gap
        })
    }
}

internal fun Context.tvModalColumn() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

internal fun LinearLayout.addTvModalSection(view: View, gapDp: Int = 0) {
    addView(view, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
        topMargin = context.drawerPx(gapDp)
    })
}

internal fun TextView.applyTvModalHeading() {
    textSize = 24f
    setTextColor(context.getColor(R.color.tv_player_text))
    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
}

internal fun Context.tvModalTitle(text: CharSequence): TextView = drawerText(text, 24f).apply { applyTvModalHeading() }

internal fun TextView.applyTvModalBody() {
    textSize = 17f
    setTextColor(context.getColor(R.color.tv_player_text_muted))
}

internal fun Context.tvModalCheckBox(@StringRes label: Int): CheckBox = AppCompatCheckBox(this).apply {
    setText(label)
    applyTvModalCheckBox()
}

internal fun CompoundButton.applyTvModalCheckBox() {
    if (this is MaterialCheckBox) isUseMaterialThemeColors = false
    buttonTintList = context.getColorStateList(R.color.tv_drawer_switch_thumb)
    setTextColor(context.getColor(R.color.tv_player_text))
    textSize = 16f
    minHeight = context.drawerPx(48)
    compoundDrawablePadding = context.drawerPx(8)
    setPaddingRelative(context.drawerPx(8), 0, context.drawerPx(10), 0)
    applyTvModalRow()
}

internal fun View.applyTvModalIconAction() {
    applyTvModalSurface(TvGlassLevel.BUTTON, TvModalAction.SECONDARY)
    val size = context.drawerPx(48)
    minimumHeight = size
    minimumWidth = size
    if (this is ImageView) imageTintList = context.getColorStateList(R.color.tv_player_icon_text)
}

internal fun TextInputLayout.applyTvModalInput() {
    val radius = context.drawerPx(12).toFloat()
    boxBackgroundMode = TextInputLayout.BOX_BACKGROUND_OUTLINE
    setBoxCornerRadii(radius, radius, radius, radius)
    background = TvFrostedGlass.drawable(context, TvGlassLevel.TROUGH)
    boxBackgroundColor = Color.TRANSPARENT
    setBoxStrokeColorStateList(ColorStateList(
        arrayOf(disabled, focused, intArrayOf(android.R.attr.state_hovered), intArrayOf()),
        intArrayOf(context.getColor(R.color.tv_player_rim), Color.WHITE,
            context.getColor(R.color.tv_player_rim), context.getColor(R.color.tv_player_rim)),
    ))
    boxStrokeWidth = 1
    boxStrokeWidthFocused = (2.5f * resources.displayMetrics.density).roundToInt()
    defaultHintTextColor = ColorStateList.valueOf(context.getColor(R.color.tv_player_text_muted))
    hintTextColor = tvCopperTint()
    editText?.apply {
        minHeight = context.drawerPx(54)
        textSize = 17f
        setTextColor(context.getColor(R.color.tv_player_text))
        setHintTextColor(context.getColor(R.color.tv_player_text_muted))
        if (android.os.Build.VERSION.SDK_INT >= 26) defaultFocusHighlightEnabled = false
    }
}

internal fun View.styleTvModalControls() {
    when (this) {
        is SwitchCompat -> {
            thumbTintList = context.getColorStateList(R.color.tv_drawer_switch_thumb)
            trackTintList = context.getColorStateList(R.color.tv_drawer_switch_track)
            setTextColor(context.getColor(R.color.tv_player_text))
            textSize = 16f
            minHeight = context.drawerPx(48)
            applyTvModalRow()
        }
        is CheckBox, is RadioButton -> (this as CompoundButton).applyTvModalCheckBox()
        is Button -> applyTvModalButton()
        is TextInputLayout -> applyTvModalInput()
        is ProgressBar -> {
            progressTintList = tvCopperTint()
            indeterminateTintList = tvCopperTint()
            progressBackgroundTintList = ColorStateList.valueOf(context.getColor(R.color.tv_player_rim))
        }
        is ViewGroup -> for (index in 0 until childCount) getChildAt(index).styleTvModalControls()
    }
}
