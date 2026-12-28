package org.videolan.vlc.gui.tv.glass

import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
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
import java.util.WeakHashMap
import org.videolan.resources.R

internal val tvGlassWorker = Dispatchers.Default.limitedParallelism(1)

class TvAmbientBackdropView(context: Context) : View(context) {
    private val main = CoroutineScope(Dispatchers.Main.immediate)
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val viewport = RectF()
    private val crop = RectF()
    private var requested: Bitmap? = null
    private var generation = 0
    private var request: Job? = null
    private var defaultRequest: Job? = null
    private var ambient: Bitmap? = null
    private var incoming: Bitmap? = null
    private var current: Bitmap? = null
    private var animator: ValueAnimator? = null
    private var blend = 255

    /** Optionally delay artwork work while the owner's scrolling container is moving. */
    var isArtworkIdle: () -> Boolean = { true }

    init {
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** Supply the original artwork on the main thread. Rapid focus changes replace the pending job. */
    fun setArtwork(bitmap: Bitmap?) {
        val id = if (bitmap == null || bitmap.isRecycled) 0 else bitmap.generationId
        if (requested === bitmap && generation == id) return
        requested = bitmap?.takeIf { id != 0 }
        generation = id
        if (isAttachedToWindow) loadArtwork()
    }

    private fun loadArtwork() {
        request?.cancel()
        val source = requested
        if (source == null) {
            crossfade(null)
            return
        }
        val key = AmbientImages.key(source, generation)
        request = main.launch {
            delay(160)
            while (!isArtworkIdle()) delay(50)
            val bitmap = withContext(tvGlassWorker) { AmbientImages.load(resources, source, key) }
            crossfade(bitmap)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        defaultRequest = main.launch {
            ambient = withContext(tvGlassWorker) { AmbientImages.base(resources) }
            invalidate()
        }
        loadArtwork()
    }

    override fun onDetachedFromWindow() {
        defaultRequest?.cancel()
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
            duration = 260L
            interpolator = DecelerateInterpolator()
            addUpdateListener { animation ->
                blend = animation.animatedValue as Int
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
    }

    override fun onDraw(canvas: Canvas) {
        val stable = current
        if (stable == null) drawDefault(canvas, 255) else drawArtwork(canvas, stable, 255)
        if (animator == null) return
        val next = incoming
        if (next == null) drawDefault(canvas, blend) else drawArtwork(canvas, next, blend)
    }

    companion object {
        /** Install beneath an Activity's content after setContentView. */
        fun install(activity: Activity): TvAmbientBackdropView {
            val content = activity.findViewById<FrameLayout>(android.R.id.content)
            return TvAmbientBackdropView(activity).also {
                content.addView(it, 0, FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT,
                ))
            }
        }
    }

    private fun drawDefault(canvas: Canvas, alpha: Int) {
        paint.alpha = alpha
        val bitmap = ambient
        if (bitmap != null) canvas.drawBitmap(bitmap, null, viewport, paint)
        else {
            paint.color = TvFrostedGlass.CANVAS
            paint.alpha = alpha
            canvas.drawRect(viewport, paint)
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
    data class Key(val sourceId: Long, val generation: Int)
    private val sourceIds = WeakHashMap<Bitmap, Long>()
    private var nextId = 0L
    private val cache = object : LruCache<Key, Bitmap>(512 * 1024) {
        override fun sizeOf(key: Key, value: Bitmap) = value.byteCount
    }
    private var ambientBase: Bitmap? = null

    // Both callers decode and sample the same nodpi texture on tvGlassWorker.
    fun base(resources: Resources): Bitmap =
        ambientBase ?: BitmapFactory.decodeResource(resources, R.drawable.tv_ambient_frosted_base)
            .also { ambientBase = it }

    // Only the main thread touches the weak identity map.
    fun key(source: Bitmap, generation: Int): Key = Key(sourceIds.getOrPut(source) { ++nextId }, generation)

    fun load(resources: Resources, source: Bitmap, key: Key): Bitmap? {
        cache.get(key)?.let { return it }
        return try {
            if (source.isRecycled) return null
            val (w, h) = TvGlassPalette.scaledSize(source.width, source.height) ?: return null
            val software = if (Build.VERSION.SDK_INT >= 26 && source.config == Bitmap.Config.HARDWARE)
                source.copy(Bitmap.Config.ARGB_8888, false) ?: return null else source
            val scaled = Bitmap.createScaledBitmap(software, w, h, true)
            val pixels = IntArray(w * h)
            scaled.getPixels(pixels, 0, w, 0, 0, w, h)
            if (scaled !== software) scaled.recycle()
            if (software !== source) software.recycle()
            FastStackBlur.blur(pixels, w, h, (maxOf(w, h) / 10).coerceAtLeast(2))
            tintArtwork(base(resources), w, h, pixels).also { cache.put(key, it) }
        } catch (_: RuntimeException) {
            null
        } catch (_: OutOfMemoryError) {
            null
        }
    }

    private fun tintArtwork(base: Bitmap, w: Int, h: Int, pixels: IntArray): Bitmap {
        val scaledBase = Bitmap.createScaledBitmap(base, w, h, true)
        val backdrop = IntArray(w * h)
        scaledBase.getPixels(backdrop, 0, w, 0, 0, w, h)
        if (scaledBase !== base) scaledBase.recycle()
        for (y in 0 until h) {
            val topLight = 1.0 - .45 * (y + .5) / h
            for (x in 0 until w) {
                val index = y * w + x
                val mask = (.07 + .16 * (x + .5) / w) * topLight
                val source = pixels[index]
                val ambient = backdrop[index]
                fun channel(shift: Int, weight: Double): Int {
                    val from = ambient ushr shift and 255
                    val to = source ushr shift and 255
                    return (from + (to - from) * mask * weight).toInt() shl shift
                }
                pixels[index] = 0xFF000000.toInt() or channel(16, .68) or channel(8, .82) or channel(0, 1.0)
            }
        }
        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }
}
