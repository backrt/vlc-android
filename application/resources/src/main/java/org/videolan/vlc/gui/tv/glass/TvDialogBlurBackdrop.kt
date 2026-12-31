package org.videolan.vlc.gui.tv.glass

import android.animation.ValueAnimator
import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import java.lang.ref.WeakReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.videolan.resources.R
import org.videolan.vlc.gui.tv.infuse.TvThemePalette
import org.videolan.vlc.gui.tv.infuse.tvPalette

/** One snapshot per presentation. Never read a secure window or an arbitrary surface. */
internal class TvDialogBlurBackdrop private constructor(
    private val activity: Activity,
    private val video: Boolean,
) : View(activity) {
    private val main = CoroutineScope(Dispatchers.Main.immediate)
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val destination = Rect()
    private var scrim = activity.tvPalette.dialogScrim
    private var photo: Bitmap? = null
    private var processing: Job? = null
    private var fade: ValueAnimator? = null
    private var captureGeneration = 0
    private var pendingLayout: Pair<View, OnLayoutChangeListener>? = null
    private var usePlayerSurface = false
    private var frameRequested = false
    private var videoBounds: Rect? = null

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        isFocusable = false
    }

    companion object {
        // Main thread only. Weak entries also cover decor removal during Activity teardown.
        private val dialogs = mutableListOf<WeakReference<TvDialogBlurBackdrop>>()

        fun attach(activity: Activity, container: ViewGroup, video: Boolean): View {
            (container.getChildAt(0) as? TvDialogBlurBackdrop)?.let { return it }
            return TvDialogBlurBackdrop(activity, video).also {
                container.addView(it, 0, ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
                ))
            }
        }
    }

    private val dialogWindow get() = rootView.getTag(R.id.tv_dialog_window) as? Window

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        val owner = dialogWindow
        val scene = TvDialogBlurHelper.scene(activity)
        // Capture the nearest visible parent dialog before registering this one. A drawer
        // mounted in the Activity itself is already present in that Activity's window.
        val previous = dialogs.asReversed().firstNotNullOfOrNull { entry ->
            entry.get()?.takeIf {
                it !== this && (it.activity === activity || it.activity === scene) &&
                    it.isAttachedToWindow && it.isShown && it.rootView !== rootView
            }?.dialogWindow
        }
        if (owner != null) dialogs.add(WeakReference(this))
        val window = previous ?: scene?.window ?: return
        val decor = window.decorView
        val secure = window.isSecure() || activity.window.isSecure() || scene?.window?.isSecure() == true ||
                owner?.isSecure() == true
        val containsSurface = (video && previous == null) || hasSurface(decor)
        scrim = if (video || containsSurface) TvThemePalette.DARK.dialogScrim else activity.tvPalette.dialogScrim
        if (secure || containsSurface) {
            // Prefer live compositor blur. A drawer in the same window cannot use blur-behind.
            if (owner != null && Build.VERSION.SDK_INT >= 31 && owner.windowManager.isCrossWindowBlurEnabled) {
                owner.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                owner.attributes = owner.attributes.apply { blurBehindRadius = TvGlassPalette.DIALOG_BLUR_RADIUS * 6 }
            } else if (!secure && previous == null && video && activity is TvDialogBlurHelper.VideoHost) {
                usePlayerSurface = true
            }
            return
        }
        val generation = ++captureGeneration
        if (decor.width > 0 && decor.height > 0) capture(window, generation)
        else {
            val listener = OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                clearPendingLayout()
                if (isAttachedToWindow && generation == captureGeneration) capture(window, generation)
            }
            pendingLayout = decor to listener
            decor.addOnLayoutChangeListener(listener)
        }
    }

    private fun clearPendingLayout() {
        pendingLayout?.let { (view, listener) -> view.removeOnLayoutChangeListener(listener) }
        pendingLayout = null
    }

    private fun Window.isSecure() = attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0

    // The HUD is mounted before the user opens a panel. Wait for its first visible draw
    // and release the frame on hide, even if the drawer is kept for the next opening.
    private fun capturePlayerFrame() {
        if (Build.VERSION.SDK_INT < 24 || activity.window.isSecure() || dialogWindow?.isSecure() == true) return
        val surface = (activity as? TvDialogBlurHelper.VideoHost)?.dialogVideoSurface ?: return
        if (!surface.isShown || surface.holder.surface?.isValid != true) return
        val (w, h) = TvGlassPalette.dialogCaptureSize(false, false, surface.width, surface.height) ?: return
        val target = try {
            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        } catch (_: OutOfMemoryError) {
            return
        }
        val offset = IntArray(2)
        surface.getLocationOnScreen(offset)
        val bounds = Rect(0, 0, surface.width, surface.height).apply { offset(offset[0], offset[1]) }
        getLocationOnScreen(offset)
        bounds.offset(-offset[0], -offset[1])
        val generation = ++captureGeneration
        submitDialogCapture(target, Bitmap::recycle, request = { complete ->
            // Protected buffers reject PixelCopy. No file, retry or software capture.
            PixelCopy.request(surface, target, { result -> complete(result == PixelCopy.SUCCESS) },
                Handler(Looper.getMainLooper()))
        }) {
            if (generation == captureGeneration && isShown && !activity.window.isSecure() && dialogWindow?.isSecure() != true) {
                videoBounds = bounds
                process(target, generation)
            } else target.recycle()
        }
    }

    private fun capture(window: Window, generation: Int) {
        val decor = window.decorView
        val (w, h) = TvGlassPalette.dialogCaptureSize(window.isSecure(), hasSurface(decor), decor.width, decor.height) ?: return
        val target = try {
            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        } catch (_: OutOfMemoryError) {
            return
        }
        submitDialogCapture(target, Bitmap::recycle, request = { complete ->
            fun drawDecor() {
                val current = generation == captureGeneration && isAttachedToWindow && decor.isAttachedToWindow
                if (!current || window.isSecure() || hasSurface(decor)) return complete(false)
                val success = try {
                    Canvas(target).apply {
                        scale(w.toFloat() / decor.width, h.toFloat() / decor.height)
                        decor.draw(this)
                    }
                    true
                } catch (_: RuntimeException) {
                    false // Hardware-only artwork cannot be drawn into a software canvas.
                } catch (_: OutOfMemoryError) {
                    false
                }
                complete(success)
            }
            if (Build.VERSION.SDK_INT >= 26) {
                try {
                    PixelCopy.request(window, target, { result ->
                        if (result == PixelCopy.SUCCESS) complete(true)
                        else if (result == PixelCopy.ERROR_SOURCE_INVALID) complete(false)
                        else drawDecor()
                    }, Handler(Looper.getMainLooper()))
                } catch (_: IllegalArgumentException) {
                    drawDecor() // Window has not posted its first buffer yet.
                }
            } else drawDecor()
        }) {
            if (generation == captureGeneration && isAttachedToWindow) process(target, generation)
            else target.recycle()
        }
    }

    private fun process(target: Bitmap, generation: Int) {
        processing = main.launchDialogBlur(target, tvGlassWorker, Bitmap::recycle, blur = {
            val w = target.width
            val h = target.height
            val pixels = IntArray(w * h)
            target.getPixels(pixels, 0, w, 0, 0, w, h)
            FastStackBlur.blurDialog(pixels, w, h, TvGlassPalette.DIALOG_BLUR_RADIUS)
            target.setPixels(pixels, 0, w, 0, 0, w, h)
            target
        }) { blurred ->
            if (generation != captureGeneration || !isAttachedToWindow) false
            else {
                paint.alpha = 0
                fade = ValueAnimator.ofInt(0, 255).apply {
                    duration = 140L
                    addUpdateListener {
                        paint.alpha = it.animatedValue as Int
                        invalidate()
                    }
                    start()
                }
                photo = blurred
                invalidate()
                true
            }
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        destination.set(0, 0, w, h)
    }

    override fun onDraw(canvas: Canvas) {
        if (usePlayerSurface && !frameRequested) {
            frameRequested = true
            capturePlayerFrame()
        }
        photo?.let { canvas.drawBitmap(it, null, videoBounds ?: destination, paint) }
        canvas.drawColor(scrim)
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (usePlayerSurface && visibility != VISIBLE) releaseFrame()
    }

    override fun onDetachedFromWindow() {
        clearPendingLayout()
        dialogs.removeAll { it.get() == null || it.get() === this }
        usePlayerSurface = false
        releaseFrame()
        super.onDetachedFromWindow()
    }

    private fun releaseFrame() {
        frameRequested = false
        videoBounds = null
        captureGeneration++
        processing?.cancel()
        processing = null
        fade?.cancel()
        fade = null
        photo?.recycle()
        photo = null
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

/** The caller owns the target until submission completes or the result callback claims it. */
internal fun <T> submitDialogCapture(
    target: T,
    recycle: (T) -> Unit,
    request: ((Boolean) -> Unit) -> Unit,
    accept: () -> Unit,
) {
    var pending = true
    fun finish(success: Boolean) {
        if (!pending) return
        pending = false
        if (success) accept() else recycle(target)
    }
    try {
        request(::finish)
    } catch (_: RuntimeException) {
        finish(false)
    } catch (_: OutOfMemoryError) {
        finish(false)
    }
}


internal fun <T : Any> CoroutineScope.launchDialogBlur(
    target: T,
    worker: CoroutineDispatcher,
    recycle: (T) -> Unit,
    blur: () -> T,
    show: (T) -> Boolean,
): Job = launch(start = CoroutineStart.UNDISPATCHED) {
    // Acquire cleanup before dispatching, and keep the result reachable during the return to Main.
    var result: T? = null
    var transferred = false
    try {
        withContext(worker) { result = blur() }
        result?.let { transferred = show(it) }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: RuntimeException) {
        // Keep the dim veil.
    } catch (_: OutOfMemoryError) {
        // Keep the dim veil.
    } finally {
        // An in-place pass transfers the original capture straight to the attached view.
        if (result !== target || !transferred) recycle(target)
        if (!transferred && result !== target) result?.let(recycle)
    }
}
