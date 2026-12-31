package org.videolan.television.ui.nativeview

import kotlin.math.roundToInt
import org.videolan.television.metadata.ArtworkRole
import org.videolan.vlc.gui.tv.infuse.InfuseTokens

internal const val CinemaShelfContentGap = 22f
internal const val CinemaShelfHeadingPadding = 3f
internal const val CinemaShelfRowSpacing = 8f
internal const val CinemaShelfFocusGutter = 11f
// Reserve clearance below both device tiles and cover labels.
internal const val CinemaShelfLabelClearance = 6f
internal const val CinemaCoverTitleHeight = 20f
internal const val CinemaCoverSubtitleHeight = 16f
internal const val CinemaCoverFocusScale = InfuseTokens.CARD_SCALE

internal fun cinemaCoverLabelGap(coverBorder: Boolean, upNext: Boolean) = when {
    upNext -> 14f
    coverBorder -> 4f
    else -> 8f
}

internal fun cinemaCoverLabelLift(upNext: Boolean) = if (upNext) 8f else 4f

internal fun CinemaShelfCard.coverLabelHeight(coverBorder: Boolean, px: (Float) -> Int): Int =
    coverLabelHeight(coverBorder, upNext, !detail.isNullOrBlank(), px)

private fun coverLabelHeight(coverBorder: Boolean, upNext: Boolean, hasSubtitle: Boolean, px: (Float) -> Int): Int =
    px(cinemaCoverLabelGap(coverBorder, upNext)) + px(CinemaCoverTitleHeight) +
        if (hasSubtitle) px(CinemaCoverSubtitleHeight) else 0

internal data class CinemaTileCover(val hasSubtitle: Boolean)

internal data class CinemaShelfCardSize(val width: Int, val artwork: Int, val height: Int, val bottomMargin: Int) {
    val rowHeight: Int get() = height + bottomMargin
}

internal fun CinemaShelfCard.shelfSize(fallbackArtworkHeight: Int, px: (Float) -> Int): CinemaShelfCardSize {
    val width = px(width)
    val bottomMargin = px(CinemaShelfLabelClearance)
    if (tilePreset != null && tileCover == null) return CinemaShelfCardSize(width, 0, px(112f), bottomMargin)
    if (device != null) return CinemaShelfCardSize(width, 0, px(104f), bottomMargin)
    val fallback = if (wideArtwork || artworkRole == ArtworkRole.Backdrop) (width * 9f / 16f).roundToInt()
        else fallbackArtworkHeight
    val artwork = cinemaArtworkHeight(width, artworkRole, fallback)
    tileCover?.let {
        // Leanback bottom-aligns the view plus its margin. Reserve the neighbor's labels below the tile.
        val labels = coverLabelHeight(coverBorder = false, upNext = false, hasSubtitle = it.hasSubtitle, px = px)
        return CinemaShelfCardSize(width, artwork, artwork, bottomMargin + labels)
    }
    val focusRoom = if (upNext) px(cinemaCoverLabelLift(upNext)) else 0
    return CinemaShelfCardSize(width, artwork, artwork + coverLabelHeight(false, px) + focusRoom, bottomMargin)
}

internal fun cinemaShelfRowHeight(cards: List<CinemaShelfCard>, fallbackArtworkHeight: Int, px: (Float) -> Int): Int =
    cards.maxOfOrNull { it.shelfSize(fallbackArtworkHeight, px).rowHeight } ?: 0

internal fun cinemaShelfBottomPadding(px: (Float) -> Int): Int =
    px(CinemaShelfContentGap) - px(CinemaShelfLabelClearance) - px(CinemaShelfRowSpacing) - px(CinemaShelfHeadingPadding)
