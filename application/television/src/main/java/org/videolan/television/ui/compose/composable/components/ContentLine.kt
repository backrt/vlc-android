/*
 * ************************************************************************
 *  ContentLine.kt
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

import org.videolan.television.ui.compose.composable.lists.CinemaNativeShelf
import org.videolan.television.ui.compose.composable.lists.catalogCard
import org.videolan.television.ui.compose.composable.lists.catalogArtwork
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.television.ui.compose.utils.homeMediaKey
import org.videolan.vlc.util.MediaListEntry

@Composable
internal fun contentLine(
    items: List<MediaLibraryItem>?,
    entry: MediaListEntry,
    title: String,
    onOptions: (MediaLibraryItem, Int, MediaListEntry) -> Unit,
    onItemClick: (MediaLibraryItem, Int) -> Unit,
    onTitleClick: (() -> Unit)? = null,
): CinemaNativeShelf {
    val context = LocalContext.current
    val entries = remember(items) {
        val occurrences = mutableMapOf<String, Int>()
        items.orEmpty().mapIndexed { index, item ->
            val key = item.homeMediaKey()
            val occurrence = occurrences.getOrDefault(key, 0)
            occurrences[key] = occurrence + 1
            "$key:$occurrence" to IndexedValue(index, item)
        }.toMap()
    }
    val cards = remember(entries, context) {
        entries.map { (key, indexed) ->
            indexed.value.catalogCard(context, wide = false, sourceKey = key).copy(width = 148.dp)
        }
    }
    return CinemaNativeShelf(
        key = entry.name, title = title, cards = cards, artworkHeight = 148.dp,
        loadArtwork = { card -> entries[card.key]?.value?.catalogArtwork(wide = false) },
        onOptions = { key, _ ->
            entries[key]?.let { onOptions(it.value, it.index, entry) } != null
        },
        onDetails = { key, released ->
            entries[key]?.value?.let { openCinemaDetails(context, it, released) } == true
        },
        onTitleClick = onTitleClick,
        onOpen = { key -> entries[key]?.let { onItemClick(it.value, it.index) } },
    )
}
