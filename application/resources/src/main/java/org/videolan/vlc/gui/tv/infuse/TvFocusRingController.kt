package org.videolan.vlc.gui.tv.infuse

import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.AbsListView
import android.widget.HorizontalScrollView
import android.widget.ScrollView
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentManager
import androidx.recyclerview.widget.RecyclerView
import java.lang.ref.WeakReference
import org.videolan.resources.R

/** One owner per DecorView. A dialog has its own decor and its own window focus. */
object TvFocusRingController {
    private val dialogs = object : FragmentManager.FragmentLifecycleCallbacks() {
        override fun onFragmentStarted(fm: FragmentManager, f: Fragment) {
            (f as? DialogFragment)?.dialog?.window?.let(::install)
        }
    }

    fun observeDialogs(activity: FragmentActivity) {
        activity.supportFragmentManager.registerFragmentLifecycleCallbacks(dialogs, true)
    }

    fun stopObservingDialogs(activity: FragmentActivity) {
        activity.supportFragmentManager.unregisterFragmentLifecycleCallbacks(dialogs)
    }

    fun install(window: Window) {
        val decor = window.decorView as? ViewGroup ?: return
        if (isInstalled(decor)) return
        val overlay = TvFlyingFocusOverlay(window.context)
        decor.setTag(R.id.tv_focus_ring_overlay, overlay)
        // Press transforms must be applied before the ring samples this frame.
        TvPressFeedback.install(window, overlay)
        decor.addView(overlay, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        // Invalidate a fallback outline already recorded before a late install.
        decor.findFocus()?.let { resolve(it)?.invalidate() }
    }

    fun uninstall(window: Window) {
        val decor = window.peekDecorView() as? ViewGroup ?: return
        val overlay = decor.getTag(R.id.tv_focus_ring_overlay) as? TvFlyingFocusOverlay ?: return
        TvPressFeedback.uninstall(window)
        decor.setTag(R.id.tv_focus_ring_overlay, null)
        decor.removeView(overlay)
        decor.findFocus()?.let { resolve(it)?.invalidate() }
    }

    private fun overlayFor(view: View): TvFlyingFocusOverlay? {
        val root = view.rootView
        return (root.getTag(R.id.tv_focus_ring_overlay) as? TvFlyingFocusOverlay)?.takeIf { it.parent === root }
    }

    fun isInstalled(view: View): Boolean = overlayFor(view) != null

    /** Call just before hiding a subtree whose ring should disappear with it. */
    fun suppressHandoffDrawing(root: View) {
        overlayFor(root)?.suppressHandoffDrawing(root)
    }

    /** Distances are local pixels, before the target's animated scale is applied. */
    fun target(host: View, target: View, radiusPx: Float? = null) {
        host.setTag(R.id.tv_focus_ring_target_view, WeakReference(target))
        host.setTag(R.id.tv_focus_ring_corner_radius, radiusPx)
        host.invalidate()
    }

    fun radius(view: View, radiusPx: Float) {
        view.setTag(R.id.tv_focus_ring_corner_radius, radiusPx)
        view.invalidate()
    }

    fun disable(view: View) {
        view.setTag(R.id.tv_focus_ring_disabled, true)
        view.invalidate()
    }

    internal fun resolve(host: View): View? = when (val tag = host.getTag(R.id.tv_focus_ring_target_view)) {
        is WeakReference<*> -> tag.get() as? View
        is View -> tag
        else -> if (host is AbsListView) host.selectedView else host
    }

    /** Two horizontal shelves can share a vertical grid but have independent horizontal offsets. */
    internal fun scrollParent(view: View, horizontal: Boolean): View? {
        var parent = view.parent as? View
        var nearest: View? = null
        while (parent != null) {
            val scrolls = when (parent) {
                is RecyclerView -> parent.layoutManager?.let {
                    if (horizontal) it.canScrollHorizontally() else it.canScrollVertically()
                } == true
                is HorizontalScrollView -> horizontal
                is ScrollView, is AbsListView -> !horizontal
                else -> if (horizontal) parent.scrollX != 0 || parent.canScrollHorizontally(-1) || parent.canScrollHorizontally(1)
                    else parent.scrollY != 0 || parent.canScrollVertically(-1) || parent.canScrollVertically(1)
            }
            if (scrolls) return parent
            if (nearest == null && (parent is RecyclerView || parent is HorizontalScrollView ||
                    parent is ScrollView || parent is AbsListView)) nearest = parent
            parent = parent.parent as? View
        }
        return nearest ?: view.parent as? View
    }
}
