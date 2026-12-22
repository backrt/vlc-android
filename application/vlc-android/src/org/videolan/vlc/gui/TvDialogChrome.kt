package org.videolan.vlc.gui

import android.app.Activity
import android.app.Dialog
import android.content.DialogInterface
import android.content.res.ColorStateList
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.slider.Slider
import org.videolan.vlc.R
import kotlin.math.roundToInt

internal fun Dialog.applyTvDialogChrome(activity: Activity) {
    val density = activity.tvUiContext().resources.displayMetrics.density
    val sheet = findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
    window?.apply {
        setLayout((620 * density).roundToInt(), if (sheet == null) ViewGroup.LayoutParams.WRAP_CONTENT else ViewGroup.LayoutParams.MATCH_PARENT)
        setDimAmount(.62f)
        if (sheet == null) setBackgroundDrawableResource(R.drawable.tv_player_glass_panel)
    }
    sheet?.let {
        it.setBackgroundResource(R.drawable.tv_player_glass_panel)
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
    when (this) {
        is MaterialButton -> {
            backgroundTintList = ContextCompat.getColorStateList(context, R.color.tv_dialog_action_fill)
            setTextColor(ContextCompat.getColorStateList(context, R.color.tv_player_control_text))
            iconTint = ContextCompat.getColorStateList(context, R.color.tv_player_control_text)
            applyTvFocusRing()
        }
        is Chip -> {
            chipBackgroundColor = ContextCompat.getColorStateList(context, R.color.tv_dialog_action_fill)
            setTextColor(ContextCompat.getColorStateList(context, R.color.tv_player_control_text))
            applyTvFocusRing()
        }
        else -> {
            setBackgroundResource(R.drawable.tv_player_glass_control)
            if (this is TextView) setTextColor(ContextCompat.getColorStateList(context, R.color.tv_player_control_text))
            if (this is ImageView) imageTintList = ContextCompat.getColorStateList(context, R.color.tv_player_icon_text)
        }
    }
    stateListAnimator = android.animation.AnimatorInflater.loadStateListAnimator(context, R.animator.tv_player_control_scale)
}

internal fun SeekBar.applyTvSliderChrome() {
    thumbTintList = tvCopperTint()
    progressTintList = tvCopperTint()
    applyTvFocusRing()
}

internal fun Slider.applyTvSliderChrome() {
    thumbTintList = tvCopperTint()
    trackActiveTintList = tvCopperTint()
    haloTintList = ColorStateList.valueOf(Color.argb(50, 217, 110, 82))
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
