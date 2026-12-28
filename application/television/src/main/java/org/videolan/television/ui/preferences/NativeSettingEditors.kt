package org.videolan.television.ui.preferences

import android.app.Activity
import android.content.Context
import android.text.InputType
import android.widget.SeekBar
import org.videolan.television.ui.nativeview.CinemaNativeRow
import org.videolan.television.ui.nativeview.CinemaStyle
import org.videolan.television.ui.nativeview.CinemaToggleRow
import org.videolan.television.ui.nativeview.CinemaToolDialog
import org.videolan.television.ui.nativeview.cinemaSeekBar
import org.videolan.television.ui.nativeview.cinemaText
import org.videolan.television.ui.nativeview.editCinemaText
import org.videolan.vlc.R
import org.videolan.television.R as TvR

internal fun Context.nativeSettingsRow(item: SettingItem, provider: SettingsProvider): CinemaNativeRow {
    val row = CinemaNativeRow(item.key, getString(item.title), icon = item.icon ?: 0, enabled = provider.isEnabled(item))
    return when (item) {
        is SettingItem.Header -> row.copy(heading = true)
        is SettingItem.Toggle -> row.copy(subtitle = provider.getSummary(item), checked = provider.getBooleanValue(item))
        is SettingItem.Action -> row.copy(subtitle = provider.getSummary(item))
        is SettingItem.Options -> {
            val current = provider.getStringValue(item)
            row.copy(subtitle = item.entries.getOrNull(item.entryValues.indexOf(current)) ?: current)
        }
        is SettingItem.MultiOptions -> {
            val values = provider.getStringSetValue(item)
            val labels = item.entries.zip(item.entryValues).filter { it.second in values }.map { it.first }
            row.copy(subtitle = provider.getSummary(item) ?: labels.joinToString(", ").ifEmpty { "—" })
        }
        is SettingItem.Color -> row.copy(colorChip = provider.getColorValue(item))
        is SettingItem.Input -> row.copy(subtitle = provider.getSummary(item) ?: provider.getStringValue(item))
        is SettingItem.Slider -> {
            val current = provider.getIntValue(item)
            val range = item.max - item.min
            row.copy(subtitle = provider.getSummary(item), value = settingsSliderLabel(item, current),
                progress = if (range > 0) ((current.toLong() - item.min) * 100 / range).toInt().coerceIn(0, 100) else 0)
        }
    }
}

internal fun settingsSliderLabel(item: SettingItem.Slider, value: Int): String =
    if (item.valueDisplay == SliderValueDisplay.PERCENT && item.max != 0) "${value.toLong() * 100 / item.max}%"
    else value.toString()

internal val InputKind.androidInputType: Int
    get() = when (this) {
        InputKind.TEXT -> InputType.TYPE_CLASS_TEXT
        InputKind.PASSWORD -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        InputKind.URL -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        InputKind.NUMBER -> InputType.TYPE_CLASS_NUMBER
        InputKind.SIGNED_DECIMAL -> InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED or InputType.TYPE_NUMBER_FLAG_DECIMAL
    }

internal fun Activity.editSettingsItem(item: SettingItem, provider: SettingsProvider, restoreFocus: () -> Unit) {
    val title = getText(item.title)
    when (item) {
        is SettingItem.Toggle -> {
            val dialog = CinemaToolDialog(this, title)
            provider.getSummary(item)?.takeIf { it.isNotBlank() }?.let {
                dialog.add(dialog.context.cinemaText(it, color = CinemaStyle.Muted), 12)
            }
            val checked = provider.getBooleanValue(item)
            val label = if (checked) R.string.tv_options_on else R.string.tv_options_off
            val toggle = CinemaToggleRow(dialog.context, getText(label)) {
                dialog.dismiss()
                provider.updateBooleanSetting(this, item, !checked)
            }
            toggle.bind(checked)
            dialog.add(toggle, 12)
            dialog.actions()
            dialog.show(toggle, restoreFocus)
        }
        is SettingItem.Options -> {
            val dialog = CinemaToolDialog(this, title)
            val current = provider.getStringValue(item)
            val choices = item.entries.zip(item.entryValues)
            val controls = choices.map { (label, value) ->
                dialog.option(label, value == current) {
                    dialog.dismiss()
                    provider.updateStringSetting(this, item, value)
                }
            }
            val cancel = dialog.actions()
            dialog.show(controls.getOrNull(choices.indexOfFirst { it.second == current }) ?: controls.firstOrNull() ?: cancel, restoreFocus)
        }
        is SettingItem.MultiOptions -> {
            val dialog = CinemaToolDialog(this, title)
            val values = provider.getStringSetValue(item).toMutableSet()
            val controls = item.entries.zip(item.entryValues).map { (label, value) ->
                dialog.checkBox(label, value in values) { checked ->
                    if (checked) values.add(value) else values.remove(value)
                }
            }
            val cancel = dialog.actions {
                dialog.dismiss()
                provider.updateStringSetSetting(item, values.toSet())
            }
            dialog.show(controls.firstOrNull() ?: cancel, restoreFocus)
        }
        is SettingItem.Input -> editCinemaText(
            title, provider.getStringValue(item).orEmpty(), item.inputKind.androidInputType, restoreFocus,
            hint = if (item.key == PosterSettingKey.Credentials) getText(TvR.string.tv_poster_tmdb_credentials_summary) else null,
            validate = { validatePosterInput(item.key, it)?.let(::getText) },
        ) { provider.updateStringSetting(this, item, it) }
        is SettingItem.Slider -> {
            val dialog = CinemaToolDialog(this, title)
            val label = dialog.context.cinemaText(color = CinemaStyle.Accent, size = 20f)
            val slider = dialog.context.cinemaSeekBar().apply {
                contentDescription = title
                max = (item.max - item.min).coerceAtLeast(0)
                progress = provider.getIntValue(item) - item.min
                keyProgressIncrement = 1
                label.text = settingsSliderLabel(item, item.min + progress)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar, progress: Int, fromUser: Boolean) {
                        label.text = settingsSliderLabel(item, item.min + progress)
                    }
                    override fun onStartTrackingTouch(bar: SeekBar) = Unit
                    override fun onStopTrackingTouch(bar: SeekBar) = Unit
                })
            }
            dialog.add(label, 12)
            dialog.add(slider)
            dialog.actions {
                dialog.dismiss()
                provider.updateIntSetting(item, item.min + slider.progress)
            }
            dialog.show(slider, restoreFocus)
        }
        is SettingItem.Header, is SettingItem.Color, is SettingItem.Action -> Unit
    }
}
