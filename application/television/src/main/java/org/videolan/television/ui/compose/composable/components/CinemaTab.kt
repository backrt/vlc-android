package org.videolan.television.ui.compose.composable.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import org.videolan.television.ui.compose.theme.CinemaTextPrimary
import org.videolan.television.ui.compose.theme.CinemaCopperEnd
import org.videolan.television.ui.compose.theme.CinemaControlFocusStroke
import org.videolan.television.ui.compose.theme.CinemaCopperGlow
import org.videolan.television.ui.compose.theme.CinemaCopperStart
import org.videolan.television.ui.compose.theme.CinemaFocusBottom
import org.videolan.television.ui.compose.theme.CinemaFocusGlass
import org.videolan.television.ui.compose.theme.CinemaFocusInk
import org.videolan.television.ui.compose.theme.CinemaFocusRim
import org.videolan.television.ui.compose.theme.CinemaFocusTop
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal const val CinemaTabSelectedGlassAlpha = 0.06f
internal const val CinemaTabSelectionDelayMillis = 90L
internal val CinemaTabMarkerSpace = 6.dp
internal val CinemaTabSpring = spring<Float>(dampingRatio = 0.84f, stiffness = 420f)

private val TabIdleInk = CinemaTextPrimary.copy(alpha = 0.60f)
private val TabMarkerBrush = Brush.horizontalGradient(listOf(CinemaCopperStart, CinemaCopperEnd))

internal fun Modifier.preferTabOnEnter(selected: FocusRequester?) = focusProperties {
    onEnter = {
        if (selected != null && !selected.requestFocus()) cancelFocusChange()
    }
}

internal fun Modifier.tabItemFocus(item: FocusRequester, entry: FocusRequester?) =
    focusRequester(item).then(if (entry != null) Modifier.focusRequester(entry) else Modifier)

@Composable
internal fun CinemaTab(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selectedGlassAlpha: Float = CinemaTabSelectedGlassAlpha,
    markerWidth: Dp = 22.dp,
    textStyle: TextStyle = MaterialTheme.typography.labelLarge,
    onFocus: (Boolean) -> Unit = {},
    content: @Composable () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val scale = cinemaTabFocusScale(focused)
    Box(
        modifier.zIndex(if (focused) 1f else 0f)
            .onFocusChanged {
                if (focused != it.isFocused) {
                    focused = it.isFocused
                    onFocus(focused)
                }
            }
            .selectable(selected, interactionSource = null, indication = null, role = Role.Tab, onClick = onClick),
        propagateMinConstraints = true,
    ) {
        Box(
            Modifier.graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            },
            propagateMinConstraints = true,
        ) {
            Box(Modifier.padding(bottom = CinemaTabMarkerSpace), contentAlignment = Alignment.Center) {
                Box(
                    Modifier.matchParentSize()
                        .cinemaTabCapsule(focused, selected, selectedGlassAlpha),
                )
                CinemaTabContent(selected, focused, textStyle, content)
            }
            CinemaTabSelectionMarker(selected, Modifier.align(Alignment.BottomCenter), markerWidth)
        }
    }
}

@Composable
internal fun cinemaTabFocusScale(focused: Boolean): State<Float> =
    animateFloatAsState(if (focused) 1.06f else 1f, CinemaTabSpring, label = "Tab focus scale")

@Composable
internal fun Modifier.cinemaTabCapsule(
    focused: Boolean,
    selected: Boolean,
    selectedGlassAlpha: Float = CinemaTabSelectedGlassAlpha,
): Modifier {
    val rim = animateFloatAsState(if (focused) 1f else 0f, tween(120), label = "Tab focus rim")
    val solid = animateFloatAsState(if (focused && selected) 1f else 0f, tween(120), label = "Tab ivory")
    val glass = animateColorAsState(
        when {
            focused -> CinemaFocusGlass.copy(alpha = .16f)
            selected -> CinemaTextPrimary.copy(alpha = selectedGlassAlpha)
            else -> Color.Transparent
        },
        tween(120),
        label = "Tab glass",
    )
    return drawWithCache {
        val ivory = Brush.verticalGradient(listOf(CinemaFocusTop, CinemaFocusBottom))
        val radius = size.minDimension / 2f
        val rimWidth = CinemaControlFocusStroke.toPx()
        val rimInset = rimWidth / 2f
        val rimSize = Size(size.width - rimWidth, size.height - rimWidth)
        val rimRadius = CornerRadius((radius - rimInset).coerceAtLeast(0f))
        onDrawBehind {
            drawRoundRect(glass.value, cornerRadius = CornerRadius(radius))
            if (solid.value > 0f) drawRoundRect(ivory, cornerRadius = CornerRadius(radius), alpha = solid.value)
            if (rim.value > 0f && rimSize.width > 0f && rimSize.height > 0f) {
                drawRoundRect(
                    CinemaFocusRim.copy(alpha = rim.value),
                    topLeft = Offset(rimInset, rimInset), size = rimSize,
                    cornerRadius = rimRadius, style = Stroke(rimWidth),
                )
            }
        }
    }
}

@Composable
internal fun CinemaTabSelectionMarker(selected: Boolean, modifier: Modifier = Modifier, width: Dp = 22.dp) {
    if (selected) {
        Box(modifier.width(width).height(3.dp).drawWithCache {
            val radius = CornerRadius(size.height / 2)
            onDrawBehind {
                drawRoundRect(CinemaCopperGlow.copy(alpha = .16f), cornerRadius = radius, style = Stroke(4.dp.toPx()))
                drawRoundRect(TabMarkerBrush, cornerRadius = radius)
            }
        })
    }
}

@Composable
internal fun CinemaTabContent(
    selected: Boolean,
    focused: Boolean,
    textStyle: TextStyle = MaterialTheme.typography.labelLarge,
    content: @Composable () -> Unit,
) {
    val color by animateColorAsState(
        if (focused && selected) CinemaFocusInk else if (focused || selected) Color.White else TabIdleInk,
        tween(150),
        label = "Tab label color",
    )
    val weight = if (focused) FontWeight.Bold else if (selected) FontWeight.SemiBold else FontWeight.Medium
    CompositionLocalProvider(LocalContentColor provides color) {
        ProvideTextStyle(textStyle.copy(fontWeight = weight), content)
    }
}


@Composable
internal fun <T : Any> rememberCinemaTabSelection(
    selected: T?,
    onSelect: (T) -> Unit,
    onEnterContent: (() -> Unit)? = null,
): CinemaTabSelection<T> {
    val scope = rememberCoroutineScope()
    val currentSelected by rememberUpdatedState(selected)
    val currentSelect by rememberUpdatedState(onSelect)
    val currentEnter by rememberUpdatedState(onEnterContent)
    val selection = remember(scope) { CinemaTabSelection(scope, { currentSelected }, { currentSelect(it) }) }
    val entry = selection.pendingEntry
    LaunchedEffect(entry, selected) {
        if (entry != null && entry == selected) {
            // The newly selected pane must be mounted before handing it focus.
            withFrameNanos { }
            if (selection.takeEntry(entry)) currentEnter?.invoke()
        }
    }
    return selection
}

internal class CinemaTabSelection<T : Any>(
    private val scope: CoroutineScope,
    private val selected: () -> T?,
    private val onSelect: (T) -> Unit,
) {
    private var focused: T? = null
    private var job: Job? = null
    var pendingEntry by mutableStateOf<T?>(null)
        private set

    fun onFocus(tab: T, hasFocus: Boolean, autoSelect: Boolean = true) {
        if (!hasFocus && focused != tab) return
        cancel()
        focused = tab.takeIf { hasFocus }
        if (hasFocus && autoSelect && selected() != tab) {
            job = scope.launch {
                delay(CinemaTabSelectionDelayMillis)
                if (focused == tab && selected() != tab) onSelect(tab)
            }
        }
    }

    fun commit(tab: T, enterContent: Boolean = false) {
        cancel()
        if (enterContent) pendingEntry = tab
        if (selected() != tab) onSelect(tab)
    }

    fun takeEntry(tab: T): Boolean {
        if (pendingEntry != tab || selected() != tab) return false
        pendingEntry = null
        return true
    }

    private fun cancel() {
        job?.cancel()
        job = null
        pendingEntry = null
    }
}

internal fun <T : Any> Modifier.cinemaTabKeys(
    selection: CinemaTabSelection<T>,
    tab: T,
    enterKey: Key? = null,
    confirmEnters: Boolean = false,
): Modifier = onPreviewKeyEvent { event ->
    val confirm = event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter
    val enter = event.key == enterKey || (confirm && confirmEnters)
    if (!confirm && !enter) return@onPreviewKeyEvent false
    if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) {
        selection.commit(tab, enter)
    }
    true
}
