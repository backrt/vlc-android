/*
 * ************************************************************************
 *  ColorPickerItem.kt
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

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import java.util.Locale
import org.videolan.television.ui.compose.composable.lists.CinemaNativeRow

internal fun colorPickerItem(key: String, color: Int, selected: Boolean): CinemaNativeRow =
    CinemaNativeRow(
        key, String.format(Locale.ROOT, "#%06X", color and 0xFFFFFF),
        swatch = color, highlighted = selected,
    )

@Composable
internal fun ColorPreview(color: Int, modifier: Modifier = Modifier) {
    Box(modifier.background(Color(color), CircleShape))
}
