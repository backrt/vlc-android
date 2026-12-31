package org.videolan.vlc.gui.video

import android.content.res.ColorStateList
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import androidx.constraintlayout.widget.ConstraintLayout
import org.videolan.vlc.R
import org.videolan.vlc.databinding.PlayerHudBinding
import org.videolan.vlc.databinding.PlayerHudRightBinding
import org.videolan.vlc.gui.tv.infuse.InfuseFocusAnimator
import org.videolan.vlc.gui.tv.infuse.InfuseSurfaceDrawables
import org.videolan.vlc.gui.tv.infuse.InfuseTokens
import org.videolan.vlc.gui.tv.infuse.TvFocusRingController
import org.videolan.vlc.gui.tv.infuse.styleInfuseControl
import org.videolan.vlc.gui.tv.infuse.tvPalette
import org.videolan.vlc.gui.view.drawerPx
import org.videolan.vlc.gui.view.insetTvDrawerRows

internal const val TvLegacyHudSafeInset = 48

internal fun PlayerHudBinding.applyTvLegacyChrome(addMarker: Button) {
    val context = root.context
    listOf(playerOverlayTracks, orientationToggle, playlistPrevious, playerOverlayRewind,
        playerOverlayPlay, playerOverlayForward, playlistNext, playerResize, playerOverlayAdvFunction,
        abRepeatReset, abRepeatStop, fastSeekWarning).forEach { it.applyTvHudIcon() }

    abRepeatReset.setImageResource(R.drawable.ic_abrepeat_reset_marker_audio)
    abRepeatReset.setContentDescription(context.getString(R.string.ab_repeat_reset))
    abRepeatStop.setImageResource(R.drawable.ic_abrepeat_reset_audio)
    abRepeatStop.setContentDescription(context.getString(R.string.ab_repeat_stop))
    fastSeekWarning.setImageResource(R.drawable.ic_warning_small)
    fastSeekWarning.imageTintList = InfuseSurfaceDrawables.controlText(context.getColor(R.color.tv_player_danger))
    fastSeekWarning.setContentDescription(context.getString(R.string.ab_repeat_fastseek_warning))
    abRepeatContainer.background = InfuseSurfaceDrawables(context).playbackPanel()
    val markerTint = ColorStateList.valueOf(InfuseTokens.FOCUS_WHITE)
    abRepeatContainer.findViewById<ImageView>(R.id.imageView9).imageTintList = markerTint
    addMarker.applyTvHudPill()
    abRepeatMarkerA.imageTintList = markerTint
    abRepeatMarkerB.imageTintList = markerTint

    listOf(playerOverlayTime, playerOverlayLength).forEach {
        it.useTvFocus = true
        it.applyTvHudPill()
        it.setPaddingRelative(context.drawerPx(10), 0, context.drawerPx(10), 0)
        it.minimumHeight = context.drawerPx(28)
        it.layoutParams = (it.layoutParams as ConstraintLayout.LayoutParams).apply {
            width = ViewGroup.LayoutParams.WRAP_CONTENT
            if (it === playerOverlayTime) rightToLeft = ConstraintLayout.LayoutParams.UNSET
            else leftToRight = ConstraintLayout.LayoutParams.UNSET
        }
    }
    val jumpLabelInk = InfuseSurfaceDrawables.controlText(context)
    playerOverlayRewindText.setTextColor(jumpLabelInk)
    playerOverlayForwardText.setTextColor(jumpLabelInk)
    (playerOverlaySeekbar.parent as ViewGroup).apply {
        clipChildren = false
        clipToPadding = false
    }
    playerOverlaySeekbar.styleTvPlaybackTimeline()
    playerOverlaySeekbar.layoutParams = playerOverlaySeekbar.layoutParams.apply { height = context.drawerPx(36) }
}

internal fun PlayerHudRightBinding.applyTvLegacyChrome() {
    listOf(playerOverlayNavmenu, playerScreenshot, playlistToggle, videoSecondaryDisplay, videoRenderer)
        .forEach { it.applyTvHudIcon() }
    playerOverlayTitle.setTextColor(Color.WHITE)
    playerOverlayTitle.textSize = 26f
    clock.setTextColor(Color.WHITE)
    clock.textSize = 22f
    playerOverlayTitleWarning.applyTvHudPill()
    playerOverlayTitleWarning.isFocusable = true
    (orientationQuickAction.parent as ViewGroup).insetTvDrawerRows(horizontalDp = 16)
    for (chip in listOf(orientationQuickAction, playbackSpeedQuickAction, sleepQuickAction,
        spuDelayQuickAction, audioDelayQuickAction)) {
        chip.chipBackgroundColor = InfuseSurfaceDrawables.controlText(
            Color.TRANSPARENT, InfuseTokens.FOCUS_SURFACE, chip.context.tvPalette.disabledSurface,
        )
        chip.chipStrokeWidth = 0f
        TvFocusRingController.radius(chip, chip.context.drawerPx(999).toFloat())
        chip.setTextColor(InfuseSurfaceDrawables.controlText(TvHudControlInk))
        chip.chipIconTint = InfuseSurfaceDrawables.controlText(TvHudControlInk)
        chip.onFocusChangeListener = View.OnFocusChangeListener { view, focused ->
            InfuseFocusAnimator.applyPillLift(view, focused)
        }
        chip.isFocusable = true
    }
}

internal fun View.applyTvTransientSurface() {
    background = InfuseSurfaceDrawables(context).playbackPanel()
}

internal fun abRepeatMarkerFraction(time: Long, length: Long): Float? =
    if (time < 0L || length <= 0L) null else time.coerceAtMost(length).toFloat() / length

private fun ImageView.applyTvHudIcon() {
    applyTvHudPill()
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
    foreground = null
    stateListAnimator = null
    styleInfuseControl(normalColor = Color.TRANSPARENT, textColor = TvHudControlInk)
}
