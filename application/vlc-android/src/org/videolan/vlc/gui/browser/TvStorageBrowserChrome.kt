package org.videolan.vlc.gui.browser

import org.videolan.vlc.gui.tv.glass.TvGlassLevel
import org.videolan.vlc.gui.tv.glass.TvFrostedGlass
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.LayerDrawable
import android.net.Uri
import android.os.Build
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

internal const val TvStorageSafeInset = 48

internal fun Context.storagePx(dp: Int) = (resources.displayMetrics.density * dp).roundToInt()

internal fun View.applyTvStorageFocus(radius: Int, level: TvGlassLevel = TvGlassLevel.CARD) {
    background = TvFrostedGlass.drawable(context, level, radius.toFloat(), focusable = true)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) defaultFocusHighlightEnabled = false
}

internal fun View.applyTvStorageChevron() {
    val chevron = context.getDrawable(R.drawable.ic_chevron_right)?.mutate() ?: return
    chevron.setTint(context.getColor(R.color.tv_player_text_muted))
    foreground = LayerDrawable(arrayOf(chevron)).apply {
        setLayerSize(0, context.storagePx(16), context.storagePx(16))
        setLayerGravity(0, Gravity.END or Gravity.CENTER_VERTICAL)
        setLayerInsetRelative(0, 0, 0, context.storagePx(10), 0)
    }
}

internal fun RecyclerView.applyTvStorageList() {
    clipToPadding = false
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
    private val trail = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
    private val pathScroll = HorizontalScrollView(context).apply {
        isHorizontalScrollBarEnabled = false
        isFocusable = false
        addView(trail)
    }

    init {
        orientation = VERTICAL
        background = TvFrostedGlass.drawable(context, TvGlassLevel.TROUGH, 18f)
        setPadding(0, 0, 0, context.storagePx(12))
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(ImageButton(context).apply {
                contentDescription = context.getString(androidx.appcompat.R.string.abc_action_bar_up_description)
                setImageResource(R.drawable.ic_arrow_back)
                imageTintList = TvFrostedGlass.buttonText()
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                setPadding(context.storagePx(11), context.storagePx(11), context.storagePx(11), context.storagePx(11))
                applyTvStorageFocus(22, TvGlassLevel.BUTTON)
                setOnClickListener { onBack() }
            }, LayoutParams(context.storagePx(44), context.storagePx(44)).apply { marginEnd = context.storagePx(10) })
            addView(pathScroll, LayoutParams(0, context.storagePx(44), 1f))
            if (onAddDirectory != null) addView(pill(context.getString(R.string.add_custom_path), onAddDirectory),
                LayoutParams(LayoutParams.WRAP_CONTENT, context.storagePx(36)).apply { marginStart = context.storagePx(10) })
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        if (showFolderSelectionHint) addView(TextView(context).apply {
            setText(R.string.tv_storage_browser_keys)
            setTextColor(context.getColor(R.color.tv_player_text_muted))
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
                setTextColor(context.getColor(R.color.tv_player_text_weak))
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
        setTextColor(TvFrostedGlass.buttonText())
        applyTvStorageFocus(18, TvGlassLevel.BUTTON)
        isFocusable = click != null
        if (click != null) setOnClickListener { click() } else setTypeface(typeface, Typeface.BOLD)
    }
}
