/*
 * ************************************************************************
 *  ColorPickerScreen.kt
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

import androidx.compose.ui.input.key.Key
import org.videolan.television.ui.compose.composable.components.cinemaRowEdge
import org.videolan.television.ui.compose.composable.components.CinemaButton
import org.videolan.television.ui.compose.composable.components.ColorPreview
import org.videolan.television.ui.compose.composable.components.colorPickerItem
import org.videolan.television.ui.compose.composable.lists.LeanbackNativeRows
import org.videolan.television.ui.compose.composable.lists.rememberCinemaVerticalSelection
import org.videolan.television.ui.compose.composable.lists.tryCinemaFocus
import org.videolan.television.ui.compose.composable.lists.onShelfDpad
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.videolan.television.R
import org.videolan.television.ui.compose.theme.VlcTVTheme
import org.videolan.television.viewmodel.ColorPickerViewModel

@Composable
fun ColorPickerScreen(
    viewModel: ColorPickerViewModel,
    onOk: (Int) -> Unit,
    onCancel: () -> Unit
) {
    val colors by viewModel.colors.collectAsStateWithLifecycle()
    val selectedHueIndex by viewModel.selectedHueIndex.collectAsStateWithLifecycle()
    val selectedVariantIndex by viewModel.selectedVariantIndex.collectAsStateWithLifecycle()
    val title by viewModel.title.collectAsStateWithLifecycle()
    val initialColor by viewModel.initialColor.collectAsStateWithLifecycle()

    ColorPickerContent(
        title = title,
        colors = colors,
        selectedHueIndex = selectedHueIndex,
        selectedVariantIndex = selectedVariantIndex,
        initialColor = initialColor,
        onHueSelected = viewModel::selectHue,
        onVariantSelected = viewModel::selectVariant,
        getVariantColor = viewModel::getVariantColor,
        onOk = onOk,
        onCancel = onCancel
    )
}

@Composable
fun ColorPickerContent(
    title: String,
    colors: List<Int>,
    selectedHueIndex: Int,
    selectedVariantIndex: Int,
    initialColor: Int,
    onHueSelected: (Int) -> Unit,
    onVariantSelected: (Int) -> Unit,
    getVariantColor: (Int, Int) -> Int,
    onOk: (Int) -> Unit,
    onCancel: () -> Unit
) {
    val selection = rememberCinemaVerticalSelection()
    val confirm = remember { FocusRequester() }
    val cancel = remember { FocusRequester() }
    val baseColor = colors.getOrNull(selectedHueIndex)
    val currentColor = baseColor?.let { getVariantColor(it, selectedVariantIndex) } ?: initialColor
    val rows = remember(colors, selectedHueIndex, selectedVariantIndex, baseColor, getVariantColor) {
        colors.mapIndexed { index, color -> colorPickerItem("hue:$index", color, index == selectedHueIndex) } +
            if (baseColor == null) emptyList() else (0 until 20).map { index ->
                colorPickerItem("variant:$index", getVariantColor(baseColor, index), index == selectedVariantIndex)
            }
    }
    var initialFocusDone by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(colors.isNotEmpty(), selectedHueIndex) {
        if (colors.isEmpty() || initialFocusDone) return@LaunchedEffect
        selection.select("hue:$selectedHueIndex", selectedHueIndex)
        withFrameNanos { }
        initialFocusDone = selection.requestFocus()
        if (!initialFocusDone) selection.enter()
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Text(
            text = title,
            fontSize = 22.sp,
            modifier = Modifier.padding(start = 8.dp, bottom = 16.dp),
            color = Color.White
        )

        LeanbackNativeRows(
            rows, selection, Modifier.weight(1f), columns = 20, square = true,
            verticalGap = 3.dp, inset = 6.dp,
            down = confirm::tryCinemaFocus, fallback = confirm::tryCinemaFocus,
            onFocus = { focused -> if (focused) initialFocusDone = true },
            onClick = { key ->
                val index = key.substringAfter(':').toInt()
                if (key.startsWith("hue:")) onHueSelected(index) else onVariantSelected(index)
            },
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End
        ) {
            Text(text = stringResource(id = R.string.previous_color), color = Color.White)
            Spacer(modifier = Modifier.width(8.dp))
            ColorPreview(initialColor, Modifier.size(48.dp))
            Spacer(modifier = Modifier.width(16.dp))
            ColorPreview(currentColor, Modifier.size(48.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(text = stringResource(id = R.string.new_color), color = Color.White)

            Spacer(modifier = Modifier.weight(1f))

            CinemaButton(onCancel, Modifier.focusRequester(cancel).cinemaRowEdge(0, 1, blockDown = true).onShelfDpad(Key.DirectionUp, selection::enter)) {
                Text(stringResource(R.string.cancel), Modifier.padding(horizontal = 20.dp, vertical = 10.dp))
            }
            Spacer(modifier = Modifier.width(8.dp))
            CinemaButton(
                { onOk(currentColor) },
                Modifier.focusRequester(confirm).cinemaRowEdge(1, 1, blockDown = true).onShelfDpad(Key.DirectionUp, selection::enter),
                primary = true,
            ) {
                Text(stringResource(R.string.ok), Modifier.padding(horizontal = 20.dp, vertical = 10.dp))
            }

        }
    }
}

@Preview(widthDp = 1280, heightDp = 720)
@Composable
private fun ColorPickerScreenPreview() {
    VlcTVTheme {
        ColorPickerContent(
            title = "Subtitle color",
            colors = List(100) { android.graphics.Color.HSVToColor(floatArrayOf(3.6f * it, 1f, 1f)) },
            selectedHueIndex = 5,
            selectedVariantIndex = 10,
            initialColor = android.graphics.Color.RED,
            onHueSelected = {},
            onVariantSelected = {},
            getVariantColor = { c, i -> c },
            onOk = {},
            onCancel = {}
        )
    }
}
