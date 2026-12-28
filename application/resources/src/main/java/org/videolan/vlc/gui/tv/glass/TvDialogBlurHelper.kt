package org.videolan.vlc.gui.tv.glass

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.Paint
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.Gravity
import android.view.MotionEvent
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.FrameLayout
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object TvDialogBlurHelper {
    /**
     * Place as the first child of a full-screen modal frame. The opaque dark glass shown while
     * capture is pending also covers secure windows, video surfaces and failed captures.
     */
    fun backdrop(activity: Activity): View = DialogBackdrop(activity)

    /** Full-window backdrop with a bounded, centered panel and optional outside cancellation. */
    fun modalFrame(activity: Activity, panel: View, widthDp: Int, onOutside: (() -> Unit)? = null): View {
        val density = panel.resources.displayMetrics.density
        val veil = backdrop(activity)
        if (onOutside != null) {
            veil.setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_UP) onOutside()
                true
            }
            // A tap on the panel's padding belongs to the panel, even when no child consumes it.
            panel.isClickable = true
            panel.isFocusable = false
        }
        return object : FrameLayout(panel.context) {
            init {
                clipChildren = false
                addView(veil, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
                addView(panel, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))
            }

            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val width = MeasureSpec.getSize(widthMeasureSpec)
                val height = MeasureSpec.getSize(heightMeasureSpec)
                val safeX = (24 * density).toInt()
                val safeY = minOf((32 * density).toInt(), height / 8)
                (panel.layoutParams as LayoutParams).apply {
                    this.width = minOf((widthDp * density).toInt(), (width - safeX * 2).coerceAtLeast(1))
                    topMargin = safeY
                    bottomMargin = safeY
                }
                super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            }
        }
    }

    fun applyWindow(window: Window?) {
        window ?: return
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        enableWindowBlur(window)
    }

    fun enableWindowBlur(window: Window?) {
        if (Build.VERSION.SDK_INT >= 31 && window != null) {
            try {
                val manager = window.context.getSystemService(WindowManager::class.java)
                if (manager?.isCrossWindowBlurEnabled == true) {
                    window.setBackgroundBlurRadius((24 * window.context.resources.displayMetrics.density).toInt())
                }
            } catch (_: RuntimeException) {
                // Some vendor windows disallow cross-window blur.
            }
        }
    }

    private class DialogBackdrop(private val activity: Activity) : View(activity) {
        private val main = CoroutineScope(Dispatchers.Main.immediate)
        private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        private val destination = Rect()
        private var photo: Bitmap? = null
        private var processing: Job? = null
        private var captureGeneration = 0

        init {
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            isFocusable = false
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            val decor = activity.window.decorView
            val secure = activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0
            if (!TvGlassPalette.dialogCaptureAllowed(secure, hasSurface(decor), decor.width, decor.height)) return
            val (w, h) = TvGlassPalette.scaledSize(decor.width, decor.height, divisor = 8) ?: return
            val generation = ++captureGeneration
            try {
                val target = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                if (Build.VERSION.SDK_INT >= 26) {
                    PixelCopy.request(activity.window, target, { result ->
                        if (result == PixelCopy.SUCCESS && generation == captureGeneration) process(target, generation)
                        else target.recycle()
                    }, Handler(Looper.getMainLooper()))
                } else {
                    // View drawing must remain on the UI thread. Only legacy devices use this one-off path.
                    Canvas(target).apply {
                        scale(w.toFloat() / decor.width, h.toFloat() / decor.height)
                        decor.draw(this)
                    }
                    process(target, generation)
                }
            } catch (_: RuntimeException) {
                // Keep the dim glass veil when the window is unavailable.
            } catch (_: OutOfMemoryError) {
                // Keep the dim glass veil.
            }
        }

        private fun process(target: Bitmap, generation: Int) {
            processing = main.launch {
                val blurred = withContext(tvGlassWorker) {
                    try {
                        val w = target.width
                        val h = target.height
                        val pixels = IntArray(w * h)
                        target.getPixels(pixels, 0, w, 0, 0, w, h)
                        FastStackBlur.blur(pixels, w, h, (w / 16).coerceIn(2, 12))
                        Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
                    } catch (_: RuntimeException) {
                        null
                    } catch (_: OutOfMemoryError) {
                        null
                    } finally {
                        target.recycle()
                    }
                }
                if (generation == captureGeneration && isAttachedToWindow) {
                    photo = blurred
                    invalidate()
                }
            }
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            destination.set(0, 0, w, h)
        }

        override fun onDraw(canvas: Canvas) {
            val bitmap = photo
            if (bitmap != null) canvas.drawBitmap(bitmap, null, destination, paint)
            canvas.drawColor(TvGlassPalette.dialogVeilColor(bitmap != null))
        }

        override fun onDetachedFromWindow() {
            captureGeneration++
            processing?.cancel()
            photo = null
            super.onDetachedFromWindow()
        }

        private fun hasSurface(view: View): Boolean {
            if (!view.isShown || view.alpha == 0f) return false
            if (view is SurfaceView || view is TextureView) return true
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) {
                    if (hasSurface(view.getChildAt(i))) return true
                }
            }
            return false
        }
    }
}
