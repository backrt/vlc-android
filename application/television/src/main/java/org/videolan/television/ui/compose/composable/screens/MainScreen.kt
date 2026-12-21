/*
 * ************************************************************************
 *  MainScreen.kt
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

package org.videolan.television.ui.compose.composable.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.State
import androidx.compose.runtime.key
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.rememberNavBackStack
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import org.videolan.television.R
import org.videolan.television.showcase.LocalTvShowcaseCatalog
import org.videolan.television.showcase.ShowcaseMedia
import org.videolan.television.showcase.rememberTvShowcaseCatalog
import org.videolan.television.ui.compose.AudioDestination
import org.videolan.television.ui.compose.MainDestination
import org.videolan.television.ui.compose.TvRoute
import org.videolan.television.ui.compose.VideoDestination
import org.videolan.television.ui.compose.composable.components.AudioPlayer
import org.videolan.television.ui.compose.composable.components.CinemaFilterTabs
import org.videolan.television.ui.compose.composable.components.CinemaTabSelectionDelayMillis
import org.videolan.television.ui.compose.composable.components.LocalCinemaBrowseAction
import org.videolan.television.ui.compose.composable.components.cinemaAtmosphere
import org.videolan.television.ui.compose.composable.components.DisplaySettings
import org.videolan.television.ui.compose.composable.components.HomeHeroBackdrop
import org.videolan.television.ui.compose.composable.components.MlProgress
import org.videolan.television.ui.compose.composable.components.SplashScreen
import org.videolan.television.ui.compose.composable.components.TopGlassNavigation
import org.videolan.television.ui.compose.composable.components.WhatsNewDialog
import org.videolan.television.ui.compose.composable.lists.AudioListScreen
import org.videolan.television.ui.compose.composable.lists.BrowseList
import org.videolan.television.ui.compose.composable.lists.LocalCinemaShelfFocusEnabled
import org.videolan.television.ui.compose.composable.lists.LocalCinemaShelfFocusFallback
import org.videolan.television.ui.compose.composable.lists.MoreScreen
import org.videolan.television.ui.compose.composable.lists.PlaylistsList
import org.videolan.television.ui.compose.composable.lists.VideoListScreen
import org.videolan.television.ui.compose.composable.lists.focusedCinemaGrid
import org.videolan.television.ui.compose.route
import org.videolan.television.ui.compose.theme.CinemaBlack
import org.videolan.television.ui.compose.theme.VlcTVTheme
import org.videolan.television.ui.compose.utils.LocalMainContentFocusRequester
import org.videolan.television.ui.compose.utils.rememberVlcSnackbarHostState
import org.videolan.television.util.KEY_AUDIO_TAB
import org.videolan.television.util.KEY_VIDEO_TAB
import org.videolan.television.util.TvSettings
import org.videolan.television.viewmodel.HomeViewModel
import org.videolan.television.viewmodel.MainActivityViewModel
import org.videolan.tools.Settings
import org.videolan.vlc.media.PlaylistManager
import org.videolan.vlc.util.FileUtils

@Composable
fun MainScreen(
    onSearch: () -> Unit,
    onSettings: () -> Unit,
    viewModel: MainActivityViewModel? = if (LocalInspectionMode.current) null else hiltViewModel(),
) {
    val snackbarContent by viewModel?.snackBarFlow?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(null) }
    val newStorageDetected by viewModel?.newStorageDetected?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(null) }
    val whatsNew by viewModel?.whatsNew?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(null) }

    whatsNew?.let { announcement ->
        if (newStorageDetected == null) WhatsNewDialog(announcement = announcement, onDismiss = { viewModel?.dismissWhatsNew(it) })
    }

    if (newStorageDetected != null) {
        // Reflection and a system service call: done once per storage, not on every recomposition
        val deviceName = remember(newStorageDetected) {
            val uuid = FileUtils.getFileNameFromPath(newStorageDetected)
            FileUtils.getStorageTag(uuid) ?: uuid
        }
        val message = String.format(stringResource(org.videolan.vlc.R.string.ml_external_storage_msg), deviceName)

        AlertDialog(
                onDismissRequest = { viewModel?.declineStorage() },
                title = { Text(stringResource(org.videolan.vlc.R.string.ml_external_storage_title)) },
                text = { Text(message) },
                confirmButton = {
                    TextButton(onClick = { viewModel?.acceptStorage(newStorageDetected!!) }) {
                        Text(stringResource(R.string.yes))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { viewModel?.declineStorage() }) {
                        Text(stringResource(R.string.no))
                    }
                }
        )
    }

    SplashScreen {
        val snackbarHostState = rememberVlcSnackbarHostState(snackbarContent) { viewModel?.showSnackbar(null) }
        Scaffold(snackbarHost = { SnackbarHost(hostState = snackbarHostState) }) { contentPadding ->
            Box(Modifier.fillMaxSize().padding(contentPadding)) {
                CompositionLocalProvider(LocalTvShowcaseCatalog provides rememberTvShowcaseCatalog()) {
                    MainContent(Modifier.fillMaxSize(), viewModel, onSearch, onSettings)
                }
                if (viewModel != null) {
                    MlProgress(Modifier.align(Alignment.BottomEnd).padding(16.dp), viewModel)
                    DisplaySettings(viewModel = viewModel)
                }
            }
        }
    }
}

@Composable
private fun MainContent(
    modifier: Modifier,
    viewModel: MainActivityViewModel?,
    onSearch: () -> Unit,
    onSettings: () -> Unit,
) {
    val context = LocalContext.current
    val ownerView = LocalView.current
    val preview = LocalInspectionMode.current
    val settings = remember(context, preview) { if (preview) null else Settings.getInstance(context) }
    val initial = remember(settings) {
        TvSettings.destination(settings, settings?.let(TvSettings::initialRoute) ?: TvRoute.Home)
    }
    val stack = rememberNavBackStack(initial)
    fun currentDestination() = stack.lastOrNull() as? MainDestination ?: initial
    val destination = currentDestination()
    val savedTabs = rememberSaveableStateHolder()
    val pageFocus = remember { TvRoute.entries.associateWith { FocusRequester() } }
    val subTabFocus = remember { listOf(TvRoute.Video, TvRoute.Audio, TvRoute.Browse).associateWith { FocusRequester() } }
    val contentFocus = pageFocus.getValue(destination.route)
    val navFocus = remember { FocusRequester() }
    val heroFocus = remember { FocusRequester() }
    val homeScroll = rememberScrollState()
    val contentHasFocus = remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var tabHasFocus by remember { mutableStateOf(false) }
    var tabSelection by remember { mutableStateOf<Job?>(null) }
    var focusRequest by remember { mutableStateOf<TabContentFocus?>(null) }
    var shelfFocusEnabled by remember { mutableStateOf(false) }

    fun cancelTabSelection() {
        tabSelection?.cancel()
        tabSelection = null
    }

    fun leaveFocusedShelf() {
        val grid = ownerView.focusedCinemaGrid() ?: return
        // The top navigation is a stable Compose target while the destination is still mounted.
        navFocus.requestFocus()
        grid.disarmFocus(restoreFocus = false)
    }

    fun selectTab(route: TvRoute) {
        if (route == currentDestination().route) return
        leaveFocusedShelf()
        stack.clear()
        stack.add(TvSettings.destination(settings, route))
        settings?.let { TvSettings.saveRoute(it, route) }
    }

    fun commitTab(route: TvRoute) {
        cancelTabSelection()
        selectTab(route)
    }

    fun open(route: TvRoute) {
        cancelTabSelection()
        if (route == currentDestination().route) return
        if (route in TvRoute.topLevel) {
            val restoreContentFocus = contentHasFocus.value || ownerView.focusedCinemaGrid() != null
            selectTab(route)
            if (restoreContentFocus) focusRequest = TabContentFocus(route)
        } else {
            leaveFocusedShelf()
            stack.add(TvSettings.destination(settings, route))
            focusRequest = TabContentFocus(route)
        }
    }

    LaunchedEffect(viewModel) {
        viewModel?.navigationFlow?.collect { target ->
            if (stack.lastOrNull() != target) {
                cancelTabSelection()
                leaveFocusedShelf()
                stack.add(target)
                focusRequest = TabContentFocus(target.route)
            }
        }
    }
    LaunchedEffect(Unit) {
        if (preview) return@LaunchedEffect
        while (!shelfFocusEnabled) {
            withFrameNanos { }
            if (focusRequest != null) continue
            // Opening the grids before initial focus is assigned lets Android pick a native card.
            shelfFocusEnabled = when {
                tabHasFocus -> true
                currentDestination() == MainDestination.Home -> {
                    if (homeScroll.value != 0) homeScroll.scrollTo(0)
                    heroFocus.requestFocus() || navFocus.requestFocus()
                }
                contentHasFocus.value -> true
                else -> navFocus.requestFocus()
            }
        }
    }
    MainBackHandler(destination, contentHasFocus) {
        cancelTabSelection()
        when {
            stack.size > 1 -> {
                leaveFocusedShelf()
                stack.removeAt(stack.lastIndex)
                focusRequest = TabContentFocus(currentDestination().route)
            }
            destination != MainDestination.Home -> {
                selectTab(TvRoute.Home)
                focusRequest = TabContentFocus(TvRoute.Home)
            }
            else -> navFocus.requestFocus()
        }
    }

    val isPinned by if (preview) remember { mutableStateOf(false) } else TvSettings.audioPlayerPinned.observeAsState(false)
    val showAudioPlayer by PlaylistManager.showAudioPlayer.observeAsState(false)
    val dimens = VlcTVTheme.dimens
    val pinOffset by animateDpAsState(
        if (isPinned && showAudioPlayer) dimens.miniPlayerWidth else 0.dp, label = "Mini-player offset",
    )
    val home = destination == MainDestination.Home
    val homeBackdropAlpha = animateFloatAsState(if (home) 1f else 0f, tween(180), label = "Home backdrop")
    val fadingHomeBackdrop by remember { derivedStateOf { homeBackdropAlpha.value > 0f } }
    val showHomeBackdrop = home || fadingHomeBackdrop
    val homeModel: HomeViewModel? = if (showHomeBackdrop && !preview) hiltViewModel() else null
    val showcaseHero = remember { MutableStateFlow<ShowcaseMedia?>(null) }

    BoxWithConstraints(modifier.cinemaAtmosphere()) {
        val horizontal = maxWidth * dimens.cinemaOverscanFraction
        val vertical = maxHeight * dimens.cinemaOverscanFraction
        val navBottom = vertical + dimens.cinemaNavigationHeight + 8.dp
        val heroBottom = (maxHeight * dimens.cinemaHeroFraction).coerceAtLeast(navBottom + 170.dp)
        val heroWidth = ((maxWidth - pinOffset) * 0.52f).coerceAtLeast(160.dp)
        val artworkPixels = with(LocalDensity.current) { (maxWidth * 0.75f).roundToPx().coerceIn(480, 1440) }
        if (showHomeBackdrop) {
            Box(Modifier.matchParentSize().graphicsLayer { alpha = homeBackdropAlpha.value }.background(CinemaBlack)) {
                HomeHeroBackdrop(homeModel?.heroArtwork, showcaseHero, Modifier.fillMaxWidth().height(heroBottom + 32.dp))
            }
        }

        CompositionLocalProvider(
            LocalMainContentFocusRequester provides contentFocus,
            LocalCinemaBrowseAction provides { open(TvRoute.Browse) },
            LocalCinemaShelfFocusFallback provides navFocus,
        ) {
            AnimatedContent(
                targetState = destination,
                contentKey = { it.route },
                modifier = Modifier.fillMaxSize().padding(start = pinOffset).clipToBounds()
                    .onFocusChanged {
                        if (it.hasFocus != contentHasFocus.value) {
                            contentHasFocus.value = it.hasFocus
                            viewModel?.setShowTabs(!it.hasFocus)
                        }
                    }
                    .focusProperties {
                        onExit = { if (requestedFocusDirection == FocusDirection.Up) navFocus.requestFocus() }
                    }
                    .focusGroup(),
                transitionSpec = {
                    val initialIndex = TvRoute.topLevel.indexOf(initialState.route)
                    val targetIndex = TvRoute.topLevel.indexOf(targetState.route)
                    val motion = if (initialIndex < 0 || targetIndex < 0 || initialIndex == targetIndex) {
                        EnterTransition.None togetherWith ExitTransition.None
                    } else {
                        val direction = if (targetIndex > initialIndex) 1 else -1
                        val enter = slideInHorizontally(tween(220, easing = FastOutSlowInEasing)) { direction * (it / 16) } +
                            fadeIn(tween(200))
                        val exit = slideOutHorizontally(tween(160)) { -direction * (it / 20) } + fadeOut(tween(140))
                        enter togetherWith exit
                    }
                    motion.using(null)
                },
                label = "Main tab content",
            ) { page ->
                val route = page.route
                val active = route == destination.route
                val request = focusRequest?.takeIf { active && it.route == route }
                LaunchedEffect(request) {
                    if (request == null) return@LaunchedEffect
                    if (request.focusHero) homeScroll.scrollTo(0)
                    // This effect belongs to the incoming page, after its focus group is mounted.
                    withFrameNanos { }
                    if (focusRequest === request && currentDestination().route == route) {
                        focusRequest = null
                        val focused = (request.focusHero && heroFocus.requestFocus()) ||
                            (request.preferTabs && subTabFocus[route]?.requestFocus() == true) ||
                            pageFocus.getValue(route).requestFocus()
                        if (!focused && !tabHasFocus) navFocus.requestFocus()
                    }
                }
                CompositionLocalProvider(LocalCinemaShelfFocusEnabled provides (active && shelfFocusEnabled)) {
                    savedTabs.SaveableStateProvider("focus:${route.preferenceKey}") {
                        Box(
                            Modifier.fillMaxSize()
                                .focusRequester(pageFocus.getValue(route))
                                .onPreviewKeyEvent { route != currentDestination().route }
                                .focusProperties {
                                    if (!active) onEnter = { cancelFocusChange() }
                                }
                                .focusRestorer()
                                .focusGroup(),
                        ) {
                            if (page == MainDestination.Home) {
                                savedTabs.SaveableStateProvider(TvRoute.Home.preferenceKey) {
                                    HomeScreen(
                                        homeModel, homeScroll, navFocus, horizontal, navBottom, vertical,
                                        heroWidth, heroBottom - navBottom, artworkPixels, heroFocus, showcaseHero,
                                        onNavigate = ::open,
                                    )
                                }
                            } else if (!preview) {
                                Column(Modifier.fillMaxSize().padding(top = navBottom, start = horizontal, end = horizontal)) {
                                    val tabContent = remember(route) { FocusRequester() }
                                    val subTabs = subTabFocus[route]
                                    val listFocus = Modifier.weight(1f).fillMaxWidth().focusRequester(tabContent)
                                        .focusProperties {
                                            onExit = {
                                                if (requestedFocusDirection == FocusDirection.Up) subTabs?.requestFocus()
                                            }
                                        }.focusGroup()
                                    key(route) {
                                        SubTabs(page, subTabs, navFocus, onEnterContent = { tabContent.requestFocus() }) { next ->
                                            if (route == currentDestination().route && next != currentDestination()) {
                                                leaveFocusedShelf()
                                                stack[stack.lastIndex] = next
                                                settings?.edit {
                                                    when (next) {
                                                        is MainDestination.Video -> putInt(KEY_VIDEO_TAB, next.subDestination.ordinal)
                                                        is MainDestination.Audio -> putInt(KEY_AUDIO_TAB, next.subDestination.ordinal)
                                                        else -> Unit
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    savedTabs.SaveableStateProvider(page.toString()) {
                                        when (page) {
                                            is MainDestination.Video -> Box(listFocus) {
                                                VideoListScreen(page.subDestination, {}, {})
                                            }
                                            is MainDestination.Audio -> Box(listFocus) {
                                                AudioListScreen(page.subDestination, {}, {})
                                            }
                                            MainDestination.Browse -> BrowseList({}, {}, bottomInset = vertical, entryFocus = subTabs, navFocus = navFocus)
                                            MainDestination.Streams -> StreamScreen(embeddedInTvShell = true, navFocus = navFocus)
                                            MainDestination.Playlists -> PlaylistsList({}, {})
                                            MainDestination.More -> MoreScreen({}, {})
                                            MainDestination.Home -> Unit
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (viewModel != null) AudioPlayer()
        }

        if (showHomeBackdrop) {
            Box(Modifier.fillMaxWidth().height(navBottom + 48.dp).drawWithCache {
                val fadeDistance = 96.dp.toPx()
                val scrim = Brush.verticalGradient(
                    0f to CinemaBlack, .62f to CinemaBlack, 1f to Color.Transparent,
                )
                onDrawBehind {
                    val scrollAlpha = (homeScroll.value / fadeDistance).coerceIn(0f, 1f)
                    val alpha = scrollAlpha * homeBackdropAlpha.value
                    if (alpha > 0f) drawRect(scrim, alpha = alpha)
                }
            })
        }
        TopGlassNavigation(
            selected = destination.route,
            navFocus = navFocus,
            contentFocus = subTabFocus[destination.route] ?: contentFocus,
            horizontalInset = horizontal,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = vertical),
            onTabFocusChanged = { route, selectOnFocus ->
                tabHasFocus = route != null
                cancelTabSelection()
                if (route != null) {
                    focusRequest = null
                    if (selectOnFocus && route != currentDestination().route) {
                        tabSelection = scope.launch {
                            delay(CinemaTabSelectionDelayMillis)
                            selectTab(route)
                            tabSelection = null
                        }
                    }
                }
            },
            onTabCommit = ::commitTab,
            onTabEnter = { route, focusHero ->
                commitTab(route)
                focusRequest = TabContentFocus(route, focusHero, preferTabs = true)
            },
            onSearch = onSearch,
            onSettings = onSettings,
        )
    }
}

private class TabContentFocus(val route: TvRoute, val focusHero: Boolean = false, val preferTabs: Boolean = false)

@Composable
private fun MainBackHandler(destination: MainDestination, contentHasFocus: State<Boolean>, onBack: () -> Unit) {
    BackHandler(enabled = destination != MainDestination.Home || contentHasFocus.value, onBack = onBack)
}

@Composable
private fun SubTabs(
    destination: MainDestination,
    entryFocus: FocusRequester?,
    navFocus: FocusRequester,
    onEnterContent: () -> Unit,
    onSelect: (MainDestination) -> Unit,
) {
    val labels: List<Int>
    val selected: Int
    when (destination) {
        is MainDestination.Video -> {
            labels = VideoDestination.entries.map { it.titleRes }
            selected = destination.subDestination.ordinal
        }
        is MainDestination.Audio -> {
            labels = AudioDestination.entries.map { it.titleRes }
            selected = destination.subDestination.ordinal
        }
        else -> return
    }
    CinemaFilterTabs(
        labels, selected, Modifier.padding(bottom = 8.dp),
        entryFocus = entryFocus, up = navFocus, onEnterContent = onEnterContent,
    ) { index ->
        val next = if (destination is MainDestination.Video) MainDestination.Video(VideoDestination.entries[index])
            else MainDestination.Audio(AudioDestination.entries[index])
        onSelect(next)
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun MainScreenPreview() {
    VlcTVTheme(cinema = true) {
        MainContent(Modifier.fillMaxSize(), null, {}, {})
    }
}
