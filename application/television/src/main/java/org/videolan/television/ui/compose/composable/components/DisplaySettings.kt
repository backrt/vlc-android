/*
 * ************************************************************************
 *  DisplaySettings.kt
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

package org.videolan.television.ui.compose.composable.components

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import org.videolan.television.ui.compose.composable.lists.tryCinemaFocus
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import kotlinx.coroutines.launch
import org.videolan.medialibrary.interfaces.Medialibrary
import org.videolan.television.ui.compose.utils.VlcPreview
import org.videolan.television.viewmodel.MainActivityViewModel
import org.videolan.tools.BROWSER_SHOW_HIDDEN_FILES
import org.videolan.tools.BROWSER_SHOW_ONLY_MULTIMEDIA
import org.videolan.tools.KEY_ARTISTS_SHOW_ALL
import org.videolan.tools.KEY_GROUP_VIDEOS
import org.videolan.tools.Settings
import org.videolan.tools.putSingle
import org.videolan.vlc.R
import org.videolan.vlc.gui.helpers.DefaultPlaybackAction
import org.videolan.vlc.util.MediaListEntry
import org.videolan.vlc.viewmodels.DisplaySettingsEventManager
import org.videolan.vlc.viewmodels.mobile.VideoGroupingType

@Composable
fun DisplaySettings(viewModel: MainActivityViewModel? = if (LocalInspectionMode.current) null else hiltViewModel(), inGrouping: Boolean = false) {
    val context = LocalContext.current

    val coroutineScope = rememberCoroutineScope()
    val current by viewModel?.currentMediaListEntry?.collectAsStateWithLifecycle() ?: remember { mutableStateOf(null) }
    val origin = LocalCinemaDisplayFocus.current

    if (current != null) {
        val close = remember { FocusRequester() }
        CinemaDialog(onDismiss = { viewModel?.hideDisplaySettings() }, maxWidth = 640.dp, restoreFocus = origin?.requester) {
            DisplaySettingsContent(
                current = current!!,
                inGrouping = inGrouping,
                modifier = Modifier.weight(1f, fill = false),
                onInCardChange = { inCard ->
                    Settings.getInstance(context).putSingle(current!!.inCardsKey, inCard)
                    viewModel?.changeDisplaySettings(current!!)
                },
                onShowAllArtistsChange = { showAllArtists ->
                    Settings.getInstance(context).putSingle(KEY_ARTISTS_SHOW_ALL, showAllArtists)
                    viewModel?.changeDisplaySettings(current!!)
                    coroutineScope.launch {
                        DisplaySettingsEventManager.onShowAllArtistsChanged(current!!, showAllArtists)
                    }
                },
                onOnlyFavsChange = { onlyFavs ->
                    Settings.getInstance(context).putSingle(current!!.onlyFavsKey, onlyFavs)
                    viewModel?.changeDisplaySettings(current!!)
                    coroutineScope.launch {
                        DisplaySettingsEventManager.onOnlyFavsChanged(current!!, onlyFavs)
                    }
                },
                onOnlyMultimediaChange = { onlyMultimedia ->
                    Settings.getInstance(context).putSingle(BROWSER_SHOW_ONLY_MULTIMEDIA, onlyMultimedia)
                    viewModel?.changeDisplaySettings(current!!)
                    coroutineScope.launch {
                        DisplaySettingsEventManager.onOnlyMultimediaChanged(current!!, onlyMultimedia)
                    }
                },
                onShowHiddenFilesChange = { showHiddenFiles ->
                    Settings.getInstance(context).putSingle(BROWSER_SHOW_HIDDEN_FILES, showHiddenFiles)
                    viewModel?.changeDisplaySettings(current!!)
                    coroutineScope.launch {
                        DisplaySettingsEventManager.onShowHiddenFilesChanged(current!!, showHiddenFiles)
                    }
                },
                onGroupingChange = { newEntry, videoGroupingType ->
                    coroutineScope.launch {
                        DisplaySettingsEventManager.onGroupingChanged(newEntry)
                    }
                    Settings.getInstance(context).putSingle(KEY_GROUP_VIDEOS, videoGroupingType.settingsKey)
                    viewModel?.changeDisplaySettings(newEntry)
                    //hide the display settings as different grouping have different sorts / providers
                    viewModel?.changeCurrentMediaListEntry(null)
                },
                onSortChange = { sort, desc ->
                    current!!.currentSortDesc = desc
                    current!!.currentSort = sort
                    coroutineScope.launch {
                        DisplaySettingsEventManager.onSortChanged(current!!, sort, desc)
                    }
                    viewModel?.changeCurrentMediaListEntry(current)
                }
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                CinemaDialogAction(stringResource(R.string.close), { viewModel?.hideDisplaySettings() },
                    Modifier.focusRequester(close))
            }
            LaunchedEffect(Unit) { close.tryCinemaFocus() }
        }
    }
}

internal class CinemaDisplayFocus { var requester: FocusRequester? = null }
internal val LocalCinemaDisplayFocus = staticCompositionLocalOf<CinemaDisplayFocus?> { null }

@Composable
internal fun CinemaDisplayFocusHost(content: @Composable () -> Unit) {
    val origin = remember { CinemaDisplayFocus() }
    CompositionLocalProvider(LocalCinemaDisplayFocus provides origin, content = content)
}


@Composable
fun DisplaySettingsContent(
    current: MediaListEntry,
    inGrouping: Boolean,
    onInCardChange: (Boolean) -> Unit,
    onShowAllArtistsChange: (Boolean) -> Unit,
    onOnlyFavsChange: (Boolean) -> Unit,
    onOnlyMultimediaChange: (Boolean) -> Unit,
    onShowHiddenFilesChange: (Boolean) -> Unit,
    onGroupingChange: (MediaListEntry, VideoGroupingType) -> Unit,
    onSortChange: (Int, Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current

    Column(
        modifier = modifier.verticalScroll(rememberScrollState()).padding(4.dp)
    ) {
        Text(
            stringResource(R.string.display_settings),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            fontSize = 20.sp,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
        )

        //Display in cards
        var inCard by remember { mutableStateOf(Settings.getInstance(context).getBoolean(current.inCardsKey, current.defaultInCard)) }
        DisplaySettingsLine(
            painterResource(if (inCard) R.drawable.ic_view_list else R.drawable.ic_view_grid),
            stringResource(if (inCard) R.string.display_in_list else R.string.display_in_grid)
        ) {
            inCard = !inCard
            onInCardChange(inCard)
        }

        //Show all artists
        if (current == MediaListEntry.ARTISTS) {
            var showAllArtists by remember { mutableStateOf(Settings.getInstance(context).getBoolean(KEY_ARTISTS_SHOW_ALL, false)) }
            val onShowAllClicked = {
                showAllArtists = !showAllArtists
                onShowAllArtistsChange(showAllArtists)
            }
            DisplaySettingsLine(
                painterResource(R.drawable.ic_sort_artist),
                stringResource(R.string.artists_show_all_title),
                checked = showAllArtists,
            ) { onShowAllClicked() }
        }

        //Only favs
        if (current != MediaListEntry.BROWSER) {
            var onlyFavs by remember { mutableStateOf(Settings.getInstance(context).getBoolean(current.onlyFavsKey, false)) }
            val onFavClicked = {
                onlyFavs = !onlyFavs
                onOnlyFavsChange(onlyFavs)
            }
            DisplaySettingsLine(painterResource(R.drawable.ic_fav_remove), stringResource(R.string.show_only_favs),
                checked = onlyFavs, onClick = onFavClicked)
        }

        //Only multimedia
        if (current == MediaListEntry.BROWSER) {
            var onlyMultimedia by remember { mutableStateOf(Settings.getInstance(context).getBoolean(BROWSER_SHOW_ONLY_MULTIMEDIA, false)) }
            val onMultimediaClicked = {
                onlyMultimedia = !onlyMultimedia
                onOnlyMultimediaChange(onlyMultimedia)
            }
            DisplaySettingsLine(painterResource(R.drawable.ic_multimedia), stringResource(R.string.browser_show_all_title),
                checked = onlyMultimedia, onClick = onMultimediaClicked)
        }
        //Show hidden
        if (current == MediaListEntry.BROWSER) {
            var showHiddenFiles by remember { mutableStateOf(Settings.getInstance(context).getBoolean(BROWSER_SHOW_HIDDEN_FILES, !Settings.tvUI)) }
            val onShowHiddenFilesClicked = {
                showHiddenFiles = !showHiddenFiles
                onShowHiddenFilesChange(showHiddenFiles)
            }
            DisplaySettingsLine(painterResource(R.drawable.ic_hidden), stringResource(R.string.browser_show_hidden_files_title),
                checked = showHiddenFiles, onClick = onShowHiddenFilesClicked)
        }
        VideoGroupingItem(current, inGrouping) { newEntry, videoGroupingType ->
            onGroupingChange(newEntry, videoGroupingType)
        }

        PlaybackActionsItem(current, context)

        Text(
            stringResource(R.string.sortby),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            fontSize = 20.sp,
            modifier = Modifier.padding(start = 16.dp, top = 10.dp, end = 16.dp, bottom = 4.dp)
        )
        var currentSort by remember { mutableStateOf(current.currentSort) }
        var currentSortDesc by remember { mutableStateOf(current.currentSortDesc) }

        val onSortClick = { sort: Int, desc: Boolean ->
            currentSort = sort
            currentSortDesc = desc
            onSortChange(sort, desc)
        }

        runCatching { current.sorts }.getOrNull()?.forEach {
            val isCurrentSort = (it == currentSort || currentSort == Medialibrary.SORT_DEFAULT && it == Medialibrary.SORT_ALPHA)
            val sortItem = it.getSortItemDescriptor(isCurrentSort)
            var fullyVisible by remember(it) { mutableStateOf(true) }

            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp)
                    .onGloballyPositioned { row ->
                        fullyVisible = row.boundsInWindow().height + 1f >= row.size.height
                    }
                    .graphicsLayer { alpha = if (fullyVisible) 1f else 0f },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    painterResource(sortItem.icon),
                    contentDescription = stringResource(sortItem.title),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    stringResource(sortItem.title), modifier = Modifier.weight(1f),
                    color = MaterialTheme.colorScheme.onSurface
                )
                CinemaAction(
                    sortItem.ascending, if (isCurrentSort && !currentSortDesc) Icons.Default.Check else null,
                    modifier = Modifier.weight(1f),
                    accented = isCurrentSort && !currentSortDesc,
                ) { onSortClick(sortItem.sort, false) }
                CinemaAction(
                    sortItem.descending, if (isCurrentSort && currentSortDesc) Icons.Default.Check else null,
                    modifier = Modifier.weight(1f),
                    accented = isCurrentSort && currentSortDesc,
                ) { onSortClick(sortItem.sort, true) }
            }
        }
    }
}

@Composable
private fun PlaybackActionsItem(current: MediaListEntry, context: Context) {
    //Playback actions
    var playbackActionsExpanded by remember { mutableStateOf(false) }
    var currentPlaybackAction by remember(current) {
        mutableStateOf(current.defaultPlaybackActionMediaType.getCurrentPlaybackAction(Settings.getInstance(context)))
    }
    val actionFocus = remember { FocusRequester() }
    DisplaySettingsLine(
        painterResource(R.drawable.ic_play),
        stringResource(R.string.default_playback_action),
        subtitle = stringResource(current.defaultPlaybackActionMediaType.title),
        modifier = Modifier.focusRequester(actionFocus),
        endView = {
            Box(
                modifier = Modifier
            ) {
                Row(
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .padding(end = 16.dp)
                ) {
                    Text(
                        text = stringResource(currentPlaybackAction.title),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Icon(
                        imageVector = Icons.Default.ArrowDropDown,
                        tint = MaterialTheme.colorScheme.onSurface,
                        contentDescription = null
                    )
                }
                if (playbackActionsExpanded) CinemaMenu(
                    stringResource(R.string.default_playback_action), { playbackActionsExpanded = false }, actionFocus,
                ) { first ->
                    val entries = if (current.defaultPlaybackActionMediaType.allowPlayAll)
                        DefaultPlaybackAction.getEntriesWithSelection(currentPlaybackAction)
                    else DefaultPlaybackAction.getEntriesWithoutPlayAll(currentPlaybackAction)
                    entries.forEachIndexed { index, playbackAction ->
                        ItemOptionsLine(
                            stringResource(playbackAction.title), if (playbackAction.selected) R.drawable.ic_check else 0,
                            enabled = playbackAction.selected,
                            modifier = if (index == 0) Modifier.focusRequester(first) else Modifier,
                        ) {
                            current.defaultPlaybackActionMediaType.saveCurrentPlaybackAction(Settings.getInstance(context), playbackAction)
                            currentPlaybackAction = playbackAction
                            playbackActionsExpanded = false
                        }
                    }
                }
            }
        },
        onClick = { playbackActionsExpanded = !playbackActionsExpanded }
    )
}

@Composable
private fun VideoGroupingItem(
    current: MediaListEntry,
    inGrouping: Boolean,
    onClick: (MediaListEntry, VideoGroupingType) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val groupingFocus = remember { FocusRequester() }
    if (current in arrayOf(MediaListEntry.VIDEO, MediaListEntry.VIDEO_GROUPS, MediaListEntry.VIDEO_FOLDER) && !inGrouping) {
        DisplaySettingsLine(painterResource(R.drawable.ic_group_display), stringResource(R.string.video_min_group_length_title),
            modifier = Modifier.focusRequester(groupingFocus), endView = {
            Box(
                modifier = Modifier
            ) {
                Row(
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .padding(end = 16.dp)
                ) {
                    Text(
                        text = stringResource(
                            when (current) {
                                MediaListEntry.VIDEO_GROUPS -> R.string.video_min_group_length_name
                                MediaListEntry.VIDEO_FOLDER -> R.string.video_min_group_length_folder
                                else -> R.string.video_min_group_length_disable
                            }

                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Icon(
                        imageVector = Icons.Default.ArrowDropDown,
                        tint = MaterialTheme.colorScheme.onSurface,
                        contentDescription = null
                    )
                }
                if (expanded) CinemaMenu(stringResource(R.string.video_min_group_length_title), { expanded = false }, groupingFocus) { first ->
                    val choices = listOf(
                        Triple(MediaListEntry.VIDEO_GROUPS, VideoGroupingType.NAME, org.videolan.television.R.string.video_min_group_length_name),
                        Triple(MediaListEntry.VIDEO_FOLDER, VideoGroupingType.FOLDER, R.string.video_min_group_length_folder),
                        Triple(MediaListEntry.VIDEO, VideoGroupingType.NONE, R.string.video_min_group_length_disable),
                    )
                    choices.forEachIndexed { index, (choice, grouping, title) ->
                        ItemOptionsLine(
                            stringResource(title), if (current == choice) R.drawable.ic_check else 0,
                            enabled = current == choice,
                            modifier = if (index == 0) Modifier.focusRequester(first) else Modifier,
                        ) {
                            expanded = false
                            onClick(choice, grouping)
                        }
                    }
                }
            }
        }, onClick = { expanded = !expanded })
    }
}

@Composable
fun DisplaySettingsLine(
    painter: Painter, text: String, subtitle: String? = null, modifier: Modifier = Modifier,
    endView: @Composable (() -> Unit)? = null, checked: Boolean? = null, onClick: () -> Unit,
) {
    CinemaButton(
        onClick, modifier.fillMaxWidth().padding(horizontal = 8.dp).heightIn(min = 48.dp),
        contentAlignment = Alignment.CenterStart, focusStroke = 2.5.dp,
        selected = checked, role = if (checked == null) Role.Button else Role.Switch,
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painter, null, Modifier.padding(end = 12.dp).size(24.dp))
            Column(Modifier.weight(1f)) {
                Text(text)
                if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall)
            }
            if (checked != null) {
                Box(Modifier.padding(start = CinemaSwitchGeometry.LabelGapDp.dp)) {
                    CinemaSwitchIndicator(checked)
                }
            } else endView?.invoke()
        }
    }
}

fun Int.getSortItemDescriptor(isCurrentSort: Boolean) = when (this) {
    Medialibrary.TrackId -> SortItemDescriptor(this, R.string.sortby_track, R.string.ascending, R.string.descending, R.drawable.ic_sort_track, isCurrentSort)
    Medialibrary.SORT_ALPHA -> SortItemDescriptor(
        this,
        R.string.sortby_name,
        R.string.sort_alpha_asc,
        R.string.sort_alpha_desc,
        R.drawable.ic_sort_alpha,
        isCurrentSort
    )

    Medialibrary.SORT_FILENAME -> SortItemDescriptor(
        this,
        R.string.sortby_filename,
        R.string.sort_alpha_asc,
        R.string.sort_alpha_desc,
        R.drawable.ic_sort_filename,
        isCurrentSort
    )

    Medialibrary.SORT_ARTIST -> SortItemDescriptor(
        this,
        R.string.sortby_artist_name,
        R.string.sort_alpha_asc,
        R.string.sort_alpha_desc,
        R.drawable.ic_sort_artist,
        isCurrentSort
    )

    Medialibrary.SORT_DURATION -> SortItemDescriptor(
        this,
        R.string.sortby_length,
        R.string.sortby_length_asc,
        R.string.sortby_length_desc,
        R.drawable.ic_sort_length,
        isCurrentSort
    )

    Medialibrary.SORT_INSERTIONDATE -> SortItemDescriptor(
        this,
        R.string.sortby_date_insertion,
        R.string.sort_date_asc,
        R.string.sort_date_desc,
        R.drawable.ic_medialibrary_date,
        isCurrentSort
    )

    Medialibrary.SORT_LASTMODIFICATIONDATE -> SortItemDescriptor(
        this,
        R.string.sortby_date_last_modified,
        R.string.sort_date_asc,
        R.string.sort_date_desc,
        R.drawable.ic_medialibrary_scan,
        isCurrentSort
    )

    Medialibrary.SORT_ALBUM -> SortItemDescriptor(
        this,
        R.string.sortby_album_name,
        R.string.sort_alpha_asc,
        R.string.sort_alpha_desc,
        R.drawable.ic_sort_album,
        isCurrentSort
    )

    Medialibrary.SORT_RELEASEDATE -> SortItemDescriptor(
        this,
        R.string.sortby_date_release,
        R.string.sort_date_asc,
        R.string.sort_date_desc,
        R.drawable.ic_sort_date,
        isCurrentSort
    )

    Medialibrary.NbMedia -> SortItemDescriptor(
        this,
        R.string.sortby_number,
        R.string.sortby_number_asc,
        R.string.sortby_number_desc,
        R.drawable.ic_sort_number,
        isCurrentSort
    )
    else -> throw IllegalStateException("Unsupported sort: $this")
}


data class SortItemDescriptor(val sort: Int, val title: Int, val ascending: Int, val descending: Int, val icon: Int, val isCurrentSort: Boolean)

@Preview(device = "id:tv_1080p")
@Composable
private fun DisplaySettingsLinePreview() {
    VlcPreview {
        Column {
            DisplaySettingsLine(
                painter = painterResource(R.drawable.ic_view_list),
                text = "Display in list",
                onClick = {}
            )
            DisplaySettingsLine(
                painter = painterResource(R.drawable.ic_view_grid),
                text = "Display in grid",
                subtitle = "Currently showing grid",
                onClick = {}
            )
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun DisplaySettingsContentPreview() {
    MediaListEntry.ALBUMS.sorts = listOf(Medialibrary.SORT_ALPHA, Medialibrary.SORT_FILENAME)
    VlcPreview {
        DisplaySettingsContent(
            current = MediaListEntry.ALBUMS,
            inGrouping = false,
            onInCardChange = {},
            onShowAllArtistsChange = {},
            onOnlyFavsChange = {},
            onOnlyMultimediaChange = {},
            onShowHiddenFilesChange = {},
            onGroupingChange = { _, _ -> },
            onSortChange = { _, _ -> }
        )
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun DisplaySettingsContentVideoPreview() {
    VlcPreview {
        DisplaySettingsContent(
            current = MediaListEntry.VIDEO,
            inGrouping = false,
            onInCardChange = {},
            onShowAllArtistsChange = {},
            onOnlyFavsChange = {},
            onOnlyMultimediaChange = {},
            onShowHiddenFilesChange = {},
            onGroupingChange = { _, _ -> },
            onSortChange = { _, _ -> }
        )
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun DisplaySettingsContentBrowserPreview() {
    VlcPreview {
        DisplaySettingsContent(
            current = MediaListEntry.BROWSER,
            inGrouping = false,
            onInCardChange = {},
            onShowAllArtistsChange = {},
            onOnlyFavsChange = {},
            onOnlyMultimediaChange = {},
            onShowHiddenFilesChange = {},
            onGroupingChange = { _, _ -> },
            onSortChange = { _, _ -> }
        )
    }
}
