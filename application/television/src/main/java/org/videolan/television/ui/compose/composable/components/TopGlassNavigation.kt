package org.videolan.television.ui.compose.composable.components

import org.videolan.television.ui.compose.theme.CinemaFocusInk
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import java.text.SimpleDateFormat
import java.util.Locale
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import org.videolan.television.R
import org.videolan.television.ui.compose.TvRoute
import org.videolan.television.ui.compose.theme.CinemaFocus
import org.videolan.television.ui.compose.theme.CinemaTextPrimary
import org.videolan.television.ui.compose.theme.VlcTVTheme
import java.util.Date

@Composable
internal fun TopGlassNavigation(
    selected: TvRoute,
    navFocus: FocusRequester,
    contentFocus: FocusRequester,
    horizontalInset: Dp,
    modifier: Modifier = Modifier,
    onTabFocusChanged: (route: TvRoute?, selectOnFocus: Boolean) -> Unit,
    onTabCommit: (TvRoute) -> Unit,
    onTabEnter: (route: TvRoute, focusHero: Boolean) -> Unit,
    onSearch: () -> Unit,
    onSettings: () -> Unit,
) {
    val tabs = TvRoute.topLevel
    val active = selected.takeIf { it in tabs } ?: TvRoute.Home
    val tabFocus = remember { tabs.associateWith { FocusRequester() } }
    val tabBounds = remember { mutableStateMapOf<TvRoute, TabBounds>() }
    var focusedRoute by remember { mutableStateOf<TvRoute?>(null) }
    val indicatorRoute = focusedRoute ?: active
    val height = VlcTVTheme.dimens.cinemaNavigationHeight
    val tabHeight = height - 4.dp
    BoxWithConstraints(modifier.fillMaxWidth().height(height).padding(horizontal = horizontalInset)) {
        val compact = maxWidth < 700.dp
        val pillWidth = if (compact) (maxWidth - 280.dp).coerceAtLeast(230.dp) else maxWidth
        Row(Modifier.align(Alignment.CenterStart), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Image(painterResource(R.drawable.icon), null, Modifier.size(26.dp))
            Text(stringResource(R.string.app_name), color = CinemaFocus.copy(alpha = 0.82f),
                fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge)
        }
        Box(Modifier.align(Alignment.Center).widthIn(max = pillWidth)) {
            GlassSurface(height / 2, Modifier.matchParentSize(), subtle = true) {}
            Box(Modifier.padding(horizontal = 5.dp, vertical = 2.dp)) {
                tabBounds[active]?.let { bounds ->
                    val width = with(LocalDensity.current) { bounds.width.toDp() }
                    Box(
                        Modifier.align(AbsoluteAlignment.TopLeft).width(width).height(tabHeight)
                            .graphicsLayer { translationX = bounds.left }
                            .padding(bottom = CinemaTabMarkerSpace)
                            .cinemaTabCapsule(focused = false, selected = true),
                    )
                }
                (tabBounds[indicatorRoute] ?: tabBounds[active])?.let { bounds ->
                    TopGlassSlider(bounds, tabHeight, focusedRoute != null, focusedRoute == active, Modifier.align(AbsoluteAlignment.TopLeft))
                }
                Row(
                    modifier = Modifier
                        .onFocusChanged {
                            if (!it.hasFocus && focusedRoute != null) {
                                focusedRoute = null
                                onTabFocusChanged(null, false)
                            }
                        }
                        .preferTabOnEnter(tabFocus.getValue(active))
                        .selectableGroup()
                        .focusGroup(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    tabs.forEach { route ->
                        val width = if (compact) Modifier.weight(1f) else Modifier.widthIn(min = 61.dp)
                        TopGlassTab(
                            route = route,
                            selected = route == active,
                            focused = route == focusedRoute,
                            contentFocus = contentFocus,
                            height = tabHeight,
                            compact = compact,
                            modifier = width.onPlaced { coordinates ->
                                tabBounds[route] = TabBounds(coordinates.positionInParent().x, coordinates.size.width)
                            }.tabItemFocus(tabFocus.getValue(route), navFocus.takeIf { route == active }),
                            onFocused = {
                                if (focusedRoute != route) {
                                    // Only movement within the rail can start a route change.
                                    val selectOnFocus = focusedRoute != null
                                    focusedRoute = route
                                    onTabFocusChanged(route, selectOnFocus)
                                }
                            },
                            onConfirmDown = { onTabCommit(route) },
                            onDown = { onTabEnter(route, false) },
                            onClick = { onTabEnter(route, route == TvRoute.Home) },
                        )
                    }
                }
            }
        }
        Row(
            modifier = Modifier.align(Alignment.CenterEnd).focusGroup(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 8.dp),
        ) {
            val actionSize = if (compact) 30.dp else 33.dp
            GlassIconButton(Icons.Default.Search, R.string.search, contentFocus, size = actionSize, subtle = true, onClick = onSearch)
            GlassIconButton(Icons.Default.Settings, R.string.preferences, contentFocus, size = actionSize, subtle = true, onClick = onSettings)
            TvClock()
        }
    }
}

private data class TabBounds(val left: Float, val width: Int)

@Composable
private fun TopGlassSlider(bounds: TabBounds, height: Dp, focused: Boolean, selected: Boolean, modifier: Modifier) {
    val left = animateFloatAsState(bounds.left, CinemaTabSpring, label = "Tab slider position")
    val width = animateFloatAsState(bounds.width.toFloat(), CinemaTabSpring, label = "Tab slider width")
    val scale = cinemaTabFocusScale(focused)
    val layoutWidth = with(LocalDensity.current) { bounds.width.toDp() }
    Box(
        modifier.width(layoutWidth).height(height)
            .graphicsLayer {
                transformOrigin = TransformOrigin(0f, 0.5f)
                translationX = left.value - width.value * (scale.value - 1f) / 2f
                scaleX = width.value / size.width.coerceAtLeast(1f) * scale.value
                scaleY = scale.value
            }
            .padding(bottom = CinemaTabMarkerSpace)
            .cinemaTabCapsule(focused, selected, selectedGlassAlpha = 0f),
    )
}

@Composable
private fun TopGlassTab(
    route: TvRoute,
    selected: Boolean,
    focused: Boolean,
    contentFocus: FocusRequester,
    height: Dp,
    compact: Boolean,
    modifier: Modifier,
    onFocused: () -> Unit,
    onConfirmDown: () -> Unit,
    onDown: () -> Unit,
    onClick: () -> Unit,
) {
    val scale = cinemaTabFocusScale(focused)
    Box(
        modifier.height(height)
            .focusProperties { down = contentFocus }
            .onFocusChanged { if (it.isFocused) onFocused() }
            .onPreviewKeyEvent { event ->
                when (event.key) {
                    Key.DirectionDown -> {
                        if (event.type == KeyEventType.KeyDown) onDown()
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
            .selectable(selected, interactionSource = null, indication = null, role = Role.Tab, onClick = onClick),
        propagateMinConstraints = true,
    ) {
        Box(
            Modifier.graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            },
        ) {
            Box(Modifier.align(Alignment.Center).padding(bottom = CinemaTabMarkerSpace)) {
                CinemaTabContent(selected, focused) {
                    Text(
                        text = stringResource(route.titleRes),
                        modifier = Modifier.padding(horizontal = if (compact) 4.dp else 12.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            CinemaTabSelectionMarker(selected, Modifier.align(Alignment.BottomCenter))
        }
    }
}

private val NavButtonShape = RoundedCornerShape(50)

@Composable
internal fun GlassIconButton(
    icon: ImageVector,
    @StringRes label: Int,
    down: FocusRequester? = null,
    modifier: Modifier = Modifier,
    size: Dp = 38.dp,
    subtle: Boolean = false,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    GlassSurface(
        radius = 22.dp,
        modifier = modifier.size(size)
            .focusProperties { if (down != null) this.down = down }
            .onFocusChanged { focused = it.isFocused }
            .clip(NavButtonShape)
            .clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onClick),
        highlighted = focused,
        bright = focused,
        subtle = subtle,
    ) {
        Icon(icon, stringResource(label), Modifier.size(17.dp),
            tint = if (focused) CinemaFocusInk else if (subtle) CinemaTextPrimary else CinemaFocus)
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
