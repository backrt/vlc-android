package org.videolan.vlc.gui

import org.videolan.vlc.gui.tv.infuse.tvPalette
import org.videolan.vlc.gui.tv.infuse.InfuseSurfaceDrawables
import org.videolan.vlc.gui.tv.infuse.styleInfuseControl
import org.videolan.vlc.gui.tv.glass.TvAmbientBackdropView
import org.videolan.vlc.gui.tv.glass.TvGlassLevel
import org.videolan.vlc.gui.tv.glass.TvFrostedGlass
import android.app.Activity
import android.content.res.ColorStateList
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.allViews
import androidx.annotation.StringRes
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.view.children
import androidx.core.view.doOnLayout
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.card.MaterialCardView
import org.videolan.vlc.R
import org.videolan.vlc.gui.view.clipTvScrollViewport
import org.videolan.vlc.gui.view.drawerFocusRing
import org.videolan.vlc.gui.view.drawerPx

internal fun Activity.setTvDocumentContent(
    @StringRes title: Int, body: View, initialFocus: View? = null, infuse: Boolean = false,
) {
    val context = tvUiInflater().context
    (body.parent as? ViewGroup)?.removeView(body)
    val back = context.tvModalButton(R.string.close) { finish() }
    back.applyTvModalButton()
    back.background = TvFrostedGlass.drawable(context, TvGlassLevel.BUTTON, radiusDp = 999f, focusable = true)
    back.setTextColor(TvFrostedGlass.buttonText(context))
    if (infuse) back.styleInfuseControl()
    val header = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        clipChildren = false
        clipToPadding = false
        val inset = context.drawerPx(12)
        setPaddingRelative(inset, inset, inset, inset)
        background = if (infuse) null else TvFrostedGlass.drawable(context, TvGlassLevel.TROUGH, 20f)
        addView(context.tvModalTitle(getText(title)), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        addView(back)
    }
    val screen = context.tvModalColumn().apply {
        val inset = context.drawerPx(48)
        if (infuse) background = InfuseSurfaceDrawables(context).canvas()
        setPaddingRelative(inset, inset, inset, inset)
        addTvModalSection(header)
        addView(body, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
            topMargin = context.drawerPx(12)
        })
    }
    setContentView(screen)
    if (!infuse) TvAmbientBackdropView.install(this)
    screen.doOnLayout { (initialFocus ?: back).requestFocus() }
}

internal fun MaterialCardView.applyTvDocumentCard(focusable: Boolean = true) {
    radius = context.drawerPx(18).toFloat()
    val palette = context.tvPalette
    cardElevation = 0f
    strokeWidth = context.drawerPx(1).coerceAtLeast(1)
    strokeColor = palette.border
    allViews.filterIsInstance<TextView>().forEach { it.setTextColor(palette.primary) }
    setCardBackgroundColor(ColorStateList(
        arrayOf(intArrayOf(android.R.attr.state_focused), intArrayOf()),
        intArrayOf(palette.focused, palette.surface),
    ))
    if (focusable) {
        isFocusable = true
        drawerFocusRing()
    }
}

internal fun RecyclerView.applyTvDocumentList() {
    background = null
    clipTvScrollViewport()
    val horizontal = context.drawerPx(12)
    setPadding(horizontal, context.drawerPx(8), horizontal, paddingBottom)
}

internal fun CoordinatorLayout.tvDocumentBody(content: View): View {
    children.filterIsInstance<AppBarLayout>().toList().forEach(::removeView)
    background = null
    (content.layoutParams as CoordinatorLayout.LayoutParams).behavior = null
    return this
}
