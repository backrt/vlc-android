package org.videolan.television.ui.compose.composable.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import org.videolan.television.ui.compose.theme.CinemaDepth
import org.videolan.television.ui.compose.theme.CinemaControlFocusStroke
import org.videolan.television.ui.compose.theme.CinemaIdleStroke
import org.videolan.television.ui.compose.theme.CinemaFocusBottom
import org.videolan.television.ui.compose.theme.CinemaFocusGlass
import org.videolan.television.ui.compose.theme.CinemaFocusRim
import org.videolan.television.ui.compose.theme.CinemaFocusTop
import org.videolan.television.ui.compose.theme.CinemaSpecular
import org.videolan.television.ui.compose.theme.CinemaWarmLight
import org.videolan.television.ui.compose.theme.GlassShade

@Composable
internal fun GlassSurface(
    radius: Dp,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    bright: Boolean = false,
    subtle: Boolean = false,
    focusAmount: State<Float>? = null,
    focusWidth: Dp = CinemaControlFocusStroke,
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = remember(radius) { RoundedCornerShape(radius) }
    val rim = remember(radius, subtle, highlighted, focusAmount, focusWidth) {
        Modifier.specularRim(radius, subtle, focusWidth, focus = { focusAmount?.value ?: if (highlighted) 1f else 0f }) {
            0.65f + 0.35f * (focusAmount?.value ?: if (highlighted) 1f else 0f)
        }
    }
    val film = remember(subtle, bright, highlighted, focusAmount) {
        Modifier.drawWithCache {
            val background = Brush.verticalGradient(when {
                bright -> IvoryFill
                highlighted -> if (subtle) GlassFocus else WarmFocus
                else -> GlassFilm
            })
            val focusWash = if (focusAmount != null) Brush.verticalGradient(GlassFocus) else null
            onDrawBehind {
                drawRect(background)
                if (focusWash != null && focusAmount != null && focusAmount.value > 0f) {
                    drawRect(focusWash, alpha = focusAmount.value)
                }
            }
        }
    }
    Box(modifier.then(rim).clip(shape), contentAlignment = Alignment.Center) {
        Box(Modifier.matchParentSize().then(film))
        content()
    }
}

private val IvoryFill = listOf(CinemaFocusTop, CinemaFocusBottom)
private val GlassFocus = listOf(CinemaFocusGlass.copy(alpha = .24f), CinemaFocusGlass.copy(alpha = .10f))
private val WarmFocus = listOf(CinemaFocusGlass.copy(alpha = .32f), CinemaFocusGlass.copy(alpha = .14f))
private val GlassFilm = listOf(CinemaWarmLight.copy(alpha = .09f), CinemaDepth.copy(alpha = .72f), GlassShade)

internal fun Modifier.specularRim(
    radius: Dp,
    subtle: Boolean = false,
    focusWidth: Dp = CinemaControlFocusStroke,
    focus: (() -> Float)? = null,
    strength: () -> Float,
) = drawWithCache {
    val rim = Brush.verticalGradient(
        0f to CinemaSpecular.copy(alpha = if (subtle) .14f else .22f),
        .22f to CinemaWarmLight.copy(alpha = .14f),
        1f to CinemaWarmLight.copy(alpha = .14f),
    )
    val idleStroke = CinemaIdleStroke.toPx()
    val corner = CornerRadius((radius.toPx() - idleStroke / 2).coerceAtLeast(0f))
    val focusStroke = focusWidth.toPx()
    val focusCorner = CornerRadius((radius.toPx() - focusStroke / 2).coerceAtLeast(0f))
    onDrawWithContent {
        drawContent()
        if (size.minDimension > idleStroke) {
            drawRoundRect(
                brush = rim,
                topLeft = Offset(idleStroke / 2, idleStroke / 2),
                size = Size(size.width - idleStroke, size.height - idleStroke),
                cornerRadius = corner,
                alpha = strength(),
                style = Stroke(width = idleStroke),
            )
            val focused = focus?.invoke() ?: 0f
            if (focused > 0f && size.minDimension > focusStroke) {
                drawRoundRect(
                    CinemaFocusRim.copy(alpha = focused),
                    Offset(focusStroke / 2, focusStroke / 2),
                    Size(size.width - focusStroke, size.height - focusStroke),
                    focusCorner,
                    style = Stroke(focusStroke),
                )
            }
        }
    }
}
