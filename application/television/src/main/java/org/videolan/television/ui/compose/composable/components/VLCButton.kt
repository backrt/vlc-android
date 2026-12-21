/*
 * ************************************************************************
 *  VLCButton.kt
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

import org.videolan.television.ui.compose.theme.CinemaFocusRim
import org.videolan.television.ui.compose.theme.CinemaControlFocusStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import org.videolan.television.R
import org.videolan.television.ui.compose.theme.CinemaFocusTop
import org.videolan.television.ui.compose.theme.CinemaFocusBottom
import org.videolan.television.ui.compose.theme.CinemaFocusInk
import org.videolan.television.ui.compose.theme.CinemaGlass
import org.videolan.television.ui.compose.utils.VlcPreview

/**
 * Button with an ivory focus fill
 * @param icon optional icon, shown before the text. The text describes it
 * @param text the button text
 */
@Composable
fun VLCButton(icon: Int?, text: Int, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Button(
        colors = ButtonDefaults.buttonColors(
            containerColor = Color.Transparent,
            contentColor = if (focused) CinemaFocusInk else MaterialTheme.colorScheme.onSurface.copy(alpha = .72f)
        ),
        onClick = onClick,
        modifier = modifier
            .padding(8.dp)
            .onFocusChanged { focused = it.isFocused }
            .then(if (focused) Modifier.background(Brush.verticalGradient(listOf(CinemaFocusTop, CinemaFocusBottom)), CircleShape)
            else Modifier.background(CinemaGlass, CircleShape))
            .then(if (focused) Modifier.border(CinemaControlFocusStroke, CinemaFocusRim, CircleShape) else Modifier)
    ) {
        if (icon != null) Icon(
            painter = painterResource(icon),
            contentDescription = null,
            modifier = Modifier
                .width(24.dp)
                .height(24.dp)
                .align(Alignment.CenterVertically)
        )
        Text(
            text = stringResource(text),
            modifier = Modifier
                .padding(8.dp)
        )
    }
}

@Preview
@Composable
private fun VLCButtonPreview() {
    VlcPreview {
        VLCButton(
            icon = R.drawable.ic_medialibrary_scan,
            text = R.string.button_medialibrary_preferences,
            onClick = {}
        )
    }
}
