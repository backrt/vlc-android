package org.videolan.television.ui.nativeview

import org.videolan.vlc.gui.tv.infuse.InfuseTokens
import org.videolan.vlc.gui.tv.infuse.styleInfuseControl
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import org.videolan.vlc.gui.tv.glass.TvFrostedGlass
import org.videolan.vlc.gui.view.TvEdgeBump
import org.videolan.vlc.gui.view.TvEdgeDirection

internal enum class CinemaTabSurface { SelectedPill, FocusedPill, FocusedHighlight }

internal data class CinemaTabAppearance(
    val text: Int,
    val underline: Int? = null,
    val surface: CinemaTabSurface? = null,
)

internal enum class CinemaTabLevel(
    val textSizeSp: Float,
    val paddingDp: Int,
    val spacingDp: Int,
    val indicatorThicknessDp: Float,
    val indicatorBottomInsetDp: Float,
    val indicatorSideInsetFraction: Float,
) {
    Primary(16f, 16, 8, 2f, 4f, .25f),
    Secondary(14f, 9, 6, 2.5f, 0f, 0f);

    fun appearance(selected: Boolean, focused: Boolean) = when {
        focused && this == Primary -> CinemaTabAppearance(CinemaStyle.Canvas, surface = CinemaTabSurface.FocusedPill)
        focused -> CinemaTabAppearance(CinemaStyle.Focus, surface = CinemaTabSurface.FocusedHighlight)
        selected -> CinemaTabAppearance(
            CinemaStyle.Text, CinemaStyle.Accent, if (this == Primary) CinemaTabSurface.SelectedPill else null,
        )
        else -> CinemaTabAppearance(if (this == Primary) CinemaStyle.Muted else CinemaStyle.Weak)
    }
}

private class CinemaTabView(
    context: Context, label: CharSequence, private val level: CinemaTabLevel, private val infuse: Boolean,
) : TextView(context) {
    private val indicator = Paint(Paint.ANTI_ALIAS_FLAG)
    private val focused = level.appearance(selected = false, focused = true)
    private val selected = level.appearance(selected = true, focused = false)
    private val idle = level.appearance(selected = false, focused = false)

    init {
        id = View.generateViewId()
        text = label
        gravity = Gravity.CENTER
        textSize = level.textSizeSp
        includeFontPadding = false
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.END
        typeface = if (level == CinemaTabLevel.Primary) Typeface.DEFAULT_BOLD
            else Typeface.create("sans-serif-medium", Typeface.NORMAL)

        val focusedState = intArrayOf(android.R.attr.state_focused)
        val selectedState = intArrayOf(android.R.attr.state_selected)
        val idleState = intArrayOf()
        background = StateListDrawable().apply {
            addState(focusedState, tabBackground(focused.surface))
            addState(selectedState, tabBackground(selected.surface))
            addState(idleState, tabBackground(idle.surface))
        }
        setTextColor(ColorStateList(
            arrayOf(focusedState, selectedState, idleState), intArrayOf(focused.text, selected.text, idle.text),
        ))
        val horizontalPadding = context.dp(level.paddingDp)
        setPaddingRelative(horizontalPadding, 0, horizontalPadding, 0)
        useCinemaFocus()
        if (infuse) {
            styleInfuseControl(normalColor = Color.TRANSPARENT, scale = 1.03f)
            setTextColor(ColorStateList(
                arrayOf(focusedState, selectedState, idleState),
                intArrayOf(InfuseTokens.INK_DARK, InfuseTokens.TEXT_PRIMARY, InfuseTokens.TEXT_SECONDARY),
            ))
        }
    }

    private fun tabBackground(surface: CinemaTabSurface?) = when (surface) {
        CinemaTabSurface.SelectedPill -> CinemaStyle.button(context, 30f, accent = true)
        CinemaTabSurface.FocusedPill -> CinemaStyle.solid(context, CinemaStyle.Text, 30f)
        CinemaTabSurface.FocusedHighlight -> InsetDrawable(context.cinemaHeaderFocus(), 0, context.dp(3), 0, context.dp(3))
        null -> ColorDrawable(Color.TRANSPARENT)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (infuse) return
        val appearance = when {
            isFocused -> focused
            isSelected -> selected
            else -> idle
        }
        val color = appearance.underline ?: return
        indicator.color = color
        val density = resources.displayMetrics.density
        val inset = width * level.indicatorSideInsetFraction
        val bottom = height - level.indicatorBottomInsetDp * density
        val thickness = level.indicatorThicknessDp * density
        val radius = thickness / 2f
        canvas.drawRoundRect(inset, bottom - thickness, width - inset, bottom, radius, radius, indicator)
    }
}

internal class CinemaTabRail(
    context: Context,
    labels: List<CharSequence>,
    level: CinemaTabLevel,
    infuse: Boolean = false,
) : LinearLayout(context) {
    private val itemPadding = context.dp(level.paddingDp)
    private val itemSpacing = context.dp(level.spacingDp)
    private val tabs = labels.map { CinemaTabView(context, it, level, infuse) }
    private var selected = -1
    var onActivate: (Int) -> Unit = {}

    val focusedIndex get() = tabs.indexOfFirst(View::isFocused)

    init {
        gravity = Gravity.START or Gravity.CENTER_VERTICAL
        clipChildren = false
        clipToPadding = false
        tabs.forEachIndexed { index, tab ->
            addView(tab, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT).apply {
                if (index != 0) marginStart = itemSpacing
            })
            tab.setOnClickListener { onActivate(index) }
        }
    }

    fun select(index: Int) {
        if (selected == index) return
        tabs.getOrNull(selected)?.isSelected = false
        selected = index
        tabs.getOrNull(selected)?.isSelected = true
    }

    fun focusSelected() = focus(if (selected >= 0) selected else 0)

    fun focus(index: Int) = tabs.getOrNull(index)?.requestCinemaNativeFocus() == true

    fun move(direction: TvEdgeDirection, onMoved: (Int) -> Unit, onEdge: () -> Boolean = { false }): Boolean {
        val current = focusedIndex
        if (current < 0) return false
        val step = if (layoutDirection == LAYOUT_DIRECTION_RTL) -direction.sign else direction.sign
        val target = current + step
        if (target in tabs.indices) {
            if (focus(target)) onMoved(target)
        } else if (!onEdge()) {
            TvEdgeBump.play(tabs[current], direction)
        }
        return true
    }

    fun fitWidth(availableWidth: Int, minItemWidth: Int) {
        if (tabs.isEmpty()) return
        val insets = paddingStart + paddingEnd + itemSpacing * (tabs.size - 1)
        val maxWidth = ((availableWidth - insets) / tabs.size).coerceAtLeast(0)
        val minWidth = minItemWidth.coerceAtMost(maxWidth)
        val horizontalPadding = minOf(itemPadding, ((maxWidth - context.dp(44)) / 2).coerceAtLeast(0))
        for (tab in tabs) {
            if (tab.maxWidth != maxWidth) tab.maxWidth = maxWidth
            if (tab.minWidth != minWidth) tab.minWidth = minWidth
            if (tab.paddingStart != horizontalPadding) tab.setPaddingRelative(horizontalPadding, 0, horizontalPadding, 0)
        }
    }
}

internal fun Context.cinemaIconButton(icon: Int, label: Int, click: () -> Unit) = ImageButton(this).apply {
    id = View.generateViewId()
    setImageResource(icon)
    contentDescription = getString(label)
    val inset = dp(9)
    setPadding(inset, inset, inset, inset)
    scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
    useCinemaFocus()
    setOnClickListener { click() }
    backgroundTintList = null
    background = CinemaStyle.button(context, 30f, focusable = true)
    imageTintList = TvFrostedGlass.buttonText()
}

internal fun Int.cinemaDirection(): TvEdgeDirection? = when (this) {
    KeyEvent.KEYCODE_DPAD_LEFT -> TvEdgeDirection.Left
    KeyEvent.KEYCODE_DPAD_RIGHT -> TvEdgeDirection.Right
    KeyEvent.KEYCODE_DPAD_UP -> TvEdgeDirection.Up
    KeyEvent.KEYCODE_DPAD_DOWN -> TvEdgeDirection.Down
    else -> null
}

internal fun Int.isCinemaConfirm() =
    this == KeyEvent.KEYCODE_DPAD_CENTER || this == KeyEvent.KEYCODE_ENTER ||
        this == KeyEvent.KEYCODE_NUMPAD_ENTER || this == KeyEvent.KEYCODE_BUTTON_A
