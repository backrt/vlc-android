package org.videolan.vlc.gui.tv.glass

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.FrameLayout
import java.lang.ref.WeakReference
import org.videolan.resources.R
import org.videolan.vlc.gui.tv.infuse.InfuseFocusAnimator
import org.videolan.vlc.gui.tv.infuse.TvFocusRingController

object TvDialogBlurHelper {
    /** A transparent routing Activity has no scene of its own. Only use a still-visible host in its task. */
    interface TransparentHost

    /** Only the player knows which of its surfaces contains the main video. */
    interface VideoHost {
        val dialogVideoSurface: SurfaceView?
    }
    private var lastPage: WeakReference<Activity>? = null

    fun pageStarted(activity: Activity) {
        if (activity !is TransparentHost) lastPage = WeakReference(activity)
    }

    fun pageStopped(activity: Activity) {
        if (lastPage?.get() === activity) lastPage = null
    }

    internal fun scene(activity: Activity): Activity? {
        if (activity !is TransparentHost) return activity
        return lastPage?.get()?.takeIf {
            it.taskId == activity.taskId && !it.isFinishing && !it.isDestroyed &&
                it.window.peekDecorView()?.let { decor -> decor.isAttachedToWindow && decor.isShown } == true
        }
    }

    fun attach(activity: Activity, container: ViewGroup, video: Boolean = false): View =
        TvDialogBlurBackdrop.attach(activity, container, video)

    /** Full-window backdrop with a bounded, centered panel and optional outside cancellation. */
    fun modalFrame(activity: Activity, panel: View, widthDp: Int, video: Boolean = false, onOutside: (() -> Unit)? = null): View {
        val density = panel.resources.displayMetrics.density
        if (onOutside != null) {
            // A tap on the panel's padding belongs to the panel, even when no child consumes it.
            panel.isClickable = true
            panel.isFocusable = false
        }
        return object : FrameLayout(panel.context) {
            init {
                InfuseFocusAnimator.markDialogFrame(this)
                clipChildren = false
                clipToPadding = false
                val veil = attach(activity, this, video)
                if (onOutside != null) veil.setOnTouchListener { _, event ->
                    if (event.actionMasked == MotionEvent.ACTION_UP) onOutside()
                    true
                }
                addView(panel, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER))
            }

            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val width = MeasureSpec.getSize(widthMeasureSpec)
                val height = MeasureSpec.getSize(heightMeasureSpec)
                val safeX = ((if (video) 48 else 24) * density).toInt()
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

    fun clearWindowDim(window: Window) {
        window.setDimAmount(0f)
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
    }

    fun applyWindow(window: Window?) {
        window ?: return
        window.decorView.setTag(R.id.tv_dialog_window, window)
        TvFocusRingController.install(window)
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        clearWindowDim(window)
        window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    }
}
