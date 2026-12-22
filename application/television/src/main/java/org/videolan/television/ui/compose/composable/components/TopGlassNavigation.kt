package org.videolan.television.ui.compose.composable.components

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import java.text.SimpleDateFormat
import java.util.Locale
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import org.videolan.television.R
import org.videolan.television.ui.compose.TvRoute
import org.videolan.television.ui.compose.theme.CinemaBlack
import org.videolan.television.ui.compose.theme.CinemaCopper
import org.videolan.television.ui.compose.theme.CinemaFocus
import org.videolan.television.ui.compose.theme.CinemaTextPrimary
import org.videolan.television.ui.compose.theme.VlcTVTheme
import java.util.Date

@Composable
internal fun TopGlassNavigation(
    selected: TvRoute,
    navFocus: FocusRequester,
    selectedTabFocus: FocusRequester,
    contentFocus: FocusRequester,
    horizontalInset: Dp,
    modifier: Modifier = Modifier,
    onTabFocusChanged: (route: TvRoute?, selectOnFocus: Boolean) -> Unit,
    onTabCommit: (TvRoute) -> Unit,
    onTabEnter: (route: TvRoute, focusHero: Boolean) -> Unit,
    onSearch: () -> Unit,
    onSettings: () -> Unit,
    updateAvailable: Boolean = false,
) {
    val tabs = TvRoute.topLevel
    val active = selected.takeIf { it in tabs } ?: TvRoute.Home
    val tabFocus = remember { tabs.associateWith { FocusRequester() } }
    val tabBounds = remember { mutableStateMapOf<TvRoute, TabBounds>() }
    var focusedRoute by remember { mutableStateOf<TvRoute?>(null) }
    var pressedRoute by remember { mutableStateOf<TvRoute?>(null) }
    val height = VlcTVTheme.dimens.cinemaNavigationHeight
    BoxWithConstraints(modifier.fillMaxWidth().height(height).padding(horizontal = horizontalInset)) {
        val sideWidth = (maxWidth * .18f).coerceAtMost(152.dp)
        val pillWidth = (maxWidth - sideWidth * 2 - 16.dp).coerceAtLeast(0.dp)
        val compact = pillWidth < 545.dp
        Row(Modifier.align(Alignment.CenterStart).widthIn(max = sideWidth), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CineVaultMark(Modifier.size(28.dp))
            Text(stringResource(R.string.app_name), color = CinemaFocus.copy(alpha = 0.82f),
                fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.align(Alignment.Center).widthIn(max = pillWidth)) {
            GlassSurface(height / 2, Modifier.matchParentSize(), subtle = true) {}
            Box(Modifier.padding(horizontal = 5.dp, vertical = 2.dp)) {
                (focusedRoute?.let { tabBounds[it] } ?: tabBounds[active])?.let { bounds ->
                    TopGlassSlider(
                        bounds,
                        focused = focusedRoute != null && focusedRoute != active,
                        pressed = focusedRoute != null && pressedRoute == focusedRoute,
                        modifier = Modifier.align(AbsoluteAlignment.TopLeft),
                    )
                }
                Row(
                    modifier = Modifier
                        .onFocusChanged {
                            if (!it.hasFocus && focusedRoute != null) {
                                focusedRoute = null
                                onTabFocusChanged(null, false)
                            }
                        }
                        .focusRequester(navFocus)
                        .preferTabOnEnter(tabFocus.getValue(active))
                        .selectableGroup()
                        .focusGroup(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    tabs.forEachIndexed { index, route ->
                        val width = if (compact) Modifier.weight(1f) else Modifier.widthIn(min = 61.dp)
                        TopGlassTab(
                            route = route,
                            selected = route == active,
                            contentFocus = contentFocus,
                            compact = compact,
                            modifier = width.cinemaRowEdge(index, tabs.size + 1, blockUp = true).onPlaced { coordinates ->
                                tabBounds[route] = TabBounds(coordinates.positionInParent().x, coordinates.size.width)
                            }.focusRequester(tabFocus.getValue(route)).then(
                                if (route == active) Modifier.focusRequester(selectedTabFocus) else Modifier,
                            ),
                            onPressed = { pressed ->
                                if (pressed) pressedRoute = route
                                else if (pressedRoute == route) pressedRoute = null
                            },
                            onFocused = {
                                if (focusedRoute != route) {
                                    // Only movement within the rail can start a route change.
                                    val selectOnFocus = focusedRoute != null
                                    focusedRoute = route
                                    onTabFocusChanged(route, selectOnFocus)
                                }
                            },
                            onConfirmDown = { onTabCommit(route) },
                            onDown = { onTabEnter(route, route == TvRoute.Home) },
                            onClick = { onTabEnter(route, route == TvRoute.Home) },
                        )
                    }
                }
            }
        }
        Row(
            modifier = Modifier.align(Alignment.CenterEnd).widthIn(max = sideWidth).focusGroup(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 8.dp),
        ) {
            val actionSize = if (compact) 30.dp else 33.dp
            GlassIconButton(Icons.Default.Search, R.string.search, contentFocus,
                modifier = Modifier.cinemaEdgeBoundary(blockUp = true), size = actionSize, onClick = onSearch)
            GlassIconButton(Icons.Default.Settings, R.string.preferences, contentFocus,
                modifier = Modifier.cinemaRowEdge(tabs.size + 1, tabs.size + 1, blockUp = true),
                size = actionSize, badge = updateAvailable, onClick = onSettings)
            if (sideWidth >= 124.dp) TvClock()
        }
    }
}

private data class TabBounds(val left: Float, val width: Int)

@Composable
private fun TopGlassSlider(bounds: TabBounds, focused: Boolean, pressed: Boolean, modifier: Modifier) {
    val left = animateFloatAsState(bounds.left, CinemaTabSpring, label = "Tab slider position")
    val width = animateFloatAsState(bounds.width.toFloat(), CinemaTabSpring, label = "Tab slider width")
    val scale = cinemaControlScale(focused = false, pressed = focused && pressed)
    val layoutWidth = with(LocalDensity.current) { bounds.width.toDp() }
    Box(
        modifier.width(layoutWidth).height(CinemaTabHeight)
            .graphicsLayer {
                transformOrigin = TransformOrigin(0f, 0.5f)
                translationX = left.value - width.value * (scale.value - 1f) / 2f
                scaleX = width.value / size.width.coerceAtLeast(1f) * scale.value
                scaleY = scale.value
            }
            .cinemaTabCapsule(focused, selected = false, pressed = focused && pressed),
    )
}

@Composable
private fun TopGlassTab(
    route: TvRoute,
    selected: Boolean,
    contentFocus: FocusRequester,
    compact: Boolean,
    modifier: Modifier,
    onPressed: (Boolean) -> Unit,
    onFocused: () -> Unit,
    onConfirmDown: () -> Unit,
    onDown: () -> Unit,
    onClick: () -> Unit,
) {
    val press = remember { CinemaPress() }
    val focused = press.focused
    val pressed = press.isPressed()
    androidx.compose.runtime.SideEffect { onPressed(pressed) }
    val scale = cinemaControlScale(focused = false, pressed = pressed)
    Box(
        press.input(modifier.height(CinemaTabHeight))
            .focusProperties { down = contentFocus }
            .onFocusChanged { if (it.isFocused) onFocused() }
            .onPreviewKeyEvent { event ->
                when (event.key) {
                    Key.DirectionDown -> {
                        if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) onDown()
                        true
                    }
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                        // Commit on press. Selectable handles release before we move focus into the page.
                        if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) onConfirmDown()
                        false
                    }
                    else -> false
                }
            }
            .selectable(selected, interactionSource = press.interactions, indication = null, role = Role.Tab, onClick = press.activation(onClick)),
        propagateMinConstraints = true,
    ) {
        Box(
            Modifier
                .graphicsLayer {
                    scaleX = scale.value
                    scaleY = scale.value
                }
                .then(if (selected) Modifier.cinemaTabCapsule(focused, selected = true, pressed = pressed) else Modifier),
        ) {
            CinemaTabContent(selected, focused) {
                Text(
                    text = stringResource(route.titleRes),
                    modifier = Modifier.padding(horizontal = if (compact) 6.dp else 12.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun GlassIconButton(
    icon: ImageVector,
    @StringRes label: Int,
    down: FocusRequester? = null,
    modifier: Modifier = Modifier,
    size: Dp = 38.dp,
    selected: Boolean? = null,
    badge: Boolean = false,
    onClick: () -> Unit,
) {
    val badged = if (badge) {
        val available = stringResource(R.string.tv_update_found)
        modifier.semantics { stateDescription = available }
    } else modifier
    CinemaButton(
        onClick,
        badged.size(size).focusProperties { if (down != null) this.down = down },
        coreIcon = true,
        selected = selected,
    ) {
        Icon(icon, stringResource(label), Modifier.size(17.dp))
        if (badge) Box(Modifier.align(Alignment.TopEnd).padding(top = 3.dp, end = 3.dp).size(6.dp)
            .background(CinemaCopper, CircleShape).border(1.dp, CinemaBlack, CircleShape))
    }
}

@Composable
internal fun TvClock() {
    if (LocalInspectionMode.current) {
        Text("20:45", color = CinemaTextPrimary, style = MaterialTheme.typography.bodyMedium)
        return
    }
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    fun currentTime(): String = SimpleDateFormat("HH:mm", Locale.ROOT).format(Date())
    var text by remember(context, configuration) { mutableStateOf(currentTime()) }
    DisposableEffect(context, configuration) {
        val updates = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                text = currentTime()
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        ContextCompat.registerReceiver(context, updates, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { context.unregisterReceiver(updates) }
    }
    Text(
        text, modifier = Modifier.widthIn(max = 70.dp), color = CinemaTextPrimary, style = MaterialTheme.typography.bodyMedium,
        maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
}
