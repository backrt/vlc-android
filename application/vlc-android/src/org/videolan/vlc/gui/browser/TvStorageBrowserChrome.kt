package org.videolan.vlc.gui.browser

import org.videolan.vlc.gui.tv.infuse.tvPalette
import org.videolan.vlc.gui.tv.infuse.InfuseFocusAnimator
import org.videolan.vlc.gui.tv.infuse.InfuseRowAppearance
import org.videolan.vlc.gui.tv.infuse.InfuseSurfaceDrawables
import org.videolan.vlc.gui.tv.infuse.InfuseTokens
import org.videolan.vlc.gui.tv.infuse.styleInfuseControl
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.LayerDrawable
import android.net.Uri
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.doOnLayout
import androidx.fragment.app.FragmentManager
import androidx.recyclerview.widget.RecyclerView
import org.videolan.vlc.R
import kotlin.math.roundToInt
import org.videolan.vlc.gui.view.clipTvScrollViewport

internal const val TvStorageSafeInset = 48

internal fun Context.storagePx(dp: Int) = (resources.displayMetrics.density * dp).roundToInt()

internal fun View.bindTvStorageRowSurface(title: TextView, subtitle: TextView) {
    background = InfuseSurfaceDrawables(context).groupedRow()
    applyTvStorageRowColors(isFocused, title, subtitle)
}

internal fun applyTvStorageRowColors(focused: Boolean, title: TextView, subtitle: TextView) {
    val palette = title.context.tvPalette
    title.setTextColor(InfuseSurfaceDrawables.controlText(title.context, InfuseRowAppearance.primary(focused)))
    subtitle.setTextColor(InfuseSurfaceDrawables.controlText(
        palette.ink(InfuseRowAppearance.secondary(focused)), palette.focusOuter, palette.disabledSecondary,
    ))
}

internal fun View.animateTvStorageRow(onFocus: (Boolean) -> Unit) {
    val previous = onFocusChangeListener
    onFocusChangeListener = View.OnFocusChangeListener { view, focused ->
        InfuseFocusAnimator.applyGroupedRowLift(view, focused)
        onFocus(focused)
        (view.parent as? View)?.invalidate()
        previous?.onFocusChange(view, focused)
    }
}

internal fun View.applyTvStorageChevron() {
    val chevron = context.getDrawable(R.drawable.ic_chevron_right)?.mutate() ?: return
    chevron.setTintList(InfuseSurfaceDrawables.controlText(context, InfuseTokens.TEXT_SECONDARY))
    foreground = LayerDrawable(arrayOf(chevron)).apply {
        setLayerSize(0, context.storagePx(16), context.storagePx(16))
        setLayerGravity(0, Gravity.END or Gravity.CENTER_VERTICAL)
        setLayerInsetRelative(0, 0, 0, context.storagePx(10), 0)
    }
}

internal fun RecyclerView.applyTvStorageList() {
    clipTvScrollViewport()
    val horizontal = context.storagePx(12)
    val vertical = context.storagePx(8)
    setPadding(horizontal, vertical, horizontal, vertical)
    itemAnimator = null
}

internal class TvStorageNavigation(
    context: Context,
    private val fragments: FragmentManager,
    private val rootTitle: String,
    private val onAddDirectory: (() -> Unit)?,
    private val showFolderSelectionHint: Boolean = true,
    onBack: () -> Unit,
) : LinearLayout(context) {
    private val trail = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        clipChildren = false
        clipToPadding = false
        setPadding(context.storagePx(10), context.storagePx(4), context.storagePx(10), context.storagePx(4))
    }
    private val pathScroll = HorizontalScrollView(context).apply {
        clipTvScrollViewport()
        isHorizontalScrollBarEnabled = false
        isFocusable = false
        addView(trail)
    }

    init {
        orientation = VERTICAL
        clipChildren = false
        clipToPadding = false
        setPadding(0, 0, 0, context.storagePx(12))
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            clipChildren = false
            clipToPadding = false
            addView(ImageButton(context).apply {
                contentDescription = context.getString(androidx.appcompat.R.string.abc_action_bar_up_description)
                setImageResource(R.drawable.ic_arrow_back)
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                setPadding(context.storagePx(11), context.storagePx(11), context.storagePx(11), context.storagePx(11))
                styleInfuseControl()
                setOnClickListener { onBack() }
            }, LayoutParams(context.storagePx(44), context.storagePx(44)).apply { marginEnd = context.storagePx(10) })
            addView(pathScroll, LayoutParams(0, context.storagePx(44), 1f))
            if (onAddDirectory != null) addView(pill(context.getString(R.string.add_custom_path), onAddDirectory),
                LayoutParams(LayoutParams.WRAP_CONTENT, context.storagePx(36)).apply { marginStart = context.storagePx(10) })
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        if (showFolderSelectionHint) addView(TextView(context).apply {
            setText(R.string.tv_storage_browser_keys)
            setTextColor(context.tvPalette.ink(context.getColor(R.color.tv_player_text_muted)))
            textSize = 12f
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = context.storagePx(8) })
    }

    fun showPath(currentTitle: String, firstEntryTitle: String? = rootTitle) {
        trail.removeAllViews()
        for (index in 0 until fragments.backStackEntryCount) {
            val entry = fragments.getBackStackEntryAt(index)
            val title = when {
                entry.name == "root" -> rootTitle
                index == 0 && firstEntryTitle != null -> firstEntryTitle
                else -> Uri.parse(entry.name.orEmpty()).lastPathSegment.orEmpty().ifBlank { rootTitle }
            }
            trail.addView(pill(title) { fragments.popBackStack(entry.id, FragmentManager.POP_BACK_STACK_INCLUSIVE) },
                LayoutParams(LayoutParams.WRAP_CONTENT, context.storagePx(36)))
            trail.addView(TextView(context).apply {
                text = "›"
                setTextColor(context.tvPalette.ink(context.getColor(R.color.tv_player_text_weak)))
                setPadding(context.storagePx(7), 0, context.storagePx(7), 0)
            })
        }
        trail.addView(pill(currentTitle.ifBlank { rootTitle }, null), LayoutParams(LayoutParams.WRAP_CONTENT, context.storagePx(36)))
        trail.doOnLayout { pathScroll.scrollTo((trail.width - pathScroll.width).coerceAtLeast(0), 0) }
    }

    private fun pill(label: String, click: (() -> Unit)?) = TextView(context).apply {
        text = label
        gravity = Gravity.CENTER_VERTICAL
        setPaddingRelative(context.storagePx(12), 0, context.storagePx(12), 0)
        maxWidth = context.storagePx(240)
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        textSize = 15f
        styleInfuseControl(normalColor = 0)
        isFocusable = click != null
        if (click != null) setOnClickListener { click() } else setTypeface(typeface, Typeface.BOLD)
    }
}
