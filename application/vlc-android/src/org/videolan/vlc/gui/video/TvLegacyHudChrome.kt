package org.videolan.vlc.gui.video

import android.content.res.ColorStateList
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import androidx.constraintlayout.widget.ConstraintLayout
import org.videolan.vlc.R
import org.videolan.vlc.databinding.PlayerHudBinding
import org.videolan.vlc.databinding.PlayerHudRightBinding
import org.videolan.vlc.gui.applyTvActionChrome
import org.videolan.vlc.gui.applyTvFocusRing
import org.videolan.vlc.gui.tvCopperTint
import org.videolan.vlc.gui.tv.glass.TvFrostedGlass
import org.videolan.vlc.gui.view.drawerPx

internal const val TvLegacyHudSafeInset = 48

internal fun PlayerHudBinding.applyTvLegacyChrome(addMarker: Button) {
    val context = root.context
    listOf(playerOverlayTracks, orientationToggle, playlistPrevious, playerOverlayRewind,
        playerOverlayPlay, playerOverlayForward, playlistNext, playerResize, playerOverlayAdvFunction,
        abRepeatReset, abRepeatStop, fastSeekWarning).forEach { it.applyTvHudIcon() }

    // Use the standalone glyphs with the same glass background as the other controls.
    abRepeatReset.setImageResource(R.drawable.ic_abrepeat_reset_marker_audio)
    abRepeatReset.setContentDescription(context.getString(R.string.ab_repeat_reset))
    abRepeatStop.setImageResource(R.drawable.ic_abrepeat_reset_audio)
    abRepeatStop.setContentDescription(context.getString(R.string.ab_repeat_stop))
    fastSeekWarning.setImageResource(R.drawable.ic_warning_small)
    fastSeekWarning.imageTintList = ColorStateList.valueOf(context.getColor(R.color.tv_player_danger))
    fastSeekWarning.setContentDescription(context.getString(R.string.ab_repeat_fastseek_warning))
    abRepeatContainer.setBackgroundResource(R.drawable.tv_glass_modal)
    abRepeatContainer.findViewById<ImageView>(R.id.imageView9).imageTintList = root.tvCopperTint()
    addMarker.applyTvHudPill()
    abRepeatMarkerA.imageTintList = root.tvCopperTint()
    abRepeatMarkerB.imageTintList = root.tvCopperTint()

    listOf(playerOverlayTime, playerOverlayLength).forEach {
        it.useTvFocus = true
        it.applyTvHudPill()
        it.background = TvFrostedGlass.chip(context, focusable = true)
        it.setTextColor(context.getColorStateList(R.color.tv_drawer_control_text))
        it.setPaddingRelative(context.drawerPx(10), 0, context.drawerPx(10), 0)
        it.minimumHeight = context.drawerPx(28)
        it.layoutParams = (it.layoutParams as ConstraintLayout.LayoutParams).apply {
            width = ViewGroup.LayoutParams.WRAP_CONTENT
            if (it === playerOverlayTime) rightToLeft = ConstraintLayout.LayoutParams.UNSET
            else leftToRight = ConstraintLayout.LayoutParams.UNSET
        }
    }
    playerOverlayRewindText.setTextColor(context.getColor(R.color.tv_player_text))
    playerOverlayForwardText.setTextColor(context.getColor(R.color.tv_player_text))
    with(playerOverlaySeekbar) {
        progressDrawable = context.getDrawable(R.drawable.tv_player_legacy_seek_track)
        thumb = context.getDrawable(R.drawable.tv_player_legacy_seek_thumb)
        thumbTintList = null
        progressTintList = null
        background = null
        minimumHeight = context.drawerPx(28)
        applyTvFocusRing()
        foreground = context.getDrawable(R.drawable.tv_drawer_focus)
    }
}

internal fun PlayerHudRightBinding.applyTvLegacyChrome() {
    listOf(playerOverlayNavmenu, playerScreenshot, playlistToggle, videoSecondaryDisplay, videoRenderer)
        .forEach { it.applyTvHudIcon() }
    playerOverlayTitle.setTextColor(root.context.getColor(R.color.tv_player_text))
    clock.setTextColor(root.context.getColor(R.color.tv_player_text_muted))
    playerOverlayTitleWarning.applyTvHudPill()
    playerOverlayTitleWarning.isFocusable = true
    for (chip in listOf(orientationQuickAction, playbackSpeedQuickAction, sleepQuickAction,
        spuDelayQuickAction, audioDelayQuickAction)) {
        chip.applyTvActionChrome()
        chip.chipIconTint = chip.tvCopperTint()
        chip.isFocusable = true
    }
}

internal fun View.applyTvTransientSurface() {
    setBackgroundResource(R.drawable.tv_glass_trough)
}

internal fun abRepeatMarkerFraction(time: Long, length: Long): Float? =
    if (time < 0L || length <= 0L) null else time.coerceAtMost(length).toFloat() / length

private fun ImageView.applyTvHudIcon() {
    applyTvHudPill()
    imageTintList = context.getColorStateList(R.color.tv_player_icon_text)
    val size = context.drawerPx(44)
    layoutParams = layoutParams.apply {
        width = size
        height = size
    }
    val inset = context.drawerPx(8)
    setPadding(inset, inset, inset, inset)
    scaleType = ImageView.ScaleType.FIT_CENTER
    isFocusable = true
}

private fun View.applyTvHudPill() {
    applyTvFocusRing()
    foreground = null
    backgroundTintList = null
    setBackgroundResource(R.drawable.tv_player_glass_pill)
    if (this is android.widget.TextView) setTextColor(context.getColorStateList(R.color.tv_player_control_text))
}
