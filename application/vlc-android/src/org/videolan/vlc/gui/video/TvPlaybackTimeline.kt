package org.videolan.vlc.gui.video

import org.videolan.vlc.gui.tv.infuse.tvPalette
import android.os.Build
import android.widget.SeekBar
import org.videolan.vlc.R
import org.videolan.vlc.gui.tv.infuse.TvFocusRingController
import org.videolan.vlc.gui.view.drawerPx

/** Keep the native seek gestures and accessibility, but let the thumb own focus feedback. */
fun SeekBar.styleTvPlaybackTimeline() {
    TvFocusRingController.disable(this)
    if (Build.VERSION.SDK_INT >= 26) defaultFocusHighlightEnabled = false
    background = null
    foreground = null
    stateListAnimator = null
    thumbTintList = null
    progressTintList = null
    secondaryProgressTintList = null
    progressBackgroundTintList = null
    progressDrawable = context.getDrawable(R.drawable.tv_playback_seek_track)
    thumb = context.getDrawable(R.drawable.tv_player_legacy_seek_thumb)
    if (context.tvPalette.isLight) {
        // Reuse the same 5dp track and the two thumb layers, changing only their tint for audio.
        val track = progressDrawable.mutate() as android.graphics.drawable.LayerDrawable
        track.findDrawableByLayerId(android.R.id.background).setTint(0x290F172A)
        track.findDrawableByLayerId(android.R.id.secondaryProgress).setTint(0x4D0071E3)
        track.findDrawableByLayerId(android.R.id.progress).setTint(context.tvPalette.accent)
        val circle = thumb.mutate() as android.graphics.drawable.LayerDrawable
        circle.getDrawable(0).setTint(0x400071E3)
        circle.getDrawable(1).setTint(context.tvPalette.accent)
    }
    splitTrack = false
    thumbOffset = thumb.intrinsicWidth / 2
    val inset = maxOf(thumb.intrinsicWidth - thumbOffset, paddingLeft, paddingRight)
    setPadding(inset, 0, inset, 0)
    minimumHeight = context.drawerPx(36)
}
