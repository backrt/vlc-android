/*
 * ************************************************************************
 *  CardFocusModifiers.kt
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

package org.videolan.television.ui.compose.composable.items

import org.videolan.television.ui.compose.theme.CinemaIdleStroke
import org.videolan.television.ui.compose.theme.CinemaCardFocusStroke
import org.videolan.television.ui.compose.theme.CinemaWarmLight
import org.videolan.television.ui.compose.theme.CinemaGlass
import org.videolan.television.ui.compose.theme.CinemaDepth
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.drawWithCache
import kotlin.math.max
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.delay
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.television.metadata.ArtworkPalette
import org.videolan.television.ui.compose.utils.homeMediaKey
import org.videolan.television.ui.compose.composable.components.specularRim
import org.videolan.television.ui.compose.theme.CinemaCopperLight

/*
 * The card focus animations are read in the draw and layer phases only,
 * so that a focus change doesn't recompose the card on every animation frame
 */

/**
 * Scales the card and draws its shadow
 * @param scale the animated card scale
 * @param alpha the animated shadow alpha
 * @param elevation the animated shadow elevation
 * @param shape the card shape
 */
internal fun Modifier.cardShadowLayer(scale: () -> Float, alpha: () -> Float, elevation: () -> Dp, shape: Shape) = graphicsLayer {
    scaleX = scale()
    scaleY = scale()
    this.alpha = alpha()
    shadowElevation = elevation().toPx()
    this.shape = shape
}

/**
 * Draws the card background behind its content and the card border over it
 * @param cornerRadius the card corner radius
 * @param borderWidth the border width
 * @param containerColor the animated background color
 * @param borderColor the animated border color. The border isn't drawn when it's transparent
 */
internal fun Modifier.cardBackgroundAndBorder(
    cornerRadius: Dp,
    borderWidth: Dp,
    containerColor: () -> Color,
    borderColor: () -> Color,
) = drawWithCache {
    val radius = CornerRadius(cornerRadius.toPx())
    val stroke = Stroke(borderWidth.toPx())
    val idle = CinemaIdleStroke.toPx()
    val inset = stroke.width / 2f
    val outline = CornerRadius((radius.x - inset).coerceAtLeast(0f))
    val bounds = Size((size.width - stroke.width).coerceAtLeast(0f), (size.height - stroke.width).coerceAtLeast(0f))
    onDrawWithContent {
        drawRoundRect(containerColor(), cornerRadius = radius)
        drawContent()
        val border = borderColor()
        if (size.minDimension > idle) {
            drawRoundRect(
                CinemaWarmLight.copy(alpha = .14f), Offset(idle / 2, idle / 2),
                Size(size.width - idle, size.height - idle),
                CornerRadius((radius.x - idle / 2).coerceAtLeast(0f)), style = Stroke(idle),
            )
        }
        if (border.alpha > .01f && size.minDimension > stroke.width) {
            drawRoundRect(border, Offset(inset, inset), bounds, outline, style = stroke)
        }
    }
}

/** The glow is cached per artwork color and the animation changes only its layer alpha. */
internal fun Modifier.homeCardGlow(color: Color, alpha: () -> Float) = graphicsLayer {
    this.alpha = alpha()
    compositingStrategy = CompositingStrategy.ModulateAlpha
    scaleX = 1.16f
    scaleY = 1.18f
    translationY = size.height * 0.10f
}.drawWithCache {
    val glow = Brush.radialGradient(
        colors = listOf(color.copy(alpha = 0.60f), color.copy(alpha = 0.22f), Color.Transparent),
        center = Offset(size.width / 2f, size.height * 0.74f),
        radius = max(size.width, size.height) * 0.55f,
    )
    onDrawBehind { drawRect(glow) }
}

private data class CatalogArtworkKey(val media: String, val bitmap: Int, val generation: Int)

@Composable
internal fun cinemaCardTint(item: MediaLibraryItem, art: Bitmap?, focused: Boolean): Color {
    val tint = remember(art) { mutableStateOf(CinemaCopperLight) }
    LaunchedEffect(item, art, focused) {
        if (focused && art != null) {
            delay(80L)
            val key = CatalogArtworkKey(item.homeMediaKey(), System.identityHashCode(art), art.generationId)
            tint.value = Color(ArtworkPalette.color(key, art))
        }
    }
    return tint.value
}

private val CinemaCardFilmColors = listOf(CinemaWarmLight.copy(alpha = .14f), CinemaGlass.copy(alpha = .82f), CinemaDepth.copy(alpha = .95f))

internal fun Modifier.cinemaCardFilm(radius: Dp, strength: () -> Float) =
    specularRim(radius, subtle = true, focusWidth = CinemaCardFocusStroke, focus = { ((strength() - .26f) / .74f).coerceIn(0f, 1f) }, strength = strength).drawWithCache {
        val film = Brush.verticalGradient(CinemaCardFilmColors)
        val corner = CornerRadius(radius.toPx())
        onDrawBehind { drawRoundRect(film, cornerRadius = corner) }
    }
