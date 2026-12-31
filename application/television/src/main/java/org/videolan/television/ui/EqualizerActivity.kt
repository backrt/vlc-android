/*
 * ************************************************************************
 *  EqualizerActivity.kt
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

import org.videolan.television.ui.nativeview.installCinemaAmbient
import org.videolan.television.R as TvR
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.addCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.videolan.libvlc.MediaPlayer
import org.videolan.resources.VLCInstance
import org.videolan.television.ui.nativeview.EqualizerGains
import org.videolan.television.ui.nativeview.EqualizerPresetChip
import org.videolan.television.ui.nativeview.NativeEqualizerScreen
import org.videolan.television.ui.nativeview.CinemaToolDialog
import org.videolan.television.ui.nativeview.cinemaText
import org.videolan.television.ui.nativeview.editCinemaText
import org.videolan.television.ui.nativeview.equalizerSuccessor
import org.videolan.tools.KEY_EQUALIZER_ENABLED
import org.videolan.vlc.R
import org.videolan.vlc.gui.browser.EXTRA_MRL
import org.videolan.vlc.gui.browser.FilePickerActivity
import org.videolan.vlc.gui.browser.KEY_PICKER_TYPE
import org.videolan.vlc.mediadb.models.EqualizerBand
import org.videolan.vlc.mediadb.models.EqualizerWithBands
import org.videolan.vlc.providers.PickerType
import org.videolan.vlc.repository.EqualizerRepository
import org.videolan.vlc.util.EqualizerUtil
import org.videolan.vlc.util.FileUtils
import org.videolan.vlc.util.JsonUtil
import org.videolan.vlc.viewmodels.EqualizerViewModel
import org.videolan.vlc.viewmodels.EqualizerViewModelFactory

@AndroidEntryPoint
class EqualizerActivity : DefaultTvActivity() {
    private val viewModel: EqualizerViewModel by viewModels {
        EqualizerViewModelFactory(this, EqualizerRepository.getInstance(application))
    }
    private lateinit var screen: NativeEqualizerScreen
    private val current get() = viewModel.equalizerEntries.value.orEmpty().firstOrNull {
        it.equalizerEntry.id == viewModel.currentEqualizerId
    }
    private val enabled get() = viewModel.settings.getBoolean(KEY_EQUALIZER_ENABLED, false)
    private val drafts = mutableMapOf<Long, EqualizerGains>()
    private val history = ArrayDeque<EqualizerGains>()
    private var frequencies = emptyList<Float>()
    private var historyPreset: Long? = null
    private var lastEditedControl: Int? = null
    private var createJob: Job? = null
    private var editingCopyOf: Long? = null
    private val enabledListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == KEY_EQUALIZER_ENABLED) refresh()
    }

    private val importOne = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == RESULT_OK) importPresets(it.data, all = false)
    }
    private val importAll = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == RESULT_OK) importPresets(it.data, all = true)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        screen = NativeEqualizerScreen(this, viewModel.tvSnapBands) { viewModel.tvSnapBands = it }
        screen.onEnable = { setEnabled(!enabled) }
        screen.onSelect = { id -> viewModel.currentEqualizerId = id }
        screen.onNew = { createPreset(fromScratch = true) }
        screen.onManage = ::showManagement
        screen.onManagePreset = { id ->
            viewModel.equalizerUnfilteredEntries.value.orEmpty()
                .firstOrNull { it.equalizerEntry.id == id }?.let(::showPresetActions)
        }
        screen.onEdit = {
            if (current?.isCustom == true) {
                setEnabled(true)
                screen.focusControls()
            } else createPreset(fromScratch = false)
        }
        screen.onUndo = {
            val previous = history.removeLastOrNull()
            val preset = current
            if (previous != null && preset?.isCustom == true) {
                lastEditedControl = null
                persist(preset.equalizerEntry.id, previous)
            }
        }
        screen.onGain = ::changeGain

        setContentView(screen.view)
        installCinemaAmbient()
        onBackPressedDispatcher.addCallback(this) {
            if (!screen.backFromControls()) finish()
        }
        viewModel.settings.registerOnSharedPreferenceChangeListener(enabledListener)
        viewModel.equalizerUnfilteredEntries.observe(this) { refresh() }
        viewModel.equalizerEntries.observe(this) { refresh(applyPlayback = true) }
        EqualizerViewModel.currentEqualizerIdLive.observe(this) { refresh(applyPlayback = true) }
        lifecycleScope.launch {
            frequencies = withContext(Dispatchers.IO) {
                VLCInstance.getInstance(applicationContext)
                List(MediaPlayer.Equalizer.getBandCount(), MediaPlayer.Equalizer::getBandFrequency)
            }
            viewModel.bandCount = frequencies.size
            screen.setFrequencies(frequencies)
            refresh()
        }
    }

    override fun onDestroy() {
        viewModel.settings.unregisterOnSharedPreferenceChangeListener(enabledListener)
        super.onDestroy()
    }

    private fun refresh(applyPlayback: Boolean = false) {
        val preset = current
        val id = preset?.equalizerEntry?.id
        if (id != historyPreset) {
            historyPreset = id
            lastEditedControl = null
            history.clear()
        }
        val saved = preset?.takeIf { frequencies.isNotEmpty() }?.gains()
        if (id != null && saved != null && drafts[id] == saved) drafts.remove(id)
        val gains = id?.let(drafts::get) ?: saved
        val visible = viewModel.equalizerEntries.value.orEmpty()
        screen.render(
            visible.map { EqualizerPresetChip(it.equalizerEntry.id, it.equalizerEntry.name, it.equalizerEntry.id == id) },
            enabled, gains, preset?.isCustom == true, history.isNotEmpty(),
        )
        if (applyPlayback && preset != null) viewModel.updateEqualizer()
        if (preset?.isCustom == true && editingCopyOf?.let { it != id } == true && gains != null) {
            editingCopyOf = null
            screen.focusControls()
        }
    }

    private fun setEnabled(value: Boolean) {
        viewModel.settings.edit { putBoolean(KEY_EQUALIZER_ENABLED, value) }
        // The selected preset is already loaded when a user can toggle the switch.
        if (current != null) viewModel.updateEqualizer()
    }

    private fun createPreset(fromScratch: Boolean) {
        if (createJob?.isActive == true || frequencies.isEmpty() || current == null) return
        if (!fromScratch) editingCopyOf = current?.equalizerEntry?.id
        setEnabled(true)
        createJob = viewModel.createCustomEqualizer(applicationContext, fromScratch)
    }

    private fun changeGain(index: Int, value: Float, snap: Boolean) {
        val preset = current?.takeIf { it.isCustom && enabled } ?: return
        val id = preset.equalizerEntry.id
        val before = drafts[id] ?: preset.gains()
        val after = before.change(index, value, snap)
        if (before == after) return
        if (lastEditedControl != index) history.addLast(before)
        lastEditedControl = index
        persist(id, after)
    }

    private fun persist(id: Long, gains: EqualizerGains) {
        drafts[id] = gains
        val bands = gains.bands.mapIndexed { index, value -> EqualizerBand(index, value) }
        viewModel.updateCustomEqualizer(applicationContext, id, preamp = gains.preamp, bands = bands)
        refresh()
    }

    private fun EqualizerWithBands.gains() = EqualizerGains(
        equalizerEntry.preamp,
        List(frequencies.size) { index -> bands.firstOrNull { it.index == index }?.bandValue ?: 0f },
    )

    private fun pickerIntent() = Intent(this, FilePickerActivity::class.java).apply {
        putExtra(KEY_PICKER_TYPE, PickerType.EQUALIZER.ordinal)
    }

    private fun showManagement() {
        val entries = viewModel.equalizerUnfilteredEntries.value.orEmpty()
        showMenu(getText(R.string.equalizer), buildList {
            add(getText(R.string.show_all) to { viewModel.showAll(applicationContext) })
            add(getText(R.string.hide_all) to { viewModel.hideAll(applicationContext) })
            add(getText(R.string.import_equalizer) to { importOne.launch(pickerIntent()) })
            add(getText(R.string.import_all) to { importAll.launch(pickerIntent()) })
            add(getText(R.string.export_all) to { viewModel.exportAll(this@EqualizerActivity) })
            entries.forEach { preset -> add(preset.equalizerEntry.name to { showPresetActions(preset) }) }
        })
    }

    private fun showPresetActions(preset: EqualizerWithBands) {
        val entry = preset.equalizerEntry
        val actions = buildList<Pair<CharSequence, () -> Unit>> {
            if (preset.isCustom) {
                add(getText(R.string.rename) to { renamePreset(preset) })
                add(getText(R.string.delete) to { confirmDelete(preset) })
                add(getText(R.string.export_equalizer) to {
                    val data = drafts[entry.id]?.let { gains ->
                        preset.copy(equalizerEntry = entry.copy(preamp = gains.preamp).apply { id = entry.id },
                            bands = gains.bands.mapIndexed(::EqualizerBand))
                    } ?: preset
                    viewModel.export(this@EqualizerActivity, data)
                })
            } else if (entry.isDisabled) {
                add(getText(R.string.show_equalizer) to { viewModel.enable(applicationContext, preset) })
            } else if (entry.id != viewModel.currentEqualizerId) {
                add(getText(R.string.hide_equalizer) to { viewModel.disable(applicationContext, preset) })
            }
            if (!entry.isDisabled && entry.id != viewModel.currentEqualizerId) {
                add(getText(TvR.string.tv_tool_use_preset) to { viewModel.currentEqualizerId = entry.id })
            }
        }
        showMenu(entry.name, actions)
    }

    private fun showMenu(title: CharSequence, actions: List<Pair<CharSequence, () -> Unit>>) {
        val dialog = CinemaToolDialog(this, title)
        val choices = actions.map { (label, click) ->
            dialog.option(label, selected = false) {
                dialog.dismiss()
                click()
            }
        }
        val cancel = dialog.actions()
        dialog.show(choices.firstOrNull() ?: cancel)
    }

    private fun renamePreset(preset: EqualizerWithBands) {
        val entry = preset.equalizerEntry
        editCinemaText(getText(R.string.equalizer_name), entry.name, validate = { name ->
            if (name == entry.name || viewModel.isNameAllowed(name)) null else getText(R.string.edit_eq_name_not_allowed)
        }) { name ->
            if (name != entry.name) viewModel.updateCustomEqualizer(applicationContext, entry.id, name = name)
        }
    }

    private fun confirmDelete(preset: EqualizerWithBands) {
        val dialog = CinemaToolDialog(this, preset.equalizerEntry.name)
        dialog.add(dialog.context.cinemaText(getText(R.string.confirm_delete_eq)), 12)
        val safeChoice = dialog.actions(confirm = getText(R.string.delete), danger = true) {
            val id = preset.equalizerEntry.id
            if (id == viewModel.currentEqualizerId) {
                val ids = viewModel.equalizerEntries.value.orEmpty().map { it.equalizerEntry.id }
                val successor = equalizerSuccessor(ids, id) ?: return@actions
                viewModel.currentEqualizerId = successor
            }
            dialog.dismiss()
            drafts.remove(id)
            viewModel.delete(preset)
        }
        dialog.show(safeChoice)
    }

    private fun importPresets(data: Intent?, all: Boolean) {
        val path = data?.getStringExtra(EXTRA_MRL)?.toUri()?.path ?: return
        lifecycleScope.launch {
            try {
                val json = withContext(Dispatchers.IO) { FileUtils.getStringFromFile(path) }
                if (all) EqualizerUtil.importAll(this@EqualizerActivity, json) { viewModel.currentEqualizerId = it }
                else {
                    val preset = withContext(Dispatchers.IO) { JsonUtil.getEqualizerFromJson(json) }
                    require(preset != null && preset.equalizerEntry.name.isNotBlank() && preset.bands.isNotEmpty())
                    if (viewModel.isNameAllowed(preset.equalizerEntry.name)) viewModel.insert(applicationContext, preset)
                    else editCinemaText(getText(R.string.equalizer_name), preset.equalizerEntry.name, validate = { name ->
                        when {
                            name.isBlank() -> getText(R.string.edit_eq_name_not_allowed)
                            viewModel.checkForbidden(name) -> getText(R.string.eq_cannot_overwrite)
                            else -> null
                        }
                    }) { name ->
                        viewModel.insert(applicationContext, preset.copy(equalizerEntry = preset.equalizerEntry.copy(name = name)))
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w("VLC/EqualizerActivity", "Equalizer import failed", error)
                Toast.makeText(this@EqualizerActivity, R.string.invalid_equalizer_file, Toast.LENGTH_LONG).show()
            }
        }
    }
}

private val EqualizerWithBands.isCustom get() = equalizerEntry.presetIndex == -1
