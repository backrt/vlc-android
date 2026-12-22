package org.videolan.television.ui.compose.composable.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import org.videolan.television.ui.compose.theme.CinemaTextPrimary
import org.videolan.television.ui.compose.theme.CinemaCopperEnd
import org.videolan.television.ui.compose.theme.CinemaControlFocusStroke
import org.videolan.television.ui.compose.theme.CinemaCopperStart
import org.videolan.television.ui.compose.theme.CinemaFocusGlass
import org.videolan.television.ui.compose.theme.CinemaFocusInk
import org.videolan.television.ui.compose.theme.CinemaFocusRim
import org.videolan.vlc.gui.view.TvEdgeKeys
import kotlinx.coroutines.CoroutineScope
import org.videolan.television.ui.compose.composable.lists.tryCinemaFocus
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal const val CinemaTabSelectedGlassAlpha = 0.06f
internal const val CinemaTabSelectionDelayMillis = 90L
internal val CinemaTabHeight = 40.dp
internal val CinemaTabSpring = spring<Float>(dampingRatio = 0.84f, stiffness = 420f)

private val TabIdleInk = CinemaTextPrimary.copy(alpha = 0.60f)
private val TabMarkerBrush = Brush.horizontalGradient(listOf(CinemaCopperStart, CinemaCopperEnd))

internal fun Modifier.preferTabOnEnter(selected: FocusRequester?) = focusProperties {
    onEnter = {
        selected?.tryCinemaFocus()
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
    height: Dp = CinemaTabHeight,
    radius: Dp = height / 2,
    textStyle: TextStyle = MaterialTheme.typography.labelLarge,
    onFocus: (Boolean) -> Unit = {},
    content: @Composable () -> Unit,
) {
    val press = remember { CinemaPress() }
    val focused = press.focused
    val pressed = press.isPressed()
    val scale = cinemaControlScale(focused = false, pressed = pressed)
    Box(
        press.input(modifier.height(height), onFocus = onFocus).zIndex(if (focused) 1f else 0f)
            .selectable(selected, interactionSource = press.interactions, indication = null, role = Role.Tab, onClick = press.activation(onClick)),
        propagateMinConstraints = true,
    ) {
        Box(
            Modifier
                .graphicsLayer {
                    scaleX = scale.value
                    scaleY = scale.value
                }
                .cinemaTabCapsule(focused, selected, selectedGlassAlpha, pressed, radius),
        ) {
            CinemaTabContent(selected, focused, textStyle, markerWidth, content)
        }
    }
}

internal fun Modifier.cinemaTabCapsule(
    focused: Boolean,
    selected: Boolean,
    selectedGlassAlpha: Float = CinemaTabSelectedGlassAlpha,
    pressed: Boolean = false,
    radius: Dp = CinemaTabHeight / 2,
): Modifier = cinemaControlFace(
    radius = radius,
    fill = when {
        focused -> CinemaFocusGlass.copy(alpha = .16f)
        selected -> CinemaTextPrimary.copy(alpha = selectedGlassAlpha)
        else -> Color.Transparent
    },
    rim = if (focused) CinemaFocusRim else Color.Transparent,
    stroke = CinemaControlFocusStroke,
    solid = focused && selected,
    pressed = pressed,
)

@Composable
private fun BoxScope.CinemaTabSelectionMarker(width: Dp) {
    Box(Modifier.matchParentSize(), contentAlignment = Alignment.BottomCenter) {
        Box(
            Modifier.padding(bottom = 4.dp).width(width).height(2.5.dp)
                .drawWithCache {
                    val radius = CornerRadius(size.height / 2)
                    onDrawBehind { drawRoundRect(TabMarkerBrush, cornerRadius = radius) }
                },
        )
    }
}

@Composable
internal fun BoxScope.CinemaTabContent(
    selected: Boolean,
    focused: Boolean,
    textStyle: TextStyle = MaterialTheme.typography.labelLarge,
    markerWidth: Dp = 22.dp,
    content: @Composable () -> Unit,
) {
    val showMarker = selected && !focused
    val color by animateColorAsState(
        if (focused && selected) CinemaFocusInk else if (focused || selected) Color.White else TabIdleInk,
        tween(150),
        label = "Tab label color",
    )
    Box(Modifier.align(Alignment.Center).offset(y = if (showMarker) (-2).dp else 0.dp)) {
        CompositionLocalProvider(LocalContentColor provides color) {
            ProvideTextStyle(textStyle.copy(fontWeight = FontWeight.SemiBold), content)
        }
    }
    if (showMarker) CinemaTabSelectionMarker(markerWidth)
}


@Composable
internal fun <T : Any> rememberCinemaTabSelection(
    selected: T?,
    onSelect: (T) -> Unit,
    onEnterContent: (() -> Boolean)? = null,
): CinemaTabSelection<T> {
    val scope = rememberCoroutineScope()
    val currentSelected by rememberUpdatedState(selected)
    val currentSelect by rememberUpdatedState(onSelect)
    val currentEnter by rememberUpdatedState(onEnterContent)
    val selection = remember(scope) { CinemaTabSelection(scope, { currentSelected }, { currentSelect(it) }) }
    val entry = selection.pendingEntry
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(entry, selected, windowFocused) {
        if (!windowFocused) {
            selection.cancelRequests()
        } else if (entry != null && entry == selected) {
            // Give a newly selected AndroidView a chance to mount and lay out.
            repeat(2) {
                withFrameNanos { }
                if (selection.pendingEntry != entry) return@LaunchedEffect
                if (currentEnter?.invoke() == true) {
                    selection.takeEntry(entry)
                    return@LaunchedEffect
                }
            }
            selection.takeEntry(entry)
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
        cancelRequests()
        focused = tab.takeIf { hasFocus }
        if (hasFocus && autoSelect && selected() != tab) {
            job = scope.launch {
                delay(CinemaTabSelectionDelayMillis)
                if (focused == tab && selected() != tab) onSelect(tab)
            }
        }
    }

    fun commit(tab: T, enterContent: Boolean = false) {
        cancelRequests()
        if (enterContent) pendingEntry = tab
        if (selected() != tab) onSelect(tab)
    }

    fun enter(tab: T, focusContent: () -> Boolean): Boolean {
        if (selected() == tab) {
            cancelRequests()
            return focusContent()
        }
        if (pendingEntry != tab) commit(tab, enterContent = true)
        return true
    }

    fun takeEntry(tab: T): Boolean {
        if (pendingEntry != tab || selected() != tab) return false
        pendingEntry = null
        return true
    }

    fun cancelRequests() {
        job?.cancel()
        job = null
        pendingEntry = null
    }
}

internal fun <T : Any> Modifier.cinemaTabKeys(
    selection: CinemaTabSelection<T>,
    tab: T,
    enterKey: Key? = null,
    enterContent: (() -> Boolean)? = null,
): Modifier {
    if (enterKey == null || enterContent == null) return this
    return composed {
        val keys = remember { TvEdgeKeys() }
        Modifier.onPreviewKeyEvent { event ->
            event.key == enterKey && keys.intercept(event.nativeKeyEvent) { selection.enter(tab, enterContent) }
        }
    }
}
