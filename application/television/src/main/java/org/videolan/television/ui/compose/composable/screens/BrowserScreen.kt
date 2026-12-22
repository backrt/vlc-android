/*
 * ************************************************************************
 *  BrowserScreen.kt
 * *************************************************************************
 * Copyright © 2026 VLC authors and VideoLAN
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

import org.videolan.television.ui.compose.composable.components.cinemaRowEdge
import org.videolan.television.ui.compose.composable.components.CinemaDisplayFocusHost
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import org.videolan.television.ui.compose.composable.lists.CinemaCatalogEntry
import org.videolan.television.ui.compose.composable.lists.LocalCinemaCatalogEntry
import org.videolan.television.ui.compose.composable.lists.onShelfDpad
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.navigation.compose.hiltViewModel
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.medialibrary.media.MediaWrapperImpl
import org.videolan.television.R
import org.videolan.television.ui.BrowserActivity
import org.videolan.television.ui.compose.composable.components.CinemaButton
import org.videolan.television.ui.compose.composable.components.AudioPlayer
import org.videolan.television.ui.compose.composable.components.AudioDockBottomInset
import org.videolan.television.ui.compose.composable.components.AudioDockSideInset
import org.videolan.television.ui.compose.composable.components.cinemaAtmosphere
import org.videolan.television.ui.compose.composable.components.DisplaySettings
import org.videolan.television.ui.compose.composable.components.InvalidationComposable
import org.videolan.television.ui.compose.composable.components.LabeledIconButton
import org.videolan.television.ui.compose.composable.lists.BrowserList
import org.videolan.television.ui.compose.utils.LocalMainContentFocusRequester
import org.videolan.television.ui.compose.utils.VlcPreview
import org.videolan.television.ui.compose.utils.rememberVlcSnackbarHostState
import org.videolan.television.viewmodel.FileBrowserViewModel
import org.videolan.television.viewmodel.MainActivityViewModel
import org.videolan.vlc.media.PlaylistManager
import org.videolan.vlc.gui.view.EmptyLoadingState
import org.videolan.vlc.util.MediaListEntry
import org.videolan.television.ui.compose.composable.lists.BrowserListContent
import org.videolan.vlc.viewmodels.browser.PathOperationDelegate

@Composable
fun BrowserScreen(viewModel: MainActivityViewModel? = if (LocalInspectionMode.current) null else hiltViewModel()) {
    val snackbarContent by viewModel?.snackBarFlow?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(null) }
    val snackbarHostState = rememberVlcSnackbarHostState(snackbarContent) { viewModel?.showSnackbar(null) }
    Scaffold(
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState)
        },
    ) { contentPadding ->
        CinemaDisplayFocusHost {
            Box(Modifier.fillMaxSize().cinemaAtmosphere()) {
                BrowserScreenContent(Modifier.padding(contentPadding), mainActivityViewModel = viewModel)
                DisplaySettings(viewModel = viewModel)
            }
        }
    }

}

@Composable
fun BrowserScreenContent(modifier: Modifier, viewModel: FileBrowserViewModel? = if (LocalInspectionMode.current) null else hiltViewModel(), mainActivityViewModel: MainActivityViewModel? = if (LocalInspectionMode.current) null else hiltViewModel()) {
    val currentItem by viewModel?.currentPathEntry?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(null) }
    val segments = viewModel?.prepareSegments() ?: emptyList()
    val activity = LocalActivity.current as? BrowserActivity
    val breadcrumbs = remember { FocusRequester() }
    fun openSegment(index: Int) {
        if (index <= 0) {
            activity?.finish()
        } else if (index < segments.lastIndex) {
            val uri = segments[index].toUri()
            if (viewModel?.backTo(uri) == false) {
                viewModel.setCurrentPathEntry(MediaWrapperImpl(uri).apply { type = MediaWrapper.TYPE_DIR })
            }
        }
    }
    BrowserScreenContent(
        modifier = modifier,
        currentItem = currentItem,
        breadcrumbFocus = breadcrumbs,
        segments = segments,
        onClose = { activity?.finish() },
        onSegmentClick = ::openSegment,
        retrieveSafePath = { key ->
            activity?.let {
                if (PathOperationDelegate.storages.containsKey(key)) {
                    it.retrieveSafePath(
                        PathOperationDelegate.storages.valueAt(
                            PathOperationDelegate.storages.indexOfKey(
                                key
                            )
                        )
                    )
                } else key
            } ?: key
        },
        browserList = {
            BrowserList(
                modifier = Modifier.padding(
                    top = 16.dp,
                    start = 24.dp,
                    end = 24.dp
                ),
                mainActivityViewModel = mainActivityViewModel,
                fileBrowserViewModel = viewModel,
                breadcrumbFocus = breadcrumbs,
                onParent = { openSegment(segments.lastIndex - 1) },
            )
        }
    )
}

@Composable
private fun BrowserScreenContent(
    modifier: Modifier = Modifier,
    currentItem: MediaLibraryItem?,
    breadcrumbFocus: FocusRequester = remember { FocusRequester() },
    segments: List<String>,
    onClose: () -> Unit,
    onSegmentClick: (index: Int) -> Unit,
    retrieveSafePath: (String) -> String,
    browserList: @Composable () -> Unit
) {
    InvalidationComposable(currentItem) {
        val entry = remember { CinemaCatalogEntry() }
        Column(
            modifier
                .fillMaxHeight()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LabeledIconButton(
                    label = stringResource(R.string.close),
                    vectorImage = Icons.Default.Close,
                    modifier = Modifier.then(if (segments.isEmpty()) Modifier.focusRequester(breadcrumbFocus) else Modifier)
                        .cinemaRowEdge(0, segments.size, blockUp = true)
                        .onShelfDpad(Key.DirectionDown, entry::requestFocus),
                ) {
                    onClose()
                }
                val pathScroll = rememberLazyListState()
                LaunchedEffect(segments) { if (segments.isNotEmpty()) pathScroll.scrollToItem(segments.lastIndex) }
                LazyRow(state = pathScroll, contentPadding = PaddingValues(end = 12.dp)) {
                    items(segments.size) { index ->
                        Row(
                            Modifier
                                .height(48.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (index > 0) Image(imageVector = Icons.Default.ChevronRight, contentDescription = null, colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onSurface))

                            val uri = segments[index].toUri()
                            val key = uri.path.orEmpty()
                            val text: String? = when {
                                //substitute a storage path to its name. See [replaceStoragePath]
                                PathOperationDelegate.storages.containsKey(key) -> retrieveSafePath(key)

                                else -> uri.lastPathSegment ?: uri.host
                            }
                            CinemaButton(
                                onClick = {
                                    if (index == segments.lastIndex && index > 0) entry.requestFocus()
                                    else onSegmentClick(index)
                                },
                                modifier = Modifier.padding(vertical = 6.dp).align(Alignment.CenterVertically)
                                    .widthIn(max = 204.dp)
                                    .cinemaRowEdge(index + 1, segments.size, blockUp = true)
                                    .then(if (index == segments.lastIndex) Modifier.focusRequester(breadcrumbFocus) else Modifier)
                                    .onShelfDpad(Key.DirectionDown, entry::requestFocus),
                                focusStroke = 2.5.dp,
                            ) {
                                val label = text ?: segments[index]
                                Text(
                                    label, Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                val showAudioPlayer by PlaylistManager.showAudioPlayer.observeAsState(false)
                var audioDrawer by remember { mutableStateOf(false) }
                val dockEnd = if (showAudioPlayer && audioDrawer) AudioDockSideInset else 0.dp
                val dockBottom = if (showAudioPlayer && !audioDrawer) AudioDockBottomInset else 0.dp

                val contentFocusRequester = remember { FocusRequester() }
                CompositionLocalProvider(
                    LocalMainContentFocusRequester provides contentFocusRequester,
                    LocalCinemaCatalogEntry provides entry,
                ) {
                    Box(modifier = Modifier
                        .focusRequester(contentFocusRequester)
                        .focusGroup()
                        .fillMaxSize()
                        .padding(end = dockEnd, bottom = dockBottom)) {
                        browserList()
                    }
                    AudioPlayer(onExpandedChange = { audioDrawer = it })
                }
            }
        }
    }
}

@Preview(device = "id:tv_1080p", showBackground = true, backgroundColor = 0xFF090709)
@Composable
private fun BrowserScreenPreview() {
    VlcPreview {
        BrowserScreenContent(
            currentItem = null,
            segments = listOf("file:///storage/emulated/0", "file:///storage/emulated/0/Movies"),
            onClose = {},
            onSegmentClick = {},
            retrieveSafePath = { it },
            browserList = {
                BrowserListContent(
                    modifier = Modifier.padding(
                        top = 16.dp,
                        start = 24.dp,
                        end = 24.dp
                    ),
                    items = listOf(
                        MediaWrapperImpl("file:///sdcard/Download/video.mp4".toUri()).apply {
                            type = MediaWrapper.TYPE_VIDEO
                            title = "Video"
                        },
                        MediaWrapperImpl("file:///sdcard/Download/music.mp3".toUri()).apply {
                            type = MediaWrapper.TYPE_AUDIO
                            title = "Music"
                        }
                    ),
                    emptyState = EmptyLoadingState.NONE,
                    inCard = true,
                    isFavorite = false,
                    entry = MediaListEntry.BROWSER,
                    descriptionUpdates = null,
                    fileBrowserViewModel = null,
                    mainActivityViewModel = null,
                    currentPath = "/",
                    onClick = { _, _, _ -> },
                    onSidePanelAction = { _, _ -> }
                )
            }
        )
    }
}
