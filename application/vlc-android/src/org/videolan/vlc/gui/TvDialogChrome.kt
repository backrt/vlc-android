package org.videolan.vlc.gui

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.ScaleDrawable
import android.graphics.drawable.StateListDrawable
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.CheckedTextView
import android.widget.CompoundButton
import android.widget.RadioButton
import android.widget.Button
import android.widget.EditText
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.appcompat.widget.AppCompatButton
import androidx.appcompat.widget.AppCompatCheckBox
import androidx.appcompat.widget.SwitchCompat
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.content.ContextCompat
import androidx.core.widget.NestedScrollView
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.button.MaterialButton
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.slider.Slider
import com.google.android.material.textfield.TextInputLayout
import org.videolan.tools.Settings
import org.videolan.vlc.R
import org.videolan.vlc.gui.dialogs.VLCBottomSheetDialogFragment
import org.videolan.vlc.gui.tv.glass.TvDialogBlurHelper
import org.videolan.vlc.gui.tv.glass.TvFrostedGlass
import org.videolan.vlc.gui.tv.glass.TvGlassLevel
import org.videolan.vlc.gui.tv.infuse.InfuseFocusAnimator
import org.videolan.vlc.gui.tv.infuse.InfuseSurfaceDrawables
import org.videolan.vlc.gui.tv.infuse.InfuseTokens
import org.videolan.vlc.gui.tv.infuse.TvFocusRingController
import org.videolan.vlc.gui.tv.infuse.TvThemeManager
import org.videolan.vlc.gui.tv.infuse.tvPalette
import org.videolan.vlc.gui.video.VideoPlayerActivity
import org.videolan.vlc.gui.view.TvGlassChip
import org.videolan.vlc.gui.view.VerticalSeekBarContainer
import org.videolan.vlc.gui.view.drawerPx
import org.videolan.vlc.gui.view.drawerText
import kotlin.math.roundToInt

/** AndroidX preference editors create their own alerts, including inside player drawers. */
object TvDialogFragmentChrome : FragmentManager.FragmentLifecycleCallbacks() {
    override fun onFragmentStarted(fm: FragmentManager, f: Fragment) {
        val dialog = (f as? DialogFragment)?.dialog ?: return
        if (dialog is TvModalDialog || f is VLCBottomSheetDialogFragment) return
        dialog.applyTvDialogChrome(f.requireActivity())
        dialog.styleAlertButtons()
    }
}

/** Legacy framework and AppCompat alerts are shown directly, outside DialogFragment. */
internal fun Dialog.applyTvAlertFocus() {
    if (!Settings.showTvUi) return
    val activity = ownerActivity ?: TvThemeManager.activity(context)
    if (activity != null) applyTvDialogChrome(activity)
    else TvDialogBlurHelper.applyWindow(window)
    styleAlertButtons()
}

private fun Dialog.styleAlertButtons() {
    for (id in intArrayOf(android.R.id.button1, android.R.id.button2, android.R.id.button3)) {
        val button = findViewById<Button>(id) ?: continue
        button.applyTvModalButton()
        val row = button.parent as? LinearLayout ?: continue
        if (row.orientation == LinearLayout.HORIZONTAL && row.indexOfChild(button) > 0) {
            (button.layoutParams as LinearLayout.LayoutParams).marginStart = button.context.drawerPx(TV_MODAL_ACTION_GAP_DP)
        }
    }
}

fun Dialog.applyTvDialogChrome(activity: Activity, floatingPanel: Boolean = false) {
    TvDialogBlurHelper.applyWindow(window)
    val video = activity is VideoPlayerActivity
    val sheet = findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
    if (sheet == null) {
        // Keep AlertController's content, button references and existing click listeners intact.
        val content = findViewById<ViewGroup>(android.R.id.content) ?: return
        val panel = content.getChildAt(0) ?: return
        if (panel.getTag(org.videolan.resources.R.id.infuse_dialog_frame) == true) return
        val origin = panel.findFocus()
        content.removeView(panel)
        panel.background = panel.context.tvModalPanel()
        panel.elevation = panel.context.drawerPx(16).toFloat()
        panel.applyTvDialogInk()
        val choices = when (this) {
            is androidx.appcompat.app.AlertDialog -> listView
            is android.app.AlertDialog -> listView
            else -> null
        }
        choices?.apply {
            divider = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
            dividerHeight = context.drawerPx(InfuseTokens.MENU_ROW_GAP_DP)
            insetTvModalScroll()
        }
        content.addView(TvDialogBlurHelper.modalFrame(activity, panel, 620, video) { cancel() })
        origin?.requestFocus()
    } else {
        val container = sheet.parent as? CoordinatorLayout ?: return
        // A resumed sheet can be styled again. Keep a single capture owner per container.
        if (container.getTag(org.videolan.resources.R.id.infuse_dialog_frame) == true) return
        InfuseFocusAnimator.markDialogFrame(container)
        TvDialogBlurHelper.attach(activity, container, video)
        sheet.backgroundTintList = null
        if (floatingPanel) {
            sheet.layoutParams = sheet.layoutParams.apply { height = ViewGroup.LayoutParams.MATCH_PARENT }
            sheet.setBackgroundColor(Color.TRANSPARENT)
        } else {
            // Bound the sheet itself so the backdrop can span the whole screen.
            val density = activity.tvUiContext().resources.displayMetrics.density
            val maxWidth = (620 * density).roundToInt()
            sheet.layoutParams = (sheet.layoutParams as CoordinatorLayout.LayoutParams).apply {
                width = minOf(maxWidth, (activity.resources.displayMetrics.widthPixels - (48 * density).roundToInt()).coerceAtLeast(1))
                gravity = Gravity.CENTER_HORIZONTAL
            }
            sheet.background = sheet.context.tvModalPanel()
            sheet.elevation = sheet.context.drawerPx(16).toFloat()
        }
        sheet.applyTvDialogInk()
        BottomSheetBehavior.from(sheet).apply {
            isDraggable = false
            state = BottomSheetBehavior.STATE_EXPANDED
        }
    }
}

/** Include platform and XML fields, including alerts that bypass styleTvModalControls. */
internal fun View.applyTvDialogInk() {
    val palette = context.tvPalette
    fun tint(view: View) {
        when (view) {
            is TextInputLayout -> view.applyTvModalInput()
            is EditText -> view.applyTvModalInput()
            is TextView -> if (palette.isLight) {
                val ink = palette.ink(view.currentTextColor)
                if (ink != view.currentTextColor) view.setTextColor(ink)
            }
            is ViewGroup -> for (i in 0 until view.childCount) tint(view.getChildAt(i))
        }
    }
    tint(this)
}

internal fun View.tvCopperTint(): ColorStateList =
    ColorStateList.valueOf(context.tvPalette.ink(context.getColor(R.color.tv_player_copper)))

internal fun View.applyTvFocusRing() {
    if (android.os.Build.VERSION.SDK_INT >= 26) defaultFocusHighlightEnabled = false
    TvFocusRingController.radius(this, context.drawerPx(12).toFloat())
    if (android.os.Build.VERSION.SDK_INT >= 23) foreground = InfuseSurfaceDrawables(context).cardFocusOutline(12f)
}

internal fun Context.tvActionInk() =
    TvFrostedGlass.buttonText(this, idle = InfuseTokens.TEXT_PRIMARY, selected = InfuseTokens.ACCENT_ICE)

internal fun View.applyTvActionChrome() {
    if (android.os.Build.VERSION.SDK_INT >= 26) defaultFocusHighlightEnabled = false
    TvFocusRingController.radius(this, context.drawerPx(999).toFloat())
    if (this is TvGlassChip) {
        useTvGlass()
    } else {
        backgroundTintList = null
        background = TvFrostedGlass.drawable(context, TvGlassLevel.BUTTON, 999f, focusable = true)
        val ink = context.tvActionInk()
        if (this is TextView) setTextColor(ink)
        if (this is ImageView) imageTintList = ink
        if (this is MaterialButton) iconTint = ink
    }
    if (layoutParams?.width == ViewGroup.LayoutParams.MATCH_PARENT) {
        stateListAnimator = null
        InfuseFocusAnimator.bindControlLift(this, row = true)
    } else {
        stateListAnimator = android.animation.AnimatorInflater.loadStateListAnimator(context, R.animator.tv_player_control_scale)
    }
}

fun SeekBar.applyTvSliderChrome() {
    val palette = context.tvPalette
    val railHeight = context.drawerPx(6)
    fun rail(color: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = railHeight / 2f
    }
    // SeekBar mirrors the whole canvas for RTL. Scale the fill so its moving end stays round.
    val track = LayerDrawable(arrayOf(
        rail(if (palette.isLight) 0xFFDCE3EE.toInt() else 0xFF2A3342.toInt()),
        ScaleDrawable(rail(palette.accent), Gravity.LEFT, 1f, 0f),
    )).apply {
        setId(0, android.R.id.background)
        setId(1, android.R.id.progress)
        for (index in 0 until numberOfLayers) {
            setLayerHeight(index, railHeight)
            setLayerGravity(index, Gravity.FILL_HORIZONTAL or Gravity.CENTER_VERTICAL)
        }
    }

    // Both states occupy the same box so focus never shifts the thumb at either endpoint.
    val diameter = context.drawerPx(24)
    val inset = context.drawerPx(1)
    fun circle(size: Int, stroke: Float, color: Int) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setSize(size, size)
        setColor(Color.WHITE)
        setStroke((stroke * resources.displayMetrics.density).roundToInt().coerceAtLeast(1), color)
    }
    val normal = circle(diameter - 2 * inset, 1.5f, if (palette.isLight) 0xFFCBD5E1.toInt() else 0xFF94A3B8.toInt())
    val active = circle(diameter, 3f, if (palette.isLight) palette.accent else 0xFF60A5FA.toInt())

    // Remove framework tints before replacing the drawables, including the inactive rail tint.
    TvFocusRingController.disable(this)
    background = null
    foreground = null
    stateListAnimator = null
    progressTintList = null
    progressBackgroundTintList = null
    secondaryProgressTintList = null
    thumbTintList = null
    progressDrawable = track
    thumb = StateListDrawable().apply {
        addState(focused, active)
        addState(intArrayOf(), InsetDrawable(normal, inset))
    }
    thumbOffset = diameter / 2
    splitTrack = false
    minimumHeight = context.drawerPx(44)
    val horizontal = context.drawerPx(16)
    val vertical = context.drawerPx(10)
    setPaddingRelative(horizontal, vertical, horizontal, vertical)
    if (android.os.Build.VERSION.SDK_INT >= 26) defaultFocusHighlightEnabled = false
}

internal fun Slider.applyTvSliderChrome() {
    thumbTintList = tvCopperTint()
    trackActiveTintList = tvCopperTint()
    haloTintList = ColorStateList.valueOf(ContextCompat.getColor(context, R.color.tv_player_glass_activated))
    applyTvFocusRing()
    // Equalizer sliders rotate by 270 degrees inside a vertical frame.
    (parent as? VerticalSeekBarContainer)?.let { TvFocusRingController.target(this, it, context.drawerPx(12).toFloat()) }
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
    const val DANGER_GLASS = 0x2EF26D7D
    const val DANGER_TEXT = 0xFFFF8B99.toInt()
    const val DANGER_FOCUS = 0xCC63303E.toInt()

    fun actionSurface(focused: Boolean, danger: Boolean) = when {
        focused && danger -> DANGER_FOCUS
        focused -> InfuseTokens.FOCUS_SURFACE
        danger -> DANGER_GLASS
        else -> GLASS
    }

    fun actionInk(focused: Boolean, danger: Boolean) = when {
        focused -> InfuseTokens.FOCUS_WHITE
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

fun Context.tvModalPanel(): GradientDrawable {
    val palette = tvPalette
    return modalShape(palette.dialogSurface, 20f).apply {
        setStroke(drawerPx(1).coerceAtLeast(1), palette.dialogBorder)
    }
}

private fun View.useModalSurface(surface: StateListDrawable) {
    backgroundTintList = null
    background = surface
    if (android.os.Build.VERSION.SDK_INT >= 23) foreground = null
    stateListAnimator = null
    if (android.os.Build.VERSION.SDK_INT >= 26) defaultFocusHighlightEnabled = false
}

fun Context.tvModalRowInk(normal: Int = InfuseTokens.TEXT_PRIMARY) = InfuseSurfaceDrawables.controlText(this, normal)

fun View.applyTvModalRow() {
    val surfaces = InfuseSurfaceDrawables(context)
    useModalSurface(StateListDrawable().apply {
        addState(disabled, surfaces.disabledSurface(14f))
        addState(focused, surfaces.focusBar(14f))
        addState(intArrayOf(android.R.attr.state_selected), context.modalShape(context.tvPalette.selected, 14f))
        addState(intArrayOf(), context.modalShape(Color.TRANSPARENT, 14f))
    })
    if (this is TextView) {
        setTextColor(context.tvModalRowInk())
        compoundDrawableTintList = textColors
    }
    // The equalizer binds its switches directly, outside the XML control traversal.
    when (this) {
        is SwitchCompat -> {
            thumbTintList = surfaces.switchThumb()
            trackTintList = surfaces.switchTrack()
        }
        is android.widget.Switch -> {
            thumbTintList = surfaces.switchThumb()
            trackTintList = surfaces.switchTrack()
        }
    }
    val scale = if (this is CompoundButton || this is CheckedTextView) InfuseTokens.WIDE_ROW_SCALE else InfuseTokens.ROW_SCALE
    InfuseFocusAnimator.bindControlLift(this, row = true, scale = scale)
}

internal fun View.applyTvModalListRow() = applyTvModalRow()

fun LinearLayout.applyTvModalGroup() {
    background = context.modalShape(context.tvPalette.group, 14f)
    clipChildren = false
    clipToPadding = false
    // Reserve space without drawing a line through the floating outer track.
    dividerDrawable = GradientDrawable().apply {
        setColor(Color.TRANSPARENT)
        setSize(1, context.drawerPx(InfuseTokens.MENU_ROW_GAP_DP))
    }
    showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE
}

private class TvMenuSpacing : RecyclerView.ItemDecoration() {
    override fun getItemOffsets(outRect: Rect, view: View, parent: RecyclerView, state: RecyclerView.State) {
        val position = parent.getChildAdapterPosition(view)
        if (position < 0 || position >= state.itemCount - 1) return
        val existing = (view.layoutParams as? ViewGroup.MarginLayoutParams)?.bottomMargin ?: 0
        outRect.bottom = (parent.context.drawerPx(InfuseTokens.MENU_ROW_GAP_DP) - existing).coerceAtLeast(0)
    }
}

fun RecyclerView.applyTvModalGroup() {
    background = context.modalShape(context.tvPalette.group, 14f)
    insetTvModalScroll()
    if ((0 until itemDecorationCount).none { getItemDecorationAt(it) is TvMenuSpacing }) {
        addItemDecoration(TvMenuSpacing())
    }
}

fun View.applyTvModalAction(action: TvModalAction = TvModalAction.SECONDARY) {
    val danger = action == TvModalAction.DANGER
    val palette = context.tvPalette
    val idle = when {
        !palette.isLight -> TvModalAppearance.actionSurface(false, danger)
        danger -> 0x14AE243D
        else -> 0x100F172A
    }
    useModalSurface(StateListDrawable().apply {
        addState(disabled, InfuseSurfaceDrawables(context).disabledSurface(999f))
        addState(focused, InfuseSurfaceDrawables(context).focusBar(999f).apply {
            setColor(if (palette.isLight) palette.focused else TvModalAppearance.actionSurface(true, danger))
        })
        if (!danger) addState(intArrayOf(android.R.attr.state_selected),
            context.modalShape(context.tvPalette.selected, 999f))
        addState(intArrayOf(), context.modalShape(idle, 999f))
    })
    val ink = ColorStateList(
        arrayOf(disabled, focused, intArrayOf()),
        if (palette.isLight) {
            val color = if (danger) palette.danger else palette.primary
            intArrayOf(palette.disabledPrimary, color, color)
        } else intArrayOf(palette.disabledPrimary, TvModalAppearance.actionInk(true, danger),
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
    InfuseFocusAnimator.bindControlLift(this)
}

const val TV_MODAL_ACTION_GAP_DP = 14

// Native TV actions use TextView, while shared layouts use Button/MaterialButton.
fun TextView.applyTvModalButton(action: TvModalAction = TvModalAction.SECONDARY) {
    applyTvModalAction(action)
    isAllCaps = false
    textSize = 17f
    minHeight = context.drawerPx(50)
    minWidth = context.drawerPx(96)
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

fun Context.tvModalActions(vararg buttons: Button): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    insetTvActionBar(if (buttons.size == 1) 18 else 10)
    val gap = drawerPx(TV_MODAL_ACTION_GAP_DP)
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
    setTextColor(context.tvPalette.primary)
    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
}

internal fun Context.tvModalTitle(text: CharSequence): TextView = drawerText(text, 24f).apply { applyTvModalHeading() }

internal fun TextView.applyTvModalBody() {
    textSize = 17f
    setTextColor(context.tvPalette.ink(context.getColor(R.color.tv_player_text_muted)))
}

internal fun Context.tvModalCheckBox(@StringRes label: Int): CheckBox = AppCompatCheckBox(this).apply {
    setText(label)
    applyTvModalCheckBox()
}

internal fun CompoundButton.applyTvModalCheckBox() {
    if (this is MaterialCheckBox) isUseMaterialThemeColors = false
    buttonTintList = context.tvModalRowInk(InfuseTokens.TEXT_SECONDARY)
    setTextColor(context.tvPalette.primary)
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

private val Context.tvInputStroke get() = (1.5f * resources.displayMetrics.density).roundToInt().coerceAtLeast(1)

private fun View.applyTvInputContent() {
    TvFocusRingController.radius(this, context.drawerPx(12).toFloat())
    if (android.os.Build.VERSION.SDK_INT >= 26) defaultFocusHighlightEnabled = false
    val horizontal = context.drawerPx(16)
    val vertical = context.drawerPx(12)
    setPaddingRelative(horizontal, vertical, horizontal, vertical)
    if (this is TextView) {
        val palette = context.tvPalette
        setTextColor(context.tvModalRowInk())
        setHintTextColor(palette.secondary)
        highlightColor = androidx.core.graphics.ColorUtils.setAlphaComponent(palette.accent, 72)
    }
}

internal fun TextInputLayout.applyTvModalInput() {
    val palette = context.tvPalette
    val radius = context.drawerPx(12).toFloat()
    // Material only installs its box if the child has no pre-existing platform underline.
    if (boxBackgroundMode != TextInputLayout.BOX_BACKGROUND_OUTLINE || boxBackgroundColor != palette.inputSurface) {
        editText?.background = null
    }
    background = null
    boxBackgroundMode = TextInputLayout.BOX_BACKGROUND_OUTLINE
    setBoxCornerRadii(radius, radius, radius, radius)
    boxBackgroundColor = palette.inputSurface
    boxStrokeWidth = context.tvInputStroke
    boxStrokeWidthFocused = context.tvInputStroke
    setBoxStrokeColorStateList(ColorStateList(arrayOf(focused, intArrayOf()),
        intArrayOf(palette.inputFocusedBorder, palette.inputBorder)))
    defaultHintTextColor = ColorStateList.valueOf(palette.secondary)
    hintTextColor = ColorStateList.valueOf(palette.secondary)
    editText?.apply {
        backgroundTintList = null
        minHeight = context.drawerPx(54)
        textSize = 17f
        applyTvInputContent()
    }
}

/** The read-only URL and masked PIN use the same well as the editable field. */
fun View.applyTvInputSurface() {
    val palette = context.tvPalette
    val stroke = context.tvInputStroke
    useModalSurface(StateListDrawable().apply {
        addState(disabled, InfuseSurfaceDrawables(context).disabledSurface(12f))
        addState(focused, InfuseSurfaceDrawables(context).focusBar(12f).apply {
            setColor(palette.inputSurface)
            setStroke(stroke, palette.inputFocusedBorder)
        })
        addState(intArrayOf(), context.modalShape(palette.inputSurface, 12f).apply {
            setStroke(stroke, palette.inputBorder)
        })
    })
    applyTvInputContent()
}

fun EditText.applyTvModalInput() = applyTvInputSurface()

internal fun androidx.appcompat.widget.SearchView.applyTvSearchInput() {
    findViewById<EditText>(androidx.appcompat.R.id.search_src_text)?.applyTvModalInput()
}

internal fun View.styleTvModalControls() {
    when (this) {
        is SwitchCompat, is android.widget.Switch -> {
            (this as TextView).textSize = 16f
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
            progressBackgroundTintList = ColorStateList.valueOf(context.tvPalette.border)
        }
        is ViewGroup -> {
            if (this is NestedScrollView || this is ScrollView) insetTvModalScroll()
            for (index in 0 until childCount) getChildAt(index).styleTvModalControls()
        }
    }
}
