package org.videolan.television.ui.nativeview

import android.app.Activity
import android.app.Dialog
import android.view.View
import androidx.annotation.StringRes
import org.videolan.medialibrary.interfaces.Medialibrary
import org.videolan.vlc.R
import org.videolan.vlc.gui.applyTvModalAction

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
    ): Dialog {
        lateinit var close: View
        return CinemaOptionsDialog.show(activity, activity.getString(title), origin::requestCinemaNativeFocus, footer = { dialog ->
            activity.cinemaButton(activity.getString(R.string.close), onClick = dialog::dismiss).apply {
                applyTvModalAction()
                close = this
            }
        }) { _, column ->
            val sortControls = mutableListOf<Pair<Pair<Int, Boolean>, View>>()
            fun markSort(value: Int, reverse: Boolean) {
                val selected = if (value == Medialibrary.SORT_DEFAULT) Medialibrary.SORT_ALPHA else value
                sortControls.forEach { (key, button) ->
                    button.isSelected = key.first == selected && key.second == reverse
                }
            }

            sorts.forEach { value ->
                val item = value.getSortItemDescriptor(false)
                listOf(false to item.ascending, true to item.descending).forEach { (reverse, label) ->
                    val sortLabel = activity.getString(item.title) + " · " + activity.getString(label)
                    val button = activity.cinemaOption(sortLabel) {
                        markSort(value, reverse)
                        onSort(value, reverse)
                    }
                    column.addCinemaOption(button)
                    sortControls += (value to reverse) to button
                }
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
                column.addCinemaOption(activity.cinemaText(activity.getString(choice.label), 16f, CinemaStyle.Muted).apply {
                    setPaddingRelative(context.dp(14), context.dp(12), context.dp(14), context.dp(6))
                })
                val controls = mutableListOf<View>()
                fun select(index: Int) {
                    controls.forEachIndexed { key, button -> button.isSelected = key == index }
                }
                choice.options.forEachIndexed { index, label ->
                    val button = activity.cinemaOption(activity.getString(label)) {
                        select(index)
                        choice.onSelect(index)
                    }
                    controls += button
                    column.addCinemaOption(button)
                }
                select(choice.selected)
            }
            (sortControls.firstOrNull { it.second.isSelected }?.second
                ?: column.getChildAt(0)?.takeIf { it.isFocusable } ?: close).requestFocus()
        }
    }
}
