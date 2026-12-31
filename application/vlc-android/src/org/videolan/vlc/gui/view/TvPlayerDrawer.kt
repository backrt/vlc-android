package org.videolan.vlc.gui.view

import android.content.Context
import android.graphics.Typeface
import android.text.TextUtils
import android.view.FocusFinder
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.videolan.vlc.R
import org.videolan.vlc.gui.applyTvModalRow
import org.videolan.vlc.gui.tv.glass.TvDialogBlurHelper
import org.videolan.vlc.gui.video.VideoPlayerActivity
import org.videolan.vlc.gui.tv.infuse.TvThemeManager
import org.videolan.vlc.gui.tvModalPanel
import org.videolan.vlc.gui.tvModalRowInk
import org.videolan.vlc.gui.tv.infuse.InfuseSurfaceDrawables
import org.videolan.vlc.gui.tv.infuse.InfuseTokens

class TvPlayerDrawer(
    context: Context,
    title: CharSequence,
    widthDp: Int = 360,
    marginDp: Int = 32,
    onDismiss: () -> Unit,
) : FrameLayout(context) {
    private val panel = TvDrawerPanel(context, title)
    val body = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        clipChildren = false
        clipToPadding = false
    }

    init {
        setOnClickListener { onDismiss() }
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        panel.addView(body, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f).apply {
            topMargin = context.drawerPx(12)
        })
        panel.attachTo(this, widthDp, marginDp, LayoutParams.MATCH_PARENT)
    }

    fun applyTvModalPanel(usesWindowBackdrop: Boolean = false) {
        panel.background = context.tvModalPanel()
        panel.elevation = context.drawerPx(16).toFloat()
        background = null
        if (!usesWindowBackdrop && childCount == 1) {
            TvThemeManager.activity(context)?.let { activity ->
                TvDialogBlurHelper.attach(activity, this, activity is VideoPlayerActivity)
            }
        }
    }

    fun mount(host: FrameLayout) {
        if (parent != null) return
        // A drawer hosted by a BottomSheet never goes through mount().
        TvThemeManager.activity(context)?.let { TvDialogBlurHelper.attach(it, this, it is VideoPlayerActivity) }
        elevation = context.drawerPx(24).toFloat()
        host.addView(this, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    fun unmount() {
        (parent as? ViewGroup)?.removeView(this)
    }

    override fun focusSearch(focused: View, direction: Int): View =
        FocusFinder.getInstance().findNextFocus(panel, focused, direction) ?: focused
}

internal fun Context.tvPlayerDrawerList(): RecyclerView = RecyclerView(this).apply {
    insetTvDrawerRows()
    layoutManager = LinearLayoutManager(context)
    itemAnimator = null
    isVerticalScrollBarEnabled = false
    descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
    isFocusable = true
}

internal fun RecyclerView.focusDrawerItem(position: Int) {
    val count = adapter?.itemCount ?: 0
    if (count == 0) {
        requestDrawerFocus()
        return
    }
    val target = position.coerceIn(0, count - 1)
    if (findViewHolderForAdapterPosition(target)?.itemView?.isShown != true) scrollToPosition(target)
    doOnLayout {
        if (isShown) (findViewHolderForAdapterPosition(target)?.itemView ?: this).requestDrawerFocus()
    }
}

internal fun View.requestDrawerFocus(): Boolean =
    if (isInTouchMode) requestFocusFromTouch() else requestFocus()

internal class TvPlayerDrawerRow(context: Context, infuse: Boolean = false) : LinearLayout(context) {
    private val titleView = context.drawerText("", 17f).apply {
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val detailView = context.drawerText("", 13f, R.color.tv_player_text_muted).apply {
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
    }
    private val current = ImageView(context).apply {
        setImageResource(R.drawable.tv_aspect_current_check)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    init {
        layoutParams = RecyclerView.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            if (!infuse) bottomMargin = context.drawerPx(InfuseTokens.MENU_ROW_GAP_DP)
        }
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = context.drawerPx(46)
        setPaddingRelative(context.drawerPx(12), context.drawerPx(6), context.drawerPx(12), context.drawerPx(6))
        titleView.isDuplicateParentStateEnabled = true
        detailView.isDuplicateParentStateEnabled = true
        current.isDuplicateParentStateEnabled = true
        if (infuse) {
            id = View.generateViewId()
            isFocusable = true
            titleView.setTextColor(context.tvModalRowInk())
            detailView.setTextColor(context.tvModalRowInk(detailView.currentTextColor))
            current.imageTintList = context.tvModalRowInk()
            applyTvModalRow()
        } else {
            drawerRowChrome()
            titleView.setTextColor(InfuseSurfaceDrawables.controlText(context))
            detailView.setTextColor(InfuseSurfaceDrawables.controlText(context, InfuseTokens.TEXT_SECONDARY))
            current.imageTintList = InfuseSurfaceDrawables.controlText(context)
        }
        addView(LinearLayout(context).apply {
            isDuplicateParentStateEnabled = true
            orientation = VERTICAL
            addView(titleView)
            addView(detailView)
        }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        addView(current, LayoutParams(context.drawerPx(18), context.drawerPx(18)).apply {
            marginStart = context.drawerPx(8)
        })
    }

    fun bind(label: CharSequence, detail: CharSequence?, selected: Boolean = false) {
        titleView.text = label
        detailView.text = detail
        detailView.isVisible = !detail.isNullOrBlank()
        current.isVisible = selected
        isSelected = selected
    }
}
