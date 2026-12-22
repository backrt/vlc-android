package org.videolan.television.ui.compose.composable.screens

import org.videolan.television.ui.compose.composable.lists.tryCinemaFocus
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.focus.onFocusChanged
import kotlinx.coroutines.withTimeoutOrNull
import org.videolan.television.ui.compose.composable.lists.CinemaFocusAttempt
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.runtime.DisposableEffect
import androidx.activity.compose.LocalActivity
import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.television.R
import org.videolan.television.showcase.LocalTvShowcaseCatalog
import org.videolan.television.showcase.ShowcaseMedia
import org.videolan.television.showcase.ShowcaseProtocol
import org.videolan.television.showcase.playDemoOrShowSelection
import org.videolan.television.showcase.showSelection
import org.videolan.television.ui.MediaInfoActivity
import org.videolan.television.ui.TvUtil
import org.videolan.television.ui.compose.TvRoute
import org.videolan.television.ui.compose.composable.components.HomeHero
import org.videolan.television.ui.compose.composable.lists.CinemaSource
import org.videolan.television.ui.compose.composable.lists.CinemaShelfCard
import org.videolan.television.ui.compose.composable.lists.CinemaShelfDevice
import org.videolan.television.ui.compose.composable.lists.SourceShelfAction
import org.videolan.television.ui.compose.composable.lists.onShelfDpad
import org.videolan.television.ui.compose.composable.lists.shelfCard
import org.videolan.television.ui.compose.composable.lists.asCinemaSources
import org.videolan.television.ui.compose.composable.lists.rememberHomeShelf
import org.videolan.television.ui.compose.composable.lists.CinemaNativeShelf
import org.videolan.television.ui.compose.composable.lists.LeanbackVerticalShelves
import org.videolan.television.ui.compose.composable.lists.LocalCinemaShelfFocusEnabled
import org.videolan.television.ui.compose.composable.lists.rememberCinemaShelvesMemory
import org.videolan.television.ui.compose.composable.lists.showcaseFallbackDevices
import org.videolan.television.ui.compose.composable.lists.observeBrowseSources
import org.videolan.television.ui.compose.utils.homeMediaKey
import org.videolan.television.viewmodel.HomeLibraryState
import org.videolan.television.viewmodel.HomeViewModel
import org.videolan.vlc.gui.helpers.UiTools.addToPlaylist

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun HomeScreen(
    viewModel: HomeViewModel?,
    shelvesActive: Boolean,
    onShelvesActive: (Boolean) -> Unit,
    selectedTabFocus: FocusRequester,
    horizontalInset: Dp,
    topInset: Dp,
    bottomInset: Dp,
    heroWidth: Dp,
    heroHeight: Dp,
    targetPixels: Int,
    heroFocus: FocusRequester,
    showcaseHero: MutableStateFlow<ShowcaseMedia?>,
    onNavigate: (TvRoute) -> Unit,
) {
    val activity = LocalActivity.current as? FragmentActivity
    val context = LocalContext.current
    val catalog = LocalTvShowcaseCatalog.current
    val library = viewModel?.libraryState?.collectAsStateWithLifecycle()?.value ?: EmptyHomeLibrary
    LifecycleResumeEffect(viewModel) {
        viewModel?.start()
        onPauseOrDispose { viewModel?.stop() }
    }
    val focusedCard = remember { MutableStateFlow<FocusedHomeCard?>(null) }
    val shelfMemory = rememberCinemaShelvesMemory()
    val scope = rememberCoroutineScope()
    val available = remember(library.revision) {
        val videos = (library.continueWatching + library.videos).associateBy { it.homeMediaKey() }
        val resumable = library.continueWatching.mapTo(mutableSetOf()) { it.homeMediaKey() }
        videos to resumable
    }
    val (eligible, resumeKeys) = available
    val fallbackHero = library.continueWatching.firstOrNull() ?: library.videos.firstOrNull()
    val defaultShowcaseHero = catalog.continueWatching.firstOrNull { it.id == catalog.videos.firstOrNull()?.id }
    LaunchedEffect(viewModel, library.revision, targetPixels, catalog) {
        viewModel ?: return@LaunchedEffect
        var initialized = false
        focusedCard.collectLatest { focused ->
            val focusedVideo = focused?.mediaKey?.let(eligible::get)
            val focusedMock = focused?.mock
            if (focusedVideo == null && focusedMock == null && initialized) return@collectLatest

            val focusedAt = if (focusedVideo != null || focusedMock != null) SystemClock.uptimeMillis() else 0L
            val awaitIdle: suspend () -> Unit = {
                while (true) {
                    val quietSince = snapshotFlow {
                        if (shelfMemory.scrolling || shelfMemory.horizontalScrolling) null
                        else maxOf(focusedAt, shelfMemory.lastMotion, shelfMemory.lastHorizontalMotion)
                    }.filterNotNull().first()
                    val remaining = if (quietSince == 0L) 0L else HomeHeroQuietMillis - (SystemClock.uptimeMillis() - quietSince)
                    if (remaining <= 0L) break
                    delay(remaining)
                }
            }
            awaitIdle()

            if (focusedMock != null || (fallbackHero == null && defaultShowcaseHero != null)) {
                showcaseHero.value = focusedMock ?: defaultShowcaseHero
            } else {
                val current = viewModel.hero.value?.details?.media?.homeMediaKey()?.let(eligible::get)
                val target = focusedVideo ?: current ?: fallbackHero
                viewModel.selectHero(target, target != null && target.homeMediaKey() in resumeKeys, targetPixels, awaitIdle)
                showcaseHero.value = null
            }
            initialized = true
        }
    }

    val lanes = remember(library.revision, catalog) {
        listOf(
            HomeLaneSection("continue", R.string.tv_cinema_continue_watching, library.continueWatching,
                R.drawable.ic_video, wide = true, mock = catalog.continueWatching),
            HomeLaneSection("video", R.string.tv_cinema_video_library, library.videos,
                R.drawable.ic_video, wide = true, mock = catalog.featured, mockTitle = catalog.labels?.featured),
            HomeLaneSection("music", R.string.albums, library.albums,
                R.drawable.ic_menu_audio, mock = catalog.albums, mockTitle = catalog.labels?.albums),
        ).filter { it.items.isNotEmpty() || it.mock.isNotEmpty() }
    }
    val hasVideo = fallbackHero != null || defaultShowcaseHero != null
    val sourceData = if (viewModel != null) observeBrowseSources() else null
    val sources = remember(sourceData) { sourceData?.asCinemaSources().orEmpty() }
    val sourcesShelf = rememberHomeSources(sources, onNavigate) { item ->
        activity?.let { TvUtil.openMedia(it, item) }
    }
    val mediaShelves = lanes.map { lane -> key(lane.key) {
            val showMock = lane.items.isEmpty()
            rememberHomeShelf(
                lane.key,
                title = lane.mockTitle?.takeIf { showMock } ?: stringResource(lane.title),
                items = lane.items,
                showcase = if (showMock) lane.mock else emptyList(),
                aspect = when (lane.key) {
                    "continue" -> 16f / 9f
                    "video" -> 2f / 3f
                    else -> 1f
                },
                placeholder = lane.placeholder,
                revision = library.revision,
                showProgress = lane.key == "continue",
                loadArtwork = viewModel?.let { it::loadCardArtwork },
                onFocus = { item, hasFocus ->
                    val key = item.homeMediaKey()
                    val candidate = FocusedHomeCard(key.takeIf { lane.wide }, key, lane.key)
                    if (hasFocus) focusedCard.value = candidate
                    else focusedCard.compareAndSet(candidate, null)
                },
                onShowcaseFocus = { item, hasFocus ->
                    if (lane.wide) {
                        val resumable = catalog.continueWatching.firstOrNull { it.id == item.id } ?: item
                        val candidate = FocusedHomeCard(null, item.id, lane.key, resumable)
                        if (hasFocus) focusedCard.value = candidate
                        else focusedCard.compareAndSet(candidate, null)
                    }
                },
                onClick = { item -> activity?.let { TvUtil.openMedia(it, item) } },
            )
    } }
    val shelves = if (hasVideo) mediaShelves + sourcesShelf else listOf(sourcesShelf) + mediaShelves
    val focusManager = LocalFocusManager.current
    val owner = LocalView.current
    val focusEnabled = LocalCinemaShelfFocusEnabled.current
    fun focusTopNavigation(): Boolean =
        focusHomeNavigation(selectedTabFocus::tryCinemaFocus) { focusManager.moveFocus(FocusDirection.Up) }

    var handoff by remember { mutableStateOf(HomeHeroHandoff.Idle) }
    var heroHasFocus by remember { mutableStateOf(false) }
    fun enterShelves(): Boolean {
        if (shelves.none { it.cards.isNotEmpty() }) return false
        handoff = HomeHeroHandoff.EnteringShelves
        val result = shelfMemory.enterFirstCard(HomeHandoffTimeoutMillis)
        if (handoff == HomeHeroHandoff.EnteringShelves) {
            handoff = handoff.afterShelfRequest(result)
            if (result == CinemaFocusAttempt.Focused && shelfMemory.firstCardHasFocus()) {
                handoff = handoff.confirmShelfFocus()
                onShelvesActive(true)
            }
        }
        return result != CinemaFocusAttempt.Unavailable
    }
    fun returnToHero(): Boolean {
        if (heroHasFocus) return true
        if (!focusEnabled || !owner.hasWindowFocus()) return false
        handoff = HomeHeroHandoff.ReturningToHero
        onShelvesActive(false)
        return true
    }
    LaunchedEffect(handoff, focusEnabled, shelvesActive) {
        if (!focusEnabled) {
            shelfMemory.cancelPendingEntry()
            handoff = HomeHeroHandoff.Idle
        } else if (handoff == HomeHeroHandoff.EnteringShelves) {
            delay(HomeHandoffTimeoutMillis)
            shelfMemory.cancelPendingEntry()
            handoff = handoff.expire()
            if (owner.hasWindowFocus() && shelfMemory.vertical.hasFocus) onShelvesActive(true)
        } else if (handoff == HomeHeroHandoff.ReturningToHero && !shelvesActive) {
            withTimeoutOrNull(HomeHandoffTimeoutMillis) {
                while (handoff == HomeHeroHandoff.ReturningToHero && owner.hasWindowFocus()) {
                    withFrameNanos { }
                    if (handoff == HomeHeroHandoff.ReturningToHero && owner.hasWindowFocus()) heroFocus.tryCinemaFocus()
                }
            }
            if (handoff == HomeHeroHandoff.ReturningToHero) {
                handoff = handoff.expire()
                if (owner.hasWindowFocus() && shelfMemory.vertical.hasFocus) onShelvesActive(true)
            }
        }
    }
    Column(Modifier.fillMaxSize().padding(top = topInset + if (shelvesActive) HomeShelvesTopClearance else 0.dp)) {
        if (!shelvesActive) {
            DisposableEffect(shelfMemory) { onDispose(shelfMemory::cancelPendingEntry) }
            Box(
                Modifier
                    .onFocusChanged {
                        heroHasFocus = it.hasFocus
                        if (it.hasFocus) handoff = handoff.confirmHeroFocus()
                        else if (handoff == HomeHeroHandoff.EnteringShelves) {
                            // Native focus can arrive during the same dispatch that clears Compose focus.
                            scope.launch {
                                withFrameNanos { }
                                if (!heroHasFocus && handoff == HomeHeroHandoff.EnteringShelves && !shelfMemory.firstCardHasFocus()) {
                                    shelfMemory.cancelPendingEntry()
                                    handoff = handoff.expire()
                                    if (shelfMemory.vertical.hasFocus) onShelvesActive(true)
                                }
                            }
                        }
                    }
                    .onShelfDpad(Key.DirectionUp, ::focusTopNavigation)
                    .focusGroup(),
            ) {
                val mock = showcaseHero.collectAsStateWithLifecycle().value
                val selected = viewModel?.heroDetails?.collectAsStateWithLifecycle(initialValue = null)?.value
                val hero = selected?.let {
                    val key = it.media.homeMediaKey()
                    eligible[key]?.let { media -> it.copy(media = media, allowResume = key in resumeKeys) }
                }
                Box(Modifier.padding(horizontal = horizontalInset)) {
                    HomeHero(
                        hero = hero.takeIf { mock == null },
                        showcase = mock,
                        width = heroWidth,
                        height = heroHeight,
                        primaryFocus = heroFocus,
                        onEnterShelves = ::enterShelves,
                        onPlayOrBrowse = {
                            when {
                                mock != null -> scope.launch { catalog.playDemoOrShowSelection(context, mock.title) }
                                hero != null -> activity?.let { TvUtil.playMedia(it, hero.media) }
                                else -> onNavigate(TvRoute.Browse)
                            }
                        },
                        onAddStream = { onNavigate(TvRoute.Streams) },
                        onInfo = {
                            if (mock != null) MediaInfoActivity.startShowcase(context, mock.id)
                            else if (activity != null && hero != null) MediaInfoActivity.start(activity, hero.media.id, hero.media.itemType)
                        },
                        onAddToPlaylist = {
                            if (mock != null) catalog.showSelection(context, mock.title)
                            else if (hero != null) activity?.addToPlaylist(listOf(hero.media))
                        },
                    )
                }
            }

        }
        LeanbackVerticalShelves(
            shelves, shelfMemory, horizontalInset, bottomInset,
            modifier = Modifier.weight(1f),
            onFocus = { focused ->
                if (focused && handoff != HomeHeroHandoff.ReturningToHero &&
                    (handoff != HomeHeroHandoff.EnteringShelves || shelfMemory.firstCardHasFocus())
                ) {
                    handoff = handoff.confirmShelfFocus()
                    onShelvesActive(true)
                }
            },
            onUp = ::returnToHero,
            fallback = ::returnToHero,
            requireFirstCard = true,
        )
    }
}

@Composable
private fun rememberHomeSources(
    sources: List<CinemaSource>,
    onNavigate: (TvRoute) -> Unit,
    onOpen: (MediaLibraryItem) -> Unit,
): CinemaNativeShelf {
    val catalog = LocalTvShowcaseCatalog.current
    val context = LocalContext.current
    val mockDevices = remember(sources, catalog) {
        showcaseFallbackDevices(sources, catalog.devices).filter { it.protocol != ShowcaseProtocol.Upnp }
    }
    val playlists = homeShortcut(TvRoute.Playlists, R.string.playlists, null, R.drawable.ic_playlist, onNavigate)
    val devices = mockDevices.map { device ->
        SourceShelfAction(device.shelfCard(280.dp)) { catalog.showSelection(context, device.title) }
    }
    val browse = homeShortcut(TvRoute.Browse, R.string.tv_cinema_browse_nas, R.string.tv_cinema_sources_hint, R.drawable.ic_folder, onNavigate)
    val streams = homeShortcut(TvRoute.Streams, R.string.tv_cinema_add_stream, R.string.tv_cinema_stream_hint, R.drawable.ic_stream_add, onNavigate)
    val tools = homeShortcut(TvRoute.More, R.string.tv_cinema_more_tools, null, R.drawable.ic_nav_more, onNavigate)
    val before = if (devices.isEmpty()) emptyList() else devices + playlists
    val after = if (devices.isEmpty()) listOf(browse, streams, playlists, tools) else listOf(browse, streams, tools)
    val actions = (before + after).associateBy { it.card.key }
    val index = remember(sources) { sources.associateBy { it.key } }
    val discovered = stringResource(R.string.tv_cinema_device_discovered)
    val cards = before.map { it.card } + index.values.map { it.shelfCard(280.dp, discovered) } + after.map { it.card }
    return CinemaNativeShelf("sources", stringResource(R.string.tv_cinema_sources_shortcuts), cards, 104.dp) { key ->
        index[key]?.let { onOpen(it.item) } ?: actions[key]?.onClick?.invoke()
    }
}

@Composable
private fun homeShortcut(
    route: TvRoute, @StringRes label: Int, @StringRes hint: Int?, icon: Int, onNavigate: (TvRoute) -> Unit,
) = SourceShelfAction(
    CinemaShelfCard("shortcut:${route.preferenceKey}", stringResource(label), 258.dp, icon,
        detail = hint?.let { stringResource(it) }, device = CinemaShelfDevice()),
) { onNavigate(route) }

private data class HomeLaneSection(
    val key: String,
    @StringRes val title: Int,
    val items: List<MediaLibraryItem>,
    val placeholder: Int,
    val wide: Boolean = false,
    val mock: List<ShowcaseMedia> = emptyList(),
    val mockTitle: String? = null,
)

private val EmptyHomeLibrary = HomeLibraryState(loading = false)

private data class FocusedHomeCard(
    val mediaKey: String?,
    val itemKey: String,
    val row: String,
    val mock: ShowcaseMedia? = null,
)

private const val HomeHeroQuietMillis = 240L
internal val HomeShelvesTopClearance = 14.dp
