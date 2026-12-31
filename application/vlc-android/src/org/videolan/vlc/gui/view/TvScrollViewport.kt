package org.videolan.vlc.gui.view

import android.view.ViewGroup
import android.view.ViewOutlineProvider

/** Keep the focus gutter drawable, but stop at the viewport even when a parent allows overflow. */
fun ViewGroup.clipTvScrollViewport() {
    clipChildren = true
    clipToPadding = false
    outlineProvider = ViewOutlineProvider.BOUNDS
    clipToOutline = true
}
