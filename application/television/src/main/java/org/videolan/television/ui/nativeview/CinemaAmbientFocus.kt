package org.videolan.television.ui.nativeview

import android.app.Activity
import android.graphics.Bitmap
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import androidx.recyclerview.widget.RecyclerView
import org.videolan.vlc.gui.tv.glass.TvAmbientBackdropView

internal fun Activity.installCinemaAmbient(followMedia: Boolean = false): TvAmbientBackdropView =
    TvAmbientBackdropView.install(this).also { CinemaAmbientFocus(it, followMedia) }

/** Watches focus without changing any grid's selection, layout, or D-pad routing. */
internal class CinemaAmbientFocus(private val backdrop: TvAmbientBackdropView, followMedia: Boolean = false) :
    View.OnAttachStateChangeListener, ViewTreeObserver.OnGlobalFocusChangeListener {

    private var observer: ViewTreeObserver? = null
    private var fallback: Bitmap? = null
    private var followsMedia = followMedia
    private val update = Runnable(::publish)

    init {
        backdrop.tag = this
        backdrop.isArtworkIdle = { !followsMedia || !focusIsScrolling() }
        backdrop.addOnAttachStateChangeListener(this)
        if (backdrop.isAttachedToWindow) onViewAttachedToWindow(backdrop)
    }

    fun setRoute(followMedia: Boolean, artwork: Bitmap?) {
        followsMedia = followMedia
        fallback = artwork
        backdrop.removeCallbacks(update)
        backdrop.setArtwork(artwork)
        if (followMedia) refresh()
    }

    fun setFallback(artwork: Bitmap?) {
        if (fallback === artwork) return
        fallback = artwork
        refresh()
    }

    fun refresh() {
        if (!backdrop.isAttachedToWindow) return
        backdrop.removeCallbacks(update)
        backdrop.postDelayed(update, 90)
    }

    private fun focusIsScrolling(): Boolean {
        var view = backdrop.rootView.findFocus()
        while (view != null) {
            if (view is RecyclerView && view.scrollState != RecyclerView.SCROLL_STATE_IDLE) return true
            view = view.parent as? View
        }
        return false
    }

    private fun publish() {
        if (!followsMedia) {
            backdrop.setArtwork(fallback)
            return
        }
        if (focusIsScrolling()) {
            refresh()
            return
        }
        var focus = backdrop.rootView.findFocus()
        var art: Bitmap? = null
        while (focus != null && art == null) {
            if (focus is CinemaShelfCardView) art = focus.ambientArtwork
            if (focus is CinemaNativeRowView) art = focus.ambientArtwork
            focus = focus.parent as? View
        }
        backdrop.setArtwork(art ?: fallback)
    }

    override fun onGlobalFocusChanged(oldFocus: View?, newFocus: View?) {
        if (followsMedia && newFocus != null) refresh()
    }

    override fun onViewAttachedToWindow(v: View) {
        observer = v.viewTreeObserver.also { it.addOnGlobalFocusChangeListener(this) }
        refresh()
    }

    override fun onViewDetachedFromWindow(v: View) {
        observer?.takeIf { it.isAlive }?.removeOnGlobalFocusChangeListener(this)
        observer = null
        backdrop.removeCallbacks(update)
    }
}

internal fun View.cinemaAmbient(): CinemaAmbientFocus? {
    var parent = parent as? ViewGroup
    while (parent != null) {
        val backdrop = parent.getChildAt(0) as? TvAmbientBackdropView
        if (backdrop != null) return backdrop.tag as? CinemaAmbientFocus
        parent = parent.parent as? ViewGroup
    }
    return null
}
