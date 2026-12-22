package org.videolan.television.ui.compose.composable.components

import org.videolan.television.ui.compose.theme.CinemaWarmLight
import org.videolan.television.ui.compose.theme.CinemaCopperGlow
import android.text.format.DateUtils
import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt
import org.videolan.television.R
import org.videolan.television.showcase.LocalTvShowcaseCatalog
import org.videolan.television.showcase.ShowcaseMedia
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.Flow
import org.videolan.television.ui.compose.theme.CinemaCopperLight
import org.videolan.television.ui.compose.theme.CinemaBlack
import org.videolan.television.ui.compose.theme.CinemaTextMuted
import org.videolan.television.viewmodel.HomeHeroDetails

@Composable
internal fun HomeHeroBackdrop(
    artwork: Flow<Bitmap?>?,
    showcase: Flow<ShowcaseMedia?>,
    modifier: Modifier = Modifier,
) {
    Box(modifier) {
        Box(Modifier.matchParentSize().drawWithCache {
            val projection = Brush.radialGradient(
                listOf(CinemaCopperGlow.copy(alpha = .11f), Color.Transparent),
                center = Offset(size.width * 0.78f, size.height * 0.43f),
                radius = size.width * 0.35f,
            )
            val warmth = Brush.radialGradient(
                listOf(CinemaWarmLight.copy(alpha = .06f), Color.Transparent),
                center = Offset(size.width * 0.61f, size.height * 0.17f),
                radius = size.width * 0.35f,
            )
            onDrawBehind {
                drawRect(projection)
                drawRect(warmth)
            }
        })
        val bitmap = artwork?.collectAsStateWithLifecycle(initialValue = null)?.value
        val featured = showcase.collectAsStateWithLifecycle(initialValue = null).value
        val catalog = LocalTvShowcaseCatalog.current
        val mockImage = featured?.let { catalog.artwork(it.art, hero = true)?.image }
        val realImage = remember(bitmap) { bitmap?.asImageBitmap() }
        HeroDissolve(mockImage ?: realImage, Modifier.matchParentSize())
        // One stationary scrim, shared by the outgoing and incoming art during the fade.
        Box(Modifier.matchParentSize().drawWithCache {
            val side = Brush.horizontalGradient(
                0f to CinemaBlack, 0.35f to CinemaBlack.copy(alpha = 0.90f),
                0.68f to CinemaBlack.copy(alpha = 0.12f), 1f to Color.Transparent,
            )
            val vertical = Brush.verticalGradient(
                0f to CinemaBlack.copy(alpha = 0.24f), 0.58f to Color.Transparent, 1f to CinemaBlack,
            )
            onDrawBehind {
                drawRect(side)
                drawRect(vertical)
            }
        })
    }
}

@Composable
private fun HeroDissolve(image: ImageBitmap?, modifier: Modifier) {
    val alpha = remember { Animatable(1f) }
    var frames by remember { mutableStateOf(HeroFrames(null, image)) }

    LaunchedEffect(image) {
        if (frames.incoming === image) return@LaunchedEffect
        val outgoing = if (alpha.value >= .5f) frames.incoming else frames.outgoing
        alpha.snapTo(0f)
        frames = HeroFrames(outgoing, image)
        alpha.animateTo(1f, tween(220))
        frames = HeroFrames(null, image)
    }

    // Crop coordinates only change with the artwork or viewport. Alpha stays in the draw phase.
    Box(modifier.drawWithCache {
        val (outgoing, incoming) = frames
        val destination = IntSize(size.width.roundToInt(), size.height.roundToInt())
        val oldFrame = outgoing?.let { CroppedHeroFrame(it, destination) }
        val newFrame = incoming?.let { CroppedHeroFrame(it, destination) }
        onDrawBehind {
            val mix = alpha.value
            if (mix < 1f) oldFrame?.draw(this, if (newFrame == null) 1f - mix else 1f)
            newFrame?.draw(this, mix)
        }
    })
}

private data class HeroFrames(val outgoing: ImageBitmap?, val incoming: ImageBitmap?)

private class CroppedHeroFrame(private val bitmap: ImageBitmap, private val destination: IntSize) {
    private val scale = maxOf(destination.width.toFloat() / bitmap.width, destination.height.toFloat() / bitmap.height)
    private val crop = if (scale > 0f) IntSize(
        (destination.width / scale).roundToInt().coerceIn(1, bitmap.width),
        (destination.height / scale).roundToInt().coerceIn(1, bitmap.height),
    ) else IntSize(bitmap.width, bitmap.height)
    private val offset = IntOffset(bitmap.width - crop.width, (bitmap.height - crop.height) / 2)

    fun draw(scope: DrawScope, alpha: Float) {
        if (alpha > 0f && destination.width > 0 && destination.height > 0) {
            scope.drawImage(bitmap, srcOffset = offset, srcSize = crop, dstSize = destination, alpha = alpha)
        }
    }
}

@Composable
internal fun HomeHero(
    hero: HomeHeroDetails?,
    showcase: ShowcaseMedia? = null,
    width: Dp,
    height: Dp,
    primaryFocus: FocusRequester,
    onEnterShelves: () -> Boolean,
    onPlayOrBrowse: () -> Unit,
    onAddStream: () -> Unit,
    onInfo: () -> Unit,
    onAddToPlaylist: () -> Unit,
) {
    val remaining = hero?.remainingMs
    val empty = hero == null && showcase == null
    val description = showcase?.synopsis ?: hero?.metadata?.synopsis ?: if (empty)
        stringResource(R.string.tv_cinema_empty_body) else null
    Column(
        Modifier.height(height).widthIn(max = width).padding(top = 6.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.Bottom),
        ) {
            if (empty || remaining != null || showcase?.resumeLabel != null) {
                val label = showcase?.resumeLabel ?: if (remaining == null) stringResource(R.string.tv_cinema_welcome) else {
                    val minutes = ((remaining - 1L) / 60_000 + 1).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                    stringResource(R.string.tv_cinema_continue_watching) + "  ·  " +
                        pluralStringResource(R.plurals.tv_cinema_remaining_minutes, minutes, minutes)
                }
                Text(label, color = CinemaCopperLight, style = MaterialTheme.typography.labelLarge,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(
                showcase?.title ?: hero?.metadata?.title?.takeIf { it.isNotBlank() }
                    ?: stringResource(R.string.tv_cinema_empty_title),
                style = MaterialTheme.typography.displaySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val details = showcase?.detail ?: hero?.let {
                listOfNotNull(
                    it.metadata.year?.toString(),
                    it.metadata.durationMs?.let { duration -> DateUtils.formatElapsedTime(duration / 1000) },
                    it.metadata.resolution,
                ).joinToString("  ·  ")
            }
            if (!details.isNullOrBlank()) {
                Text(details, color = CinemaTextMuted, style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (!description.isNullOrBlank()) {
                val style = MaterialTheme.typography.bodyLarge
                val lineHeight = with(LocalDensity.current) { style.lineHeight.toDp() }
                BoxWithConstraints {
                    val lines = (maxHeight / lineHeight).toInt().coerceIn(0, 2)
                    if (lines > 0) {
                        Text(description, color = CinemaTextMuted, style = style,
                            maxLines = lines, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        Row(
            Modifier.focusGroup(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val label = when {
                remaining != null || showcase?.progress != null -> R.string.tv_cinema_continue_playing
                !empty -> R.string.play
                else -> R.string.tv_cinema_browse_nas
            }
            CinemaAction(
                label, if (empty) Icons.Default.FolderOpen else Icons.Default.PlayArrow,
                modifier = Modifier.focusRequester(primaryFocus).cinemaEdgeBoundary(handoffDown = onEnterShelves).cinemaRowEdge(0, 1),
                prominent = true,
                onClick = onPlayOrBrowse,
            )
            if (empty) {
                CinemaAction(R.string.tv_cinema_add_stream, Icons.Default.Link,
                    modifier = Modifier.cinemaEdgeBoundary(handoffDown = onEnterShelves).cinemaRowEdge(1, 1), onClick = onAddStream)
            }
            if (!empty) {
                if (showcase != null || (hero?.media?.id ?: 0) > 0) {
                    GlassIconButton(Icons.Default.Info, R.string.info,
                        modifier = Modifier.cinemaEdgeBoundary(handoffDown = onEnterShelves), onClick = onInfo)
                }
                GlassIconButton(Icons.Default.Add, R.string.add_to_playlist,
                    modifier = Modifier.cinemaEdgeBoundary(handoffDown = onEnterShelves).cinemaRowEdge(1, 1), onClick = onAddToPlaylist)
            }
        }
    }
}
