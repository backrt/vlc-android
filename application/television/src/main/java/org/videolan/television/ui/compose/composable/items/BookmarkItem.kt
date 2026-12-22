/*
 * ************************************************************************
 *  BookmarkItem.kt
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

package org.videolan.television.ui.compose.composable.items

import org.videolan.television.ui.compose.composable.components.CinemaButton
import androidx.compose.ui.text.style.TextOverflow
import org.videolan.television.ui.compose.theme.CinemaTextMuted
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import org.videolan.television.ui.compose.composable.components.CinemaMenu
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.viewmodel.compose.viewModel
import org.videolan.medialibrary.Tools
import org.videolan.medialibrary.interfaces.media.Bookmark
import org.videolan.medialibrary.stubs.StubBookmark
import org.videolan.television.ui.compose.composable.components.ItemOptionsLine
import org.videolan.television.ui.compose.composable.components.LabeledIconButton
import org.videolan.television.ui.compose.utils.VlcPreview
import org.videolan.vlc.R
import org.videolan.vlc.gui.dialogs.RenameDialog
import org.videolan.vlc.viewmodels.BookmarkModel

@Composable
fun BookmarkItem(bookmark: Bookmark, bookmarkModel: BookmarkModel = viewModel()) {
    val activity = LocalActivity.current
    BookmarkItem(
        bookmark = bookmark,
        onBookmarkClick = { bookmarkModel.service?.setTime(bookmark.time) },
        onRenameClick = { RenameDialog.newInstance(bookmark).show((activity as FragmentActivity).supportFragmentManager, "sleep") },
        onDeleteClick = { bookmarkModel.delete(bookmark) }
    )
}

@Composable
fun BookmarkItem(
    bookmark: Bookmark,
    onBookmarkClick: () -> Unit,
    onRenameClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        CinemaButton(
            onClick = onBookmarkClick, modifier = Modifier.weight(1f).padding(horizontal = 5.dp),
            radius = 12.dp, focusStroke = 2.5.dp, contentAlignment = Alignment.CenterStart,
        ) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                Text(bookmark.title.orEmpty(), maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleSmall)
                Text(Tools.millisToString(bookmark.time), style = MaterialTheme.typography.bodyMedium, color = CinemaTextMuted)
            }
        }
        val more = remember { FocusRequester() }
        Box {
            LabeledIconButton(
                stringResource(R.string.more_actions),
                painterResource = painterResource(R.drawable.ic_more),
                modifier = Modifier.focusRequester(more),
                onClick = { expanded = true },
            )
            if (expanded) CinemaMenu(bookmark.title.orEmpty(), { expanded = false }, restoreFocus = more) { first ->
                ItemOptionsLine(stringResource(R.string.rename), R.drawable.ic_edit, modifier = Modifier.focusRequester(first)) {
                    expanded = false
                    onRenameClick()
                }
                ItemOptionsLine(stringResource(R.string.delete), R.drawable.ic_delete) {
                    expanded = false
                    onDeleteClick()
                }
            }
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun BookmarkItemPreview() {
    VlcPreview {
        BookmarkItem(
            bookmark = StubBookmark(1, "My Bookmark", "Description", 1, 120000L),
            onBookmarkClick = {},
            onRenameClick = {},
            onDeleteClick = {}
        )
    }
}
