/*
 * ************************************************************************
 *  EqualizerScreen.kt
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

import org.videolan.television.ui.compose.composable.components.cinemaEdgeBoundary
import org.videolan.television.ui.compose.composable.components.cinemaRowEdge
import org.videolan.television.ui.compose.composable.lists.CinemaNativeRow
import org.videolan.television.ui.compose.composable.lists.CinemaRowAction
import org.videolan.television.ui.compose.composable.lists.LeanbackNativeRows
import org.videolan.television.ui.compose.composable.lists.rememberCinemaVerticalSelection
import org.videolan.television.ui.compose.composable.lists.tryCinemaFocus
import org.videolan.television.ui.compose.composable.lists.onShelfDpad
import org.videolan.television.ui.compose.theme.CinemaControlFocusStroke
import org.videolan.television.ui.compose.theme.CinemaFocusRim
import androidx.compose.foundation.BorderStroke
import android.content.Intent
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.videolan.television.ui.compose.composable.components.CinemaSwitchGeometry
import org.videolan.television.ui.compose.composable.components.CinemaSwitchIndicator
import org.videolan.television.ui.compose.theme.VlcTVSettingsTheme
import org.videolan.television.ui.preferences.InputDialog
import org.videolan.television.ui.preferences.SettingItem
import org.videolan.television.ui.preferences.VlcDialogButton
import org.videolan.tools.KEY_EQUALIZER_ENABLED
import org.videolan.tools.Settings
import org.videolan.vlc.R
import org.videolan.vlc.gui.browser.EXTRA_MRL
import org.videolan.vlc.gui.browser.FilePickerActivity
import org.videolan.vlc.gui.browser.KEY_PICKER_TYPE
import org.videolan.vlc.gui.dialogs.EqualizerFragmentDialog
import org.videolan.vlc.mediadb.models.EqualizerBand
import org.videolan.vlc.mediadb.models.EqualizerEntry
import org.videolan.vlc.mediadb.models.EqualizerWithBands
import org.videolan.vlc.providers.PickerType
import org.videolan.vlc.util.EqualizerUtil
import org.videolan.vlc.util.FileUtils
import org.videolan.vlc.util.JsonUtil
import org.videolan.vlc.viewmodels.EqualizerViewModel

private val EqualizerWithBands.isCustom get() = equalizerEntry.presetIndex == -1
private val EqualizerWithBands.key get() = equalizerEntry.id.toString()

private class EqualizerMenuAction(@param:StringRes val title: Int, val action: () -> Unit)

/**
 * TV equalizer screen: the presets list, with their visibility, deletion, import and export.
 * The bands are edited in [EqualizerFragmentDialog], like in the player.
 *
 * @param viewModel the equalizer view model, shared with the phone UI
 */
@Composable
fun EqualizerScreen(viewModel: EqualizerViewModel) {
    val context = LocalContext.current
    val settings = remember { Settings.getInstance(context) }
    val entries by viewModel.equalizerUnfilteredEntries.observeAsState(emptyList())
    // The visible presets back getCurrentEqualizer(): they have to be observed
    val visibleEntries by viewModel.equalizerEntries.observeAsState(emptyList())
    val currentId by EqualizerViewModel.currentEqualizerIdLive.observeAsState(-1L)
    var enabled by remember { mutableStateOf(settings.getBoolean(KEY_EQUALIZER_ENABLED, false)) }

    // The equalizer dialog can also change the enabled state
    DisposableEffect(settings) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
            if (key == KEY_EQUALIZER_ENABLED) enabled = prefs.getBoolean(KEY_EQUALIZER_ENABLED, false)
        }
        settings.registerOnSharedPreferenceChangeListener(listener)
        onDispose { settings.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    // Apply the current preset to the playback: on selection and once its changes are saved
    LaunchedEffect(visibleEntries, currentId) {
        if (visibleEntries.any { it.equalizerEntry.id == currentId }) viewModel.updateEqualizer()
    }

    val onEnabledChange: (Boolean) -> Unit = {
        enabled = it
        settings.edit { putBoolean(KEY_EQUALIZER_ENABLED, it) }
        if (visibleEntries.isNotEmpty()) viewModel.updateEqualizer()
    }

    val scope = rememberCoroutineScope()
    // An imported preset whose name is already used: it has to be renamed
    var importToRename by remember { mutableStateOf<EqualizerWithBands?>(null) }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val path = result.data?.getStringExtra(EXTRA_MRL)?.toUri()?.path ?: return@rememberLauncherForActivityResult
        scope.launch {
            val equalizer = withContext(Dispatchers.IO) {
                runCatching {
                    // The parsed fields can be null in an invalid file
                    JsonUtil.getEqualizerFromJson(FileUtils.getStringFromFile(path))?.takeIf { it.equalizerEntry.name.isNotBlank() && it.bands.isNotEmpty() }
                }.getOrNull()
            }
            when {
                equalizer == null -> Toast.makeText(context, R.string.invalid_equalizer_file, Toast.LENGTH_LONG).show()
                viewModel.isNameAllowed(equalizer.equalizerEntry.name) -> viewModel.insert(context, equalizer)
                else -> importToRename = equalizer
            }
        }
    }
    val importAllLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val path = result.data?.getStringExtra(EXTRA_MRL)?.toUri()?.path ?: return@rememberLauncherForActivityResult
        scope.launch {
            try {
                val json = withContext(Dispatchers.IO) { FileUtils.getStringFromFile(path) }
                EqualizerUtil.importAll(context, json) { newId -> viewModel.currentEqualizerId = newId }
            } catch (e: Exception) {
                Log.e("EqualizerScreen", "Equalizers import failed: ${e.message}", e)
                Toast.makeText(context, R.string.invalid_equalizer_file, Toast.LENGTH_LONG).show()
            }
        }
    }
    val pickerIntent = { Intent(context, FilePickerActivity::class.java).putExtra(KEY_PICKER_TYPE, PickerType.EQUALIZER.ordinal) }
    val activity = context as FragmentActivity
    val menuActions = listOf(
        EqualizerMenuAction(R.string.show_all) { viewModel.showAll(context) },
        EqualizerMenuAction(R.string.hide_all) { viewModel.hideAll(context) },
        EqualizerMenuAction(R.string.import_equalizer) { importLauncher.launch(pickerIntent()) },
        EqualizerMenuAction(R.string.import_all) { importAllLauncher.launch(pickerIntent()) },
        EqualizerMenuAction(R.string.export_all) { viewModel.exportAll(activity) }
    )

    importToRename?.let { equalizer ->
        val nameItem = remember { SettingItem.Input("equalizer_name", R.string.equalizer_name) }
        InputDialog(
            item = nameItem,
            currentValue = equalizer.equalizerEntry.name,
            onDismiss = { importToRename = null },
            onValueConfirmed = { name ->
                if (viewModel.checkForbidden(name))
                    Toast.makeText(context, R.string.eq_cannot_overwrite, Toast.LENGTH_LONG).show()
                else
                    viewModel.insert(context, equalizer.copy(equalizerEntry = equalizer.equalizerEntry.copy(name = name)))
            }
        )
    }

    val showEqualizer = {
        if (activity.supportFragmentManager.findFragmentByTag("equalizer") == null)
            EqualizerFragmentDialog.newInstance().show(activity.supportFragmentManager, "equalizer")
    }

    EqualizerListContent(
        entries = entries,
        currentId = currentId,
        enabled = enabled,
        onEnabledChange = onEnabledChange,
        onSelect = { viewModel.currentEqualizerId = it.equalizerEntry.id },
        onEdit = showEqualizer,
        onShow = { viewModel.enable(context, it) },
        onHide = { viewModel.disable(context, it) },
        onDelete = { viewModel.delete(it) },
        onExport = { viewModel.export(activity, it) },
        menuActions = menuActions
    )
}

@Composable
private fun EqualizerListContent(
    entries: List<EqualizerWithBands>,
    currentId: Long,
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    onSelect: (EqualizerWithBands) -> Unit,
    onEdit: () -> Unit,
    onShow: (EqualizerWithBands) -> Unit,
    onHide: (EqualizerWithBands) -> Unit,
    onDelete: (EqualizerWithBands) -> Unit,
    onExport: (EqualizerWithBands) -> Unit,
    menuActions: List<EqualizerMenuAction>
) {
    val selection = rememberCinemaVerticalSelection()
    val enable = remember { FocusRequester() }
    var showMenu by remember { mutableStateOf(false) }
    var initialFocusDone by rememberSaveable { mutableStateOf(false) }
    var presetToDelete by remember { mutableStateOf<EqualizerWithBands?>(null) }
    var deletion by remember { mutableStateOf<Pair<String, Int>?>(null) }
    val byKey = remember(entries) { entries.associateBy { it.key } }

    LaunchedEffect(entries, currentId) {
        if (initialFocusDone || deletion != null || selection.hasFocus) return@LaunchedEffect
        val index = entries.indexOfFirst { it.equalizerEntry.id == currentId }
        if (index >= 0) {
            selection.select(entries[index].key, index)
            withFrameNanos { }
            if (selection.requestFocus()) initialFocusDone = true
            else selection.enter()
        } else if (entries.isEmpty()) {
            enable.tryCinemaFocus()
        }
    }

    LaunchedEffect(entries, deletion) {
        val (removed, index) = deletion ?: return@LaunchedEffect
        if (removed in byKey) return@LaunchedEffect
        deletion = null
        if (entries.isEmpty()) enable.tryCinemaFocus()
        else {
            val successor = index.coerceAtMost(entries.lastIndex)
            selection.select(entries[successor].key, successor)
            selection.enter()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(
                start = dimensionResource(id = org.videolan.resources.R.dimen.tv_overscan_horizontal),
                end = dimensionResource(id = org.videolan.resources.R.dimen.tv_overscan_horizontal),
                top = dimensionResource(id = org.videolan.resources.R.dimen.tv_overscan_vertical)
            )
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(id = R.string.equalizer),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically) {
                EqualizerSwitchButton(
                    text = stringResource(id = R.string.enable_equalizer),
                    checked = enabled,
                    onCheckedChange = onEnabledChange,
                    modifier = Modifier.weight(1f, fill = false).focusRequester(enable)
                        .onShelfDpad(Key.DirectionDown, selection::enter),
                )
                EqualizerIconButton(
                    icon = R.drawable.ic_options_equalizer,
                    contentDescription = stringResource(id = R.string.show_equalizer),
                    onClick = onEdit,
                )
                EqualizerIconButton(
                    icon = R.drawable.ic_more,
                    contentDescription = stringResource(id = R.string.more),
                    onClick = { showMenu = true },
                )
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
        val edit = CinemaRowAction("edit", stringResource(R.string.edit_eq_preset), R.drawable.ic_edit)
        val show = CinemaRowAction("show", stringResource(R.string.show_equalizer), R.drawable.ic_invisible)
        val hide = CinemaRowAction("hide", stringResource(R.string.hide_equalizer), R.drawable.ic_visible)
        val delete = CinemaRowAction("delete", stringResource(R.string.delete), R.drawable.ic_delete)
        val export = CinemaRowAction("export", stringResource(R.string.export_equalizer), R.drawable.ic_export)
        val rows = entries.map { preset ->
            val current = preset.equalizerEntry.id == currentId
            val hidden = preset.equalizerEntry.isDisabled
            CinemaNativeRow(
                preset.key, preset.equalizerEntry.name,
                value = when {
                    current -> "✓"
                    hidden -> stringResource(R.string.show_equalizer)
                    else -> null
                },
                highlighted = current, bands = preset.bands.sortedBy { it.index }.map { it.bandValue },
                actions = listOfNotNull(
                    edit.takeIf { current },
                    (if (hidden) show else hide).takeIf { !preset.isCustom && !current },
                    delete.takeIf { preset.isCustom && !current },
                    export.takeIf { preset.isCustom },
                ),
            )
        }
        LeanbackNativeRows(
            rows, selection, Modifier.weight(1f), rowHeight = 58.dp, inset = 16.dp,
            bottom = dimensionResource(org.videolan.resources.R.dimen.tv_overscan_vertical),
            up = enable::tryCinemaFocus, onFocus = { if (it) initialFocusDone = true },
            onClick = { key ->
                byKey[key]?.let { preset ->
                    if (preset.equalizerEntry.isDisabled) onShow(preset)
                    else if (preset.equalizerEntry.id != currentId) onSelect(preset)
                }
            },
            onAction = { key, action ->
                byKey[key]?.let { preset ->
                    when (action) {
                        "edit" -> onEdit()
                        "show" -> onShow(preset)
                        "hide" -> onHide(preset)
                        "delete" -> presetToDelete = preset
                        "export" -> onExport(preset)
                    }
                }
            },
        )
    }

    presetToDelete?.let { equalizer ->
        EqualizerConfirmDialog(
            message = stringResource(id = R.string.confirm_delete_eq),
            confirmText = stringResource(id = R.string.delete),
            onConfirm = {
                val index = entries.indexOfFirst { it.key == equalizer.key }
                if (index >= 0) {
                    deletion = equalizer.key to index
                    onDelete(equalizer)
                }
            },
            onDismiss = { presetToDelete = null }
        )
    }

    if (showMenu) EqualizerMenuDialog(actions = menuActions, onDismiss = { showMenu = false })
}

/**
 * The presets management actions
 */
@Composable
private fun EqualizerMenuDialog(actions: List<EqualizerMenuAction>, onDismiss: () -> Unit) {
    val firstFocusRequester = remember { FocusRequester() }
    Dialog(onDismissRequest = onDismiss) {
        LaunchedEffect(Unit) {
            withFrameNanos { }
            runCatching { firstFocusRequester.requestFocus() }
        }
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp,
            modifier = Modifier.width(400.dp)
        ) {
            Column(modifier = Modifier.padding(24.dp)) {
                Text(
                    text = stringResource(id = R.string.equalizer),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 16.dp)
                )
                actions.forEachIndexed { index, menuAction ->
                    val interactionSource = remember { MutableInteractionSource() }
                    val isFocused by interactionSource.collectIsFocusedAsState()
                    Surface(
                        onClick = {
                            onDismiss()
                            menuAction.action()
                        },
                        shape = RoundedCornerShape(40.dp),
                        color = if (isFocused) MaterialTheme.colorScheme.primary else Color.Transparent,
                        border = if (isFocused) BorderStroke(CinemaControlFocusStroke, CinemaFocusRim) else null,
                        interactionSource = interactionSource,
                        modifier = Modifier
                            .fillMaxWidth()
                            .cinemaRowEdge(0, 0, blockUp = index == 0, blockDown = index == actions.lastIndex)
                            .then(if (index == 0) Modifier.focusRequester(firstFocusRequester) else Modifier)
                    ) {
                        Text(
                            text = stringResource(id = menuAction.title),
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (isFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EqualizerIconButton(
    @DrawableRes icon: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (isFocused) MaterialTheme.colorScheme.primary else Color.Transparent,
        border = if (isFocused) BorderStroke(CinemaControlFocusStroke, CinemaFocusRim) else null,
        interactionSource = interactionSource,
        modifier = modifier.cinemaEdgeBoundary().size(48.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(id = icon),
                contentDescription = contentDescription,
                tint = if (isFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

@Composable
private fun EqualizerSwitchButton(
    text: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    Surface(
        onClick = { onCheckedChange(!checked) },
        shape = RoundedCornerShape(24.dp),
        color = if (isFocused) MaterialTheme.colorScheme.primary else Color.Transparent,
        border = if (isFocused) BorderStroke(CinemaControlFocusStroke, CinemaFocusRim) else null,
        interactionSource = interactionSource,
        modifier = modifier.cinemaEdgeBoundary().height(48.dp).semantics {
            role = Role.Switch
            toggleableState = ToggleableState(checked)
        },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(CinemaSwitchGeometry.LabelGapDp.dp),
        ) {
            Text(
                text = text.uppercase(),
                modifier = Modifier.weight(1f, fill = false),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = if (isFocused) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            CinemaSwitchIndicator(checked)
        }
    }
}

@Composable
private fun EqualizerConfirmDialog(
    message: String,
    confirmText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val cancelFocusRequester = remember { FocusRequester() }
    Dialog(onDismissRequest = onDismiss) {
        // The safe choice is focused first
        LaunchedEffect(Unit) {
            withFrameNanos { }
            runCatching { cancelFocusRequester.requestFocus() }
        }
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp,
            modifier = Modifier.width(480.dp)
        ) {
            Column(modifier = Modifier.padding(24.dp)) {
                Text(
                    text = stringResource(id = R.string.equalizer),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 16.dp)
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(24.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    VlcDialogButton(
                        text = stringResource(id = R.string.cancel),
                        onClick = onDismiss,
                        modifier = Modifier.cinemaRowEdge(0, 1, blockUp = true, blockDown = true),
                        focusRequester = cancelFocusRequester
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    VlcDialogButton(
                        text = confirmText,
                        modifier = Modifier.cinemaRowEdge(1, 1, blockUp = true, blockDown = true),
                        onClick = {
                            onConfirm()
                            onDismiss()
                        },
                        isPrimary = true
                    )
                }
            }
        }
    }
}

private fun previewEqualizer(id: Long, name: String, presetIndex: Int, disabled: Boolean = false, curve: (Int) -> Float) =
    EqualizerWithBands(
        EqualizerEntry(name, 0f, presetIndex, disabled).apply { this.id = id },
        List(10) { EqualizerBand(it, curve(it)) }
    )

private val previewEqualizers = listOf(
    previewEqualizer(1, "Flat", 0) { 0f },
    previewEqualizer(2, "Classical", 1) { if (it > 6) -7f else 0f },
    previewEqualizer(3, "Club", 2, disabled = true) { if (it in 2..7) 5f else 0f },
    previewEqualizer(4, "My preset", -1) { (it - 5) * 3f }
)

@Composable
private fun EqualizerPreviewSurface(content: @Composable () -> Unit) = VlcTVSettingsTheme {
    Surface(color = MaterialTheme.colorScheme.background) {
        Box(modifier = Modifier.padding(16.dp)) { content() }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun EqualizerListContentPreview() = VlcTVSettingsTheme {
    EqualizerListContent(
        entries = previewEqualizers,
        currentId = 4,
        enabled = true,
        onEnabledChange = {},
        onSelect = {},
        onEdit = {},
        onShow = {},
        onHide = {},
        onDelete = {},
        onExport = {},
        menuActions = emptyList()
    )
}

@Preview(device = "id:tv_1080p")
@Composable
private fun EqualizerMenuDialogPreview() = VlcTVSettingsTheme {
    EqualizerMenuDialog(
        actions = listOf(R.string.show_all, R.string.hide_all, R.string.import_equalizer, R.string.import_all, R.string.export_all)
            .map { EqualizerMenuAction(it) {} },
        onDismiss = {}
    )
}

@Preview
@Composable
private fun EqualizerIconButtonPreview() = EqualizerPreviewSurface {
    EqualizerIconButton(icon = R.drawable.ic_edit, contentDescription = "", onClick = {})
}

@Preview
@Composable
private fun EqualizerSwitchButtonPreview() = EqualizerPreviewSurface {
    EqualizerSwitchButton(text = stringResource(id = R.string.enable_equalizer), checked = true, onCheckedChange = {})
}

@Preview(device = "id:tv_1080p")
@Composable
private fun EqualizerConfirmDialogPreview() = VlcTVSettingsTheme {
    EqualizerConfirmDialog(
        message = stringResource(id = R.string.confirm_delete_eq),
        confirmText = stringResource(id = R.string.delete),
        onConfirm = {},
        onDismiss = {}
    )
}
