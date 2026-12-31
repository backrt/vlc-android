/*
 * ************************************************************************
 *  LanguageSelector.kt
 * *************************************************************************
 * Copyright © 2020 VLC authors and VideoLAN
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

package org.videolan.vlc.gui.view

import android.app.Activity
import android.content.Context
import android.content.DialogInterface
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.widget.AppCompatCheckBox
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.videolan.vlc.R
import org.videolan.vlc.gui.TvModalDialog
import org.videolan.vlc.gui.addTvModalSection
import org.videolan.vlc.gui.applyTvAlertFocus
import org.videolan.vlc.gui.applyTvModalCheckBox
import org.videolan.vlc.gui.applyTvModalGroup
import org.videolan.vlc.gui.tvModalButton
import org.videolan.vlc.gui.tvModalActions
import org.videolan.vlc.gui.tvModalColumn
import org.videolan.vlc.gui.tvModalTitle

class LanguageSelector: ConstraintLayout, DialogInterface.OnDismissListener, DialogInterface.OnMultiChoiceClickListener {
    private lateinit var allEntriesOfLanguages: Array<String>
    lateinit var allValuesOfLanguages: Array<String>
    private var selection = mutableListOf<Boolean>()
    private var listener: OnItemSelectListener? = null
    private val selectedIndices: List<Int>
        get() {
            return selection.mapIndexed { index, b -> Pair(index, b) }.filter { it.second }.map { it.first }
        }

    val languageText: TextView by lazy {
        findViewById(R.id.language_text)
    }

    constructor(context: Context) : super(context) {
        initViews()
    }

    constructor(context: Context, attrs: AttributeSet) : super(context, attrs) {
        initViews()
    }

    constructor(context: Context, attrs: AttributeSet, defStyle: Int) : super(context, attrs, defStyle) {
        initViews()
    }

    private fun initViews() {
        allValuesOfLanguages = resources.getStringArray(R.array.language_values)
        allEntriesOfLanguages = resources.getStringArray(R.array.language_entries)
        LayoutInflater.from(context).inflate(R.layout.language_spinner, this, true)
        selection.addAll(allEntriesOfLanguages.map { false })
        setOnClickListener {
            val builder = MaterialAlertDialogBuilder(context)
            builder.setOnDismissListener(this)
            builder.setMultiChoiceItems(allEntriesOfLanguages, selection.toBooleanArray(), this)
                    .setPositiveButton(R.string.done) { dialogInterface: DialogInterface, _: Int ->
                        dialogInterface.dismiss()
                    }
                    .show().applyTvAlertFocus()
        }
    }

    fun setSelection(selectedIndices: List<Int>) {
        selection = selection.map { false }.toMutableList()
        selectedIndices.forEach {
            if (it >= 0 && it < selection.size) selection[it] = true
        }
        contentDescription = buildString {
            append(context.getString(R.string.talkback_language_selection, selection.filter { it }.size.toString()))
            append(". ")
            selection.forEachIndexed { index, selected ->
                if (selected) append(allEntriesOfLanguages[index]).append(", ")
            }
        }
        updateBadge()
        listener?.onItemSelect(selectedIndices)
    }


    override fun onDismiss(dialog: DialogInterface?) {
        listener?.onItemSelect(selectedIndices)
    }

    override fun onClick(dialog: DialogInterface?, index: Int, isChecked: Boolean) {
        if (index < selection.size) {
            selection[index] = isChecked
        } else  throw IllegalArgumentException("Argument 'index' is out of bounds.")
        updateBadge()
    }

    internal fun selectedLanguageCodes(): String =
        selectedIndices.joinToString(", ") { allValuesOfLanguages[it].uppercase() }

    private fun updateBadge() {
        languageText.text = selectedLanguageCodes()
    }

    internal fun showTvLanguagePicker(activity: Activity, onClosed: () -> Unit) {
        val dialog = TvModalDialog(activity, 560)
        val context = dialog.contentInflater.context
        val list = RecyclerView(context).apply {
            layoutManager = LinearLayoutManager(context)
            descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
            adapter = TvLanguagesAdapter()
            applyTvModalGroup()
            setPaddingRelative(context.drawerPx(10), context.drawerPx(8), context.drawerPx(10), context.drawerPx(8))
        }
        val content = context.tvModalColumn().apply {
            addTvModalSection(context.tvModalTitle(resources.getString(R.string.language)))
            addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                topMargin = context.drawerPx(12)
            })
            val done = context.tvModalButton(R.string.done) { dialog.dismiss() }
            addTvModalSection(context.tvModalActions(done), 12)
        }
        dialog.setContentView(content)
        dialog.setOnDismissListener {
            setSelection(selectedIndices)
            onClosed()
        }
        dialog.show()
        list.scrollToPosition(selectedIndices.firstOrNull() ?: 0)
        list.requestFocus()
    }

    private inner class TvLanguagesAdapter : RecyclerView.Adapter<TvLanguageHolder>() {
        override fun getItemCount() = allEntriesOfLanguages.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TvLanguageHolder =
            TvLanguageHolder(AppCompatCheckBox(parent.context).apply {
                layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                applyTvModalCheckBox()
            })

        override fun onBindViewHolder(holder: TvLanguageHolder, position: Int) {
            holder.checkBox.apply {
                setOnCheckedChangeListener(null)
                text = allEntriesOfLanguages[position]
                isChecked = selection[position]
                setOnCheckedChangeListener { _, checked ->
                    val index = holder.bindingAdapterPosition
                    if (index != RecyclerView.NO_POSITION) selection[index] = checked
                }
            }
        }
    }

    private class TvLanguageHolder(val checkBox: CheckBox) : RecyclerView.ViewHolder(checkBox)

    fun setOnItemsSelectListener(onItemSelectListener: OnItemSelectListener) {
        listener = onItemSelectListener
    }
}

interface OnItemSelectListener {
    fun onItemSelect(selectedItems: List<Int>)
}
