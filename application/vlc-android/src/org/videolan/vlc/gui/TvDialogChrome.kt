package org.videolan.vlc.gui

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.DialogInterface
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import android.widget.RadioButton
import android.widget.Button
import android.widget.EditText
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
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.button.MaterialButton
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.slider.Slider
import com.google.android.material.textfield.TextInputLayout
import org.videolan.vlc.R
import org.videolan.vlc.gui.view.drawerPx
import org.videolan.vlc.gui.tv.glass.TvDialogBlurHelper
import org.videolan.vlc.gui.tv.infuse.InfuseFocusAnimator
import org.videolan.vlc.gui.tv.infuse.InfuseTokens
import org.videolan.vlc.gui.video.VideoPlayerActivity
import org.videolan.vlc.gui.view.TvGlassChip
import org.videolan.vlc.gui.view.drawerText
import kotlin.math.roundToInt

fun Dialog.applyTvDialogChrome(activity: Activity, floatingPanel: Boolean = false) {
    val video = activity is VideoPlayerActivity
    val preservePlayerPanel = video && floatingPanel
    val density = activity.tvUiContext().resources.displayMetrics.density
    val sheet = findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
    window?.apply {
        val width = if (floatingPanel) ViewGroup.LayoutParams.MATCH_PARENT else (620 * density).roundToInt()
        val height = if (sheet == null) ViewGroup.LayoutParams.WRAP_CONTENT else ViewGroup.LayoutParams.MATCH_PARENT
        setLayout(width, height)
        setDimAmount(if (floatingPanel) .28f else .62f)
        if (sheet == null) setBackgroundDrawableResource(
            if (preservePlayerPanel) R.drawable.tv_player_glass_panel else R.drawable.tv_infuse_modal_panel,
        )
    }
    sheet?.let {
        if (!video) {
            (it.parent as? CoordinatorLayout)?.let { container ->
                container.addView(TvDialogBlurHelper.backdrop(activity), 0, CoordinatorLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                ))
                window?.setDimAmount(0f)
            }
        }
        if (floatingPanel) {
            it.layoutParams = it.layoutParams.apply { height = ViewGroup.LayoutParams.MATCH_PARENT }
            it.backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
            it.setBackgroundColor(Color.TRANSPARENT)
        } else {
            it.backgroundTintList = null
            it.background = if (preservePlayerPanel) it.context.getDrawable(R.drawable.tv_player_glass_panel)
                else it.context.tvModalPanel()
        }
        BottomSheetBehavior.from(it).apply {
            isDraggable = false
            state = BottomSheetBehavior.STATE_EXPANDED
        }
    }
    if (this is AlertDialog) {
        listOf(DialogInterface.BUTTON_POSITIVE, DialogInterface.BUTTON_NEGATIVE, DialogInterface.BUTTON_NEUTRAL).forEach {
            getButton(it)?.let { button ->
                if (preservePlayerPanel) button.applyTvActionChrome() else button.applyTvModalButton()
            }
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

internal object TvModalAppearance {
    const val GROUP = 0x0CFFFFFF
    const val GLASS = 0x1FFFFFFF
    const val INPUT = 0x14FFFFFF
    const val DANGER_GLASS = 0x2EF26D7D
    const val DANGER_TEXT = 0xFFFF8B99.toInt()
    const val DANGER_FOCUS = 0xFFF25468.toInt()

    fun actionSurface(focused: Boolean, danger: Boolean) = when {
        focused && danger -> DANGER_FOCUS
        focused -> InfuseTokens.FOCUS_WHITE
        danger -> DANGER_GLASS
        else -> GLASS
    }

    fun actionInk(focused: Boolean, danger: Boolean) = when {
        focused && danger -> InfuseTokens.FOCUS_WHITE
        focused -> InfuseTokens.INK_DARK
        danger -> DANGER_TEXT
        else -> InfuseTokens.TEXT_PRIMARY
    }
}

private val focused = intArrayOf(android.R.attr.state_focused, android.R.attr.state_enabled)
private val disabled = intArrayOf(-android.R.attr.state_enabled)

private fun Context.modalShape(color: Int, corner: Float) = GradientDrawable().apply {
    cornerRadius = corner * resources.displayMetrics.density
    setColor(color)
}

fun Context.tvModalPanel() = requireNotNull(getDrawable(R.drawable.tv_infuse_modal_panel))

private fun View.useModalSurface(surface: StateListDrawable) {
    backgroundTintList = null
    background = surface
    foreground = null
    stateListAnimator = null
    if (android.os.Build.VERSION.SDK_INT >= 26) defaultFocusHighlightEnabled = false
}

fun tvModalRowInk(normal: Int = InfuseTokens.TEXT_PRIMARY) =
    ColorStateList(arrayOf(focused, intArrayOf()), intArrayOf(InfuseTokens.INK_DARK, normal))

fun View.applyTvModalRow() {
    useModalSurface(StateListDrawable().apply {
        addState(focused, context.modalShape(InfuseTokens.FOCUS_WHITE, 14f))
        addState(intArrayOf(android.R.attr.state_selected), context.modalShape(InfuseTokens.SELECTED_SUBTLE, 14f))
        addState(intArrayOf(), context.modalShape(Color.TRANSPARENT, 14f))
    })
    if (this is TextView) {
        setTextColor(tvModalRowInk())
        compoundDrawableTintList = textColors
    }
    liftWithFocus { view, focused -> InfuseFocusAnimator.applyGroupedRowLift(view, focused) }
}

private fun View.liftWithFocus(lift: (View, Boolean) -> Unit) {
    val previous = onFocusChangeListener
    val original = if (previous is ModalLiftListener) previous.previous else previous
    onFocusChangeListener = ModalLiftListener(original, lift)
    lift(this, isFocused && isEnabled)
}

private class ModalLiftListener(
    val previous: View.OnFocusChangeListener?,
    private val lift: (View, Boolean) -> Unit,
) : View.OnFocusChangeListener {
    override fun onFocusChange(view: View, focused: Boolean) {
        previous?.onFocusChange(view, focused)
        lift(view, focused && view.isEnabled)
    }
}

internal fun View.applyTvModalListRow() = applyTvModalRow()

fun LinearLayout.applyTvModalGroup() {
    background = context.modalShape(TvModalAppearance.GROUP, 14f)
    clipChildren = false
    clipToPadding = false
    dividerDrawable = GradientDrawable().apply {
        setColor(InfuseTokens.DIVIDER_HAIRLINE)
        setSize(1, 1)
    }
    showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE
    dividerPadding = context.drawerPx(14)
}

fun RecyclerView.applyTvModalGroup() {
    background = context.modalShape(TvModalAppearance.GROUP, 14f)
    clipChildren = false
    clipToPadding = false
    val inset = context.drawerPx(14).toFloat()
    val paint = Paint().apply { color = InfuseTokens.DIVIDER_HAIRLINE }
    addItemDecoration(object : RecyclerView.ItemDecoration() {
        override fun onDraw(canvas: Canvas, parent: RecyclerView, state: RecyclerView.State) {
            for (index in 0 until parent.childCount) {
                val row = parent.getChildAt(index)
                val position = parent.getChildAdapterPosition(row)
                if (position < 0 || position >= state.itemCount - 1) continue
                val y = row.bottom + row.translationY
                canvas.drawRect(row.left + inset, y, row.right - inset, y + 1f, paint)
            }
        }
    })
}

fun View.applyTvModalAction(action: TvModalAction = TvModalAction.SECONDARY) {
    val danger = action == TvModalAction.DANGER
    useModalSurface(StateListDrawable().apply {
        addState(focused, context.modalShape(TvModalAppearance.actionSurface(true, danger), 999f))
        if (!danger) addState(intArrayOf(android.R.attr.state_selected),
            context.modalShape(InfuseTokens.SELECTED_SUBTLE, 999f))
        addState(intArrayOf(), context.modalShape(TvModalAppearance.actionSurface(false, danger), 999f))
    })
    val ink = ColorStateList(
        arrayOf(disabled, focused, intArrayOf()),
        intArrayOf(InfuseTokens.TEXT_TERTIARY, TvModalAppearance.actionInk(true, danger),
            TvModalAppearance.actionInk(false, danger)),
    )
    when (this) {
        is TextView -> {
            setTextColor(ink)
            compoundDrawableTintList = ink
            if (this is MaterialButton) iconTint = ink
        }
        is ImageView -> imageTintList = ink
    }
    liftWithFocus { view, focused -> InfuseFocusAnimator.applyPillLift(view, focused) }
}

fun Button.applyTvModalButton(action: TvModalAction = TvModalAction.SECONDARY) {
    applyTvModalAction(action)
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

internal fun LinearLayout.insetTvActionBar(horizontalDp: Int = 10) {
    val horizontal = context.drawerPx(horizontalDp)
    val vertical = context.drawerPx(6)
    setPaddingRelative(horizontal, vertical, horizontal, vertical)
    clipChildren = false
    clipToPadding = false
}

internal fun Context.tvModalActions(vararg buttons: Button): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    insetTvActionBar(if (buttons.size == 1) 18 else 10)
    val gap = drawerPx(14)
    buttons.forEachIndexed { index, button ->
        button.applyTvModalButton()
        addView(button, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            if (index > 0) marginStart = gap
        })
    }
}

internal fun Context.tvModalColumn() = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    clipChildren = false
    clipToPadding = false
}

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
    buttonTintList = tvModalRowInk(InfuseTokens.TEXT_SECONDARY)
    setTextColor(context.getColor(R.color.tv_player_text))
    textSize = 16f
    minHeight = context.drawerPx(48)
    compoundDrawablePadding = context.drawerPx(8)
    setPaddingRelative(context.drawerPx(8), 0, context.drawerPx(10), 0)
    applyTvModalRow()
}

internal fun View.applyTvModalIconAction() {
    applyTvModalAction()
    val size = context.drawerPx(48)
    minimumHeight = size
    minimumWidth = size
}

internal fun TextInputLayout.applyTvModalInput() {
    val radius = context.drawerPx(12).toFloat()
    boxBackgroundMode = TextInputLayout.BOX_BACKGROUND_OUTLINE
    setBoxCornerRadii(radius, radius, radius, radius)
    background = null
    boxBackgroundColor = TvModalAppearance.INPUT
    setBoxStrokeColorStateList(ColorStateList(
        arrayOf(disabled, focused, intArrayOf(android.R.attr.state_hovered), intArrayOf()),
        intArrayOf(Color.TRANSPARENT, Color.WHITE, Color.TRANSPARENT, Color.TRANSPARENT),
    ))
    boxStrokeWidth = 0
    boxStrokeWidthFocused = (1.5f * resources.displayMetrics.density).roundToInt().coerceAtLeast(1)
    defaultHintTextColor = ColorStateList.valueOf(context.getColor(R.color.tv_player_text_muted))
    hintTextColor = ColorStateList.valueOf(InfuseTokens.TEXT_SECONDARY)
    editText?.apply {
        minHeight = context.drawerPx(54)
        textSize = 17f
        setTextColor(context.getColor(R.color.tv_player_text))
        setHintTextColor(context.getColor(R.color.tv_player_text_muted))
        if (android.os.Build.VERSION.SDK_INT >= 26) defaultFocusHighlightEnabled = false
    }
}

fun EditText.applyTvModalInput() {
    val inset = context.drawerPx(14)
    val vertical = paddingTop
    useModalSurface(StateListDrawable().apply {
        addState(focused, context.modalShape(TvModalAppearance.INPUT, 12f).apply {
            setStroke((1.5f * resources.displayMetrics.density).roundToInt().coerceAtLeast(1), Color.WHITE)
        })
        addState(intArrayOf(), context.modalShape(TvModalAppearance.INPUT, 12f))
    })
    setPaddingRelative(inset, vertical, inset, paddingBottom)
    setTextColor(InfuseTokens.TEXT_PRIMARY)
    setHintTextColor(InfuseTokens.TEXT_SECONDARY)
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
        is android.widget.ImageButton -> applyTvModalIconAction()
        is RecyclerView -> applyTvModalGroup()
        is EditText -> applyTvModalInput()
        is TextInputLayout -> applyTvModalInput()
        is ProgressBar -> {
            progressTintList = tvCopperTint()
            indeterminateTintList = tvCopperTint()
            progressBackgroundTintList = ColorStateList.valueOf(context.getColor(R.color.tv_player_rim))
        }
        is ViewGroup -> for (index in 0 until childCount) getChildAt(index).styleTvModalControls()
    }
}
