package org.videolan.television.ui.compose.composable.screens

import androidx.compose.runtime.key
import org.videolan.television.ui.compose.composable.components.cinemaEdgeBoundary
import org.videolan.television.ui.compose.composable.components.CinemaButton
import org.videolan.television.ui.compose.composable.lists.CinemaNativeRow
import org.videolan.television.ui.compose.composable.lists.LeanbackNativeRows
import org.videolan.television.ui.compose.composable.lists.CinemaCatalogEntryEffect
import org.videolan.television.ui.compose.composable.lists.rememberCinemaVerticalSelection
import org.videolan.television.ui.compose.composable.lists.tryCinemaFocus
import org.videolan.television.ui.compose.composable.lists.onShelfDpad
import android.content.Intent
import android.content.SharedPreferences
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import org.videolan.television.R
import org.videolan.television.ui.EqualizerActivity
import org.videolan.television.ui.compose.composable.components.CinemaSwitchGeometry
import org.videolan.television.ui.compose.composable.components.CinemaSwitchIndicator
import org.videolan.television.ui.compose.theme.CinemaTextMuted
import org.videolan.television.ui.compose.theme.CinemaTextPrimary
import org.videolan.tools.KEY_EQUALIZER_ENABLED
import org.videolan.vlc.viewmodels.EqualizerViewModel

@Composable
internal fun AudioPanelEmpty(
    title: String,
    subtitle: String,
    tabs: FocusRequester,
    pane: FocusRequester,
    play: FocusRequester,
) {
    CinemaButton(
        onClick = { tabs.tryCinemaFocus() },
        modifier = Modifier.fillMaxSize().padding(16.dp).focusRequester(pane)
            .cinemaEdgeBoundary(blockRight = true, blockDown = true).focusProperties {
            up = tabs
            left = play
        },
        radius = 16.dp,
        focusStroke = 2.5.dp,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, color = CinemaTextPrimary, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            if (subtitle.isNotBlank()) Text(subtitle, color = CinemaTextMuted, textAlign = TextAlign.Center)
        }
    }
}

@Composable
internal fun AudioLyricsPanel(
    lines: List<String>,
    title: String,
    subtitle: String,
    tabs: FocusRequester,
    pane: FocusRequester,
    play: FocusRequester,
) {
    if (lines.isEmpty()) {
        val label = stringResource(R.string.tv_audio_lyrics_unavailable)
        AudioPanelEmpty(label, listOf(title, subtitle).filter(String::isNotBlank).joinToString(" · "), tabs, pane, play)
    } else key(title, subtitle) {
        val selection = rememberCinemaVerticalSelection()
        val rows = remember(lines) {
            lines.mapIndexed { index, line ->
                CinemaNativeRow(index.toString(), line, centered = true, highlighted = index == 0)
            }
        }
        CinemaCatalogEntryEffect(selection::enter)
        LeanbackNativeRows(
            rows, selection, Modifier.fillMaxSize(), rowHeight = 50.dp,
            up = tabs::tryCinemaFocus, left = play::tryCinemaFocus,
        )
    }
}

internal data class AudioQueueKey(val media: String, val key: String)

internal data class AudioQueueEdit(val key: String, val from: Int, val to: Int?) {
    fun expectedOrder(before: List<AudioQueueKey>): List<AudioQueueKey> {
        if (before.getOrNull(from)?.key != key) return before
        return before.toMutableList().apply {
            val edited = removeAt(from)
            if (to != null) add(to, edited)
        }
    }

    fun isApplied(keys: List<AudioQueueKey>): Boolean =
        if (to == null) keys.none { it.key == key } else keys.getOrNull(to)?.key == key

    fun target(keys: List<AudioQueueKey>): String? =
        if (to == null) keys.getOrNull(from.coerceAtMost(keys.lastIndex))?.key
        else key.takeIf { keys.any { entry -> entry.key == it } }
}

/** PlaylistModel tags media. Each occurrence also needs an ID when the same object is queued twice. */
internal class AudioQueueKeys {
    private var previous = emptyList<AudioQueueKey>()
    private var nextId = 0L

    fun update(media: List<String>, edit: AudioQueueEdit?): List<AudioQueueKey> {
        val expected = edit?.expectedOrder(previous)
        val ordered = expected?.takeIf { it.map(AudioQueueKey::media) == media }
            ?: if (edit != null && edit.to == null) {
                val removed = previous.getOrNull(edit.from)
                if (removed?.key == edit.key && media.count { it == removed.media } < previous.count { it.media == removed.media })
                    previous.filterNot { it.key == edit.key }
                else previous
            } else previous
        val available = ordered.groupBy(AudioQueueKey::media).mapValues { (_, entries) -> ArrayDeque(entries) }
        return media.map { tag ->
            available[tag]?.removeFirstOrNull() ?: AudioQueueKey(tag, "$tag#${nextId++}")
        }.also { previous = it }
    }
}

internal data class AudioPreset(val id: Long, val name: String)

@Composable
internal fun RealAudioEqualizer(
    model: EqualizerViewModel,
    tabs: FocusRequester,
    pane: FocusRequester,
    play: FocusRequester,
) {
    val context = LocalContext.current
    val settings = model.settings
    val entries by model.equalizerEntries.observeAsState(emptyList())
    val currentId by EqualizerViewModel.currentEqualizerIdLive.observeAsState(-1L)
    var enabled by remember(settings) { mutableStateOf(settings.getBoolean(KEY_EQUALIZER_ENABLED, false)) }
    DisposableEffect(settings) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { preferences, key ->
            if (key == KEY_EQUALIZER_ENABLED) enabled = preferences.getBoolean(key, false)
        }
        settings.registerOnSharedPreferenceChangeListener(listener)
        onDispose { settings.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    LaunchedEffect(entries, currentId, enabled) {
        if (entries.any { it.equalizerEntry.id == currentId }) {
            if (model.currentEqualizerId != currentId) model.currentEqualizerId = currentId
            model.updateEqualizer()
        }
    }
    val presets = remember(entries) { entries.map { AudioPreset(it.equalizerEntry.id, it.equalizerEntry.name) } }
    AudioEqualizerPanel(
        enabled, presets, currentId, tabs, pane, play,
        onToggle = { settings.edit { putBoolean(KEY_EQUALIZER_ENABLED, !enabled) } },
        onSelect = { model.currentEqualizerId = it },
        onManage = { context.startActivity(Intent(context, EqualizerActivity::class.java)) },
    )
}

@Composable
internal fun AudioEqualizerPanel(
    enabled: Boolean,
    presets: List<AudioPreset>,
    selected: Long,
    tabs: FocusRequester,
    pane: FocusRequester,
    play: FocusRequester,
    onToggle: () -> Unit,
    onSelect: (Long) -> Unit,
    onManage: (() -> Unit)? = null,
) {
    Column(
        Modifier.fillMaxHeight().fillMaxWidth().focusRequester(pane).focusRestorer().focusGroup(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val toggle = remember { FocusRequester() }
        val selection = rememberCinemaVerticalSelection()
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            CinemaButton(
                onClick = onToggle,
                modifier = Modifier.weight(1f, fill = false).heightIn(min = 42.dp).focusRequester(toggle)
                    .onShelfDpad(Key.DirectionDown, selection::enter).focusProperties {
                        up = tabs
                        left = play
                    },
                selected = enabled, role = Role.Switch, radius = 22.dp,
            ) {
                Row(
                    Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(CinemaSwitchGeometry.LabelGapDp.dp),
                ) {
                    Row(Modifier.weight(1f, fill = false), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Tune, null, Modifier.size(17.dp))
                        Text(stringResource(if (enabled) R.string.tv_audio_eq_enabled else R.string.tv_audio_eq_disabled),
                            modifier = Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    CinemaSwitchIndicator(enabled)
                }
            }
            if (onManage != null) {
                org.videolan.television.ui.compose.composable.components.GlassIconButton(
                    Icons.AutoMirrored.Filled.OpenInNew, R.string.tv_audio_eq_manage,
                    modifier = Modifier.focusProperties { up = tabs }, onClick = onManage,
                )
            }
        }
        Text(stringResource(R.string.tv_audio_eq_presets), color = CinemaTextMuted,
            style = MaterialTheme.typography.bodyMedium)
        LeanbackNativeRows(
            presets.map { CinemaNativeRow(it.id.toString(), it.name, highlighted = it.id == selected) },
            selection, Modifier.weight(1f), rowHeight = 46.dp,
            up = toggle::tryCinemaFocus, left = play::tryCinemaFocus, fallback = tabs::tryCinemaFocus,
            onClick = { key -> key.toLongOrNull()?.let(onSelect) },
        )
    }
}
