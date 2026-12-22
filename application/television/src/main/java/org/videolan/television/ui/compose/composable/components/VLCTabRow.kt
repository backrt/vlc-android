/*
 * ************************************************************************
 *  VLCTabRow.kt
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

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import org.videolan.television.ui.compose.theme.WhiteTransparent10
import org.videolan.television.ui.compose.utils.VlcPreview

@Composable
internal fun VLCTabRow(
    labels: List<String>,
    selectedTabIndex: Int,
    modifier: Modifier = Modifier,
    entryFocus: FocusRequester? = null,
    forceFocus: Boolean = false,
    containerColor: Color = Color.Transparent,
    onEnterContent: (() -> Boolean)? = null,
    onSelected: (Int) -> Unit,
) {
    val selection = rememberCinemaTabSelection(selectedTabIndex, onSelected, onEnterContent)
    val focusRequesters = remember(labels.size) { List(labels.size) { FocusRequester() } }
    if (forceFocus) {
        LaunchedEffect(focusRequesters) {
            focusRequesters.getOrNull(selectedTabIndex)?.requestFocus()
        }
    }

    Row(
        modifier.background(containerColor, CircleShape)
            .padding(horizontal = 6.dp, vertical = 3.dp)
            .preferTabOnEnter(focusRequesters.getOrNull(selectedTabIndex))
            .selectableGroup()
            .focusGroup(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        labels.forEachIndexed { index, label ->
            CinemaTab(
                selected = selectedTabIndex == index,
                modifier = Modifier.tabItemFocus(focusRequesters[index], entryFocus.takeIf { index == selectedTabIndex })
                    .cinemaRowEdge(index, labels.lastIndex)
                    .cinemaTabKeys(selection, index, Key.DirectionDown, onEnterContent),
                onFocus = { selection.onFocus(index, it) },
                onClick = { selection.commit(index) },
            ) {
                Text(
                    label,
                    Modifier.padding(horizontal = 14.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Preview(device = "id:tv_1080p", showBackground = true, backgroundColor = 0xFF090709)
@Composable
private fun VLCTabRowPreview() {
    var selected by remember { mutableIntStateOf(0) }
    VlcPreview {
        VLCTabRow(
            labels = listOf("Video", "Audio", "Browse", "Playlists"),
            selectedTabIndex = selected,
            containerColor = WhiteTransparent10,
            onSelected = { selected = it },
        )
    }
}
