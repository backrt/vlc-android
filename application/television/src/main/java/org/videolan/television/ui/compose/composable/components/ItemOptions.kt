/*
 * ************************************************************************
 *  ItemOptions.kt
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

package org.videolan.television.ui.compose.composable.components

import androidx.compose.ui.text.style.TextOverflow
import androidx.activity.compose.LocalActivity
import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.television.ui.MediaInfoActivity
import org.videolan.television.ui.compose.utils.VlcPreview
import org.videolan.television.viewmodel.CtxClickListener
import org.videolan.television.viewmodel.CtxMenuContext
import org.videolan.television.viewmodel.MainActivityViewModel
import org.videolan.vlc.R
import org.videolan.vlc.gui.dialogs.CtxMenuItem
import org.videolan.vlc.gui.dialogs.Simple
import org.videolan.vlc.util.ContextOption
import org.videolan.vlc.util.MediaListEntry

/**
 * State of the list containing the items, used to compute their context menu. Provided by the lists.
 */
val LocalCtxMenuContext = compositionLocalOf { CtxMenuContext() }

private val detailsItemTypes = setOf(
    MediaLibraryItem.TYPE_MEDIA, MediaLibraryItem.TYPE_ARTIST, MediaLibraryItem.TYPE_ALBUM,
    MediaLibraryItem.TYPE_GENRE, MediaLibraryItem.TYPE_PLAYLIST
)

/**
 * The remote's Y and Play/Pause keys open the details of the focused [item], like the former TV browse screens.
 * Items without details (not in the media library, other types) let the keys through.
 */
fun Modifier.openDetailsOnKey(item: MediaLibraryItem): Modifier = composed {
    val context = LocalContext.current
    onKeyEvent { event ->
        if (event.key != Key.ButtonY && event.key != Key.MediaPlayPause) return@onKeyEvent false
        openCinemaDetails(context, item, event.type == KeyEventType.KeyUp)
    }
}

internal fun MediaLibraryItem.hasCinemaDetails() = id > 0L && itemType in detailsItemTypes

internal fun openCinemaDetails(context: Context, item: MediaLibraryItem, released: Boolean): Boolean {
    if (!item.hasCinemaDetails()) return false
    if (released) MediaInfoActivity.start(context, item.id, item.itemType)
    return true
}

/**
 * Handles the context menu clicks of the [entry] lists while in the composition.
 * The listener is removed when leaving the composition, so that it never outlives the screen.
 */
@Composable
fun CtxClickListenerEffect(mainActivityViewModel: MainActivityViewModel?, entry: MediaListEntry, listener: CtxClickListener) {
    val currentListener by rememberUpdatedState(listener)
    DisposableEffect(mainActivityViewModel, entry) {
        val registered: CtxClickListener = { item, position, ctxMenuItem -> currentListener(item, position, ctxMenuItem) }
        mainActivityViewModel?.addCtxClickListener(entry, registered)
        onDispose { mainActivityViewModel?.removeCtxClickListener(entry, registered) }
    }
}

@Composable
fun ItemOptions(item: MediaLibraryItem, position: Int, entry: MediaListEntry, onDismiss: () -> Unit, mainActivityViewModel: MainActivityViewModel? = if (LocalInspectionMode.current) null else hiltViewModel()) {
    val activity = LocalActivity.current
    val items = mainActivityViewModel?.getFlags(activity!!, entry, item, LocalCtxMenuContext.current) ?: return
    ItemOptions(
        title = item.title,
        items = items,
        onDismiss = onDismiss,
        onItemClick = { ctxMenuItem ->
            mainActivityViewModel.onCtxClick(entry, item, position, ctxMenuItem)
            onDismiss()
        }
    )
}

@Composable
internal fun PlaybackItemOptions(
    item: MediaLibraryItem,
    onDismiss: () -> Unit,
    onPlay: (() -> Unit)?,
    onNext: (() -> Unit)?,
    onAppend: (() -> Unit)?,
    onDetails: (() -> Unit)? = null,
    onRemoveHistory: (() -> Unit)? = null,
) {
    val actions = linkedMapOf<CtxMenuItem, () -> Unit>()
    if (onPlay != null) actions[Simple(ContextOption.CTX_PLAY, stringResource(R.string.play), R.drawable.ic_play)] = onPlay
    if (onNext != null) actions[Simple(ContextOption.CTX_PLAY_NEXT, stringResource(R.string.insert_next), R.drawable.ic_play_next)] = onNext
    if (onAppend != null) actions[Simple(ContextOption.CTX_APPEND, stringResource(R.string.append), R.drawable.ic_play_append)] = onAppend
    if (onDetails != null) actions[Simple(ContextOption.CTX_INFORMATION, stringResource(R.string.info), R.drawable.ic_information)] = onDetails
    if (onRemoveHistory != null) actions[Simple(ContextOption.CTX_DELETE, stringResource(R.string.remove_from_history), R.drawable.ic_delete)] = onRemoveHistory
    ItemOptions(item.title.orEmpty(), actions.keys.toList(), onDismiss) { action ->
        onDismiss()
        actions.getValue(action).invoke()
    }
}

@Composable
fun ItemOptions(
    title: String,
    items: List<CtxMenuItem>,
    onDismiss: () -> Unit,
    onItemClick: (CtxMenuItem) -> Unit
) {
    CinemaMenu(title, onDismiss) { first ->
        if (items.isEmpty()) {
            CinemaDialogAction(stringResource(R.string.close), onDismiss, Modifier.focusRequester(first))
        } else items.forEachIndexed { index, action ->
            ItemOptionsLine(action.title, action.icon, modifier = if (index == 0) Modifier.focusRequester(first) else Modifier) {
                onItemClick(action)
            }
        }
    }
}

@Composable
fun ItemOptionsContent(
    title: String,
    items: List<CtxMenuItem>,
    onItemClick: (CtxMenuItem) -> Unit
) {
    Text(
        title,
        maxLines = 2, overflow = TextOverflow.Ellipsis,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .widthIn(0.dp, 250.dp)
            .padding(horizontal = 16.dp, vertical = 4.dp)
    )

    val firstAction = remember { FocusRequester() }
    items.forEachIndexed { index, action ->
        val modifier = if (index == 0) Modifier.focusRequester(firstAction) else Modifier
        ItemOptionsLine(action.title, action.icon, modifier = modifier) {
            onItemClick(action)
        }
    }
    if (items.isNotEmpty()) LaunchedEffect(Unit) { firstAction.requestFocus() }
}

@Composable
fun ItemOptionsLine(title: String, icon: Int, enabled: Boolean? = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    CinemaButton(
        onClick, modifier.fillMaxWidth().heightIn(min = 40.dp).padding(horizontal = 6.dp),
        selected = true.takeIf { enabled == true }, radius = 12.dp, contentAlignment = Alignment.CenterStart, focusStroke = 2.5.dp,
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != 0) Image(
                painterResource(icon), null, Modifier.size(22.dp),
                colorFilter = ColorFilter.tint(LocalContentColor.current),
            )
            Text(title)
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun ItemOptionsPreview() {
    VlcPreview {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Surface(
                shape = MaterialTheme.shapes.extraSmall,
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 3.dp,
                shadowElevation = 3.dp
            ) {
                Column(modifier = Modifier.widthIn(min = 200.dp)) {
                    ItemOptionsContent(
                        title = "Item Title",
                        items = listOf(
                            Simple(ContextOption.CTX_PLAY, "Play", R.drawable.ic_play),
                            Simple(ContextOption.CTX_APPEND, "Append", R.drawable.ic_play_append),
                            Simple(ContextOption.CTX_DELETE, "Delete", R.drawable.ic_trash)
                        ),
                        onItemClick = {}
                    )
                }
            }
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun ItemOptionsLinePreview() {
    VlcPreview {
        ItemOptionsLine(
            title = "Option Title",
            icon = R.drawable.ic_play,
            enabled = true,
            onClick = {}
        )
    }
}
