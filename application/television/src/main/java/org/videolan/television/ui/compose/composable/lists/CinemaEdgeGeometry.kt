package org.videolan.television.ui.compose.composable.lists

import org.videolan.vlc.gui.view.TvEdgeDirection

internal enum class CinemaGridEdge { Top, Bottom, Start, End }

internal fun cinemaShelfEdge(position: Int, size: Int, direction: TvEdgeDirection, rtl: Boolean): CinemaGridEdge? =
    if (direction.horizontal) cinemaGridEdge(position, size, size, direction, rtl) else null

internal fun cinemaGridEdge(
    position: Int, size: Int, columns: Int, direction: TvEdgeDirection, rtl: Boolean,
): CinemaGridEdge? {
    if (position !in 0 until size || columns < 1) return null
    return when (direction) {
        TvEdgeDirection.Up -> CinemaGridEdge.Top.takeIf { position < columns }
        TvEdgeDirection.Down -> CinemaGridEdge.Bottom.takeIf { position / columns == (size - 1) / columns }
        TvEdgeDirection.Left, TvEdgeDirection.Right -> {
            val towardsEnd = (direction == TvEdgeDirection.Right) != rtl
            if (towardsEnd) CinemaGridEdge.End.takeIf { position % columns == columns - 1 || position == size - 1 }
            else CinemaGridEdge.Start.takeIf { position % columns == 0 }
        }
    }
}

internal enum class CinemaEdgeNavigation { WithinRegion, CrossRegion, Bump }

internal fun cinemaEdgeNavigation(edge: CinemaGridEdge?, crossRegion: Boolean): CinemaEdgeNavigation = when {
    edge == null -> CinemaEdgeNavigation.WithinRegion
    crossRegion -> CinemaEdgeNavigation.CrossRegion
    else -> CinemaEdgeNavigation.Bump
}
