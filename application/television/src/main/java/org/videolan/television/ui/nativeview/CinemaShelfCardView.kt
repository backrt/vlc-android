package org.videolan.television.ui.nativeview

import org.videolan.vlc.gui.tv.infuse.tvPalette
import org.videolan.vlc.gui.tv.infuse.InfuseRowAppearance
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
import androidx.core.content.ContextCompat
import org.videolan.medialibrary.interfaces.media.Artist
import org.videolan.medialibrary.interfaces.media.Genre
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.television.R
import org.videolan.television.metadata.ArtworkRole
import org.videolan.vlc.gui.tv.glass.TvFrostedGlass
import org.videolan.vlc.gui.tv.infuse.InfuseFocusAnimator
import org.videolan.vlc.gui.tv.infuse.InfuseSurfaceDrawables
import org.videolan.vlc.gui.tv.infuse.InfuseTokens
import org.videolan.vlc.gui.tv.infuse.TvFocusRingController
import org.videolan.vlc.gui.view.TvEdgeBump
import org.videolan.vlc.util.fileReplacementMarker
import org.videolan.vlc.util.folderReplacementMarker
import kotlin.math.roundToInt

private val FocusCurve = PathInterpolator(0.2f, 0f, 0f, 1f)
private val View.deviceGreen get() = context.tvPalette.ink(CinemaStyle.Online)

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

internal abstract class CinemaShelfCardView(context: Context) : FrameLayout(context), TvEdgeBump.ScaledItem {
    protected abstract val lift: View
    protected abstract val rim: CardFilm?
    override val focusScale = CinemaCoverFocusScale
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

    open fun applyFocus(focused: Boolean, animate: Boolean) {
        val scale = if (focused) focusScale else 1f
        val z = if (focused) context.px(focusElevation).toFloat() else 0f
        rim?.focused = focused
        lift.animate().cancel()
        if (animate && (focusScale != 1f || focusElevation != 0f)) {
            lift.animate().scaleX(scale).scaleY(scale).translationZ(z)
                .setUpdateListener(InfuseFocusAnimator.trackTransform)
                .setDuration(150).setInterpolator(FocusCurve).start()
        } else {
            lift.scaleX = scale
            lift.scaleY = scale
            lift.translationZ = z
        }
    }

}

internal class CinemaCoverView(
    context: Context,
    private val coverBorder: Boolean = false,
    private val infuse: Boolean = false,
) : CinemaShelfCardView(context) {
    override val rim = if (infuse) null else CardFilm(context, 12f)
    private val artwork = FrameLayout(context).apply {
        background = if (infuse) CinemaStyle.solid(context, if (context.tvPalette.isLight) context.tvPalette.surface else 0xFF151B24.toInt(), 14f)
            else if (coverBorder) null else rim
        if (infuse) clipToOutline = true else roundedClip(12f)
        if (infuse) {
            if (Build.VERSION.SDK_INT >= 23) foreground = InfuseSurfaceDrawables(context).cardFocusOutline(14f)
            isDuplicateParentStateEnabled = true
        }
    }
    private val cardBody = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        isDuplicateParentStateEnabled = infuse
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
        imageTintList = ColorStateList.valueOf(context.tvPalette.ink(CinemaStyle.Accent))
    }
    private var folder: FolderArtwork? = null
    private val badge = capsule()
    private val time = capsule()
    private val progress = CardProgress(context, muted = false, infuse = infuse)
    private val progressShade = if (infuse) View(context).apply {
        background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0, 0xCC05070B.toInt()))
    } else null
    private val seen = ImageView(context).apply {
        icon(R.drawable.ic_check)
        imageTintList = ColorStateList.valueOf(Color.WHITE)
        background = CinemaStyle.solid(context, 0xB30A0C10.toInt(), 10f)
        setPadding(context.px(3f), context.px(3f), context.px(3f), context.px(3f))
    }
    private var upNext = false
    private val favorite = ImageView(context).apply {
        icon(R.drawable.ic_favorite)
        imageTintList = ColorStateList.valueOf(context.tvPalette.ink(CinemaStyle.Accent))
    }
    private val title = label(if (infuse) 15f else 14f, CinemaCoverTitleHeight, CinemaStyle.Text).apply {
        if (infuse) setTypeface(typeface, Typeface.BOLD)
        gravity = Gravity.BOTTOM or Gravity.START
    }
    private val subtitle = label(12f, CinemaCoverSubtitleHeight, CinemaStyle.Muted).apply {
        gravity = Gravity.BOTTOM or Gravity.START
    }
    private val labels = LinearLayout(context).apply {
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
    private var round = false

    init {
        // The title and subtitle are siblings of the independently animated cover.
        TvFocusRingController.target(this, artwork, (if (infuse) 14f else 12f) * resources.displayMetrics.density)
        artwork.addView(image, full())
        artwork.addView(placeholder, at(32f, 32f, Gravity.CENTER))
        progressShade?.let { artwork.addView(it, at(LayoutParams.MATCH_PARENT.toFloat(), 42f, Gravity.BOTTOM)) }
        artwork.addView(badge, at(-2f, -2f, Gravity.TOP or Gravity.END, 6f))
        artwork.addView(time, at(-2f, -2f, Gravity.BOTTOM or Gravity.END, 6f))
        artwork.addView(seen, at(19f, 19f, Gravity.TOP or Gravity.START, 6f))
        artwork.addView(progress, LayoutParams(LayoutParams.MATCH_PARENT, context.px(if (infuse) 4f else 2f), Gravity.BOTTOM).apply {
            setMargins(context.px(8f), 0, context.px(8f), context.px(7f))
        })
        if (!coverBorder) rim?.let { artwork.addView(cinemaOutline(context, it), full()) }
        cardBody.addView(artwork, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0))
        cardBody.addView(labels, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            topMargin = context.px(cinemaCoverLabelGap(coverBorder, upNext = false))
            if (coverBorder) {
                marginStart = context.px(9f)
                marginEnd = context.px(9f)
            }
        })
        if (coverFrame == null) {
            addView(cardBody, full())
        } else {
            coverFrame.addView(cardBody, full())
            rim?.let { coverFrame.addView(cinemaOutline(context, it), full()) }
            addView(coverFrame, full())
        }
    }

    override fun bind(card: CinemaShelfCard, artHeight: Int) {
        image.scaleType = if (!infuse && card.artworkRole == ArtworkRole.Poster)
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
        if (upNext != card.upNext) {
            upNext = card.upNext
            labels.layoutParams = (labels.layoutParams as LinearLayout.LayoutParams).apply {
                topMargin = context.px(cinemaCoverLabelGap(coverBorder, upNext))
            }
        }
        badge.optionalText(card.badge)
        val badgeGravity = Gravity.TOP or (if (card.badgeAtStart) Gravity.START else Gravity.END)
        val badgeParams = badge.layoutParams as LayoutParams
        if (badgeParams.gravity != badgeGravity) {
            badgeParams.gravity = badgeGravity
            badge.background = if (infuse) CinemaStyle.solid(context, 0x990A0C10.toInt(), 9f)
                else CinemaStyle.chip(context, accent = card.badgeAtStart)
            badge.setTextColor(if (infuse) Color.WHITE else context.tvPalette.ink(
                if (card.badgeAtStart) CinemaStyle.AccentLight else CinemaStyle.Text))
            badge.requestLayout()
        }
        time.optionalText(card.timestamp)
        seen.visibility = if (card.seen) VISIBLE else GONE
        favorite.visibility = if (card.favorite) VISIBLE else GONE
        progress.show(card.progress)
        progressShade?.visibility = if (card.progress != null) VISIBLE else GONE
        placeholder.icon(card.icon)
        if (card.folderCovers.isNotEmpty() && folder == null) {
            folder = FolderArtwork(context).also { artwork.addView(it, 2, full()) }
        }
        folder?.setCovers(card.folderCovers)
        placeholder.visibility = if (image.visibility != VISIBLE && folder?.visibility != VISIBLE) VISIBLE else GONE
    }

    override fun applyFocus(focused: Boolean, animate: Boolean) {
        if (!infuse) {
            super.applyFocus(focused, animate)
            return
        }
        val labelOffset = if (focused) context.px(cinemaCoverLabelLift(upNext)).toFloat() else 0f
        title.setTextColor(if (focused) context.tvPalette.focusOuter else context.tvPalette.primary)
        if (animate && Build.VERSION.SDK_INT >= 23) {
            InfuseFocusAnimator.applyCardLift(artwork, focused, scale = CinemaCoverFocusScale)
            labels.animate().translationY(labelOffset).setDuration(180L).setInterpolator(FocusCurve).start()
        } else {
            artwork.animate().cancel()
            artwork.scaleX = if (focused) CinemaCoverFocusScale else 1f
            artwork.scaleY = artwork.scaleX
            artwork.translationZ = if (focused) context.dp(10).toFloat() else 0f
            labels.animate().cancel()
            labels.translationY = labelOffset
        }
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

    private fun capsule() = label(11f, 15f, if (infuse) Color.WHITE else context.tvPalette.focusOuter).apply {
        background = if (infuse) CinemaStyle.solid(context, 0x990A0C10.toInt(), 9f) else CinemaStyle.chip(context)
        setPadding(context.px(7f), context.px(3f), context.px(7f), context.px(3f))
    }
}

internal class InfuseFavoriteTileView(context: Context) : CinemaShelfCardView(context) {
    override val lift = this
    override val rim = null
    private val surfaces = InfuseSurfaceDrawables(context)
    private var preset: InfuseTokens.TilePreset? = null
    private val icon = ImageView(context).apply {
        scaleType = ImageView.ScaleType.FIT_CENTER
    }
    private val title = label(16f, 22f, Color.WHITE).apply { setTypeface(typeface, Typeface.BOLD) }
    private val subtitle = label(12f, 17f, if (context.tvPalette.isLight) Color.WHITE else 0xBDFFFFFF.toInt())

    init {
        TvFocusRingController.radius(this, 16f * resources.displayMetrics.density)
        if (Build.VERSION.SDK_INT >= 23) foreground = surfaces.cardFocusOutline(16f)
        addView(icon, at(34f, 34f, Gravity.TOP or Gravity.START, 16f))
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(title, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, context.dp(22)))
            addView(subtitle, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, context.dp(17)))
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM).apply {
            setMargins(context.dp(20), 0, context.dp(16), context.dp(16))
        })
    }

    override fun bind(card: CinemaShelfCard, artHeight: Int) {
        val next = requireNotNull(card.tilePreset)
        if (preset != next) {
            preset = next
            background = surfaces.favoriteTileBackground(next)
        }
        title.text = card.title
        subtitle.text = card.detail
        subtitle.visibility = if (card.tileCover == null) VISIBLE else GONE
        icon.setImageResource(card.icon)
    }

    override fun applyFocus(focused: Boolean, animate: Boolean) {
        if (animate && Build.VERSION.SDK_INT >= 23) InfuseFocusAnimator.applyCardLift(this, focused)
        else super.applyFocus(focused, animate)
    }
}

internal class CinemaDeviceView(
    context: Context,
) : CinemaShelfCardView(context) {
    override val rim = null
    override val lift = this
    private val surfaces = InfuseSurfaceDrawables(context)
    private val icon = ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
    private val title = label(16f, 20f, CinemaStyle.Text)
    private val subtitle = label(12f, 16f, CinemaStyle.Muted)
    private val status = label(11f, 14f, deviceGreen)
    private val statusRow = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        val dot = View(context).apply { background = CinemaStyle.solid(context, deviceGreen, 4f) }
        addView(dot, LinearLayout.LayoutParams(context.px(5f), context.px(5f)).apply { marginEnd = context.px(5f) })
        addView(status)
    }
    private val usage = CardProgress(context, muted = true)
    private val usageLabel = label(11f, 14f, CinemaStyle.Muted)

    init {
        TvFocusRingController.radius(this, 16f * resources.displayMetrics.density)
        background = surfaces.control(InfuseTokens.DEVICE_SURFACE, 16f)
        val bezel = FrameLayout(context).apply { addView(icon, at(28f, 28f, Gravity.CENTER)) }
        val labels = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            listOf(title, subtitle, statusRow, usage, usageLabel).forEach {
                val height = if (it === usage) context.px(3f) else LayoutParams.WRAP_CONTENT
                addView(it, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, height).apply {
                    if (it !== title) topMargin = context.px(3f)
                })
            }
        }
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(context.px(16f), 0, context.px(16f), 0)
            addView(bezel, LinearLayout.LayoutParams(context.px(44f), context.px(44f)).apply {
                marginEnd = context.px(9f)
            })
            addView(labels, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        }, full())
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
        applyDeviceColors(isFocused)
    }

    override fun applyFocus(focused: Boolean, animate: Boolean) {
        super.applyFocus(focused, animate)
        applyDeviceColors(focused)
    }

    private fun applyDeviceColors(focused: Boolean) {
        val ink = context.tvPalette.ink(InfuseRowAppearance.primary(focused))
        val secondary = context.tvPalette.ink(InfuseRowAppearance.secondary(focused))
        title.setTextColor(ink)
        subtitle.setTextColor(secondary)
        status.setTextColor(if (focused) ink else deviceGreen)
        usageLabel.setTextColor(secondary)
        icon.imageTintList = ColorStateList.valueOf(ink)
    }
}

internal class CinemaCatalogRowView(context: Context, private val browserStyle: Boolean = false) : CinemaShelfCardView(context) {
    override val rim = null
    override val lift = FrameLayout(context)
    override val focusScale = InfuseTokens.ROW_SCALE
    private val section = label(15f, 23f, CinemaStyle.Text)
    private val cover = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
    private val art = FrameLayout(context).apply {
        roundedClip(if (browserStyle) 10f else 14f)
    }
    private val icon = ImageView(context).apply { imageTintList = ColorStateList.valueOf(context.tvPalette.ink(CinemaStyle.Accent)) }
    private val title = label(15f, 21f, CinemaStyle.Text)
    private val subtitle = label(12f, 17f, CinemaStyle.Muted)
    private val metadata = label(12f, 17f, CinemaStyle.Muted)
    private val progress = CardProgress(context, muted = false)
    init {
        // Section headings do not participate in the row lift.
        TvFocusRingController.target(this, lift, InfuseRowAppearance.corner(false) * resources.displayMetrics.density)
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
            setPaddingRelative(context.px(if (browserStyle) 22f else 10f), verticalInset, context.px(12f), verticalInset)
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
        if (browserStyle && !card.badge.isNullOrBlank()) metadata.optionalText(normalizeCodecLabel(card.badge))
        val shape = card.artworkRole
        val width = when (shape) {
            ArtworkRole.Poster -> artHeight * 2 / 3
            ArtworkRole.Backdrop -> artHeight * 16 / 9
            else -> context.px(if (card.wideArtwork) if (browserStyle) 60f else 64f else 40f)
        }
        val height = if (shape == null) context.px(if (browserStyle) 34f else 36f) else artHeight
        cover.scaleType = ImageView.ScaleType.CENTER_CROP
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

    private val primaryLabels = listOf(title)
    private val secondaryLabels = listOf(subtitle, metadata)
    private val rowIcons = listOf(icon)

    override fun applyFocus(focused: Boolean, animate: Boolean) {
        InfuseFocusAnimator.applyRowLift(lift, focused, primaryLabels, secondaryLabels, rowIcons, animate = animate)
        (parent as? View)?.invalidate()
    }

    override fun showArtwork(bitmap: Bitmap?) {
        super.showArtwork(bitmap)
        cover.setImageBitmap(bitmap)
        icon.visibility = if (bitmap == null) VISIBLE else GONE
    }
}

internal class CardFilm(context: Context, radius: Float) : Drawable() {
    private val density = context.resources.displayMetrics.density
    private val glass = TvFrostedGlass.drawable(context, radiusDp = radius)
    private val palette = context.tvPalette
    private val artworkRadius = radius * density
    private val outlineArea = RectF()
    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    val outlineOnly = object : Drawable() {
        // The poster can cover the background rim. Draw its outline over the artwork.
        override fun draw(canvas: Canvas) {
            if (focused && (callback as? View)?.let(TvFocusRingController::isInstalled) == true) return
            val stroke = (if (focused) 4f else 1f) * density
            outlineArea.set(bounds)
            outlineArea.inset(stroke / 2, stroke / 2)
            outlinePaint.color = if (focused) palette.focusOuter else palette.border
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
            outlineOnly.invalidateSelf()
        }

    override fun onBoundsChange(bounds: Rect) {
        glass.bounds = bounds
    }

    override fun draw(canvas: Canvas) = glass.draw(canvas)

    override fun setAlpha(alpha: Int) { glass.alpha = alpha }
    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) { glass.colorFilter = colorFilter }
    @Deprecated("Translucent card")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

private class CardProgress(
    context: Context, private val muted: Boolean, private val infuse: Boolean = false,
) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var fraction = 0f

    init {
        background = if (infuse) CinemaStyle.solid(context, 0x45FFFFFF, 2f) else CinemaStyle.trough(context, 2f)
    }

    fun show(progress: Float?) {
        visibility = if (progress != null) VISIBLE else GONE
        fraction = progress?.coerceIn(0f, 1f) ?: 0f
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val radius = height / 2f
        paint.color = when {
            infuse -> Color.WHITE
            muted -> deviceGreen
            else -> context.tvPalette.ink(CinemaStyle.Accent)
        }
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

internal fun View.roundedClip(radius: Float, circle: Boolean = false) {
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
    setTextColor(if (color == Color.WHITE) color else context.tvPalette.ink(color))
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
