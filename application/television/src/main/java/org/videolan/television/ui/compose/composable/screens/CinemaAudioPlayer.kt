package org.videolan.television.ui.compose.composable.screens

import org.videolan.television.ui.compose.theme.CinemaWarmLight
import org.videolan.television.ui.compose.theme.CinemaGlass
import org.videolan.television.ui.compose.theme.CinemaFocusTop
import org.videolan.television.ui.compose.theme.CinemaFocusInk
import org.videolan.television.ui.compose.theme.CinemaDepth
import org.videolan.television.ui.compose.theme.CinemaCopperStart
import org.videolan.television.ui.compose.theme.CinemaCopperGlow
import org.videolan.television.ui.compose.theme.CinemaCopperEnd
import android.support.v4.media.session.PlaybackStateCompat
import android.text.format.DateUtils
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.videolan.television.R
import org.videolan.television.metadata.ArtworkLighting
import org.videolan.television.ui.compose.composable.components.CinemaTab
import org.videolan.television.ui.compose.composable.components.cinemaTabKeys
import org.videolan.television.ui.compose.composable.components.rememberCinemaTabSelection
import org.videolan.television.ui.compose.composable.components.preferTabOnEnter
import org.videolan.television.ui.compose.composable.components.tabItemFocus
import org.videolan.television.ui.compose.composable.components.GlassIconButton
import org.videolan.television.ui.compose.composable.components.GlassSurface
import org.videolan.television.ui.compose.composable.components.TvClock
import org.videolan.television.ui.compose.composable.components.specularRim
import org.videolan.television.ui.compose.composable.items.homeCardGlow
import org.videolan.television.ui.compose.theme.CinemaCopperLight
import org.videolan.television.ui.compose.theme.CinemaFocus
import org.videolan.television.ui.compose.theme.CinemaBlack
import org.videolan.television.ui.compose.theme.CinemaTextMuted
import org.videolan.television.ui.compose.theme.CinemaTextPrimary
import org.videolan.television.ui.compose.theme.VlcTVTheme

internal enum class AudioTab(val label: Int) {
    Queue(R.string.tv_audio_queue), Lyrics(R.string.tv_audio_lyrics), Equalizer(R.string.equalizer)
}

internal data class CinemaAudioTransport(
    val playing: Boolean,
    val shuffled: Boolean,
    val repeat: Int,
    val onShuffle: () -> Unit,
    val onPrevious: () -> Unit,
    val onPlayPause: () -> Unit,
    val onNext: () -> Unit,
    val onRepeat: () -> Unit,
)

@Composable
internal fun CinemaAudioPlayer(
    title: String,
    subtitle: String,
    format: String?,
    cover: ImageBitmap?,
    lighting: ArtworkLighting,
    transport: CinemaAudioTransport,
    tab: AudioTab,
    onTab: (AudioTab) -> Unit,
    onBack: () -> Unit,
    progress: @Composable (Modifier) -> Unit,
    panel: @Composable (FocusRequester, FocusRequester, FocusRequester) -> Unit,
    options: @Composable ((Modifier) -> Unit)? = null,
) {
    val back = remember { FocusRequester() }
    val play = remember { FocusRequester() }
    val seek = remember { FocusRequester() }
    val tabs = remember { FocusRequester() }
    val pane = remember { FocusRequester() }
    val tabSelection = rememberCinemaTabSelection(tab, onTab) { pane.requestFocus() }
    val tabFocus = remember { AudioTab.entries.associateWith { FocusRequester() } }
    var enterEqualizer by remember { mutableStateOf(false) }
    LaunchedEffect(enterEqualizer, tab) {
        if (enterEqualizer && tab == AudioTab.Equalizer) {
            enterEqualizer = false
            tabs.requestFocus()
        }
    }
    LaunchedEffect(Unit) { play.requestFocus() }

    CompositionLocalProvider(LocalContentColor provides CinemaTextPrimary) {
        BoxWithConstraints(Modifier.fillMaxSize().audioLightField(lighting)) {
            val inset = maxWidth * VlcTVTheme.dimens.cinemaOverscanFraction
            val top = maxHeight * VlcTVTheme.dimens.cinemaOverscanFraction
            val coverSize = (maxHeight * .425f).coerceIn(116.dp, 260.dp)
            Column(Modifier.fillMaxSize().padding(start = inset, end = inset, top = top, bottom = top)) {
                Row(Modifier.fillMaxWidth().height(36.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    GlassIconButton(Icons.AutoMirrored.Filled.ArrowBack, R.string.tv_detail_back, down = play,
                        modifier = Modifier.focusRequester(back), size = 33.dp, subtle = true, onClick = onBack)
                    Image(painterResource(R.drawable.icon), null, Modifier.size(28.dp))
                    Text(stringResource(R.string.app_name), Modifier.weight(1f), color = CinemaTextPrimary,
                        style = MaterialTheme.typography.titleMedium)
                    if (!format.isNullOrBlank()) {
                        GlassSurface(15.dp, subtle = true) {
                            Text(format, Modifier.padding(horizontal = 13.dp, vertical = 5.dp),
                                color = CinemaTextPrimary, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                        }
                    }
                    TvClock()
                }

                Row(
                    Modifier.weight(1f).padding(top = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(42.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        Modifier.weight(.48f).padding(horizontal = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(Modifier.size(coverSize)) {
                            Box(Modifier.matchParentSize().homeCardGlow(Color(lighting.accent)) { .72f })
                            Box(
                                Modifier.matchParentSize().specularRim(22.dp, subtle = true) { .85f }
                                    .clip(AudioCoverShape).background(AudioCoverBase),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (cover != null) Image(cover, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                else Icon(painterResource(R.drawable.ic_song_big), null, Modifier.size(72.dp), tint = CinemaFocus)
                            }
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(title, color = CinemaTextPrimary, style = MaterialTheme.typography.titleLarge,
                                maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                            if (subtitle.isNotBlank()) Text(subtitle, color = CinemaTextMuted, maxLines = 1,
                                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                        }
                        progress(Modifier.focusRequester(seek).focusProperties {
                            up = back
                            down = play
                        })
                        AudioTransportRow(transport, play, seek, tabs, {
                            enterEqualizer = true
                            onTab(AudioTab.Equalizer)
                        }, options)
                    }

                    Column(
                        Modifier.weight(.44f).fillMaxSize().padding(top = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp),
                    ) {
                        Box(Modifier.align(Alignment.CenterHorizontally)) {
                            GlassSurface(23.dp, Modifier.matchParentSize(), subtle = true) {}
                            Row(
                                Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                                    .preferTabOnEnter(tabFocus.getValue(tab))
                                    .selectableGroup().focusGroup(),
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                AudioTab.entries.forEach { entry ->
                                    CinemaTab(
                                        selected = tab == entry,
                                        onClick = { tabSelection.commit(entry) },
                                        onFocus = { tabSelection.onFocus(entry, it) },
                                        modifier = Modifier.heightIn(min = 38.dp)
                                            .tabItemFocus(tabFocus.getValue(entry), tabs.takeIf { tab == entry })
                                            .focusProperties {
                                                up = back
                                                down = pane
                                                if (entry == AudioTab.Queue) left = play
                                            }
                                            .cinemaTabKeys(tabSelection, entry, Key.DirectionDown),
                                    ) {
                                        Text(
                                            stringResource(entry.label),
                                            Modifier.padding(horizontal = 14.dp, vertical = 5.dp),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                        Box(Modifier.weight(1f).fillMaxWidth()) { panel(tabs, pane, play) }
                    }
                }
            }
        }
    }
}

@Composable
private fun AudioTransportRow(
    controls: CinemaAudioTransport,
    play: FocusRequester,
    seek: FocusRequester,
    tabs: FocusRequester,
    onEqualizer: () -> Unit,
    options: @Composable ((Modifier) -> Unit)?,
) {
    Row(Modifier.focusGroup(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        val up = Modifier.focusProperties { up = seek }
        AudioControl(Icons.Default.Shuffle, R.string.shuffle_title, up, active = controls.shuffled, onClick = controls.onShuffle)
        AudioControl(Icons.Default.SkipPrevious, R.string.previous, up, onClick = controls.onPrevious)
        AudioControl(if (controls.playing) Icons.Default.Pause else Icons.Default.PlayArrow,
            if (controls.playing) R.string.pause else R.string.play,
            Modifier.focusRequester(play).then(up), primary = true, onClick = controls.onPlayPause)
        AudioControl(Icons.Default.SkipNext, R.string.next, up, onClick = controls.onNext)
        val repeat = controls.repeat
        AudioControl(if (repeat == PlaybackStateCompat.REPEAT_MODE_ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
            when (repeat) {
                PlaybackStateCompat.REPEAT_MODE_ONE -> R.string.repeat_single
                PlaybackStateCompat.REPEAT_MODE_ALL -> R.string.repeat_all
                else -> R.string.repeat_none
            },
            up, active = repeat != PlaybackStateCompat.REPEAT_MODE_NONE, onClick = controls.onRepeat)
        AudioControl(Icons.Default.Tune, R.string.equalizer,
            Modifier.focusProperties {
                this.up = seek
                if (options == null) right = tabs
            },
            glass = true, onClick = onEqualizer)
        options?.invoke(Modifier.focusProperties {
            this.up = seek
            right = tabs
        })
    }
}

@Composable
private fun AudioControl(
    icon: ImageVector,
    label: Int,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    glass: Boolean = false,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val scale = animateFloatAsState(if (focused && primary) 1.08f else 1f, tween(160), label = "Audio control focus")
    Box(modifier.size(if (primary) 48.dp else 32.dp), contentAlignment = Alignment.Center) {
        if (primary && focused) Box(Modifier.matchParentSize().homeCardGlow(CinemaCopperLight) { .52f })
        Box(
            Modifier.matchParentSize().graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }.onFocusChanged { focused = it.isFocused }
                .clip(CircleShape)
                .clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            if (primary || glass || focused) GlassSurface(
                24.dp, Modifier.matchParentSize(), highlighted = focused, bright = primary, subtle = !primary,
            ) {}
            Icon(icon, stringResource(label), Modifier.size(if (primary) 27.dp else 22.dp),
                tint = if (primary) CinemaFocusInk else if (active) CinemaCopperLight else CinemaTextPrimary)
        }
    }
}

@Composable
internal fun AudioTimeline(
    time: Long,
    duration: Long,
    modifier: Modifier,
    onSeek: (Long) -> Unit,
    stepMs: Long = 10_000L,
) {
    var focused by remember { mutableStateOf(false) }
    val currentTime by rememberUpdatedState(time)
    val length by rememberUpdatedState(duration)
    val seek by rememberUpdatedState(onSeek)
    val label = stringResource(R.string.tv_audio_seek)
    val position = if (duration > 0) (time.toFloat() / duration).coerceIn(0f, 1f) else 0f

    Column(Modifier.fillMaxWidth()) {
        Box(
            modifier.fillMaxWidth().height(18.dp)
                .onFocusChanged { focused = it.isFocused }
                .onPreviewKeyEvent { event ->
                    val direction = when (event.key) {
                        Key.DirectionLeft -> -1
                        Key.DirectionRight -> 1
                        else -> 0
                    }
                    if (direction == 0 || duration <= 0) false else {
                        if (event.type == KeyEventType.KeyDown) onSeek((time + direction * stepMs).coerceIn(0L, duration))
                        true
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures {
                        if (length > 0 && size.width > 0) {
                            seek((it.x / size.width * length).toLong().coerceIn(0L, length))
                        }
                    }
                }
                .semantics {
                    contentDescription = label
                    progressBarRangeInfo = ProgressBarRangeInfo(position, 0f..1f)
                    if (duration > 0) setProgress {
                        onSeek((it.coerceIn(0f, 1f) * duration).toLong())
                        true
                    }
                }
                .focusable()
                .drawWithCache {
                    val fill = Brush.horizontalGradient(listOf(CinemaCopperStart, CinemaCopperEnd))
                    val radius = 2.dp.toPx()
                    onDrawBehind {
                        val y = size.height / 2f
                        val x = size.width * position
                        drawRoundRect(AudioRail, Offset(0f, y - radius), Size(size.width, radius * 2), CornerRadius(radius))
                        if (x > 0) drawRoundRect(fill, Offset(0f, y - radius), Size(x, radius * 2), CornerRadius(radius))
                        if (focused) drawCircle(CinemaCopperGlow.copy(alpha = .55f), 7.dp.toPx(), Offset(x, y))
                        if (duration > 0) drawCircle(CinemaFocusTop, (if (focused) 4.5.dp else 3.3.dp).toPx(), Offset(x, y))
                    }
                },
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(audioTime(currentTime), color = CinemaTextMuted, style = MaterialTheme.typography.bodySmall)
            if (duration > 0) Text(audioTime(duration), color = CinemaTextMuted, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun Modifier.audioLightField(lighting: ArtworkLighting): Modifier {
    var previous by remember { mutableStateOf(lighting) }
    var current by remember { mutableStateOf(lighting) }
    val blend = remember { Animatable(1f) }
    LaunchedEffect(lighting) {
        if (current != lighting) {
            previous = current
            blend.snapTo(0f)
            current = lighting
            blend.animateTo(1f, tween(380))
            previous = current
        }
    }
    return drawWithCache {
        fun brushes(colors: ArtworkLighting): List<Brush> {
            val radius = maxOf(size.width, size.height)
            return listOf(
                Brush.radialGradient(listOf(Color(colors.copper).copy(alpha = .11f), Color.Transparent),
                    Offset(size.width * .50f, size.height * .04f), radius * .74f),
                Brush.radialGradient(listOf(Color(colors.warm).copy(alpha = .06f), Color.Transparent),
                    Offset(size.width * .89f, size.height * .46f), radius * .57f),
                Brush.radialGradient(listOf(Color.Transparent, AudioBase.copy(alpha = .44f)),
                    center = Offset(size.width * .50f, size.height * .42f), radius = radius * .72f),
            )
        }
        val base = Brush.verticalGradient(listOf(CinemaDepth, AudioBase))
        val target = brushes(current)
        val source = if (previous == current) target else brushes(previous)
        onDrawBehind {
            drawRect(base)
            val progress = blend.value
            if (progress < 1f) source.forEach { drawRect(it) }
            target.forEach { drawRect(it, alpha = progress) }
        }
    }
}

internal fun audioTime(timeMs: Long): String = DateUtils.formatElapsedTime(timeMs.coerceAtLeast(0L) / 1000)

private val AudioBase = CinemaBlack
private val AudioCoverBase = CinemaGlass
private val AudioRail = CinemaWarmLight.copy(alpha = .22f)
private val AudioCoverShape = RoundedCornerShape(22.dp)
