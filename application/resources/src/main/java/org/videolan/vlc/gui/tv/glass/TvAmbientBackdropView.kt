package org.videolan.vlc.gui.tv.glass

import org.videolan.vlc.gui.tv.infuse.InfuseSurfaceDrawables
import org.videolan.vlc.gui.tv.infuse.tvPalette
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.view.View
import android.widget.FrameLayout
import android.view.animation.DecelerateInterpolator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.WeakHashMap

internal val tvGlassWorker = Dispatchers.Default.limitedParallelism(1)

class TvAmbientBackdropView @JvmOverloads constructor(
    context: Context,
    private val style: Style = Style.Infuse,
) : View(context) {
    enum class Style { Infuse, FrostedGlass }

    private val palette = context.tvPalette
    private val infuse = style == Style.Infuse
    private val main = CoroutineScope(Dispatchers.Main.immediate)
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val scrim = Paint()
    private val viewport = RectF()
    private val crop = RectF()
    private var requested: Bitmap? = null
    private var requestedUri: Uri? = null
    private var debounce = 160L
    private var generation = 0
    private var request: Job? = null
    private var incoming: Bitmap? = null
    private var current: Bitmap? = null
    private var animator: ValueAnimator? = null
    private var blend = 255

    /** Optionally delay artwork work while the owner's scrolling container is moving. */
    var isArtworkIdle: () -> Boolean = { true }

    init {
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        background = InfuseSurfaceDrawables(context).canvas()
    }

    /** Supply the original artwork on the main thread. Rapid focus changes replace the pending job. */
    fun setArtwork(bitmap: Bitmap?) = setFocusedFanart(bitmap)

    fun setFocusedFanart(bitmap: Bitmap?, debounceMs: Long = 160L) {
        val source = bitmap?.takeUnless(Bitmap::isRecycled)
        val id = source?.generationId ?: 0
        if (requestedUri == null && requested === source && generation == id) return
        requestedUri = null
        requested = source
        generation = id
        queueArtwork(debounceMs)
    }

    /** Accepts device-local URIs readable through ContentResolver. */
    fun setFocusedFanart(uri: Uri, debounceMs: Long = 160L) {
        if (requestedUri == uri) return
        requestedUri = uri
        requested = null
        generation = 0
        queueArtwork(debounceMs)
    }

    private fun queueArtwork(debounceMs: Long) {
        debounce = debounceMs.coerceAtLeast(0)
        if (isAttachedToWindow) loadArtwork()
    }

    private fun loadArtwork() {
        request?.cancel()
        val source = requested
        val uri = requestedUri
        if (source == null && uri == null) {
            crossfade(null)
            return
        }
        val pendingGeneration = generation
        request = main.launch {
            delay(debounce)
            while (!isArtworkIdle()) delay(50)
            val key = source?.let { AmbientImages.key(it, pendingGeneration, style) }
            val bitmap = withContext(tvGlassWorker) {
                when {
                    source != null && key != null -> AmbientImages.load(source, key, infuse)
                    uri != null -> AmbientImages.loadUri(context, uri, style)
                    else -> null
                }
            }
            crossfade(bitmap)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        loadArtwork()
    }

    override fun onDetachedFromWindow() {
        request?.cancel()
        animator?.cancel()
        animator = null
        current = null
        incoming = null
        super.onDetachedFromWindow()
    }

    private fun crossfade(next: Bitmap?) {
        val interrupted = animator
        if ((if (interrupted == null) current else incoming) === next) return
        interrupted?.cancel()
        if (interrupted != null && blend >= 128) current = incoming
        incoming = next
        val transition = ValueAnimator.ofInt(0, 255).apply {
            duration = if (infuse) 220L else 260L
            interpolator = DecelerateInterpolator()
            addUpdateListener { animation ->
                blend = (animation.animatedFraction * 255).toInt()
                if (blend == 255) {
                    current = incoming
                    incoming = null
                    animator = null
                }
                invalidate()
            }
        }
        animator = transition
        transition.start()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        viewport.set(0f, 0f, w.toFloat(), h.toFloat())
        if (w <= 0 || h <= 0) return
        val colors = if (infuse) intArrayOf(palette.ambientTop, palette.ambientMiddle, palette.ambientBottom)
            else intArrayOf(palette.frostedTop, palette.frostedMiddle, palette.frostedBottom)
        scrim.shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), colors, null, Shader.TileMode.CLAMP)
    }

    override fun onDraw(canvas: Canvas) {
        val stable = current
        val next = incoming
        if (stable == null && next == null) return
        // Fade the artwork against the opaque canvas. Fading the veil as well would
        // expose unfiltered dark pixels halfway through a transition to or from white.
        stable?.let { drawArtwork(canvas, it, if (animator != null && next == null) 255 - blend else 255) }
        next?.let { drawArtwork(canvas, it, blend) }
        canvas.drawRect(viewport, scrim)
    }

    companion object {
        /** Install beneath an Activity's content after setContentView. */
        fun install(activity: Activity, style: Style = Style.FrostedGlass): TvAmbientBackdropView {
            val content = activity.findViewById<FrameLayout>(android.R.id.content)
            return TvAmbientBackdropView(activity, style).also {
                content.addView(it, 0, FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT,
                ))
            }
        }
    }

    private fun drawArtwork(canvas: Canvas, bitmap: Bitmap, alpha: Int) {
        val scale = maxOf(viewport.width() / bitmap.width, viewport.height() / bitmap.height)
        val w = bitmap.width * scale
        val h = bitmap.height * scale
        val left = (viewport.width() - w) / 2
        val top = (viewport.height() - h) / 2
        crop.set(left, top, left + w, top + h)
        paint.alpha = alpha
        canvas.drawBitmap(bitmap, null, crop, paint)
    }
}

private object AmbientImages {
    data class Key(val sourceId: Long, val generation: Int, val style: TvAmbientBackdropView.Style)
    data class UriKey(val uri: Uri, val style: TvAmbientBackdropView.Style)
    private val sourceIds = WeakHashMap<Bitmap, Long>()
    private var nextId = 0L
    private val cache = object : LruCache<Any, Bitmap>(512 * 1024) {
        override fun sizeOf(key: Any, value: Bitmap) = value.byteCount
    }

    // Only the main thread touches the weak identity map.
    fun key(source: Bitmap, generation: Int, style: TvAmbientBackdropView.Style) =
        Key(sourceIds.getOrPut(source) { ++nextId }, generation, style)

    fun loadUri(context: Context, uri: Uri, style: TvAmbientBackdropView.Style): Bitmap? {
        val key = UriKey(uri, style)
        cache.get(key)?.let { return it }
        return try {
            val resolver = context.contentResolver
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            if (options.outWidth <= 0 || options.outHeight <= 0) return null
            options.inJustDecodeBounds = false
            options.inSampleSize = 1
            while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > 640) options.inSampleSize *= 2
            val source = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
            try {
                load(source, key, style == TvAmbientBackdropView.Style.Infuse)
            } finally {
                source.recycle()
            }
        } catch (_: IOException) {
            null
        } catch (_: RuntimeException) {
            null
        } catch (_: OutOfMemoryError) {
            null
        }
    }

    fun load(source: Bitmap, key: Any, infuse: Boolean): Bitmap? {
        cache.get(key)?.let { return it }
        return try {
            if (source.isRecycled) return null
            val (w, h) = TvGlassPalette.scaledSize(source.width, source.height) ?: return null
            val software = if (Build.VERSION.SDK_INT >= 26 && source.config == Bitmap.Config.HARDWARE)
                source.copy(Bitmap.Config.ARGB_8888, false) ?: return null else source
            val pixels = IntArray(w * h)
            try {
                val scaled = Bitmap.createScaledBitmap(software, w, h, true)
                try {
                    scaled.getPixels(pixels, 0, w, 0, 0, w, h)
                } finally {
                    if (scaled !== software) scaled.recycle()
                }
            } finally {
                if (software !== source) software.recycle()
            }
            val radius = if (infuse) 20 else 10
            FastStackBlur.blur(pixels, w, h, (maxOf(w, h) / radius).coerceAtLeast(2))
            // Cache only blurred pixels. The owning window applies its palette at draw time.
            val bitmap = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
            bitmap.also { cache.put(key, it) }
        } catch (_: RuntimeException) {
            null
        } catch (_: OutOfMemoryError) {
            null
        }
    }
}
