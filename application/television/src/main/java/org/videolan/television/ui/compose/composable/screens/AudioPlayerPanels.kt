package org.videolan.television.ui.compose.composable.screens

import org.videolan.television.ui.compose.theme.CinemaCardFocusStroke
import org.videolan.television.ui.compose.theme.CinemaGlass
import android.content.Intent
import android.content.SharedPreferences
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import org.videolan.television.R
import org.videolan.television.ui.EqualizerActivity
import org.videolan.television.ui.compose.composable.components.CinemaAction
import org.videolan.television.ui.compose.composable.components.GlassSurface
import org.videolan.television.ui.compose.theme.CinemaCopperLight
import org.videolan.television.ui.compose.theme.CinemaTextMuted
import org.videolan.television.ui.compose.theme.CinemaTextPrimary
import org.videolan.tools.KEY_EQUALIZER_ENABLED
import org.videolan.vlc.viewmodels.EqualizerViewModel

@Composable
internal fun CinemaAudioQueueRow(
    title: String,
    subtitle: String,
    length: Long,
    artwork: ImageBitmap?,
    current: Boolean,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    editing: Boolean = false,
    trailing: @Composable RowScope.() -> Unit = {},
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val focusAmount = animateFloatAsState(if (focused) 1f else 0f, tween(135), label = "Queue focus")
    Box(
        modifier.fillMaxWidth().height(61.dp)
            .onFocusChanged { focused = it.hasFocus }
            .then(if (editing) Modifier.focusGroup() else Modifier
                .combinedClickable(interactionSource = null, indication = null, role = Role.Button,
                    onClick = onClick, onLongClick = onLongClick)),
    ) {
        if (focused || current) GlassSurface(
            13.dp, Modifier.matchParentSize().graphicsLayer {
                val lift = 1f + .026f * focusAmount.value
                scaleX = lift
                scaleY = lift
            }, subtle = true, highlighted = current, focusAmount = focusAmount, focusWidth = CinemaCardFocusStroke,
        ) {}
        Row(
            Modifier.fillMaxSize().padding(horizontal = 13.dp),
            horizontalArrangement = Arrangement.spacedBy(11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(44.dp).clip(QueueArtShape).background(QueueArtBase), contentAlignment = Alignment.Center) {
                if (artwork != null) Image(artwork, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else Icon(painterResource(R.drawable.ic_song_big), null, Modifier.size(23.dp), tint = CinemaTextMuted)
            }
            Column(Modifier.weight(1f)) {
                Text(title, color = if (current) CinemaCopperLight else CinemaTextPrimary, style = MaterialTheme.typography.labelLarge,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (subtitle.isNotBlank()) Text(subtitle, color = CinemaTextMuted, style = MaterialTheme.typography.bodySmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (!editing && length > 0) Text(audioTime(length),
                color = if (current || focused) CinemaTextPrimary else CinemaTextMuted,
                style = MaterialTheme.typography.bodyMedium)
            trailing()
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
    val modifier = Modifier.fillMaxSize().focusRequester(pane).focusRestorer().focusGroup()
    if (lines.isEmpty()) {
        Column(
            modifier.focusProperties {
                up = tabs
                left = play
            }.focusable(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        ) {
            Text(title, color = CinemaTextPrimary, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            if (subtitle.isNotBlank()) Text(subtitle, color = CinemaTextMuted, textAlign = TextAlign.Center)
            Text(stringResource(R.string.tv_audio_lyrics_unavailable), color = CinemaTextMuted,
                style = MaterialTheme.typography.bodyMedium)
        }
    } else {
        val scroll = rememberLazyListState()
        LaunchedEffect(title) { scroll.scrollToItem(0) }
        LazyColumn(
            modifier = modifier, state = scroll,
            contentPadding = PaddingValues(vertical = 18.dp, horizontal = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            itemsIndexed(lines, key = { index, _ -> index }, contentType = { _, _ -> "lyric" }) { index, line ->
                var focused by remember { mutableStateOf(false) }
                Text(
                    line, Modifier.fillMaxWidth().focusProperties {
                        if (index == 0) up = tabs
                        left = play
                    }
                        .onFocusChanged { focused = it.isFocused }.focusable().padding(vertical = 3.dp),
                    textAlign = TextAlign.Center, style = MaterialTheme.typography.titleLarge,
                    color = if (focused || index == 0) CinemaTextPrimary else CinemaTextMuted,
                )
            }
        }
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
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            CinemaAction(if (enabled) R.string.tv_audio_eq_enabled else R.string.tv_audio_eq_disabled,
                Icons.Default.Tune, Modifier.focusProperties {
                    up = tabs
                    left = play
                }, accented = enabled, onClick = onToggle)
            if (onManage != null) {
                org.videolan.television.ui.compose.composable.components.GlassIconButton(
                    Icons.AutoMirrored.Filled.OpenInNew, R.string.tv_audio_eq_manage,
                    modifier = Modifier.focusProperties { up = tabs }, onClick = onManage,
                )
            }
        }
        Text(stringResource(R.string.tv_audio_eq_presets), color = CinemaTextMuted,
            style = MaterialTheme.typography.bodyMedium)
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            itemsIndexed(presets, key = { _, it -> it.id }, contentType = { _, _ -> "preset" }) { _, preset ->
                CinemaAction(preset.name, null, Modifier.fillMaxWidth().focusProperties { left = play }, accented = preset.id == selected) {
                    onSelect(preset.id)
                }
            }
        }
    }
}

private val QueueArtShape = RoundedCornerShape(7.dp)
private val QueueArtBase = CinemaGlass.copy(alpha = .72f)
