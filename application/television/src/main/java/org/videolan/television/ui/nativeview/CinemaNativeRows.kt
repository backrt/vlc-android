package org.videolan.television.ui.nativeview

import org.videolan.vlc.gui.tv.infuse.tvPalette
import org.videolan.vlc.gui.view.InfuseListDecoration
import android.view.KeyEvent
import androidx.core.view.ViewCompat
import org.videolan.vlc.gui.tv.infuse.styleInfuseControl
import org.videolan.vlc.gui.tv.infuse.InfuseFocusAnimator
import org.videolan.vlc.gui.tv.infuse.InfuseRowAppearance
import org.videolan.vlc.gui.tv.infuse.InfuseSurfaceDrawables
import org.videolan.vlc.gui.tv.infuse.InfuseTokens
import org.videolan.vlc.gui.tv.infuse.TvFocusRingController
import org.videolan.vlc.gui.tv.glass.TvFrostedGlass
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import org.videolan.vlc.gui.view.TvEdgeDirection
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.recyclerview.widget.RecyclerView
import kotlin.math.roundToInt
import org.videolan.television.metadata.MediaArtwork


internal data class CinemaRowAction(val key: String, val label: String, @DrawableRes val icon: Int)

internal data class CinemaNativeRow(
    val key: String,
    val title: String,
    val subtitle: String? = null,
    val value: String? = null,
    @DrawableRes val icon: Int = 0,
    val artKey: String? = null,
    val enabled: Boolean = true,
    val heading: Boolean = false,
    val highlighted: Boolean = false,
    val centered: Boolean = false,
    val category: Boolean = false,
    val checked: Boolean? = null,
    val progress: Int? = null,
    val swatch: Int? = null,
    val colorChip: Int? = null,
    val actions: List<CinemaRowAction> = emptyList(),
    val badges: List<Int> = emptyList(),
    val bands: List<Float> = emptyList(),
    val emphasizeValue: Boolean = false,
)

internal class CinemaNativeRowView(
    context: Context, private val infuse: Boolean = false, private val grouped: Boolean = false,
) : FrameLayout(context) {
    private data class Surface(
        val swatch: Int?, val heading: Boolean, val centered: Boolean, val highlighted: Boolean, val category: Boolean,
        val enabled: Boolean,
    )

    private val palette = context.tvPalette
    private var surface: Surface? = null
    // Swatches have a separate RecyclerView type. The actual color occupies the inset area.
    private val swatchView by lazy(LazyThreadSafetyMode.NONE) {
        View(context).also { swatch ->
            addView(swatch, 0, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT).apply {
                val gap = px(4f)
                setMargins(gap, gap, gap, gap)
            })
            TvFocusRingController.target(this, swatch, 7f * resources.displayMetrics.density)
        }
    }
    private val check = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_INSIDE
        setImageResource(org.videolan.vlc.R.drawable.ic_check)
        imageTintList = ColorStateList.valueOf(palette.ink(CinemaStyle.Accent))
        setPadding(px(3f), px(3f), px(3f), px(3f))
        background = CinemaStyle.chip(context)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private val body = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        clipChildren = false
        clipToPadding = false
    }
    private val icon = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_INSIDE }
    private val bands = CinemaBandsView(context)
    private val badges = LinearLayout(context)
    private var boundKey: String? = null
    private var checked: Boolean? = null
    private val title = label(16f).apply { if (infuse) typeface = android.graphics.Typeface.DEFAULT_BOLD }
    private val subtitle = label(13f, maxLines = 2)
    private val value = label(14f)
    private val switch = CinemaSwitchView(context)
    private val colorChip = View(context)
    private val progress = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply {
        max = 100
        progressDrawable = CinemaStyle.progress(context, 3f)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private val actionStrip = LinearLayout(context)
    private val rowLabel = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        addView(title, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(subtitle, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    init {
        if (android.os.Build.VERSION.SDK_INT >= 26) defaultFocusHighlightEnabled = false
        clipChildren = false
        clipToPadding = false
        descendantFocusability = FOCUS_BEFORE_DESCENDANTS
        body.addView(icon, LinearLayout.LayoutParams(px(36f), px(36f)).apply { marginEnd = px(10f) })
        body.addView(bands, LinearLayout.LayoutParams(px(42f), px(32f)).apply { marginEnd = px(10f) })
        body.addView(rowLabel, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        body.addView(progress, LinearLayout.LayoutParams(px(72f), px(10f)).apply { marginStart = px(8f) })
        body.addView(value, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginStart = px(8f) })
        body.addView(switch, LinearLayout.LayoutParams(
            px(CinemaSwitchGeometry.TrackWidthDp.toFloat()), px(CinemaSwitchGeometry.TrackHeightDp.toFloat()),
        ).apply { marginStart = px(CinemaSwitchGeometry.LabelGapDp.toFloat()) })
        body.addView(colorChip, LinearLayout.LayoutParams(px(30f), px(20f)).apply { marginStart = px(10f) })
        body.addView(badges, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        body.addView(actionStrip, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        addView(body, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(check, LayoutParams(px(18f), px(18f), Gravity.CENTER))
    }

    fun bind(
        row: CinemaNativeRow, width: Int, height: Int,
        onClick: (() -> Unit)?, onOptions: (() -> Boolean)?, onAction: (String) -> Unit,
    ) {
        val swatch = row.swatch
        val rowHeight = when {
            row.heading -> px(34f)
            row.centered -> LayoutParams.WRAP_CONTENT
            else -> height
        }
        minimumHeight = if (row.centered) height else 0
        val sameRow = boundKey == row.key && checked != null
        boundKey = row.key
        checked = row.checked
        switch.visibility = if (row.checked != null) VISIBLE else GONE
        switch.isEnabled = row.enabled
        switch.bind(row.checked == true, animate = sameRow && row.checked != null)
        if (layoutParams.width != width || layoutParams.height != rowHeight) {
            layoutParams.width = width
            layoutParams.height = rowHeight
            requestLayout()
        }
        body.visibility = if (swatch == null) VISIBLE else GONE
        check.visibility = if (swatch != null && row.highlighted) VISIBLE else GONE
        isSelected = row.highlighted
        val inset = px(if (row.checked != null) 16f else 12f)
        val horizontalInset = if (infuse) px(22f) else inset
        body.setPaddingRelative(horizontalInset, px(4f), horizontalInset, px(4f))
        contentDescription = if (swatch != null) row.title else null
        if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = row.heading
        isEnabled = row.enabled
        setOnClickListener(if (onClick == null || !row.enabled || row.heading) null else OnClickListener { onClick() })
        isClickable = onClick != null && row.enabled && !row.heading
        setOnLongClickListener(if (onOptions == null || !row.enabled || row.heading) null else OnLongClickListener { onOptions() })
        isLongClickable = onOptions != null && row.enabled && !row.heading
        isFocusable = row.enabled && !row.heading

        val newSurface = Surface(swatch, row.heading, row.centered, row.highlighted, row.category, row.enabled)
        if (surface != newSurface) {
            background = when {
                swatch != null -> {
                    swatchView.background = cinemaSwatchBackground(context, swatch, row.highlighted)
                    null
                }
                row.heading -> null
                !row.enabled -> InfuseSurfaceDrawables(context).disabledSurface(if (row.centered || row.category) 12f else 14f)
                infuse && row.centered -> InfuseSurfaceDrawables(context).control(InfuseTokens.DEVICE_SURFACE, 12f)
                infuse && grouped -> InfuseSurfaceDrawables(context).groupedRow(row.category)
                infuse -> InfuseSurfaceDrawables(context).control(
                    normalColor = if (row.category) InfuseTokens.GROUP_SURFACE else InfuseTokens.GHOST_SURFACE,
                    cornerDp = InfuseRowAppearance.corner(row.category),
                )
                row.centered -> CinemaStyle.button(context, accent = row.highlighted, focusable = true)
                else -> CinemaStyle.focusBackground(context, accent = row.highlighted)
            }
            surface = newSurface
        }
        if (swatch != null) {
            onFocusChangeListener = OnFocusChangeListener { _, focused -> scaleSwatch(focused) }
            scaleSwatch(isFocused)
            return
        }
        onFocusChangeListener = OnFocusChangeListener { _, focused ->
            applyRowFocus(row, focused)
            if (infuse) (parent as? View)?.invalidate()
        }
        scaleSwatch(false)
        title.text = row.title
        title.maxLines = if (row.centered) Int.MAX_VALUE else 1
        title.ellipsize = if (row.centered) null else TextUtils.TruncateAt.END
        title.gravity = if (row.centered) Gravity.CENTER else Gravity.START
        subtitle.optional(row.subtitle)
        value.optional(row.value)
        val horizontal = if (row.emphasizeValue) px(12f) else 0
        val vertical = if (row.emphasizeValue) px(5f) else 0
        value.setPadding(horizontal, vertical, horizontal, vertical)
        value.background = if (row.enabled && row.emphasizeValue) InfuseSurfaceDrawables(context).selectedSubtlePill(999f) else null
        progress.visibility = if (row.progress != null) VISIBLE else GONE
        if (row.progress != null) progress.progressTintList = ColorStateList.valueOf(
            if (row.enabled) palette.ink(CinemaStyle.Accent) else palette.disabledTrack
        )
        progress.progress = row.progress ?: 0
        setArtwork(row.icon, null)
        bands.values = row.bands
        bands.visibility = if (row.bands.isEmpty()) GONE else VISIBLE
        badges.removeAllViews()
        row.badges.forEach { iconId ->
            badges.addView(ImageView(context).apply {
                setImageResource(iconId)
            }, LinearLayout.LayoutParams(px(16f), px(16f)).apply { marginStart = px(6f) })
        }
        colorChip.visibility = if (row.colorChip != null) VISIBLE else GONE
        colorChip.background = row.colorChip?.let { color ->
            GradientDrawable().apply {
                cornerRadius = px(10f).toFloat()
                setColor(if (row.enabled) color else palette.disabledTrack)
            }
        }
        ViewCompat.setStateDescription(this, row.value)
        bindActions(row.actions, onAction)
        applyRowFocus(row, isFocused)
    }

    private fun applyRowFocus(row: CinemaNativeRow, focused: Boolean) {
        val lifted = focused && row.enabled && !row.heading
        if (infuse) {
            val scale = if (row.checked != null && !row.category) InfuseTokens.WIDE_ROW_SCALE else InfuseRowAppearance.scale(row.category)
            InfuseFocusAnimator.applyGroupedRowLift(this, lifted, scale = scale)
        }
        title.setTextColor(palette.ink(when {
            !row.enabled && !row.heading -> palette.disabledPrimary
            lifted -> InfuseTokens.FOCUS_WHITE
            infuse -> if (row.heading) InfuseTokens.TEXT_SECONDARY else InfuseTokens.TEXT_PRIMARY
            row.highlighted || row.heading -> CinemaStyle.AccentLight
            else -> CinemaStyle.Text
        }))
        val secondary = InfuseRowAppearance.secondary(lifted)
        subtitle.setTextColor(palette.ink(when {
            !row.enabled -> palette.disabledSecondary
            infuse || lifted -> secondary
            else -> CinemaStyle.Muted
        }))
        val detail = palette.ink(when {
            !row.enabled -> palette.disabledSecondary
            row.emphasizeValue -> CinemaStyle.AccentLight
            infuse || lifted -> secondary
            else -> CinemaStyle.AccentLight
        })
        value.setTextColor(detail)
        updateIconTint(lifted)
        for (index in 0 until badges.childCount) {
            (badges.getChildAt(index) as ImageView).imageTintList = ColorStateList.valueOf(detail)
        }
    }

    fun recycleSwitch() {
        boundKey = null
        checked = null
        switch.bind(false, animate = false)
    }

    var ambientArtwork: Bitmap? = null
        private set

    private fun updateIconTint(focused: Boolean) {
        icon.imageTintList = when {
            ambientArtwork != null -> null
            !isEnabled -> ColorStateList.valueOf(palette.disabledSecondary)
            focused -> ColorStateList.valueOf(palette.focusOuter)
            infuse || palette.isLight -> ColorStateList.valueOf(palette.secondary)
            else -> null
        }
    }

    fun setArtwork(@DrawableRes fallback: Int, artwork: Bitmap?) {
        val changed = ambientArtwork !== artwork
        ambientArtwork = artwork
        if (changed && hasFocus()) cinemaAmbient()?.refresh()
        icon.visibility = if (fallback != 0 || artwork != null) VISIBLE else GONE
        icon.scaleType = if (artwork != null) ImageView.ScaleType.CENTER_CROP else ImageView.ScaleType.CENTER_INSIDE
        updateIconTint(isFocused)
        if (artwork != null) icon.setImageBitmap(artwork)
        else if (fallback != 0) icon.setImageResource(fallback)
        else icon.setImageDrawable(null)
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        checked?.let {
            info.className = android.widget.Switch::class.java.name
            info.isCheckable = true
            info.isChecked = it
        }
    }

    fun focusAction(towardsStart: Boolean): Boolean {
        val focused = findFocus()
        if (focused === this) {
            return !towardsStart && actionStrip.getChildAt(0)?.requestFocus() == true
        }
        val index = actionStrip.indexOfChild(focused)
        if (index < 0) return false
        return if (towardsStart && index == 0) requestFocus()
        else actionStrip.getChildAt(index + if (towardsStart) -1 else 1)?.requestFocus() == true
    }

    override fun requestChildFocus(child: View?, focused: View?) {
        super.requestChildFocus(child, focused)
        isActivated = true
    }

    override fun dispatchSetActivated(activated: Boolean) = Unit

    override fun clearChildFocus(child: View?) {
        super.clearChildFocus(child)
        isActivated = false
    }

    private fun bindActions(actions: List<CinemaRowAction>, onAction: (String) -> Unit) {
        for (index in 0 until maxOf(actions.size, actionStrip.childCount)) {
            val button = (actionStrip.getChildAt(index) as? ImageView) ?: ImageView(context).apply {
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                setPadding(px(8f), px(8f), px(8f), px(8f))
                if (infuse) styleInfuseControl(InfuseTokens.CANVAS, cornerDp = 9f)
                else {
                    background = CinemaStyle.button(context, radius = 9f, focusable = true)
                    imageTintList = TvFrostedGlass.buttonText(context)
                }
                actionStrip.addView(this, LinearLayout.LayoutParams(px(36f), px(36f)).apply { marginStart = px(4f) })
            }
            val action = actions.getOrNull(index)
            if (action == null && button.hasFocus()) button.clearCinemaFocus()
            button.visibility = if (action == null) GONE else VISIBLE
            button.isEnabled = isEnabled
            button.isFocusable = action != null && isEnabled
            if (action != null) {
                button.contentDescription = action.label
                button.setImageResource(action.icon)
                button.setOnClickListener(if (isEnabled) OnClickListener { onAction(action.key) } else null)
            } else button.setOnClickListener(null)
        }
    }

    private fun scaleSwatch(focused: Boolean) {
        scaleX = if (focused) 1.06f else 1f
        scaleY = scaleX
        translationZ = if (focused) px(5f).toFloat() else 0f
    }

    private fun TextView.optional(text: String?) {
        this.text = text
        visibility = if (text.isNullOrBlank()) GONE else VISIBLE
    }

    private fun label(sp: Float, maxLines: Int = 1) = TextView(context).apply {
        textSize = sp
        this.maxLines = maxLines
        ellipsize = TextUtils.TruncateAt.END
        includeFontPadding = false
    }

    private fun px(dp: Float) = (dp * resources.displayMetrics.density).roundToInt()
}

internal class CinemaNativeRowsView(
    context: Context, private val infuse: Boolean = false, private val grouped: Boolean = false,
) : CinemaVerticalView<CinemaNativeRow>(context, CinemaNativeRow::key, { old, new -> old == new }) {
    init {
        if (grouped) addItemDecoration(InfuseListDecoration { entries.getOrNull(it)?.heading == true })
    }
    private var cellWidth = 0
    private var cellHeight = 0
    private var focusableBounds = false
    var onClick: ((String) -> Unit)? = null
    var onOptions: ((String) -> Boolean)? = null
    var onDetails: ((String, Boolean) -> Boolean)? = null
    var onRowFocus: (String) -> Unit = {}
    var onAction: (String, String) -> Unit = { _, _ -> }
    var loadArtwork: suspend (String) -> MediaArtwork? = { null }

    fun sizeCells(width: Int, height: Int, focusableBounds: Boolean) {
        val changed = cellWidth != width || cellHeight != height
        cellWidth = width
        cellHeight = height
        this.focusableBounds = focusableBounds
        if (changed) dimensionsChanged()
    }

    override fun requestChildFocus(child: View?, focused: View?) {
        super.requestChildFocus(child, focused)
        child?.let { entries.getOrNull(getChildAdapterPosition(it)) }?.let { onRowFocus(it.key) }
    }

    override fun canFocus(item: CinemaNativeRow) = item.enabled && !item.heading
    override fun viewType(item: CinemaNativeRow) = if (item.swatch == null) 0 else 1

    override fun handleDirection(index: Int, direction: TvEdgeDirection): Boolean {
        if (focusableBounds && index in entries.indices) when (direction) {
            TvEdgeDirection.Up -> {
                val previous = (index - 1 downTo 0).firstOrNull { canFocus(entries[it]) }
                return previous?.let(::moveTo) ?: focusAbove()
            }
            TvEdgeDirection.Down -> {
                val next = (index + 1 until entries.size).firstOrNull { canFocus(entries[it]) }
                return next?.let(::moveTo) ?: handleCinemaEdge(CinemaGridEdge.Bottom, direction, onBottom)
            }
            TvEdgeDirection.Left, TvEdgeDirection.Right -> Unit
        }
        if (direction.horizontal && entries.getOrNull(index)?.actions?.isNotEmpty() == true) {
            val row = findViewHolderForAdapterPosition(index)?.itemView as? CinemaNativeRowView
            val towardsStart = (direction == TvEdgeDirection.Left) != (layoutDirection == LAYOUT_DIRECTION_RTL)
            if (row?.focusAction(towardsStart) == true) return true
        }
        return super.handleDirection(index, direction)
    }

    override fun createHolder(parent: ViewGroup, type: Int): RecyclerView.ViewHolder =
        NativeHolder(CinemaNativeRowView(parent.context, infuse, grouped).apply {
            layoutParams = parent.cinemaChildParams(cellWidth, cellHeight)
        })

    override fun bindHolder(holder: RecyclerView.ViewHolder, item: CinemaNativeRow, position: Int) {
        val native = holder as NativeHolder
        val artCard = CinemaShelfCard(item.key, item.title, 0f, item.icon, artKey = item.artKey)
        val prior = native.artCard
        native.row.bind(
            item, cellWidth, cellHeight,
            onClick?.let { { onClick?.invoke(item.key) } },
            onOptions?.let { { onOptions?.invoke(item.key) == true } },
        ) { onAction(item.key, it) }
        native.row.setOnKeyListener { _, code, event ->
            if (!item.enabled || item.heading) return@setOnKeyListener false
            val released = event.action == KeyEvent.ACTION_UP && !event.isCanceled
            when {
                onOptions != null && code.isCinemaOptionsKey() -> {
                    if (released) onOptions?.invoke(item.key)
                    true
                }
                code == KeyEvent.KEYCODE_BUTTON_Y || code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE ->
                    onDetails?.invoke(item.key, released) == true
                else -> false
            }
        }
        native.artCard = artCard
        if (item.artKey != null || prior?.artKey != null) {
            // The row bind restores the placeholder, so reapply any cached artwork.
            native.artwork.bind(null, artCard, scope) { loadArtwork(item.key) }
        }
    }

    override fun recycleHolder(holder: RecyclerView.ViewHolder) {
        val native = holder as NativeHolder
        native.artwork.clear()
        native.artCard = null
        native.row.recycleSwitch()
        native.row.setArtwork(0, null)
    }

    private class NativeHolder(val row: CinemaNativeRowView) : RecyclerView.ViewHolder(row) {
        var artCard: CinemaShelfCard? = null
        val artwork = CinemaCardArtwork { bitmap -> row.setArtwork(artCard?.icon ?: 0, bitmap) }
    }
}

private class CinemaBandsView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.tvPalette.ink(CinemaStyle.AccentLight) }
    var values: List<Float> = emptyList()
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (values.isEmpty()) return
        val barWidth = width.toFloat() / values.size
        values.forEachIndexed { index, value ->
            val barHeight = height * ((value + 20f) / 40f).coerceIn(0f, 1f)
            canvas.drawRect(index * barWidth, height - barHeight, (index + .8f) * barWidth, height.toFloat(), paint)
        }
    }
}
