package org.videolan.vlc.gui.tv.infuse

import android.animation.ValueAnimator
import android.content.res.ColorStateList
import android.graphics.Outline
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RelativeLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.widget.NestedScrollView
import org.videolan.resources.R

internal enum class InfuseLift(val scale: Float, val depthDp: Float) {
    Card(InfuseTokens.CARD_SCALE, 10f),
    Row(InfuseTokens.ROW_SCALE, 8f),
    Pill(InfuseTokens.PILL_SCALE, 6f);

    fun scaleFor(focused: Boolean, focusedScale: Float = scale) = if (focused) focusedScale else 1f
    fun depthFor(focused: Boolean) = if (focused) depthDp else 0f
}

object InfuseFocusAnimator {
    internal const val DURATION_MS = 180L

    // Keep ViewPropertyAnimator on the UI timeline so pre-draw sees each intermediate matrix.
    // A RenderThread-only transform can otherwise move the artwork without a view traversal.
    val trackTransform = ValueAnimator.AnimatorUpdateListener { }

    private val decelerate = DecelerateInterpolator()
    private val cardOutline = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            outline.setRoundRect(0, 0, view.width, view.height, view.context.infuseDp(14f))
        }
    }

    fun markDialogFrame(frame: ViewGroup) {
        frame.setTag(R.id.infuse_dialog_frame, true)
    }

    // RecyclerView (including Leanback grids), pagers and SwipeRefreshLayout are not
    // layout wrappers. Scroll views inherit FrameLayout and need explicit exclusion.
    private fun ViewGroup.isFocusWrapper(): Boolean {
        if (clipToOutline || clipBounds != null || id == android.R.id.content ||
            getTag(R.id.infuse_dialog_frame) == true) return false
        // DecorView is the root FrameLayout attached directly to the window.
        if (isAttachedToWindow && parent !is ViewGroup) return false
        return when (this) {
            is ScrollView, is HorizontalScrollView, is NestedScrollView -> false
            is LinearLayout, is FrameLayout, is RelativeLayout, is ConstraintLayout -> true
            else -> false
        }
    }

    private fun allowFocusOverflow(view: View) {
        var parent = view.parent as? ViewGroup
        while (parent != null && parent.isFocusWrapper()) {
            if (parent.clipChildren) parent.clipChildren = false
            if (parent.clipToPadding) parent.clipToPadding = false
            parent = parent.parent as? ViewGroup
        }
    }

    /** Modal and page styles can be reapplied to the same control. Own just one listener. */
    fun bindControlLift(
        view: View, row: Boolean = false, scale: Float = if (row) InfuseTokens.ROW_SCALE else InfuseTokens.PILL_SCALE,
    ) {
        val spec = if (row) InfuseLift.Row else InfuseLift.Pill
        val listener = view.onFocusChangeListener
        if (listener is ControlFocus) {
            if (listener.spec == spec && listener.scale == scale) {
                allowFocusOverflow(view)
                return
            }
            listener.spec = spec
            listener.scale = scale
        } else {
            view.onFocusChangeListener = ControlFocus(listener, spec, scale)
        }
        lift(view, view.isFocused && view.isEnabled, scale, spec)
    }

    private class ControlFocus(
        private val previous: View.OnFocusChangeListener?,
        var spec: InfuseLift,
        var scale: Float,
    ) : View.OnFocusChangeListener {
        override fun onFocusChange(view: View, focused: Boolean) {
            previous?.onFocusChange(view, focused)
            lift(view, focused && view.isEnabled, scale, spec)
        }
    }

    /** Include the pending scale when an edge key arrives before the focus animation finishes. */
    fun targetScale(view: View): Float = view.getTag(R.id.infuse_lift_scale) as? Float ?: 1f

    /** Pass the separate title below the artwork. */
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
            val palette = TvThemeManager.palette(titleView.context)
            titleView.setTextColor(if (focused) palette.focusOuter else palette.primary)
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
        val palette = TvThemeManager.palette(rowView.context)
        val primary = if (focused) palette.focusOuter else palette.primary
        val secondary = if (focused) palette.focusOuter else palette.secondary
        for (index in primaryTextViews.indices) primaryTextViews[index].setTextColor(primary)
        for (index in secondaryTextViews.indices) secondaryTextViews[index].setTextColor(secondary)
        val tint = ColorStateList.valueOf(secondary)
        for (index in iconViews.indices) iconViews[index].imageTintList = tint
        lift(rowView, focused, scale, InfuseLift.Row, animate)
    }

    fun applyGroupedRowLift(
        row: View, focused: Boolean, sidebar: Boolean = false, scale: Float = InfuseRowAppearance.scale(sidebar),
    ) = lift(row, focused, scale, InfuseLift.Row)

    fun applyPillLift(pillView: View, focused: Boolean, scale: Float = InfuseLift.Pill.scale) =
        lift(pillView, focused, scale, InfuseLift.Pill)

    private fun lift(view: View, focused: Boolean, scale: Float, spec: InfuseLift, animate: Boolean = true) {
        if (Build.VERSION.SDK_INT >= 26 && view.defaultFocusHighlightEnabled) {
            view.defaultFocusHighlightEnabled = false
        }
        // Many controls are styled before addView(). Recheck the live hierarchy on focus.
        allowFocusOverflow(view)
        val target = spec.scaleFor(focused, scale)
        if (targetScale(view) != target) view.setTag(R.id.infuse_lift_scale, target)
        val targetZ = view.context.infuseDp(spec.depthFor(focused))
        val animator = view.animate()
        animator.cancel()
        if (animate) {
            animator.scaleX(target).scaleY(target).translationZ(targetZ).setUpdateListener(trackTransform)
                .setDuration(DURATION_MS).setInterpolator(decelerate).start()
        } else {
            view.scaleX = target
            view.scaleY = target
            view.translationZ = targetZ
        }
    }

    private class RowSurface(view: View) : TvFocusSurface(view.context, 14f)
}

/** Applies the shared surface and focus colors to an existing TV control. */
fun View.styleInfuseControl(
    normalColor: Int = InfuseTokens.GHOST_SURFACE,
    cornerDp: Float = 999f,
    textColor: Int = InfuseTokens.TEXT_PRIMARY,
    scale: Float = InfuseTokens.PILL_SCALE,
) {
    stateListAnimator = null
    backgroundTintList = null
    background = InfuseSurfaceDrawables(context).control(normalColor, cornerDp)
    elevation = 0f
    val ink = InfuseSurfaceDrawables.controlText(context, textColor)
    when (this) {
        is TextView -> {
            setTextColor(ink)
            compoundDrawableTintList = ink
        }
        is ImageView -> imageTintList = ink
    }
    InfuseFocusAnimator.bindControlLift(this, scale = scale)
}
