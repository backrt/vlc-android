package org.videolan.television.ui.compose.composable.lists

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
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
import androidx.appcompat.content.res.AppCompatResources
import androidx.compose.ui.graphics.toArgb
import org.videolan.medialibrary.interfaces.media.Artist
import org.videolan.medialibrary.interfaces.media.Genre
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.television.R
import org.videolan.television.ui.compose.theme.CinemaTextMuted
import org.videolan.television.ui.compose.theme.CinemaTextPrimary
import org.videolan.television.ui.compose.theme.Gray900
import org.videolan.television.ui.compose.theme.CinemaBlack
import org.videolan.television.ui.compose.theme.CinemaCardFocusStroke
import org.videolan.television.ui.compose.theme.CinemaIdleStroke
import org.videolan.television.ui.compose.theme.CinemaCopperStart
import org.videolan.television.ui.compose.theme.CinemaCopperEnd
import org.videolan.television.ui.compose.theme.CinemaCopperGlow
import org.videolan.television.ui.compose.theme.CinemaDepth
import org.videolan.television.ui.compose.theme.CinemaFocusGlass
import org.videolan.television.ui.compose.theme.CinemaFocusRim
import org.videolan.television.ui.compose.theme.CinemaGlass
import org.videolan.television.ui.compose.theme.CinemaOnline
import org.videolan.television.ui.compose.theme.CinemaSpecular
import org.videolan.television.ui.compose.theme.CinemaTextPrimary
import org.videolan.television.ui.compose.theme.CinemaWarmLight
import org.videolan.vlc.util.fileReplacementMarker
import org.videolan.vlc.util.folderReplacementMarker
import kotlin.math.max
import kotlin.math.roundToInt

private val FocusCurve = PathInterpolator(0.2f, 0f, 0f, 1f)
private val CopperGlow = CinemaCopperGlow.toArgb()
private val DeviceGreen = CinemaOnline.toArgb()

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

    init {
        isFocusable = true
        isClickable = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) defaultFocusHighlightEnabled = false
        clipChildren = false
        clipToPadding = false
        descendantFocusability = FOCUS_BLOCK_DESCENDANTS
    }

    abstract fun bind(card: CinemaShelfCard, artHeight: Int)

    open fun showArtwork(bitmap: Bitmap?, tint: Int) {
        rim.glowColor = tint
    }

    open fun clearArtwork() {
        showArtwork(null, 0)
    }

    fun applyFocus(focused: Boolean, animate: Boolean) {
        val scale = if (focused) focusScale else 1f
        val z = if (focused) context.px(8f).toFloat() else 0f
        rim.focused = focused
        lift.animate().cancel()
        if (animate) {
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
    override val rim = CardFilm(context.px(12f).toFloat(), device = false, density = context.resources.displayMetrics.density)
    private val artwork = FrameLayout(context).apply {
        background = pill(Gray900.toArgb(), 12f)
        roundedClip(12f)
    }
    private val cardBody = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        clipChildren = false
        clipToPadding = false
    }
    override val lift: View = if (coverBorder) cardBody else artwork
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
        background = pill(0x95000000.toInt(), 6f)
        setPadding(context.px(3f), context.px(3f), context.px(3f), context.px(3f))
    }
    private val favorite = ImageView(context).apply {
        icon(R.drawable.ic_favorite)
        imageTintList = ColorStateList.valueOf(CopperGlow)
    }
    private val title = label(14f, 20f, CinemaTextPrimary.toArgb())
    private val subtitle = label(12f, 16f, CinemaTextMuted.toArgb())
    private var round = false

    init {
        artwork.addView(image, full())
        artwork.addView(placeholder, at(32f, 32f, Gravity.CENTER))
        if (!coverBorder) artwork.addView(View(context).apply { background = rim }, full())
        artwork.addView(badge, at(-2f, -2f, Gravity.TOP or Gravity.END, 6f))
        artwork.addView(time, at(-2f, -2f, Gravity.BOTTOM or Gravity.END, 6f))
        artwork.addView(seen, at(19f, 19f, Gravity.TOP or Gravity.START, 6f))
        artwork.addView(progress, LayoutParams(LayoutParams.MATCH_PARENT, context.px(2f), Gravity.BOTTOM).apply {
            setMargins(context.px(8f), 0, context.px(8f), context.px(7f))
        })
        if (!coverBorder) artwork.foreground = rim.outlineOnly
        val labels = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(title, LinearLayout.LayoutParams(0, context.px(20f), 1f))
                addView(favorite, LinearLayout.LayoutParams(context.px(14f), context.px(14f)).apply {
                    marginStart = context.px(4f)
                })
            })
            addView(subtitle, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, context.px(16f)))
        }
        cardBody.addView(artwork, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0))
        cardBody.addView(labels, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            topMargin = context.px(if (coverBorder) 4f else 8f)
            if (coverBorder) {
                marginStart = context.px(9f)
                marginEnd = context.px(9f)
            }
        })
        if (coverBorder) {
            cardBody.background = rim
            cardBody.foreground = rim.outlineOnly
        }
        addView(cardBody, full())
    }

    override fun bind(card: CinemaShelfCard, artHeight: Int) {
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
            badge.background = badge.pill(if (card.badgeAtStart) CopperGlow else CinemaGlass.copy(alpha = .74f).toArgb(), 8f)
            badge.setTextColor(if (card.badgeAtStart) 0xFF10090A.toInt() else Color.WHITE)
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

    override fun showArtwork(bitmap: Bitmap?, tint: Int) {
        super.showArtwork(bitmap, tint)
        image.setImageBitmap(bitmap)
        image.visibility = if (bitmap == null) GONE else VISIBLE
        placeholder.visibility = if (bitmap == null && folder?.visibility != VISIBLE) VISIBLE else GONE
    }

    override fun clearArtwork() {
        folder?.setCovers(emptyList())
        super.clearArtwork()
    }

    private fun capsule() = label(11f, 15f, Color.WHITE).apply {
        background = pill(CinemaGlass.copy(alpha = .74f).toArgb(), 12f)
        setPadding(context.px(7f), context.px(3f), context.px(7f), context.px(3f))
    }
}

internal class CinemaDeviceView(context: Context, focusWidth: Float = CinemaCardFocusStroke.value) : CinemaShelfCardView(context) {
    override val rim = CardFilm(context.px(18f).toFloat(), device = true, density = context.resources.displayMetrics.density, focusWidth = focusWidth)
    override val lift = FrameLayout(context).apply {
        background = rim
        foreground = rim.outlineOnly
        roundedClip(18f)
    }
    private val icon = ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
    private val title = label(16f, 20f, CinemaTextPrimary.toArgb())
    private val subtitle = label(12f, 16f, CinemaTextMuted.toArgb())
    private val status = label(11f, 14f, DeviceGreen)
    private val statusRow = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        val dot = View(context).apply { background = pill(DeviceGreen, 4f) }
        addView(dot, LinearLayout.LayoutParams(context.px(5f), context.px(5f)).apply { marginEnd = context.px(5f) })
        addView(status)
    }
    private val usage = CardProgress(context, muted = true)
    private val usageLabel = label(11f, 14f, CinemaTextMuted.toArgb())

    init {
        val bezel = FrameLayout(context).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(CinemaWarmLight.copy(alpha = .14f).toArgb(), CinemaGlass.toArgb(), CinemaDepth.toArgb())).apply { cornerRadius = context.px(13f).toFloat() }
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
        icon.imageTintList = ColorStateList.valueOf(if (device.status != null) DeviceGreen else CinemaTextPrimary.toArgb())
    }
}

internal class CinemaCatalogRowView(context: Context) : CinemaShelfCardView(context) {
    override val focusScale = 1.02f
    override val rim = CardFilm(context.px(12f).toFloat(), device = true, density = context.resources.displayMetrics.density, focusWidth = 2.5f)
    override val lift = FrameLayout(context).apply {
        background = rim
        foreground = rim.outlineOnly
    }
    private val section = label(15f, 23f, CinemaTextPrimary.toArgb())
    private val cover = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
    private val art = FrameLayout(context).apply {
        roundedClip(6f)
        background = pill(Gray900.toArgb(), 6f)
    }
    private val icon = ImageView(context).apply { imageTintList = ColorStateList.valueOf(CopperGlow) }
    private val title = label(15f, 21f, CinemaTextPrimary.toArgb())
    private val subtitle = label(12f, 17f, CinemaTextMuted.toArgb())
    private val metadata = label(12f, 17f, CinemaTextMuted.toArgb())
    private val progress = CardProgress(context, muted = false)
    private var wide = false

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
            setPadding(context.px(10f), context.px(5f), context.px(12f), context.px(5f))
            addView(art, LinearLayout.LayoutParams(context.px(40f), context.px(36f)).apply { marginEnd = context.px(12f) })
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
        subtitle.optionalText(card.detail)
        metadata.optionalText(listOfNotNull(card.badge, card.timestamp, "✓".takeIf { card.seen }).joinToString(" · "))
        val isVideo = card.wideArtwork
        if (wide != isVideo) {
            wide = isVideo
            art.layoutParams.width = context.px(if (wide) 64f else 40f)
            art.requestLayout()
        }
        progress.show(card.progress)
        icon.icon(card.icon)
    }

    override fun showArtwork(bitmap: Bitmap?, tint: Int) {
        super.showArtwork(bitmap, tint)
        cover.setImageBitmap(bitmap)
        icon.visibility = if (bitmap == null) VISIBLE else GONE
    }
}

internal class CardFilm(
    private val radius: Float, private val device: Boolean, density: Float, focusWidth: Float = CinemaCardFocusStroke.value,
) : Drawable() {
    private val focusStroke = focusWidth * density
    private val idleStroke = CinemaIdleStroke.value * density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f
    }
    private var focusFilm: Shader? = null
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    var glowColor = CopperGlow
        set(value) {
            if (field == value) return
            field = value
            updateGlow()
            if (focused) invalidateSelf()
        }
    private val rect = RectF()
    private val stroke = RectF()
    private var glassRim: Shader? = null
    var focused: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            invalidateSelf()
            outlineOnly.invalidateSelf()
        }

    val outlineOnly = object : Drawable() {
        override fun draw(canvas: Canvas) {
            val width = if (focused) focusStroke else idleStroke
            val inset = width / 2f
            stroke.set(rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset)
            rimPaint.strokeWidth = width
            rimPaint.color = CinemaFocusRim.toArgb()
            rimPaint.shader = if (focused) null else glassRim
            val corner = (radius - inset).coerceAtLeast(0f)
            canvas.drawRoundRect(stroke, corner, corner, rimPaint)
        }

        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) = Unit
        override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    override fun onBoundsChange(bounds: Rect) {
        rect.set(bounds)
        val height = bounds.height().coerceAtLeast(1).toFloat()
        paint.shader = LinearGradient(
            0f, 0f, 0f, height,
            if (device) intArrayOf(CinemaWarmLight.copy(alpha = .12f).toArgb(), CinemaDepth.copy(alpha = .78f).toArgb(), CinemaGlass.toArgb())
            else intArrayOf(CinemaCopperGlow.copy(alpha = .10f).toArgb(), Color.TRANSPARENT, Color.TRANSPARENT, 0x57000000),
            if (device) null else floatArrayOf(0f, .24f, .65f, 1f),
            Shader.TileMode.CLAMP,
        )
        focusFilm = if (device) LinearGradient(0f, 0f, 0f, height,
            intArrayOf(CinemaFocusGlass.copy(alpha = .24f).toArgb(), CinemaFocusGlass.copy(alpha = .16f).toArgb(), CinemaFocusGlass.copy(alpha = .10f).toArgb()), null, Shader.TileMode.CLAMP) else null
        glassRim = LinearGradient(0f, 0f, 0f, height,
            intArrayOf(CinemaSpecular.copy(alpha = .22f).toArgb(), CinemaWarmLight.copy(alpha = .14f).toArgb(), CinemaWarmLight.copy(alpha = .14f).toArgb(), CinemaWarmLight.copy(alpha = .14f).toArgb()),
            floatArrayOf(0f, .15f, .62f, 1f), Shader.TileMode.CLAMP)
        updateGlow()
    }

    private fun updateGlow() {
        val width = rect.width()
        val height = rect.height()
        val rgb = glowColor and 0xFFFFFF
        glow.shader = RadialGradient(
            rect.centerX(), rect.top + height * .78f, max(width, height).coerceAtLeast(1f) * .55f,
            intArrayOf(0x80000000.toInt() or rgb, 0x26000000 or rgb, Color.TRANSPARENT), null, Shader.TileMode.CLAMP,
        )
    }

    override fun draw(canvas: Canvas) {
        canvas.drawRoundRect(rect, radius, radius, paint)
        if (focused && focusFilm != null) {
            val base = paint.shader
            paint.shader = focusFilm
            canvas.drawRoundRect(rect, radius, radius, paint)
            paint.shader = base
        }
        if (focused) canvas.drawRoundRect(rect, radius, radius, glow)
    }

    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) { paint.colorFilter = colorFilter }
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

private class CardProgress(context: Context, private val muted: Boolean) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var fraction = 0f
    private var copperFill: Shader? = null

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        copperFill = LinearGradient(0f, 0f, w.coerceAtLeast(1).toFloat(), 0f,
            CinemaCopperStart.toArgb(), CinemaCopperEnd.toArgb(), Shader.TileMode.CLAMP)
    }

    fun show(progress: Float?) {
        visibility = if (progress != null) VISIBLE else GONE
        fraction = progress?.coerceIn(0f, 1f) ?: 0f
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val radius = height / 2f
        paint.shader = null
        paint.color = if (muted) CinemaWarmLight.copy(alpha = .24f).toArgb() else CinemaBlack.copy(alpha = .55f).toArgb()
        canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), radius, radius, paint)
        paint.color = if (muted) DeviceGreen else Color.WHITE
        paint.shader = if (muted) null else copperFill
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
        val rear = View(context).apply { background = pill(CinemaWarmLight.copy(alpha = .20f).toArgb(), 10f) }
        val middle = View(context).apply { background = pill(CinemaGlass.toArgb(), 10f) }
        val front = LinearLayout(context).apply {
            background = pill(CinemaGlass.toArgb(), 10f)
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

private fun FrameLayout.full() =
    FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)

private fun FrameLayout.at(width: Float, height: Float, gravity: Int, margin: Float = 0f) =
    FrameLayout.LayoutParams(if (width < 0) width.toInt() else context.px(width),
        if (height < 0) height.toInt() else context.px(height), gravity).apply {
        val edge = context.px(margin)
        setMargins(edge, edge, edge, edge)
    }

private fun View.pill(color: Int, radius: Float) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = context.px(radius).toFloat()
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
                AppCompatResources.getDrawable(this, icon)?.let {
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
        setImageDrawable(AppCompatResources.getDrawable(context, resource))
    }
}

private fun Context.px(dp: Float) = (dp * resources.displayMetrics.density).roundToInt()
