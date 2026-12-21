/*
 * ************************************************************************
 *  Theme.kt
 * *************************************************************************
 * Copyright © 2025 VLC authors and VideoLAN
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

import androidx.activity.compose.LocalActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import org.videolan.television.ui.TvAutoSizeActivity

private val DarkColorScheme = darkColorScheme(
    primary = CinemaCopper,
    secondary = CinemaCopperLight,
    background = CinemaBlack,
    surface = CinemaDepth,
    surfaceVariant = CinemaGlass,
    onBackground = CinemaTextPrimary,
    onSurface = CinemaTextPrimary,
    onSurfaceVariant = CinemaTextMuted,
    onPrimary = CinemaFocusInk,
    onSecondary = CinemaFocusInk,
    primaryContainer = CinemaGlass,
    onPrimaryContainer = CinemaTextPrimary,
    secondaryContainer = CinemaGlass,
    onSecondaryContainer = CinemaTextPrimary,
    tertiary = CinemaCopperLight,
    onTertiary = CinemaFocusInk,
    surfaceTint = CinemaCopper,
    surfaceDim = CinemaBlack,
    surfaceBright = CinemaGlass,
    surfaceContainerLowest = CinemaBlack,
    surfaceContainerLow = CinemaDepth,
    surfaceContainer = CinemaGlass,
    surfaceContainerHigh = Gray900,
    surfaceContainerHighest = Gray800,
    outline = CinemaTextWeak,
    outlineVariant = CinemaWarmLight.copy(alpha = .14f),
    inverseOnSurface = CinemaFocusInk,
    inverseSurface = CinemaFocus,
    inversePrimary = CinemaFocusInk,
)

object VlcTVTheme {
    val dimens: VlcDimens
        @Composable
        @ReadOnlyComposable
        get() = LocalVlcDimens.current
}

@Composable
fun VlcTVTheme(
    cinema: Boolean = false,
    content: @Composable () -> Unit
) {
    TvThemeLocals {
        MaterialTheme(
            colorScheme = if (cinema) CinemaColorScheme else DarkColorScheme,
            typography = if (cinema) CinemaTypography else Typography,
            content = content
        )
    }
}

private val CinemaColorScheme = DarkColorScheme.copy(
    background = CinemaBlack,
    surface = CinemaBlack,
    surfaceVariant = CinemaGlass,
    surfaceDim = CinemaBlack,
    onBackground = White,
    onSurfaceVariant = CinemaTextMuted,
    onPrimary = CinemaFocusInk,
    primary = CinemaCopper,
    secondary = CinemaCopperLight,
)

@Composable
fun VlcTVSettingsTheme(
    content: @Composable () -> Unit
) {
    TvThemeLocals {
        MaterialTheme(
            colorScheme = DarkColorScheme,
            typography = Typography,
            content = content
        )
    }
}

@Composable
private fun TvThemeLocals(content: @Composable () -> Unit) {
    val activity = LocalActivity.current as? TvAutoSizeActivity
    val configuration = LocalConfiguration.current
    val activityDensity = activity?.resources?.displayMetrics?.density
    val inheritedDensity = LocalDensity.current
    val density = remember(activityDensity, configuration, inheritedDensity) {
        activityDensity?.let { Density(it, fontScale = 1f) } ?: inheritedDensity
    }
    CompositionLocalProvider(
        LocalDensity provides density,
        LocalVlcDimens provides remember { VlcDimens() },
        content = content,
    )
}
