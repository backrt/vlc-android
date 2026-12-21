package org.videolan.television.ui.compose.composable.components

import org.videolan.television.ui.compose.theme.CinemaWarmLight
import org.videolan.television.ui.compose.theme.CinemaTextPrimary
import org.videolan.television.ui.compose.theme.CinemaOnline
import org.videolan.television.ui.compose.theme.CinemaGlass
import org.videolan.television.ui.compose.theme.CinemaDepth
import org.videolan.television.ui.compose.theme.CinemaCopperStart
import org.videolan.television.ui.compose.theme.CinemaCopperGlow
import org.videolan.television.ui.compose.theme.CinemaCardFocusStroke
import org.videolan.television.ui.compose.theme.CinemaCopperEnd
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.zIndex
import androidx.compose.foundation.progressSemantics
import org.videolan.television.R
import org.videolan.television.ui.compose.composable.items.homeCardGlow
import org.videolan.television.ui.compose.theme.CinemaTextMuted
import org.videolan.television.ui.compose.utils.inlineContentMap

internal val SourceGreen = CinemaOnline

@Composable
internal fun CinemaWideCard(
    title: String,
    detail: AnnotatedString,
    icon: Painter,
    modifier: Modifier = Modifier,
    discovered: Boolean = false,
    status: String? = null,
    usage: Float? = null,
    usageLabel: String? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val focusLevel = animateFloatAsState(if (focused) 1f else 0f, tween(160), label = "Wide card focus")
    val raised by remember { derivedStateOf { focused || focusLevel.value > 0f } }
    val accent = if (discovered || status != null) SourceGreen else CinemaCopperGlow
    val contextAction by rememberUpdatedState(onLongClick)
    Box(
        modifier.height(104.dp)
            .zIndex(if (raised) 1f else 0f)
            .onFocusChanged { focused = it.isFocused }
            .combinedClickable(
                role = Role.Button, onLongClick = onLongClick, onClick = onClick,
                interactionSource = null, indication = null,
            )
            .then(if (onLongClick != null) Modifier.pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                            event.changes.forEach { it.consume() }
                            contextAction?.invoke()
                        }
                    }
                }
            } else Modifier),
    ) {
        if (raised) {
            Box(Modifier.matchParentSize().homeCardGlow(accent) { focusLevel.value * 0.74f })
        }
        CinemaCardGlass(
            radius = 18.dp,
            modifier = Modifier.matchParentSize().graphicsLayer {
                val scale = 1f + 0.05f * focusLevel.value
                scaleX = scale
                scaleY = scale
            },
            focusAmount = focusLevel,
        ) {
            Row(
                Modifier.fillMaxSize().padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                Box(
                    WideCardBezel,
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painter = icon, contentDescription = null, modifier = Modifier.size(28.dp),
                        colorFilter = if (discovered) DiscoveredIconTint else DefaultIconTint,
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(title, style = MaterialTheme.typography.titleMedium,
                        maxLines = if (usage == null) 2 else 1, overflow = TextOverflow.Ellipsis)
                    if (detail.isNotEmpty()) {
                        Text(
                            detail, inlineContent = inlineContentMap, style = MaterialTheme.typography.bodySmall,
                            color = CinemaTextMuted, maxLines = if (status == null && !discovered) 2 else 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (status != null || discovered) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            Box(Modifier.size(5.dp).background(SourceGreen, CircleShape))
                            Text(status ?: stringResource(R.string.tv_cinema_device_discovered), color = SourceGreen,
                                style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                    }
                    if (usage != null) {
                        Box(Modifier.fillMaxWidth().height(3.dp).progressSemantics(usage)
                            .background(UsageTrack, CircleShape)) {
                            Box(Modifier.fillMaxWidth(usage).height(3.dp).background(UsageFill, CircleShape))
                        }
                        if (usageLabel != null) Text(usageLabel, color = CinemaTextMuted,
                            style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
internal fun CinemaCardGlass(
    radius: Dp,
    modifier: Modifier,
    focusAmount: State<Float>,
    focusWidth: Dp = CinemaCardFocusStroke,
    content: @Composable BoxScope.() -> Unit = {},
) {
    GlassSurface(radius, modifier, subtle = true, focusAmount = focusAmount, focusWidth = focusWidth, content = content)
}

private val DiscoveredIconTint = ColorFilter.tint(SourceGreen)
private val DefaultIconTint = ColorFilter.tint(CinemaTextPrimary)
private val WideCardBezelColors = listOf(CinemaWarmLight.copy(alpha = .14f), CinemaGlass.copy(alpha = .55f), CinemaDepth.copy(alpha = .82f))
private val UsageTrack = CinemaWarmLight.copy(alpha = .24f)
private val UsageFill = Brush.horizontalGradient(listOf(CinemaCopperStart, CinemaCopperEnd))
private val WideCardBezel = Modifier.size(44.dp).clip(RoundedCornerShape(13.dp)).drawWithCache {
    val bezel = Brush.verticalGradient(WideCardBezelColors)
    onDrawBehind { drawRect(bezel) }
}
