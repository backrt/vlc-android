package org.videolan.television.ui.nativeview

import kotlin.math.roundToInt
import org.videolan.television.metadata.ArtworkRole

internal const val CinemaShelfContentGap = 22f
internal const val CinemaShelfHeadingPadding = 3f
internal const val CinemaShelfRowSpacing = 8f
internal const val CinemaShelfFocusGutter = 11f
// Reserve clearance below both device tiles and cover labels.
internal const val CinemaShelfLabelClearance = 6f
internal const val CinemaCoverTitleHeight = 20f
internal const val CinemaCoverSubtitleHeight = 16f

internal fun cinemaCoverLabelGap(coverBorder: Boolean) = if (coverBorder) 4f else 8f

internal fun CinemaShelfCard.coverLabelHeight(coverBorder: Boolean, px: (Float) -> Int): Int =
    px(cinemaCoverLabelGap(coverBorder)) + px(CinemaCoverTitleHeight) +
        if (detail.isNullOrBlank()) 0 else px(CinemaCoverSubtitleHeight)

internal data class CinemaShelfCardSize(val width: Int, val artwork: Int, val height: Int, val bottomMargin: Int) {
    val rowHeight: Int get() = height + bottomMargin
}

internal fun CinemaShelfCard.shelfSize(fallbackArtworkHeight: Int, px: (Float) -> Int): CinemaShelfCardSize {
    val width = px(width)
    val bottomMargin = px(CinemaShelfLabelClearance)
    if (device != null) return CinemaShelfCardSize(width, 0, px(104f), bottomMargin)
    val fallback = if (wideArtwork || artworkRole == ArtworkRole.Backdrop) (width * 9f / 16f).roundToInt()
        else fallbackArtworkHeight
    val artwork = cinemaArtworkHeight(width, artworkRole, fallback)
    return CinemaShelfCardSize(width, artwork, artwork + coverLabelHeight(false, px), bottomMargin)
}

internal fun cinemaShelfRowHeight(cards: List<CinemaShelfCard>, fallbackArtworkHeight: Int, px: (Float) -> Int): Int =
    cards.maxOfOrNull { it.shelfSize(fallbackArtworkHeight, px).rowHeight } ?: 0

internal fun cinemaShelfBottomPadding(px: (Float) -> Int): Int =
    px(CinemaShelfContentGap) - px(CinemaShelfLabelClearance) - px(CinemaShelfRowSpacing) - px(CinemaShelfHeadingPadding)
