package org.videolan.television.ui.compose.composable.components

import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.videolan.television.ui.compose.theme.CinemaControlFocusStroke
import org.videolan.television.ui.compose.theme.CinemaCopper
import org.videolan.television.ui.compose.theme.CinemaCopperEnd
import org.videolan.television.ui.compose.theme.CinemaFocusBottom
import org.videolan.television.ui.compose.theme.CinemaFocusInk
import org.videolan.television.ui.compose.theme.CinemaFocusRim
import org.videolan.television.ui.compose.theme.CinemaFocusTop

private const val MinimumKeyFeedbackMillis = 75L
private val ControlInk = Color(0xFFFAF4F0)
private val ControlCopperInk = Color(0xFFB94E32)
private val ControlDepth = Color(0xFF181214)

internal fun Key.isCinemaConfirm() = this == Key.DirectionCenter || this == Key.Enter || this == Key.NumPadEnter

@Stable
internal class CinemaPress {
    val interactions = MutableInteractionSource()
    var focused by mutableStateOf(false)
        private set
    var keyHeld by mutableStateOf(false)
        private set
    var keyPress by mutableStateOf(0)
        private set

    private var keyDownAt = 0L

    fun remainingKeyFeedback(): Long {
        val remaining = (keyDownAt + MinimumKeyFeedbackMillis - SystemClock.uptimeMillis()).coerceAtLeast(0)
        keyDownAt = 0L
        return remaining
    }

    fun input(modifier: Modifier, enabled: Boolean = true, onFocus: (Boolean) -> Unit = {}) =
        modifier.cinemaEdgeBoundary().onFocusChanged {
            if (focused != it.isFocused) {
                focused = it.isFocused
                if (!focused) keyHeld = false
                onFocus(focused)
            }
        }.onPreviewKeyEvent {
            if (enabled && it.key.isCinemaConfirm()) {
                if (it.type == KeyEventType.KeyDown && it.nativeKeyEvent.repeatCount == 0) {
                    keyHeld = true
                    keyDownAt = SystemClock.uptimeMillis()
                    keyPress++
                } else if (it.type == KeyEventType.KeyUp) {
                    keyHeld = false
                }
            }
            false
        }
}

@Composable
internal fun CinemaPress.isPressed(): Boolean {
    val interactionPressed by interactions.collectIsPressedAsState()
    val press = keyPress
    var heldForFeedback by remember { mutableStateOf(false) }
    LaunchedEffect(press) {
        if (press != 0) {
            heldForFeedback = true
            delay(MinimumKeyFeedbackMillis)
            heldForFeedback = false
        }
    }
    return keyHeld || heldForFeedback || interactionPressed
}

@Composable
internal fun CinemaPress.activation(onClick: () -> Unit): () -> Unit {
    val callback by rememberUpdatedState(onClick)
    val scope = rememberCoroutineScope()
    return {
        val remaining = remainingKeyFeedback()
        if (remaining == 0L) callback()
        else scope.launch {
            delay(remaining)
            callback()
        }
    }
}

@Composable
internal fun cinemaControlScale(focused: Boolean, pressed: Boolean, focusScale: Float = 1.06f) =
    animateFloatAsState(
        if (pressed) .95f else if (focused) focusScale else 1f,
        if (pressed) tween(55) else spring(dampingRatio = .76f, stiffness = 490f),
        label = "TV control scale",
    )

@Composable
internal fun CinemaButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    coreIcon: Boolean = false,
    enabled: Boolean = true,
    selected: Boolean? = null,
    role: Role = Role.Button,
    radius: Dp = 50.dp,
    contentAlignment: Alignment = Alignment.Center,
    focusStroke: Dp = CinemaControlFocusStroke,
    solidFocus: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val press = remember { CinemaPress() }
    val focused = enabled && press.focused
    val pressed = enabled && press.isPressed()
    val active = selected == true
    val solid = focused && (primary || coreIcon || active || solidFocus)
    val scale = cinemaControlScale(focused, pressed)
    val activate = press.activation(onClick)
    val interaction = when {
        selected == null -> Modifier.clickable(press.interactions, null, enabled, role = role, onClick = activate)
        role == Role.Switch || role == Role.Checkbox ->
            Modifier.toggleable(selected, press.interactions, null, enabled, role) { activate() }
        else -> Modifier.selectable(selected, press.interactions, null, enabled, role, activate)
    }
    val fill = when {
        active -> CinemaCopper.copy(alpha = .26f)
        focused -> ControlInk.copy(alpha = .22f)
        primary -> ControlDepth
        else -> ControlInk.copy(alpha = .09f)
    }
    val stroke = when {
        focused -> focusStroke
        active -> 1.5.dp
        primary -> 1.2.dp
        else -> 1.dp
    }
    val rim = when {
        focused -> CinemaFocusRim
        active -> CinemaCopper
        primary -> CinemaCopper.copy(alpha = .48f)
        else -> Color(0xFFF5DED6).copy(alpha = .16f)
    }
    val ink = when {
        solid && active -> ControlCopperInk
        solid -> CinemaFocusInk
        focused -> Color.White
        active -> CinemaCopperEnd
        primary -> ControlInk
        else -> ControlInk.copy(alpha = .86f)
    }

    Box(
        press.input(modifier, enabled).zIndex(if (focused) 1f else 0f)
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
                alpha = if (enabled) 1f else .5f
                shape = RoundedCornerShape(radius)
                shadowElevation = if (solid) 7.dp.toPx() else 0f
                ambientShadowColor = CinemaFocusRim.copy(alpha = .45f)
                spotShadowColor = CinemaFocusRim.copy(alpha = .45f)
            }
            .cinemaControlFace(
                radius, fill, rim, stroke, solid, pressed,
                tint = if (primary && !solid && !active) CinemaCopper.copy(alpha = .22f) else Color.Transparent,
            )
            .then(interaction),
        contentAlignment = contentAlignment,
    ) {
        CompositionLocalProvider(LocalContentColor provides ink) {
            ProvideTextStyle(
                MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (focused) FontWeight.Bold else if (primary || active) FontWeight.SemiBold else FontWeight.Medium,
                ),
            ) { content() }
        }
    }
}

internal fun Modifier.cinemaControlFace(
    radius: Dp,
    fill: Color,
    rim: Color,
    stroke: Dp,
    solid: Boolean,
    pressed: Boolean,
    tint: Color = Color.Transparent,
) = drawWithCache {
    val corner = radius.toPx().coerceAtMost(size.minDimension / 2)
    val ivory = Brush.verticalGradient(listOf(CinemaFocusTop, CinemaFocusBottom))
    val rimWidth = stroke.toPx()
    val inset = rimWidth / 2f
    onDrawBehind {
        val shape = CornerRadius(corner)
        if (solid) {
            if (pressed) drawRoundRect(Color(0xFFE0CCC0), cornerRadius = shape)
            else drawRoundRect(ivory, cornerRadius = shape)
        } else {
            drawRoundRect(fill, cornerRadius = shape)
            if (tint.alpha > 0f) drawRoundRect(tint, cornerRadius = shape)
            if (pressed) drawRoundRect(CinemaCopper.copy(alpha = .24f), cornerRadius = shape)
        }
        if (rim.alpha > 0f && size.minDimension > rimWidth) {
            drawRoundRect(
                rim, Offset(inset, inset), Size(size.width - rimWidth, size.height - rimWidth),
                CornerRadius((corner - inset).coerceAtLeast(0f)), style = Stroke(rimWidth),
            )
        }
    }
}
