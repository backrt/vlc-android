/*
 * ************************************************************************
 *  ColorPickerActivity.kt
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

package org.videolan.television.ui

import org.videolan.vlc.gui.tv.infuse.InfuseSurfaceDrawables
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import androidx.activity.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import org.videolan.television.R
import org.videolan.television.ui.nativeview.CinemaNativeRow
import org.videolan.television.ui.nativeview.CinemaNativeRowsView
import org.videolan.television.ui.nativeview.CinemaStyle
import org.videolan.television.ui.nativeview.CinemaToolPage
import org.videolan.television.ui.nativeview.CinemaVerticalSelection
import org.videolan.television.ui.nativeview.infuseButton
import org.videolan.television.ui.nativeview.cinemaText
import org.videolan.television.ui.nativeview.dp
import org.videolan.television.ui.nativeview.routeToolDirections
import org.videolan.television.viewmodel.ColorPickerViewModel
import org.videolan.vlc.gui.view.TvEdgeDirection

const val COLOR_PICKER_SELECTED_COLOR = "color_picker_selected_color"
const val COLOR_PICKER_TITLE = "color_picker_title"
internal const val COLOR_PICKER_DEFAULT_COLOR = "color_picker_default_color"
private const val PALETTE_COLUMNS = 20
private const val PALETTE_ROWS = 6

@AndroidEntryPoint
class ColorPickerActivity : TvAutoSizeActivity() {
    private val viewModel: ColorPickerViewModel by viewModels()
    private lateinit var grid: CinemaNativeRowsView
    private val focus = CinemaVerticalSelection()
    private var needsInitialFocus = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val title = intent.getStringExtra(COLOR_PICKER_TITLE) ?: getString(R.string.subtitles_color)
        val previous = intent.getIntExtra(COLOR_PICKER_SELECTED_COLOR, Color.BLACK)
        val defaultColor = intent.getIntExtra(COLOR_PICKER_DEFAULT_COLOR, previous)
        viewModel.initState(previous, savedInstanceState?.getInt(COLOR_PICKER_SELECTED_COLOR) ?: previous)
        setResult(RESULT_CANCELED)

        val page = CinemaToolPage(this, title)
        grid = CinemaNativeRowsView(this)
        val currentSwatch = View(this)
        val currentLabel = cinemaText(size = 14f, color = CinemaStyle.Muted).apply { maxLines = 2 }
        val actions = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = InfuseSurfaceDrawables(context).groupedPanel()
            clipChildren = false
            val inset = dp(10)
            setPaddingRelative(inset, inset, inset, inset)
        }
        val reset = infuseButton(getText(R.string.tv_tool_restore_default)) { viewModel.selectExact(defaultColor) }
        val cancel = infuseButton(getText(R.string.cancel), onClick = ::finish)
        val confirm = infuseButton(getText(R.string.ok), primary = true) {
            setResult(RESULT_OK, Intent().putExtra(COLOR_PICKER_SELECTED_COLOR, viewModel.getSelectedColor()))
            finish()
        }
        addPreview(actions, View(this).apply { background = CinemaStyle.solid(context, previous, 9f) },
            cinemaText(previewLabel(R.string.previous_color, previous), 14f, CinemaStyle.Muted).apply { maxLines = 2 })
        addPreview(actions, currentSwatch, currentLabel)
        actions.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        listOf(reset, cancel, confirm).forEach { button ->
            actions.addView(button, LinearLayout.LayoutParams(WRAP_CONTENT, dp(42)).apply { marginStart = dp(8) })
            button.routeToolDirections { it == TvEdgeDirection.Up && focus.enter() }
        }
        page.back.routeToolDirections { it == TvEdgeDirection.Down && focus.enter() }
        grid.onTop = page.back::requestFocus
        grid.onBottom = confirm::requestFocus
        grid.onClick = { key ->
            val index = key.substringAfter(':').toInt()
            if (key.startsWith("hue:")) viewModel.selectHue(index) else viewModel.selectVariant(index)
        }
        grid.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            val width = right - left
            val height = bottom - top
            if (width != oldRight - oldLeft || height != oldBottom - oldTop) {
                val cell = (width / PALETTE_COLUMNS).coerceAtLeast(1)
                grid.configure(PALETTE_COLUMNS, cell, 0, 0, 0, 0)
                val contentHeight = height - grid.paddingTop - grid.paddingBottom
                grid.sizeCells(cell, (contentHeight / PALETTE_ROWS).coerceIn(1, cell), focusableBounds = false)
            }
        }
        page.addView(grid, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        page.addView(actions, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(12) })
        setContentView(page)

        val hue = viewModel.selection.value.hue
        focus.select("hue:$hue", hue)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.selection.collect { selected ->
                    val base = viewModel.colors[selected.hue]
                    val rows = viewModel.colors.mapIndexed { index, color -> swatch("hue:$index", color, index == selected.hue) } +
                        List(PALETTE_COLUMNS) { index ->
                            swatch("variant:$index", viewModel.getVariantColor(base, index), index == selected.variant)
                        }
                    grid.update(rows, focus)
                    val color = viewModel.getSelectedColor()
                    currentSwatch.background = CinemaStyle.solid(this@ColorPickerActivity, color, 9f)
                    currentLabel.text = previewLabel(R.string.new_color, color)
                    focusPalette()
                }
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && ::grid.isInitialized) grid.post(::focusPalette)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(COLOR_PICKER_SELECTED_COLOR, viewModel.getSelectedColor())
    }

    override fun onDestroy() {
        if (::grid.isInitialized) grid.release()
        super.onDestroy()
    }

    private fun focusPalette() {
        if (needsInitialFocus && focus.enter()) needsInitialFocus = false
    }

    private fun addPreview(row: LinearLayout, swatch: View, label: View) {
        row.addView(swatch, LinearLayout.LayoutParams(dp(38), dp(38)))
        row.addView(label, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
            marginStart = dp(7)
            marginEnd = dp(16)
        })
    }

    private fun previewLabel(label: Int, color: Int) = "${getString(label)}\n${colorCode(color)}"

    private fun swatch(key: String, color: Int, selected: Boolean) =
        CinemaNativeRow(key, colorCode(color), swatch = color, highlighted = selected)
}

internal fun colorCode(color: Int): String = "#" + color.toUInt().toString(16).padStart(8, '0').uppercase().let {
    if (it.startsWith("FF")) it.substring(2) else it
}
