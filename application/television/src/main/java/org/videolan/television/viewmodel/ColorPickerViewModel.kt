/*
 * ************************************************************************
 *  ColorPickerViewModel.kt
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

package org.videolan.television.viewmodel

import android.graphics.Color
import androidx.annotation.ColorInt
import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class ColorPickerViewModel @Inject constructor() : ViewModel() {
    // Existing preferences and restored defaults may contain any ARGB value, including alpha.
    private var selection: Int? = null
    val selectedColor: Int get() = selection ?: Color.BLACK

    fun initState(@ColorInt color: Int) {
        if (selection == null) selection = color
    }

    fun select(@ColorInt color: Int) {
        selection = color
    }

    companion object {
        const val COLUMNS = 8
        val colors = listOf(
            // Recommended
            0xFFFFFF, 0xFFD60A, 0xF59E0B, 0xFB7185, 0x38BDF8, 0x34D399, 0xCBD5E1, 0x0F172A,
            // Red, orange, gold, green, cyan, blue, indigo and neutral, light to dark.
            0xFECACA, 0xFED7AA, 0xFEF08A, 0xBBF7D0, 0xA5F3FC, 0xBFDBFE, 0xDDD6FE, 0xF1F5F9,
            0xF87171, 0xFB923C, 0xFACC15, 0x4ADE80, 0x22D3EE, 0x60A5FA, 0xA78BFA, 0x94A3B8,
            0xDC2626, 0xEA580C, 0xCA8A04, 0x16A34A, 0x0891B2, 0x2563EB, 0x7C3AED, 0x475569,
            0x7F1D1D, 0x7C2D12, 0x713F12, 0x14532D, 0x164E63, 0x1E3A8A, 0x4C1D95, 0x000000,
        ).map { Color.BLACK or it }
    }
}
