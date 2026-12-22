/*
 * ************************************************************************
 *  Dimens.kt
 * *************************************************************************
 * Copyright © 2026 VLC authors and VideoLAN
 * Author: Nicolas POMEPUY
 * This program is free software; you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston MA 02110-1301, USA.
 * **************************************************************************
 *
 *
 */

package org.videolan.television.ui.compose.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal val CinemaCardFocusStroke = 3.dp
internal val CinemaControlFocusStroke = 2.5.dp
internal val CinemaIdleStroke = 1.dp

@Immutable
data class VlcDimens(
    val itemFocusGlowRadius: Dp = 16.dp,
    val overscanHorizontal: Dp = 56.dp,
    val overscanVertical: Dp = 28.dp,
    val miniPlayerWidth: Dp = 212.dp,
    val cinemaOverscanFraction: Float = 0.05f,
    val cinemaHeroFraction: Float = 0.54f,
    val cinemaNavigationHeight: Dp = 44.dp,
    val cinemaFocusScale: Float = 1.07f,
    val cinemaVideoWidth: Dp = 212.dp,
    val cinemaSquareWidth: Dp = 128.dp,
)

val LocalVlcDimens = staticCompositionLocalOf { VlcDimens() }
