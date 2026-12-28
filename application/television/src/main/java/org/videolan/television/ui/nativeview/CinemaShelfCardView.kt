package org.videolan.television.ui.nativeview

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Build
import android.text.SpannableString
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ImageSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import org.videolan.medialibrary.interfaces.media.Artist
import org.videolan.medialibrary.interfaces.media.Genre
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.television.R
import org.videolan.television.metadata.ArtworkRole
import org.videolan.vlc.gui.tv.glass.TvFrostedGlass
import org.videolan.vlc.util.fileReplacementMarker
import org.videolan.vlc.util.folderReplacementMarker
import kotlin.math.max
import kotlin.math.roundToInt

private val FocusCurve = PathInterpolator(0.2f, 0f, 0f, 1f)
private val CopperGlow = CinemaStyle.Accent
private val DeviceGreen = CinemaStyle.Online

internal fun MediaLibraryItem.shelfAudioDescription(context: Context, fallback: String? = description): String? =
    when (this) {
        is Artist -> albumsCount.let {
            context.resources.getQuantityString(org.videolan.vlc.R.plurals.albums_quantity, it, it)
        }
        is Genre -> tracksCount.let {
            context.resources.getQuantityString(org.videolan.vlc.R.plurals.track_quantity, it, it)
        }
        else -> fallback
    }

internal abstract class CinemaShelfCardView(context: Context) : FrameLayout(context) {
    protected abstract val lift: View
    protected abstract val rim: CardFilm
    protected open val focusScale = 1.06f
    protected open val focusElevation = 8f

    init {
        isFocusable = true
        isClickable = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) defaultFocusHighlightEnabled = false
        clipChildren = false
        clipToPadding = false
        descendantFocusability = FOCUS_BLOCK_DESCENDANTS
    }

    abstract fun bind(card: CinemaShelfCard, artHeight: Int)

    var ambientArtwork: Bitmap? = null
        private set

    open fun showArtwork(bitmap: Bitmap?) {
        if (ambientArtwork === bitmap) return
        ambientArtwork = bitmap
        if (hasFocus()) cinemaAmbient()?.refresh()
    }

    open fun clearArtwork() {
        showArtwork(null)
    }

    fun applyFocus(focused: Boolean, animate: Boolean) {
        val scale = if (focused) focusScale else 1f
        val z = if (focused) context.px(focusElevation).toFloat() else 0f
        rim.focused = focused
        lift.animate().cancel()
        if (animate && (focusScale != 1f || focusElevation != 0f)) {
            lift.animate().scaleX(scale).scaleY(scale).translationZ(z)
                .setDuration(150).setInterpolator(FocusCurve).start()
        } else {
            lift.scaleX = scale
            lift.scaleY = scale
            lift.translationZ = z
        }
    }

}

internal class CinemaCoverView(context: Context, private val coverBorder: Boolean = false) : CinemaShelfCardView(context) {
    override val rim = CardFilm(context, 12f)
    private val artwork = FrameLayout(context).apply {
        background = if (coverBorder) null else rim
        roundedClip(12f)
    }
    private val cardBody = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        clipChildren = false
        clipToPadding = false
    }
    private val coverFrame = if (coverBorder) FrameLayout(context).apply {
        clipChildren = false
        clipToPadding = false
        background = rim
    } else null
    override val lift: View = coverFrame ?: artwork
    private val image = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
    private val placeholder = ImageView(context).apply {
        scaleType = ImageView.ScaleType.FIT_CENTER
        imageTintList = ColorStateList.valueOf(CopperGlow)
    }
    private var folder: FolderArtwork? = null
    private val badge = capsule()
    private val time = capsule()
    private val progress = CardProgress(context, muted = false)
    private val seen = ImageView(context).apply {
        icon(R.drawable.ic_check)
        imageTintList = ColorStateList.valueOf(Color.WHITE)
        background = CinemaStyle.chip(context)
        setPadding(context.px(3f), context.px(3f), context.px(3f), context.px(3f))
    }
    private val favorite = ImageView(context).apply {
        icon(R.drawable.ic_favorite)
        imageTintList = ColorStateList.valueOf(CopperGlow)
    }
    private val title = label(14f, CinemaCoverTitleHeight, CinemaStyle.Text).apply {
        gravity = Gravity.BOTTOM or Gravity.START
    }
    private val subtitle = label(12f, CinemaCoverSubtitleHeight, CinemaStyle.Muted).apply {
        gravity = Gravity.BOTTOM or Gravity.START
    }
    private var round = false

    init {
        artwork.addView(image, full())
        artwork.addView(placeholder, at(32f, 32f, Gravity.CENTER))
        artwork.addView(badge, at(-2f, -2f, Gravity.TOP or Gravity.END, 6f))
        artwork.addView(time, at(-2f, -2f, Gravity.BOTTOM or Gravity.END, 6f))
        artwork.addView(seen, at(19f, 19f, Gravity.TOP or Gravity.START, 6f))
        artwork.addView(progress, LayoutParams(LayoutParams.MATCH_PARENT, context.px(2f), Gravity.BOTTOM).apply {
            setMargins(context.px(8f), 0, context.px(8f), context.px(7f))
        })
        if (!coverBorder) artwork.addView(cinemaOutline(context, rim), full())
        val labels = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(title, LinearLayout.LayoutParams(0, context.px(CinemaCoverTitleHeight), 1f))
                addView(favorite, LinearLayout.LayoutParams(context.px(14f), context.px(14f)).apply {
                    marginStart = context.px(4f)
                })
            })
            addView(subtitle, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, context.px(CinemaCoverSubtitleHeight)))
        }
        cardBody.addView(artwork, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0))
        cardBody.addView(labels, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            topMargin = context.px(cinemaCoverLabelGap(coverBorder))
            if (coverBorder) {
                marginStart = context.px(9f)
                marginEnd = context.px(9f)
            }
        })
        if (coverFrame == null) {
            addView(cardBody, full())
        } else {
            coverFrame.addView(cardBody, full())
            coverFrame.addView(cinemaOutline(context, rim), full())
            addView(coverFrame, full())
        }
    }

    override fun bind(card: CinemaShelfCard, artHeight: Int) {
        image.scaleType = if (card.artworkRole == ArtworkRole.Poster)
            ImageView.ScaleType.FIT_CENTER else ImageView.ScaleType.CENTER_CROP
        if (artwork.layoutParams.height != artHeight) {
            artwork.layoutParams = artwork.layoutParams.apply { height = artHeight }
        }
        if (round != card.roundArtwork) {
            round = card.roundArtwork
            image.roundedClip(0f, circle = round)
            val inset = if (card.roundArtwork) context.px(10f) else 0
            image.layoutParams = (image.layoutParams as LayoutParams).apply { setMargins(inset, inset, inset, inset) }
        }
        title.text = card.title
        subtitle.optionalText(if (card.inlineDescription) card.detail?.let(context::sourceDescription) else card.detail)
        badge.optionalText(card.badge)
        val badgeGravity = Gravity.TOP or (if (card.badgeAtStart) Gravity.START else Gravity.END)
        val badgeParams = badge.layoutParams as LayoutParams
        if (badgeParams.gravity != badgeGravity) {
            badgeParams.gravity = badgeGravity
            badge.background = CinemaStyle.chip(context, accent = card.badgeAtStart)
            badge.setTextColor(if (card.badgeAtStart) CinemaStyle.AccentLight else CinemaStyle.Text)
            badge.requestLayout()
        }
        time.optionalText(card.timestamp)
        seen.visibility = if (card.seen) VISIBLE else GONE
        favorite.visibility = if (card.favorite) VISIBLE else GONE
        progress.show(card.progress)
        placeholder.icon(card.icon)
        if (card.folderCovers.isNotEmpty() && folder == null) {
            folder = FolderArtwork(context).also { artwork.addView(it, 2, full()) }
        }
        folder?.setCovers(card.folderCovers)
        placeholder.visibility = if (image.visibility != VISIBLE && folder?.visibility != VISIBLE) VISIBLE else GONE
    }

    override fun showArtwork(bitmap: Bitmap?) {
        super.showArtwork(bitmap)
        image.setImageBitmap(bitmap)
        image.visibility = if (bitmap == null) GONE else VISIBLE
        placeholder.visibility = if (bitmap == null && folder?.visibility != VISIBLE) VISIBLE else GONE
    }

    override fun clearArtwork() {
        folder?.setCovers(emptyList())
        super.clearArtwork()
    }

    private fun capsule() = label(11f, 15f, Color.WHITE).apply {
        background = CinemaStyle.chip(context)
        setPadding(context.px(7f), context.px(3f), context.px(7f), context.px(3f))
    }
}

internal class CinemaDeviceView(
    context: Context,
    focusWidth: Float = CinemaStyle.FocusStroke,
) : CinemaShelfCardView(context) {
    override val rim = CardFilm(context, 18f, focusWidth = focusWidth)
    override val lift = FrameLayout(context).apply {
        background = rim
        roundedClip(18f)
    }
    private val icon = ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
    private val title = label(16f, 20f, CinemaStyle.Text)
    private val subtitle = label(12f, 16f, CinemaStyle.Muted)
    private val status = label(11f, 14f, DeviceGreen)
    private val statusRow = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        val dot = View(context).apply { background = CinemaStyle.solid(context, DeviceGreen, 4f) }
        addView(dot, LinearLayout.LayoutParams(context.px(5f), context.px(5f)).apply { marginEnd = context.px(5f) })
        addView(status)
    }
    private val usage = CardProgress(context, muted = true)
    private val usageLabel = label(11f, 14f, CinemaStyle.Muted)

    init {
        val bezel = FrameLayout(context).apply {
            background = CinemaStyle.card(context, 13f)
            addView(icon, at(28f, 28f, Gravity.CENTER))
        }
        val labels = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            listOf(title, subtitle, statusRow, usage, usageLabel).forEach {
                val height = if (it === usage) context.px(3f) else LayoutParams.WRAP_CONTENT
                addView(it, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, height).apply {
                    if (it !== title) topMargin = context.px(3f)
                })
            }
        }
        lift.addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(context.px(12f), 0, context.px(12f), 0)
            addView(bezel, LinearLayout.LayoutParams(context.px(44f), context.px(44f)).apply {
                marginEnd = context.px(9f)
            })
            addView(labels, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        }, full())
        addView(lift, full())
    }

    override fun bind(card: CinemaShelfCard, artHeight: Int) {
        val device = requireNotNull(card.device)
        title.text = card.title
        subtitle.optionalText(card.detail?.let(context::sourceDescription))
        title.maxLines = if (device.usage == null) 2 else 1
        subtitle.maxLines = if (device.status == null) 2 else 1
        status.text = device.status
        statusRow.visibility = if (device.status == null) GONE else VISIBLE
        usage.show(device.usage)
        usageLabel.optionalText(device.usageLabel)
        icon.icon(card.icon)
        icon.imageTintList = ColorStateList.valueOf(if (device.status != null) DeviceGreen else CinemaStyle.Text)
    }
}

internal class CinemaCatalogRowView(context: Context, private val browserStyle: Boolean = false) : CinemaShelfCardView(context) {
    override val focusScale = if (browserStyle) 1f else 1.02f
    override val focusElevation = if (browserStyle) 0f else super.focusElevation
    override val rim = CardFilm(
        context, if (browserStyle) 14f else 12f,
        showMarker = browserStyle,
        isRtl = { layoutDirection == View.LAYOUT_DIRECTION_RTL },
    )
    override val lift = FrameLayout(context).apply {
        background = rim
    }
    private val section = label(15f, 23f, CinemaStyle.Text)
    private val cover = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
    private val art = FrameLayout(context).apply {
        roundedClip(if (browserStyle) 10f else 6f)
        background = CinemaStyle.card(context, if (browserStyle) 10f else 6f)
    }
    private val icon = ImageView(context).apply { imageTintList = ColorStateList.valueOf(CopperGlow) }
    private val title = label(15f, 21f, CinemaStyle.Text)
    private val subtitle = label(12f, 17f, CinemaStyle.Muted)
    private val metadata = label(12f, 17f, CinemaStyle.Muted)
    private val progress = CardProgress(context, muted = false)
    init {
        art.addView(cover, full())
        art.addView(icon, at(21f, 21f, Gravity.CENTER))
        val copy = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(title)
            addView(subtitle)
        }
        lift.addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            val verticalInset = context.px(if (browserStyle) 3f else 5f)
            setPaddingRelative(context.px(if (browserStyle) 12f else 10f), verticalInset, context.px(12f), verticalInset)
            addView(art, LinearLayout.LayoutParams(context.px(40f), context.px(if (browserStyle) 34f else 36f)).apply { marginEnd = context.px(12f) })
            addView(copy, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            addView(metadata, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginStart = context.px(12f) })
        }, full())
        lift.addView(progress, at(-1f, 2f, Gravity.BOTTOM, 9f))
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
            addView(section, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, context.px(28f)).apply { marginStart = context.px(10f) })
            addView(lift, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        }, full())
    }

    override fun bind(card: CinemaShelfCard, artHeight: Int) {
        section.optionalText(card.sectionTitle)
        title.text = card.title
        subtitle.optionalText(if (browserStyle) card.detail?.let(context::sourceDescription) else card.detail)
        metadata.optionalText(if (browserStyle) { if (card.device != null) "›" else card.badge }
            else listOfNotNull(card.badge, card.timestamp, "✓".takeIf { card.seen }).joinToString(" · "))
        if (browserStyle) {
            val formatBadge = card.device == null && !card.badge.isNullOrBlank()
            metadata.background = if (formatBadge) CinemaStyle.chip(context, accent = true) else null
            metadata.setPaddingRelative(if (formatBadge) context.px(7f) else 0, 0, if (formatBadge) context.px(7f) else 0, 0)
        }
        val shape = card.artworkRole
        val width = when (shape) {
            ArtworkRole.Poster -> artHeight * 2 / 3
            ArtworkRole.Backdrop -> artHeight * 16 / 9
            else -> context.px(if (card.wideArtwork) if (browserStyle) 60f else 64f else 40f)
        }
        val height = if (shape == null) context.px(if (browserStyle) 34f else 36f) else artHeight
        cover.scaleType = if (shape == ArtworkRole.Poster) ImageView.ScaleType.FIT_CENTER else ImageView.ScaleType.CENTER_CROP
        if (art.layoutParams.width != width || art.layoutParams.height != height) {
            art.layoutParams.width = width
            art.layoutParams.height = height
            art.requestLayout()
        }
        if (browserStyle && progress.parent === lift) {
            lift.removeView(progress)
            art.addView(progress, LayoutParams(LayoutParams.MATCH_PARENT, context.px(2f), Gravity.BOTTOM))
        }
        progress.show(card.progress)
        icon.icon(card.icon)
    }

    override fun showArtwork(bitmap: Bitmap?) {
        super.showArtwork(bitmap)
        cover.setImageBitmap(bitmap)
        icon.visibility = if (bitmap == null) VISIBLE else GONE
    }
}

internal class CardFilm(
    context: Context, radius: Float, focusWidth: Float = CinemaStyle.FocusStroke,
    private val showMarker: Boolean = false,
    private val isRtl: () -> Boolean = { false },
) : Drawable() {
    private val density = context.resources.displayMetrics.density
    private val focusStroke = focusWidth * density
    private val markerWidth = 2f * density
    private val markerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = CopperGlow }
    private val glass = TvFrostedGlass.drawable(context, radiusDp = radius, focusable = true, focusStrokeDp = focusWidth)
    private val artworkRadius = radius * density
    private val outlineArea = RectF()
    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    val outlineOnly = object : Drawable() {
        // The poster can cover the baked rim. Draw its outline over the artwork.
        override fun draw(canvas: Canvas) {
            val stroke = if (focused) focusStroke else density
            outlineArea.set(bounds)
            outlineArea.inset(stroke / 2, stroke / 2)
            outlinePaint.color = if (focused) Color.WHITE else CinemaStyle.Rim
            outlinePaint.strokeWidth = stroke
            val corner = (artworkRadius - stroke / 2).coerceAtLeast(0f)
            canvas.drawRoundRect(outlineArea, corner, corner, outlinePaint)
        }
        override fun setAlpha(alpha: Int) { outlinePaint.alpha = alpha }
        override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) { outlinePaint.colorFilter = colorFilter }
        @Deprecated("Translucent outline")
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    var focused: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            val newState = if (value) Focused else Idle
            glass.state = newState
            outlineOnly.invalidateSelf()
            invalidateSelf()
        }

    init { glass.state = Idle }

    override fun onBoundsChange(bounds: Rect) {
        glass.bounds = bounds
    }

    override fun draw(canvas: Canvas) {
        glass.draw(canvas)
        if (focused && showMarker) {
            val left = if (isRtl()) bounds.right - focusStroke - 2 * markerWidth
                else bounds.left + focusStroke + markerWidth
            canvas.drawRoundRect(left, bounds.top + 3 * markerWidth, left + markerWidth,
                bounds.bottom - 3 * markerWidth, markerWidth, markerWidth, markerPaint)
        }
    }

    override fun setAlpha(alpha: Int) { glass.alpha = alpha }
    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) { glass.colorFilter = colorFilter }
    @Deprecated("Translucent card")
    override fun getOpacity() = PixelFormat.TRANSLUCENT

    private companion object {
        val Focused = intArrayOf(android.R.attr.state_enabled, android.R.attr.state_focused)
        val Idle = intArrayOf(android.R.attr.state_enabled)
    }
}

private class CardProgress(context: Context, private val muted: Boolean) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var fraction = 0f

    init { background = CinemaStyle.trough(context, 2f) }

    fun show(progress: Float?) {
        visibility = if (progress != null) VISIBLE else GONE
        fraction = progress?.coerceIn(0f, 1f) ?: 0f
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val radius = height / 2f
        paint.color = if (muted) DeviceGreen else CinemaStyle.Accent
        canvas.drawRoundRect(0f, 0f, width * fraction, height.toFloat(), radius, radius, paint)
    }
}

private class FolderArtwork(context: Context) : FrameLayout(context) {
    private val covers = List(3) { ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        alpha = .84f
        roundedClip(5f)
    } }

    init {
        val rear = View(context).apply { background = CinemaStyle.button(context, 10f) }
        val middle = View(context).apply { background = CinemaStyle.card(context, 10f) }
        val front = LinearLayout(context).apply {
            background = CinemaStyle.card(context, 10f)
            orientation = LinearLayout.HORIZONTAL
            setPadding(context.px(6f), context.px(6f), context.px(6f), context.px(6f))
            covers.forEachIndexed { index, image ->
                addView(image, LinearLayout.LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply {
                    if (index > 0) marginStart = context.px(5f)
                })
            }
        }
        val pane = FrameLayout(context).apply {
            addView(rear, full())
            addView(middle, full())
            addView(front, full())
        }
        addView(pane, full().apply { setMargins(context.px(10f), context.px(7f), context.px(10f), context.px(7f)) })
        pane.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            fun size(view: View, w: Float, h: Float, gravity: Int, top: Int = 0) {
                val width = (pane.width * w).toInt()
                val height = (pane.height * h).toInt()
                val old = view.layoutParams as LayoutParams
                if (old.width != width || old.height != height) {
                    view.layoutParams = LayoutParams(width, height, gravity).apply { topMargin = top }
                }
            }
            size(rear, .65f, .75f, Gravity.START or Gravity.TOP)
            size(middle, .75f, .74f, Gravity.END or Gravity.TOP, context.px(7f))
            size(front, 1f, .78f, Gravity.BOTTOM)
        }
    }

    fun setCovers(bitmaps: List<Bitmap>) {
        visibility = if (bitmaps.isEmpty()) GONE else VISIBLE
        covers.forEachIndexed { index, view ->
            view.setImageBitmap(bitmaps.getOrNull(index))
            view.visibility = if (index < bitmaps.size) VISIBLE else GONE
        }
    }
}

private fun cinemaOutline(context: Context, rim: CardFilm) = View(context).apply {
    background = rim.outlineOnly
    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
}

private fun FrameLayout.full() =
    FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)

private fun FrameLayout.at(width: Float, height: Float, gravity: Int, margin: Float = 0f) =
    FrameLayout.LayoutParams(if (width < 0) width.toInt() else context.px(width),
        if (height < 0) height.toInt() else context.px(height), gravity).apply {
        val edge = context.px(margin)
        setMargins(edge, edge, edge, edge)
    }

private fun View.roundedClip(radius: Float, circle: Boolean = false) {
    clipToOutline = radius > 0f || circle
    outlineProvider = object : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            if (circle) outline.setOval(0, 0, view.width, view.height)
            else outline.setRoundRect(0, 0, view.width, view.height, context.px(radius).toFloat())
            outline.alpha = 0f // Clip the artwork without an elevation shadow outside its mask.
        }
    }
}

private fun FrameLayout.label(size: Float, lineHeight: Float, color: Int) = TextView(context).apply {
    setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
    includeFontPadding = false
    val currentHeight = paint.fontMetricsInt.descent - paint.fontMetricsInt.ascent
    setLineSpacing((context.px(lineHeight) - currentHeight).coerceAtLeast(0).toFloat(), 1f)
    maxLines = 1
    ellipsize = TextUtils.TruncateAt.END
    typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    setTextColor(color)
}

private fun TextView.optionalText(text: CharSequence?) {
    this.text = text
    visibility = if (text.isNullOrBlank()) View.GONE else View.VISIBLE
}

private fun Context.sourceDescription(text: String): CharSequence {
    if (folderReplacementMarker !in text && fileReplacementMarker !in text) return text
    val result = SpannableString(text)
    listOf(folderReplacementMarker to R.drawable.ic_emoji_folder, fileReplacementMarker to R.drawable.ic_emoji_file)
        .forEach { (marker, icon) ->
            var start = text.indexOf(marker)
            while (start >= 0) {
                ContextCompat.getDrawable(this, icon)?.let {
                    it.setBounds(0, 0, px(12f), px(12f))
                    result.setSpan(ImageSpan(it), start, start + marker.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                start = text.indexOf(marker, start + marker.length)
            }
        }
    return result
}

private fun ImageView.icon(resource: Int) {
    if (tag != resource) {
        tag = resource
        setImageDrawable(ContextCompat.getDrawable(context, resource))
    }
}

private fun Context.px(dp: Float) = (dp * resources.displayMetrics.density).roundToInt()
