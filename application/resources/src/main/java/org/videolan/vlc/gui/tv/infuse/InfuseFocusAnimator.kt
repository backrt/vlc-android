package org.videolan.vlc.gui.tv.infuse

import android.content.res.ColorStateList
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.View
import android.view.ViewOutlineProvider
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import android.widget.TextView

internal enum class InfuseLift(val scale: Float, val depthDp: Float) {
    Card(1.06f, 10f),
    Row(1.018f, 8f),
    Pill(1.04f, 6f);

    fun scaleFor(focused: Boolean, focusedScale: Float = scale) = if (focused) focusedScale else 1f
    fun depthFor(focused: Boolean) = if (focused) depthDp else 0f
}

object InfuseFocusAnimator {
    internal const val DURATION_MS = 180L

    private val decelerate = DecelerateInterpolator()
    private val lightIcon = ColorStateList.valueOf(InfuseTokens.TEXT_SECONDARY)
    private val darkIcon = ColorStateList.valueOf(InfuseTokens.INK_DARK)
    private val cardOutline = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            outline.setRoundRect(0, 0, view.width, view.height, view.context.infuseDp(14f))
        }
    }

    /** The parent must allow unclipped children. Pass the separate title below the artwork. */
    fun applyCardLift(
        cardView: View, focused: Boolean, titleView: TextView? = null,
        scale: Float = InfuseLift.Card.scale, titleClearanceDp: Float = 4f,
    ) {
        if (cardView.foreground == null) {
            cardView.foreground = InfuseSurfaceDrawables(cardView.context).cardFocusOutline()
        }
        if (cardView.background == null && cardView.outlineProvider === ViewOutlineProvider.BACKGROUND) {
            cardView.outlineProvider = cardOutline
        }
        lift(cardView, focused, scale, InfuseLift.Card)
        if (titleView != null) {
            titleView.setTextColor(if (focused) InfuseTokens.FOCUS_WHITE else InfuseTokens.TEXT_PRIMARY)
            titleView.animate().translationY(titleView.context.infuseDp(if (focused) titleClearanceDp else 0f))
                .setDuration(DURATION_MS).setInterpolator(decelerate)
        }
    }

    /** Pass existing lists from the row binding. The row background is owned by this animator. */
    fun applyRowLift(
        rowView: View,
        focused: Boolean,
        primaryTextViews: List<TextView>,
        secondaryTextViews: List<TextView>,
        iconViews: List<ImageView>,
        scale: Float = InfuseLift.Row.scale,
        animate: Boolean = true,
    ) {
        val surface = (rowView.background as? RowSurface) ?: RowSurface(rowView).also { rowView.background = it }
        surface.alpha = if (focused) 255 else 0
        val primary = InfuseRowAppearance.primary(focused)
        val secondary = InfuseRowAppearance.secondary(focused)
        for (index in primaryTextViews.indices) primaryTextViews[index].setTextColor(primary)
        for (index in secondaryTextViews.indices) secondaryTextViews[index].setTextColor(secondary)
        for (index in iconViews.indices) iconViews[index].imageTintList = if (focused) darkIcon else lightIcon
        lift(rowView, focused, scale, InfuseLift.Row, animate)
    }

    fun applyGroupedRowLift(row: View, focused: Boolean, sidebar: Boolean = false) =
        lift(row, focused, InfuseRowAppearance.scale(sidebar), InfuseLift.Row)

    fun applyPillLift(pillView: View, focused: Boolean, scale: Float = InfuseLift.Pill.scale) =
        lift(pillView, focused, scale, InfuseLift.Pill)

    private fun lift(view: View, focused: Boolean, scale: Float, spec: InfuseLift, animate: Boolean = true) {
        if (Build.VERSION.SDK_INT >= 26 && view.defaultFocusHighlightEnabled) {
            view.defaultFocusHighlightEnabled = false
        }
        val targetScale = spec.scaleFor(focused, scale)
        val targetZ = view.context.infuseDp(spec.depthFor(focused))
        val animator = view.animate()
        animator.cancel()
        if (animate) {
            animator.scaleX(targetScale).scaleY(targetScale).translationZ(targetZ)
                .setDuration(DURATION_MS).setInterpolator(decelerate).start()
        } else {
            view.scaleX = targetScale
            view.scaleY = targetScale
            view.translationZ = targetZ
        }
    }

    private class RowSurface(view: View) : GradientDrawable() {
        init {
            cornerRadius = view.context.infuseDp(14f)
            setColor(InfuseRowAppearance.surface(true, false))
        }
    }
}

/** Applies the shared surface and focus colors to an existing TV control. */
fun View.styleInfuseControl(
    normalColor: Int = InfuseTokens.GHOST_SURFACE,
    cornerDp: Float = 999f,
    textColor: Int = InfuseTokens.TEXT_PRIMARY,
    scale: Float = 1.04f,
) {
    backgroundTintList = null
    background = InfuseSurfaceDrawables(context).control(normalColor, cornerDp)
    val ink = InfuseSurfaceDrawables.controlText(textColor)
    when (this) {
        is TextView -> {
            setTextColor(ink)
            compoundDrawableTintList = ink
        }
        is ImageView -> imageTintList = ink
    }
    val previous = onFocusChangeListener
    onFocusChangeListener = View.OnFocusChangeListener { view, focused ->
        InfuseFocusAnimator.applyPillLift(view, focused, scale)
        previous?.onFocusChange(view, focused)
    }
    InfuseFocusAnimator.applyPillLift(this, isFocused, scale)
}
