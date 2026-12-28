package org.videolan.television.ui.nativeview

import android.app.Activity
import android.app.Dialog
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.annotation.StringRes
import org.videolan.medialibrary.interfaces.Medialibrary
import org.videolan.vlc.R

internal object DisplaySettings {
    data class Toggle(@StringRes val label: Int, val checked: Boolean, val onChange: (Boolean) -> Unit)
    data class Choice(@StringRes val label: Int, val options: List<Int>, val selected: Int, val onSelect: (Int) -> Unit)

    fun show(
        activity: Activity,
        origin: View,
        sorts: List<Int>,
        sort: Int,
        descending: Boolean,
        toggles: List<Toggle> = emptyList(),
        @StringRes title: Int = R.string.display_settings,
        choices: List<Choice> = emptyList(),
        onSort: (Int, Boolean) -> Unit,
    ): Dialog = CinemaOptionsDialog.show(activity, activity.getString(title), origin::requestCinemaNativeFocus) { dialog, column ->
        val sortControls = mutableListOf<Pair<Pair<Int, Boolean>, View>>()
        fun markSort(value: Int, reverse: Boolean) {
            val selected = if (value == Medialibrary.SORT_DEFAULT) Medialibrary.SORT_ALPHA else value
            sortControls.forEach { (key, button) ->
                button.isActivated = key.first == selected && key.second == reverse
                button.isSelected = button.isActivated
            }
        }

        sorts.forEach { value ->
            val item = value.getSortItemDescriptor(false)
            val row = LinearLayout(activity).apply { gravity = Gravity.CENTER_VERTICAL }
            row.addView(activity.cinemaText(activity.getString(item.title)), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            listOf(false to item.ascending, true to item.descending).forEach { (reverse, label) ->
                val button = activity.cinemaButton(activity.getString(label)) {
                    markSort(value, reverse)
                    onSort(value, reverse)
                }
                button.contentDescription = activity.getString(item.title) + ", " + activity.getString(label)
                row.addView(button, LinearLayout.LayoutParams(0, activity.dp(40), 1f).apply { marginStart = activity.dp(6) })
                sortControls += (value to reverse) to button
            }
            column.addCinemaOption(row)
        }
        markSort(sort, descending)

        toggles.forEach { setting ->
            var checked = setting.checked
            val label = activity.getString(setting.label)
            val button = activity.cinemaOption(label) { }
            fun showChecked() {
                button.text = label + if (checked) "  ✓" else ""
                button.isActivated = checked
                button.isSelected = checked
            }
            showChecked()
            button.setOnClickListener {
                checked = !checked
                showChecked()
                setting.onChange(checked)
            }
            column.addCinemaOption(button)
        }
        choices.forEach { choice ->
            column.addCinemaOption(activity.cinemaText(activity.getString(choice.label), 16f, CinemaStyle.Muted))
            val controls = mutableMapOf<Int, View>()
            fun select(index: Int) {
                controls.forEach { (key, button) ->
                    button.isActivated = key == index
                    button.isSelected = key == index
                }
            }
            choice.options.chunked(2).forEachIndexed { rowIndex, options ->
                val row = LinearLayout(activity)
                options.forEachIndexed { columnIndex, label ->
                    val index = rowIndex * 2 + columnIndex
                    val button = activity.cinemaButton(activity.getString(label)) {
                        select(index)
                        choice.onSelect(index)
                    }
                    controls[index] = button
                    row.addView(button, LinearLayout.LayoutParams(0, activity.dp(40), 1f).apply {
                        if (columnIndex > 0) marginStart = activity.dp(6)
                    })
                }
                column.addCinemaOption(row)
            }
            select(choice.selected)
        }
        val close = activity.cinemaButton(activity.getString(R.string.close)) { dialog.dismiss() }
        column.addCinemaOption(close)
        (sortControls.firstOrNull { it.second.isActivated }?.second ?: sortControls.firstOrNull()?.second ?: close).requestFocus()
    }
}
