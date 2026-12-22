package org.videolan.television.ui.compose.composable.lists

import android.content.Context
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import org.videolan.medialibrary.interfaces.media.Album
import org.videolan.medialibrary.interfaces.media.Artist
import org.videolan.medialibrary.interfaces.media.Genre
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.medialibrary.Tools
import org.videolan.resources.util.getYear
import org.videolan.television.R
import org.videolan.television.metadata.ArtworkPalette
import org.videolan.television.metadata.MediaArtwork
import org.videolan.television.ui.compose.composable.components.CinemaAction
import org.videolan.television.ui.compose.composable.components.CinemaCatalogLoading
import org.videolan.television.ui.compose.composable.components.ItemOptions
import org.videolan.television.ui.compose.composable.components.LocalCinemaBrowseAction
import org.videolan.television.ui.compose.composable.components.VlcEmptyViewLoader
import org.videolan.television.ui.compose.composable.components.openCinemaDetails
import org.videolan.television.ui.compose.composable.items.getVideoDescription
import org.videolan.television.ui.compose.utils.homeMediaKey
import org.videolan.television.viewmodel.resumeProgress
import org.videolan.television.util.FAVORITE_FLAG
import org.videolan.vlc.gui.helpers.getTvIconRes
import org.videolan.vlc.gui.view.EmptyLoadingState
import org.videolan.vlc.util.MediaListEntry
import org.videolan.vlc.util.ThumbnailsProvider
import org.videolan.vlc.util.generateResolutionClass

internal class CinemaCatalogEntry {
    var focus: (() -> Boolean)? = null
    fun requestFocus() = focus?.invoke() == true
}

internal val LocalCinemaCatalogEntry = staticCompositionLocalOf<CinemaCatalogEntry?> { null }

@Composable
internal fun CinemaCatalogEntryEffect(request: () -> Boolean) {
    val entry = LocalCinemaCatalogEntry.current
    val current by rememberUpdatedState(request)
    DisposableEffect(entry) {
        val handler = { current() }
        entry?.focus = handler
        onDispose { if (entry?.focus === handler) entry.focus = null }
    }
}

internal fun MediaLibraryItem.catalogCard(context: Context, wide: Boolean, sourceKey: String = homeMediaKey()): CinemaShelfCard {
    val media = this as? MediaWrapper
    val year = (this as? Album)?.getYear()?.takeUnless { it == "0" || it == "-" || it.isBlank() }
    return CinemaShelfCard(
        sourceKey, title.orEmpty(), 0.dp,
        if (wide) R.drawable.ic_video else getTvIconRes(this),
        detail = if (wide && media == null) getVideoDescription(context, inList = false)
            else if (!wide) shelfAudioDescription(context, media?.artistName ?: description) else null,
        artKey = "catalog:${homeMediaKey()}:${artworkMrl}:${media?.isThumbnailGenerated}:${if (wide) 480 else 320}",
        progress = if (wide) media?.resumeProgress else null,
        badge = if (wide && media != null) generateResolutionClass(media.width, media.height) else year,
        timestamp = media?.length?.takeIf { it > 0 }?.let(Tools::millisToString),
        roundArtwork = this is Artist || this is Genre,
        seen = wide && (media?.seen ?: 0) > 0,
        favorite = isFavorite || media?.hasFlag(FAVORITE_FLAG) == true,
        badgeAtStart = year != null,
        wideArtwork = wide,
    )
}

internal suspend fun MediaLibraryItem.catalogArtwork(wide: Boolean): MediaArtwork? =
    ThumbnailsProvider.obtainBitmap(this, if (wide) 480 else 320)?.let { MediaArtwork(it, ArtworkPalette.fallback) }

@Composable
internal fun CinemaCatalogError(refresh: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.tv_catalog_load_error), style = MaterialTheme.typography.titleMedium)
        CinemaAction(org.videolan.vlc.R.string.retry, Icons.Default.Refresh, prominent = true, onClick = refresh)
    }
}

@Composable
internal fun CinemaCatalogPane(
    items: LazyPagingItems<out MediaLibraryItem>,
    emptyState: EmptyLoadingState,
    entry: MediaListEntry,
    selection: CinemaVerticalSelection,
    sideFocus: FocusRequester,
    showSidePanel: Boolean,
    wide: Boolean,
    inCard: Boolean,
    inset: Dp,
    modifier: Modifier = Modifier,
    onFocusExit: () -> Unit,
    onFocusEnter: () -> Unit,
    onClick: (MediaLibraryItem, Int) -> Unit,
    sidePanel: @Composable (FocusRequester, () -> Boolean, () -> Unit, (Boolean) -> Unit, () -> Boolean) -> Unit,
) {
    val context = LocalContext.current
    val tabFocus = LocalCinemaShelfFocusFallback.current
    val browseSources = LocalCinemaBrowseAction.current
    val dock = LocalCinemaShelfEndFocus.current
    val emptyFocus = remember { FocusRequester() }
    val errorFocus = remember { FocusRequester() }
    var emptyHasFocus by remember { mutableStateOf(false) }
    var returnToMedia by remember { mutableStateOf(false) }
    val snapshot = items.itemSnapshotList
    val loaded = remember(snapshot) {
        snapshot.items.mapIndexed { index, media -> media.homeMediaKey() to (media to (snapshot.placeholdersBefore + index)) }.toMap()
    }
    val convert = remember(context, wide) { { item: MediaLibraryItem -> item.catalogCard(context, wide) } }
    val cells = rememberPagingGridItems(items, convert)
    val error = items.loadState.refresh is LoadState.Error
    val appendError = items.loadState.append is LoadState.Error
    val gridVisible = cells.isNotEmpty()
    val lostGridFocus = !gridVisible && selection.hasFocus
    var menuKey by remember { mutableStateOf<String?>(null) }
    var nativeHasFocus by remember { mutableStateOf(false) }
    var sideHasFocus by remember { mutableStateOf(false) }
    val sideAvailable = (showSidePanel || nativeHasFocus || sideHasFocus) &&
        (gridVisible || emptyState == EmptyLoadingState.EMPTY_FAVORITES)

    fun leaveUp(): Boolean {
        onFocusExit()
        return tabFocus?.requestFocus() == true
    }

    fun focusEmpty(): Boolean = !gridVisible && emptyFocus.requestFocus()

    val restoreFromEmpty = gridVisible && returnToMedia && emptyHasFocus
    CinemaCatalogEntryEffect {
        if (gridVisible) selection.enter()
        else focusEmpty() || sideAvailable && sideFocus.requestFocus()
    }
    LaunchedEffect(gridVisible) {
        if (lostGridFocus) {
            returnToMedia = true
            withFrameNanos { }
            if (!focusEmpty() && !(sideAvailable && sideFocus.requestFocus())) leaveUp()
        } else if (gridVisible && returnToMedia) {
            returnToMedia = false
            if (restoreFromEmpty) {
                withFrameNanos { }
                selection.enter()
            }
        }
    }
    LaunchedEffect(menuKey, loaded) {
        if (menuKey !in loaded) menuKey = null
    }

    Box(modifier.fillMaxSize()) {
        if (gridVisible) {
            Column(Modifier.fillMaxSize()) {
                if (error || appendError) {
                    CinemaCatalogError(items::retry, Modifier.focusRequester(errorFocus).focusGroup())
                }
                LeanbackVerticalGrid(
                    cells, selection, Modifier.weight(1f),
                    listMode = !inCard, minimumCardWidth = if (wide) 235.dp else 148.dp,
                    aspectRatio = if (wide) 16f / 9f else 1f, inset = inset,
                    up = { ((error || appendError) && errorFocus.requestFocus()) || leaveUp() },
                    left = { sideAvailable && sideFocus.tryCinemaFocus() },
                    right = { sideAvailable && sideFocus.tryCinemaFocus() || dock?.tryCinemaFocus() == true },
                    fallback = { focusEmpty() || leaveUp() },
                    onGridFocus = { focused ->
                        if (focused && !nativeHasFocus) onFocusEnter()
                        nativeHasFocus = focused
                    },
                    onAccess = items::accessCinemaItem,
                    loadArtwork = { card -> loaded[card.key]?.first?.catalogArtwork(wide) },
                    onOptions = { cell ->
                        if (cell.card.key in loaded) {
                            menuKey = cell.card.key
                            true
                        } else false
                    },
                    onDetails = { cell, released ->
                        loaded[cell.card.key]?.first?.let { openCinemaDetails(context, it, released) } == true
                    },
                ) { cell -> loaded[cell.card.key]?.let { (media, index) -> onClick(media, index) } }
            }
        } else {
            Box(Modifier.fillMaxSize().focusRequester(emptyFocus)
                .onFocusChanged { emptyHasFocus = it.hasFocus }.focusGroup()) {
                if (error && emptyState !in setOf(
                        EmptyLoadingState.MISSING_PERMISSION, EmptyLoadingState.MISSING_AUDIO_PERMISSION, EmptyLoadingState.MISSING_VIDEO_PERMISSION,
                    )
                ) CinemaCatalogError(items::retry)
                else VlcEmptyViewLoader(emptyState, loadingContent = {
                    if (browseSources != null) CinemaCatalogLoading(wide, browseSources)
                    else Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(stringResource(org.videolan.vlc.R.string.loading_medialibrary))
                        CinemaAction(R.string.tv_category_back_header, null) { leaveUp() }
                    }
                }) {}
                if (emptyState == EmptyLoadingState.EMPTY_FAVORITES && browseSources == null) {
                    CinemaAction(R.string.tv_category_back_header, null, Modifier.padding(18.dp)) { leaveUp() }
                }
            }
        }
        if (sideAvailable) {
            sidePanel(
                sideFocus,
                { selection.requestFocus() || focusEmpty() || leaveUp() },
                selection::scrollToTop,
                { sideHasFocus = it },
                { dock?.requestFocus() == true },
            )
        }
        loaded[menuKey]?.let { (item, index) ->
            ItemOptions(item, index, entry, onDismiss = { menuKey = null })
        }
     }
}
