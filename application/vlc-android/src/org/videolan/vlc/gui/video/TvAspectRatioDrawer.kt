package org.videolan.vlc.gui.video

import android.view.FocusFinder
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import org.videolan.libvlc.MediaPlayer.ScaleType
import org.videolan.vlc.R
import org.videolan.vlc.gui.tv.glass.TvDialogBlurHelper
import org.videolan.vlc.gui.tvUiContext
import org.videolan.vlc.gui.tv.infuse.InfuseSurfaceDrawables
import org.videolan.vlc.gui.tv.infuse.InfuseTokens
import org.videolan.vlc.gui.view.TvDrawerPanel
import org.videolan.vlc.gui.view.TvEdgeBump
import org.videolan.vlc.gui.view.TvEdgeDirection
import org.videolan.vlc.gui.view.TvFocusFrameLayout
import org.videolan.vlc.gui.view.drawerPx
import org.videolan.vlc.gui.view.insetTvDrawerRows
import org.videolan.vlc.gui.view.drawerRowChrome

internal val TvAspectRatioOrder = listOf(
    ScaleType.SURFACE_BEST_FIT, ScaleType.SURFACE_16_9, ScaleType.SURFACE_FIT_SCREEN, ScaleType.SURFACE_FILL,
    ScaleType.SURFACE_235_1, ScaleType.SURFACE_239_1, ScaleType.SURFACE_16_10, ScaleType.SURFACE_4_3,
).let { preferred -> preferred + ScaleType.entries.filterNot(preferred::contains) }

internal class TvAspectRatioDrawer(
    private val player: VideoPlayerActivity,
    private val root: TvFocusFrameLayout,
    private val applyScale: (ScaleType) -> Unit,
) {
    private val context = player.tvUiContext()
    private val panel = TvDrawerPanel(context, context.getString(R.string.tv_aspect_title))
    private val list = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        clipChildren = false
        clipToPadding = false
    }
    private val rows = TvAspectRatioOrder.associateWith(::addRow)

    init {
        val scroll = ScrollView(context).apply {
            isFocusable = false
            descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
            isVerticalScrollBarEnabled = false
            insetTvDrawerRows()
            addView(list)
        }
        panel.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
            topMargin = context.drawerPx(14)
        })
        panel.attachTo(root, widthDp = 384, marginDp = 32, height = ViewGroup.LayoutParams.MATCH_PARENT)
        TvDialogBlurHelper.attach(player, root, video = true)
        root.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        root.onFocusSearchListener = object : TvFocusFrameLayout.OnFocusSearchListener {
            override fun onFocusSearch(focused: View, direction: Int): View {
                if (direction == View.FOCUS_UP || direction == View.FOCUS_DOWN) {
                    val target = FocusFinder.getInstance().findNextFocus(panel, focused, direction)
                    if (target != null) return target
                    TvEdgeBump.play(focused, if (direction == View.FOCUS_UP) TvEdgeDirection.Up else TvEdgeDirection.Down)
                }
                return focused
            }
        }
    }

    fun showCurrentScale() {
        val scale = player.service?.mediaplayer?.videoScale ?: ScaleType.SURFACE_BEST_FIT
        renderSelection(scale)
        panel.doOnLayout {
            if (!panel.isShown) return@doOnLayout
            rows.getValue(scale).let { if (it.isInTouchMode) it.requestFocusFromTouch() else it.requestFocus() }
        }
    }

    fun renderSelection(scale: ScaleType) {
        rows.forEach { (item, row) ->
            val selected = item == scale
            val isDefault = item == ScaleType.SURFACE_BEST_FIT
            row.isSelected = selected
            val badge = row.findViewById<TextView>(R.id.tv_aspect_badge)
            badge.isVisible = selected || isDefault
            badge.setText(if (selected) R.string.tv_aspect_current_badge else R.string.tv_aspect_default_badge)
            val ink = InfuseSurfaceDrawables.controlText(if (selected) InfuseTokens.TEXT_PRIMARY else InfuseTokens.TEXT_SECONDARY)
            badge.setTextColor(ink)
            badge.compoundDrawableTintList = ink
            badge.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, if (selected) R.drawable.tv_aspect_current_check else 0, 0)
            badge.background = null
        }
        val media = player.service?.currentMediaWrapper
        val resolution = media?.takeIf { it.width > 0 && it.height > 0 }?.let { "${it.width}×${it.height}" }
        val current = context.getString(R.string.tv_aspect_current, scale.aspectRatioLabel(context))
        panel.subtitle.text = if (resolution == null) current else "$current · $resolution"
        panel.subtitle.isVisible = true
    }

    private fun addRow(scale: ScaleType): View {
        val row = LayoutInflater.from(context).inflate(R.layout.tv_video_scale_item, list, false)
        val description = when (scale) {
            ScaleType.SURFACE_BEST_FIT -> R.string.tv_aspect_best_hint
            ScaleType.SURFACE_FIT_SCREEN -> R.string.tv_aspect_fit_hint
            ScaleType.SURFACE_FILL -> R.string.tv_aspect_fill_hint
            ScaleType.SURFACE_235_1 -> R.string.tv_aspect_cinema_hint
            ScaleType.SURFACE_239_1 -> R.string.tv_aspect_scope_hint
            else -> null
        }
        val label = scale.aspectRatioLabel(context)
        row.findViewById<TextView>(R.id.tv_aspect_label).text = label
        description?.let {
            row.findViewById<TextView>(R.id.tv_aspect_description).apply {
                setText(it)
                isVisible = true
            }
        }
        row.contentDescription = if (description == null) label else "$label · ${context.getString(description)}"
        row.drawerRowChrome()
        for (id in intArrayOf(R.id.tv_aspect_label, R.id.tv_aspect_description, R.id.tv_aspect_badge)) {
            row.findViewById<TextView>(id).apply {
                isDuplicateParentStateEnabled = true
                setTextColor(InfuseSurfaceDrawables.controlText(
                    if (id == R.id.tv_aspect_label) InfuseTokens.TEXT_PRIMARY else InfuseTokens.TEXT_SECONDARY,
                ))
            }
        }
        row.setOnClickListener { applyScale(scale) }
        list.addView(row)
        (row.layoutParams as LinearLayout.LayoutParams).bottomMargin = context.drawerPx(InfuseTokens.MENU_ROW_GAP_DP)
        return row
    }

    fun detach() {
        root.onFocusSearchListener = null
        root.background = null
        root.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        root.removeView(panel)
    }
}
