package org.videolan.vlc.gui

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
import androidx.annotation.StringRes
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.view.children
import androidx.core.view.doOnLayout
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.card.MaterialCardView
import org.videolan.vlc.R
import org.videolan.vlc.gui.view.drawerFocusRing
import org.videolan.vlc.gui.view.drawerPx

internal fun Activity.setTvDocumentContent(
    @StringRes title: Int, body: View, initialFocus: View? = null, infuse: Boolean = false,
) {
    val context = tvUiInflater().context
    (body.parent as? ViewGroup)?.removeView(body)
    val back = context.tvModalButton(R.string.close) { finish() }
    back.applyTvModalButton()
    back.background = TvFrostedGlass.drawable(context, TvGlassLevel.BUTTON, focusable = true)
    back.setTextColor(TvFrostedGlass.buttonText())
    if (infuse) back.styleInfuseControl()
    val header = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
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
    cardElevation = 0f
    strokeWidth = 1
    strokeColor = context.getColor(R.color.tv_player_rim)
    setCardBackgroundColor(ColorStateList(
        arrayOf(intArrayOf(android.R.attr.state_focused), intArrayOf()),
        intArrayOf(context.getColor(R.color.tv_player_glass_focus), context.getColor(R.color.tv_player_glass)),
    ))
    if (focusable) {
        isFocusable = true
        drawerFocusRing()
    }
}

internal fun CoordinatorLayout.tvDocumentBody(content: View): View {
    children.filterIsInstance<AppBarLayout>().toList().forEach(::removeView)
    background = null
    (content.layoutParams as CoordinatorLayout.LayoutParams).behavior = null
    return this
}
