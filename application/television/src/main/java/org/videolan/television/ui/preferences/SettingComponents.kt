/*
 * ************************************************************************
 *  SettingComponents.kt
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

package org.videolan.television.ui.preferences

import org.videolan.television.ui.compose.composable.components.cinemaEdgeBoundary
import org.videolan.television.ui.compose.composable.components.cinemaHorizontalEdges
import org.videolan.television.ui.compose.composable.components.cinemaRowEdge
import org.videolan.television.ui.compose.composable.components.CinemaDialog
import org.videolan.television.ui.compose.composable.lists.CinemaNativeRow
import org.videolan.television.ui.compose.composable.lists.LeanbackNativeRows
import org.videolan.television.ui.compose.composable.lists.CinemaVerticalSelection
import org.videolan.television.ui.compose.composable.lists.tryCinemaFocus
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first
import org.videolan.television.ui.compose.composable.components.CinemaButton
import org.videolan.television.ui.compose.composable.components.CinemaAction
import org.videolan.television.ui.compose.composable.components.CinemaSearchField
import org.videolan.television.ui.compose.composable.components.CinemaSwitchGeometry
import org.videolan.television.ui.compose.composable.components.CinemaSwitchIndicator
import org.videolan.television.ui.compose.composable.components.CinemaTab
import org.videolan.television.ui.compose.composable.components.GlassSurface
import org.videolan.television.ui.compose.theme.CinemaCopperLight
import org.videolan.television.ui.compose.theme.CinemaBlack
import org.videolan.television.ui.compose.theme.CinemaTextMuted
import org.videolan.television.ui.compose.theme.CinemaTextPrimary
import org.videolan.television.ui.compose.theme.CinemaCopper
import org.videolan.television.ui.compose.theme.CinemaCopperStart
import org.videolan.television.ui.compose.theme.CinemaCopperEnd
import org.videolan.television.ui.compose.theme.CinemaFocusTop
import org.videolan.vlc.R
import org.videolan.vlc.gui.preferences.search.PreferenceItem

private val SettingRowRadius = 22.dp
private val SettingRowShape = RoundedCornerShape(SettingRowRadius)

@Composable
internal fun settingCategoryLabel(title: Int) =
    stringResource(if (title == R.string.general) org.videolan.television.R.string.tv_settings_general else title)

@Composable
fun CategoryItem(
    category: SettingCategory,
    isSelected: Boolean,
    onFocus: (Boolean) -> Unit,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester = remember { FocusRequester() }
) {
    CinemaTab(
        selected = isSelected,
        onClick = onAction,
        onFocus = onFocus,
        modifier = modifier.fillMaxWidth().focusRequester(focusRequester),
        textStyle = MaterialTheme.typography.bodyLarge,
        height = 44.dp,
        radius = 22.dp,
        markerWidth = 28.dp,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            category.icon?.let {
                Icon(painterResource(it), null, Modifier.size(19.dp))
            }
            Text(
                settingCategoryLabel(category.title),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun SettingItemContent(
    item: SettingItem,
    provider: SettingsProvider,
    modifier: Modifier = Modifier
) {
    val isEnabled = provider.isEnabled(item)
    val context = LocalContext.current

    when (item) {
        is SettingItem.Header -> {
            SettingHeader(title = stringResource(id = item.title))
        }
        is SettingItem.Toggle -> {
            ToggleSettingItem(
                item = item,
                checked = provider.getBooleanValue(item),
                summary = provider.getSummary(item),
                onCheckedChange = { provider.updateBooleanSetting(context, item, it) },
                enabled = isEnabled,
                modifier = modifier
            )
        }
        is SettingItem.Action -> {
            ActionSettingItem(
                item = item,
                summary = provider.getSummary(item),
                onClick = { provider.executeAction(context, item) },
                enabled = isEnabled,
                modifier = modifier
            )
        }
        is SettingItem.Options -> {
            var showDialog by remember { mutableStateOf(false) }
            val currentValue = provider.getStringValue(item)
            OptionsSettingItem(
                item = item,
                currentValue = currentValue,
                onClick = { showDialog = true },
                enabled = isEnabled,
                modifier = modifier
            )
            if (showDialog) {
                SelectionDialog(
                    item = item,
                    currentValue = currentValue,
                    onDismiss = { showDialog = false },
                    onValueSelected = { provider.updateStringSetting(context, item, it) }
                )
            }
        }
        is SettingItem.MultiOptions -> {
            var showDialog by remember { mutableStateOf(false) }
            val currentValues = provider.getStringSetValue(item)
            MultiOptionsSettingItem(
                item = item,
                currentValues = currentValues,
                summary = provider.getSummary(item),
                onClick = { showDialog = true },
                enabled = isEnabled,
                modifier = modifier
            )
            if (showDialog) {
                MultiSelectionDialog(
                    item = item,
                    currentValues = currentValues,
                    onDismiss = { showDialog = false },
                    onValuesSelected = { provider.updateStringSetSetting(item, it) }
                )
            }
        }
        is SettingItem.Color -> {
            ColorSettingItem(
                item = item,
                currentValue = provider.getColorValue(item),
                onClick = { provider.pickColor(context, item) },
                enabled = isEnabled,
                modifier = modifier
            )
        }
        is SettingItem.Input -> {
            var showDialog by remember { mutableStateOf(false) }
            val currentValue = provider.getStringValue(item) ?: ""
            InputSettingItem(
                item = item,
                currentValue = currentValue,
                summary = provider.getSummary(item),
                onClick = { showDialog = true },
                enabled = isEnabled,
                modifier = modifier
            )
            if (showDialog) {
                InputDialog(
                    item = item,
                    currentValue = currentValue,
                    onDismiss = { showDialog = false },
                    onValueConfirmed = { provider.updateStringSetting(context, item, it) }
                )
            }
        }
        is SettingItem.Slider -> {
            var showDialog by remember { mutableStateOf(false) }
            val currentValue = provider.getIntValue(item)
            SliderSettingItem(
                item = item,
                currentValue = currentValue,
                summary = provider.getSummary(item),
                onClick = { showDialog = true },
                enabled = isEnabled,
                modifier = modifier
            )
            if (showDialog) {
                SliderDialog(
                    item = item,
                    currentValue = currentValue,
                    onDismiss = { showDialog = false },
                    onValueConfirmed = { provider.updateIntSetting(item, it) }
                )
            }
        }
    }
}

@Composable
internal fun nativeSettingRow(item: SettingItem, provider: SettingsProvider): CinemaNativeRow {
    val row = CinemaNativeRow(
        key = item.key, title = stringResource(item.title), icon = item.icon ?: 0,
        enabled = provider.isEnabled(item),
    )
    return when (item) {
        is SettingItem.Header -> row.copy(heading = true)
        is SettingItem.Toggle -> {
            row.copy(subtitle = provider.getSummary(item), checked = provider.getBooleanValue(item))
        }
        is SettingItem.Action -> row.copy(subtitle = provider.getSummary(item))
        is SettingItem.Options -> {
            val current = provider.getStringValue(item)
            row.copy(subtitle = item.entries.getOrNull(item.entryValues.indexOf(current)) ?: current)
        }
        is SettingItem.MultiOptions -> {
            val current = provider.getStringSetValue(item)
            val label = item.entries.zip(item.entryValues).mapNotNull { (entry, value) -> entry.takeIf { value in current } }
            row.copy(subtitle = provider.getSummary(item) ?: label.joinToString(", ").ifEmpty { "-" })
        }
        is SettingItem.Color -> row.copy(colorChip = provider.getColorValue(item))
        is SettingItem.Input -> row.copy(subtitle = provider.getSummary(item) ?: provider.getStringValue(item))
        is SettingItem.Slider -> {
            val current = provider.getIntValue(item)
            val range = item.max - item.min
            row.copy(
                subtitle = provider.getSummary(item), value = sliderValueLabel(item, current),
                progress = if (range > 0) ((current.toLong() - item.min) * 100 / range).toInt().coerceIn(0, 100) else 0,
            )
        }
    }
}

@Composable
internal fun SettingItemDialog(item: SettingItem, provider: SettingsProvider, onDismiss: () -> Unit) {
    val context = LocalContext.current
    when (item) {
        is SettingItem.Options -> SelectionDialog(item, provider.getStringValue(item), onDismiss) {
            provider.updateStringSetting(context, item, it)
        }
        is SettingItem.MultiOptions -> MultiSelectionDialog(item, provider.getStringSetValue(item), onDismiss) {
            provider.updateStringSetSetting(item, it)
        }
        is SettingItem.Input -> InputDialog(item, provider.getStringValue(item).orEmpty(), onDismiss) {
            provider.updateStringSetting(context, item, it)
        }
        is SettingItem.Slider -> SliderDialog(item, provider.getIntValue(item), onDismiss) {
            provider.updateIntSetting(item, it)
        }
        else -> Unit
    }
}

@Composable
fun SettingHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = CinemaCopperLight,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 14.dp, top = 10.dp, bottom = 3.dp)
    )
}

@Composable
fun ToggleSettingItem(
    item: SettingItem.Toggle,
    checked: Boolean,
    summary: String?,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    BaseSettingItem(
        title = stringResource(id = item.title),
        summary = summary,
        icon = item.icon,
        enabled = enabled,
        checked = checked,
        onClick = { onCheckedChange(!checked) },
        modifier = modifier
    ) {
        CinemaSwitchIndicator(checked)
    }
}

@Composable
fun ActionSettingItem(
    item: SettingItem.Action,
    summary: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    BaseSettingItem(
        title = stringResource(id = item.title),
        summary = summary,
        icon = item.icon,
        enabled = enabled,
        onClick = onClick,
        modifier = modifier
    )
}

@Composable
fun OptionsSettingItem(
    item: SettingItem.Options,
    currentValue: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val displayValue = remember(currentValue, item.entries, item.entryValues) {
        val index = item.entryValues.indexOf(currentValue)
        if (index != -1 && index < item.entries.size) item.entries[index] else currentValue
    }

    BaseSettingItem(
        title = stringResource(id = item.title),
        summary = displayValue,
        icon = item.icon,
        enabled = enabled,
        onClick = onClick,
        modifier = modifier
    )
}

@Composable
fun MultiOptionsSettingItem(
    item: SettingItem.MultiOptions,
    currentValues: Set<String>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    enabled: Boolean = true
) {
    val displayValue = summary ?: remember(currentValues, item.entries, item.entryValues) {
        val selectedEntries = item.entries.zip(item.entryValues).mapNotNull { (entry, value) ->
            entry.takeIf { value in currentValues }
        }
        if (selectedEntries.isEmpty()) "-" else selectedEntries.joinToString(", ")
    }

    BaseSettingItem(
        title = stringResource(id = item.title),
        summary = displayValue,
        icon = item.icon,
        enabled = enabled,
        onClick = onClick,
        modifier = modifier
    )
}

@Composable
fun ColorSettingItem(
    item: SettingItem.Color,
    currentValue: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    BaseSettingItem(
        title = stringResource(id = item.title),
        summary = null,
        icon = item.icon,
        enabled = enabled,
        onClick = onClick,
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(Color(currentValue))
                .alpha(if (enabled) 1f else 0.5f)
        )
    }
}

@Composable
fun InputSettingItem(
    item: SettingItem.Input,
    currentValue: String,
    summary: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    BaseSettingItem(
        title = stringResource(id = item.title),
        summary = summary ?: currentValue,
        icon = item.icon,
        enabled = enabled,
        onClick = onClick,
        modifier = modifier
    )
}

@Composable
fun SliderSettingItem(
    item: SettingItem.Slider,
    currentValue: Int,
    summary: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    BaseSettingItem(
        title = stringResource(id = item.title),
        summary = summary,
        icon = item.icon,
        enabled = enabled,
        onClick = onClick,
        modifier = modifier,
    ) {
        Text(sliderValueLabel(item, currentValue), color = CinemaCopper, style = MaterialTheme.typography.labelLarge)
    }
}

private fun sliderValueLabel(item: SettingItem.Slider, value: Int) =
    if (item.valueDisplay == SliderValueDisplay.PERCENT && item.max != 0) "${value * 100 / item.max}%" else value.toString()

@Composable
private fun BaseSettingItem(
    title: String,
    summary: String?,
    icon: Int? = null,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    checked: Boolean? = null,
    content: @Composable (() -> Unit)? = null,
) {
    CinemaButton(
        onClick, modifier.fillMaxWidth().heightIn(min = 46.dp),
        selected = checked, role = if (checked == null) Role.Button else Role.Switch,
        enabled = enabled, radius = 22.dp, contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (checked == null) 12.dp else CinemaSwitchGeometry.LabelGapDp.dp),
        ) {
            icon?.let { Icon(painterResource(it), null, Modifier.size(20.dp)) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = LocalTextStyle.current.copy(fontSize = MaterialTheme.typography.bodyLarge.fontSize))
                if (!summary.isNullOrEmpty()) {
                    Text(summary, style = MaterialTheme.typography.bodyMedium, color = LocalContentColor.current.copy(alpha = .77f))
                }
            }
            content?.invoke()
        }
    }
}

/**
 * A TV-optimized button for dialogs with high-contrast focus states.
 */
@Composable
fun VlcDialogButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isPrimary: Boolean = false,
    focusRequester: FocusRequester = remember { FocusRequester() }
) {
    CinemaAction(
        text, icon = null, modifier = modifier.focusRequester(focusRequester).widthIn(min = 120.dp),
        prominent = isPrimary, onClick = onClick,
    )
}

@Composable
private fun SettingsDialogButton(
    text: String,
    onClick: () -> Unit,
    isPrimary: Boolean = false,
    focusRequester: FocusRequester? = null,
    modifier: Modifier = Modifier,
) {
    CinemaAction(
        label = text, icon = null, prominent = isPrimary,
        modifier = if (focusRequester == null) modifier else modifier.focusRequester(focusRequester),
        onClick = onClick,
    )
}

@Composable
private fun SettingsDialogSurface(content: @Composable BoxScope.() -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    GlassSurface(24.dp, Modifier.width(480.dp).background(CinemaBlack, shape), subtle = true, content = content)
}

@Composable
fun SelectionDialog(
    item: SettingItem.Options,
    currentValue: String?,
    onDismiss: () -> Unit,
    onValueSelected: (String) -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        SettingsDialogSurface {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(stringResource(item.title), style = MaterialTheme.typography.titleLarge)

                val listState = rememberLazyListState()
                val entries = remember(item.entries, item.entryValues) { item.entries.zip(item.entryValues) }
                val selectedIndex = entries.indexOfFirst { it.second == currentValue }
                val initialIndex = selectedIndex.coerceAtLeast(0)
                val initialFocus = remember { FocusRequester() }
                LaunchedEffect(entries, initialIndex) {
                    if (entries.isNotEmpty()) {
                        listState.scrollToItem(initialIndex)
                        snapshotFlow { listState.layoutInfo.visibleItemsInfo.any { it.index == initialIndex } }.first { it }
                        withFrameNanos { }
                        initialFocus.requestFocus()
                    }
                }

                LazyColumn(
                    state = listState,
                    modifier = Modifier.heightIn(max = 310.dp).focusRestorer().focusGroup(),
                    contentPadding = PaddingValues(horizontal = 5.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    itemsIndexed(entries) { index, (entry, value) ->
                        val selected = index == selectedIndex
                        CinemaButton(
                            onClick = {
                                onValueSelected(value)
                                onDismiss()
                            },
                            modifier = Modifier.fillMaxWidth().then(
                                if (index == initialIndex) Modifier.focusRequester(initialFocus) else Modifier,
                            ),
                            selected = selected, role = Role.RadioButton, radius = 22.dp,
                        ) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Text(entry, Modifier.weight(1f), fontSize = MaterialTheme.typography.bodyLarge.fontSize)
                                if (selected) Icon(Icons.Default.Check, null, Modifier.size(20.dp))
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    SettingsDialogButton(stringResource(R.string.cancel), onClick = onDismiss,
                        modifier = Modifier.cinemaRowEdge(0, 0, blockDown = true))
                }
            }
        }
    }
}

@Composable
fun MultiSelectionDialog(
    item: SettingItem.MultiOptions,
    currentValues: Set<String>,
    onDismiss: () -> Unit,
    onValuesSelected: (Set<String>) -> Unit
) {
    var selectedValues by remember { mutableStateOf(currentValues) }

    CinemaDialog(onDismiss = onDismiss) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(stringResource(item.title), style = MaterialTheme.typography.titleLarge)

                val entries = remember(item.entries, item.entryValues) { item.entries.zip(item.entryValues) }
                val list = rememberLazyListState()
                val first = remember { FocusRequester() }
                val cancel = remember { FocusRequester() }
                val initial = entries.indexOfFirst { it.second in currentValues }.coerceAtLeast(0)
                LazyColumn(
                    state = list, modifier = Modifier.heightIn(max = 310.dp).focusRestorer().focusGroup(),
                    contentPadding = PaddingValues(horizontal = 5.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    itemsIndexed(entries) { index, (entry, value) ->
                        val checked = value in selectedValues
                        CinemaButton(
                            onClick = { selectedValues = if (checked) selectedValues - value else selectedValues + value },
                            modifier = Modifier.fillMaxWidth().then(if (index == initial) Modifier.focusRequester(first) else Modifier),
                            selected = checked, role = Role.Checkbox, radius = 22.dp, focusStroke = 2.5.dp,
                        ) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Text(entry, Modifier.weight(1f), fontSize = MaterialTheme.typography.bodyLarge.fontSize)
                                Checkbox(
                                    checked = checked, onCheckedChange = null,
                                    colors = CheckboxDefaults.colors(checkedColor = CinemaCopper, checkmarkColor = CinemaBlack),
                                )
                            }
                        }
                    }
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                    SettingsDialogButton(stringResource(R.string.cancel), onClick = onDismiss, focusRequester = cancel,
                        modifier = Modifier.cinemaRowEdge(0, 1, blockDown = true))
                    SettingsDialogButton(stringResource(R.string.ok), isPrimary = true, modifier = Modifier.cinemaRowEdge(1, 1, blockDown = true), onClick = {
                        onValuesSelected(selectedValues)
                        onDismiss()
                    })
                }
                LaunchedEffect(entries) {
                    if (entries.isEmpty()) cancel.tryCinemaFocus()
                    else {
                        list.scrollToItem(initial)
                        snapshotFlow { list.layoutInfo.visibleItemsInfo.any { it.index == initial } }.first { it }
                        withFrameNanos { }
                        if (!first.tryCinemaFocus()) cancel.tryCinemaFocus()
                    }
                }
            }
    }
}

@Composable
fun InputDialog(
    item: SettingItem.Input,
    currentValue: String,
    onDismiss: () -> Unit,
    onValueConfirmed: (String) -> Unit
) {
    // The current value is selected: typing replaces it
    val selectAll = TextRange(0, currentValue.length)
    var textValue by remember { mutableStateOf(TextFieldValue(currentValue, selectAll)) }
    // The keyboard moves the cursor to the end when it connects: keep the selection until the user acts
    var keepSelection by remember { mutableStateOf(true) }
    val okButtonFocusRequester = remember { FocusRequester() }

    Dialog(onDismissRequest = onDismiss) {
        SettingsDialogSurface {
            Column(modifier = Modifier.padding(24.dp)) {
                Text(
                    text = stringResource(id = item.title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 16.dp)
                )

                val confirm = {
                    onValueConfirmed(textValue.text)
                    onDismiss()
                }
                var inputFocused by remember { mutableStateOf(false) }
                GlassSurface(SettingRowRadius, Modifier.fillMaxWidth().height(46.dp), highlighted = inputFocused, subtle = true) {
                    BasicTextField(
                        value = textValue,
                        onValueChange = { newValue ->
                            val cursorMovedToEnd = newValue.text == textValue.text &&
                                newValue.selection == TextRange(newValue.text.length)
                            if (keepSelection && cursorMovedToEnd) {
                                textValue = newValue.copy(selection = selectAll)
                            } else {
                                keepSelection = false
                                textValue = newValue
                            }
                        },
                        modifier = Modifier.fillMaxSize().clip(SettingRowShape)
                            .cinemaEdgeBoundary(blockUp = true)
                            .onFocusChanged { inputFocused = it.isFocused }
                            .focusProperties { down = okButtonFocusRequester }
                            .onPreviewKeyEvent {
                                if (it.type == KeyEventType.KeyUp && (it.key == Key.Enter || it.key == Key.NumPadEnter)) {
                                    confirm()
                                    true
                                } else false
                            },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = CinemaTextPrimary),
                        cursorBrush = SolidColor(CinemaCopperLight),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = when (item.inputKind) {
                                InputKind.NUMBER -> KeyboardType.Number
                                InputKind.SIGNED_DECIMAL -> KeyboardType.Decimal
                                InputKind.TEXT -> KeyboardType.Text
                            },
                            imeAction = ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(onDone = { confirm() }),
                        decorationBox = { inner ->
                            Box(Modifier.fillMaxSize().padding(horizontal = 14.dp), contentAlignment = Alignment.CenterStart) {
                                inner()
                            }
                        },
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    SettingsDialogButton(
                        text = stringResource(id = R.string.cancel),
                        modifier = Modifier.cinemaRowEdge(0, 1, blockDown = true),
                        onClick = onDismiss
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    SettingsDialogButton(
                        text = stringResource(id = R.string.ok),
                        onClick = confirm,
                        isPrimary = true,
                        modifier = Modifier.cinemaRowEdge(1, 1, blockDown = true),
                        focusRequester = okButtonFocusRequester
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SliderDialog(
    item: SettingItem.Slider,
    currentValue: Int,
    onDismiss: () -> Unit,
    onValueConfirmed: (Int) -> Unit
) {
    var sliderValue by remember { mutableStateOf(currentValue.toFloat()) }
    val okButtonFocusRequester = remember { FocusRequester() }

    Dialog(onDismissRequest = onDismiss) {
        SettingsDialogSurface {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = stringResource(id = item.title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)
                )

                Text(
                    text = sliderValueLabel(item, sliderValue.toInt()),
                    style = MaterialTheme.typography.displaySmall,
                    color = CinemaCopper,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(vertical = 24.dp)
                )

                var sliderFocused by remember { mutableStateOf(false) }
                GlassSurface(
                    SettingRowRadius, Modifier.fillMaxWidth(), highlighted = sliderFocused, subtle = true,
                ) {
                    Slider(
                        value = sliderValue,
                        onValueChange = { sliderValue = it },
                        valueRange = item.min.toFloat()..item.max.toFloat(),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp)
                            .cinemaHorizontalEdges(
                                start = sliderValue <= item.min,
                                end = sliderValue >= item.max,
                                blockUp = true,
                            )
                            .onFocusChanged { sliderFocused = it.isFocused }
                            .clip(SettingRowShape)
                            .onPreviewKeyEvent {
                                if (it.type == KeyEventType.KeyDown && it.key == Key.DirectionDown) {
                                    okButtonFocusRequester.requestFocus()
                                    true
                                } else false
                            }
                            .focusProperties { down = okButtonFocusRequester },
                        thumb = { Box(Modifier.size(14.dp).background(CinemaFocusTop, CircleShape)) },
                        track = { state ->
                            val range = state.valueRange
                            val width = range.endInclusive - range.start
                            val fraction = if (width > 0f) ((state.value - range.start) / width).coerceIn(0f, 1f) else 0f
                            Box(Modifier.fillMaxWidth().height(4.dp).background(CinemaTextMuted.copy(alpha = .30f), CircleShape)) {
                                Box(Modifier.fillMaxWidth(fraction).height(4.dp).background(
                                    Brush.horizontalGradient(listOf(CinemaCopperStart, CinemaCopperEnd)), CircleShape,
                                ))
                            }
                        },
                    )
                }

                Spacer(modifier = Modifier.height(32.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SettingsDialogButton(
                        text = stringResource(id = R.string.cancel),
                        modifier = Modifier.cinemaRowEdge(0, 1, blockDown = true),
                        onClick = onDismiss
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    SettingsDialogButton(
                        text = stringResource(id = R.string.ok),
                        onClick = {
                            onValueConfirmed(sliderValue.toInt())
                            onDismiss()
                        },
                        isPrimary = true,
                        modifier = Modifier.cinemaRowEdge(1, 1, blockDown = true),
                        focusRequester = okButtonFocusRequester
                    )
                }
            }
        }
    }
}

@Composable
internal fun SearchPane(
    query: String,
    results: List<PreferenceItem>,
    onQueryChanged: (String) -> Unit,
    onResultClick: (PreferenceItem) -> Unit,
    focusRequester: FocusRequester,
    resultFocus: CinemaVerticalSelection,
    left: FocusRequester? = null,
    up: FocusRequester? = null,
    onFieldFocus: (Boolean) -> Unit = {},
) {
    val matches = remember(results) { results.associateBy { "${it.parentScreen}:${it.key}" } }
    val rows = remember(matches) { matches.map { (key, item) -> CinemaNativeRow(key, item.title, item.category) } }
    Column(Modifier.fillMaxSize().padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        CinemaSearchField(
            query, onQueryChanged, stringResource(R.string.search), focusRequester,
            Modifier.fillMaxWidth().onFocusChanged { onFieldFocus(it.hasFocus) },
            up = up, left = left, onMoveDown = resultFocus::enter,
        )
        if (matches.isEmpty() && query.length >= 2) {
            Text(
                stringResource(R.string.search_no_result), Modifier.padding(top = 12.dp),
                style = MaterialTheme.typography.bodyLarge, color = CinemaTextMuted,
            )
        } else if (rows.isNotEmpty()) {
            LeanbackNativeRows(
                rows, resultFocus, Modifier.weight(1f), inset = 4.dp, up = focusRequester::tryCinemaFocus,
                left = { left?.tryCinemaFocus() == true },
                onClick = { key -> matches[key]?.let(onResultClick) },
            )
        }
    }
}
