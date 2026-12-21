/*
 * ************************************************************************
 *  VideoItem.kt
 * *************************************************************************
 * Copyright © 2025 VLC authors and VideoLAN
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

package org.videolan.television.ui.compose.composable.items

import org.videolan.television.ui.compose.theme.CinemaCardFocusStroke
import org.videolan.television.ui.compose.theme.CinemaFocusRim
import org.videolan.television.ui.compose.theme.CinemaGlass
import android.content.Context
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.videolan.medialibrary.Tools
import org.videolan.medialibrary.interfaces.media.Folder
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.medialibrary.interfaces.media.VideoGroup
import org.videolan.medialibrary.media.DummyItem
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.television.ui.compose.composable.components.openDetailsOnKey
import org.videolan.television.R
import org.videolan.television.ui.compose.composable.components.ItemOptions
import org.videolan.television.ui.compose.composable.components.LocalCinemaBrowseAction
import org.videolan.television.ui.compose.theme.BlackTransparent50
import org.videolan.television.ui.compose.theme.Transparent
import org.videolan.television.ui.compose.theme.WhiteTransparent05
import org.videolan.television.ui.compose.theme.WhiteTransparent10
import org.videolan.television.ui.compose.theme.WhiteTransparent50
import org.videolan.television.ui.compose.theme.WhiteTransparent70
import org.videolan.television.ui.compose.utils.VlcPreview
import org.videolan.television.ui.compose.utils.rememberThumbnail
import org.videolan.television.ui.compose.utils.fadingMarquee
import org.videolan.television.ui.compose.utils.getDescriptionAnnotated
import org.videolan.television.ui.compose.utils.presenceInlineContentMap
import org.videolan.television.util.FAVORITE_FLAG
import org.videolan.vlc.util.MediaListEntry
import org.videolan.vlc.util.generateResolutionClass
import org.videolan.vlc.util.getPresenceDescription

@Composable
fun VideoItem(
    video: MediaLibraryItem, entry: MediaListEntry, position: Int, modifier: Modifier = Modifier,
    initialFocused: Boolean = false, cinema: Boolean = LocalCinemaBrowseAction.current != null,
    focusScale: Float = if (cinema) 1.055f else 1.12f,
    onClick: () -> Unit,
) {
    val thumbnail = rememberThumbnail(video, 480)
    val image = remember(thumbnail) { thumbnail?.asImageBitmap() }
    var focused by remember { mutableStateOf(initialFocused) }
    val ambient = cinemaCardTint(video, thumbnail, cinema && focused)
    var expanded by remember { mutableStateOf(false) }

    val focusLevel = animateFloatAsState(if (focused) 1f else 0f, tween(180), label = "Card focus")
    val lift = focusScale - 1f
    val focusContainer = MaterialTheme.colorScheme.surfaceVariant
    val focusBorder = CinemaFocusRim

    val corner = if (cinema) 15.dp else 12.dp
    val outerShape = remember(corner) { RoundedCornerShape(corner) }
    // Only recompose when these change, not on every frame of the focus animation
    val raised by remember { derivedStateOf { focused || focusLevel.value > 0f } }

    Box(
        modifier = modifier
            .zIndex(if (raised) 100f else 0f)
            .onFocusChanged {
                focused = it.isFocused
            }
    ) {
        if (raised && cinema) {
            Box(Modifier.matchParentSize().homeCardGlow(ambient) { focusLevel.value * 0.7f })
        } else if (raised) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .cardShadowLayer({ 1f + lift * focusLevel.value }, { focusLevel.value }, { 14.dp * focusLevel.value }, outerShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant, outerShape)
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    val scale = 1f + lift * focusLevel.value
                    scaleX = scale
                    scaleY = scale
                }
                .then(if (cinema) Modifier.cinemaCardFilm(corner) { 0.26f + 0.74f * focusLevel.value }
                    else Modifier.cardBackgroundAndBorder(12.dp, CinemaCardFocusStroke,
                        { focusContainer.copy(alpha = focusContainer.alpha * focusLevel.value) },
                        { focusBorder.copy(alpha = focusBorder.alpha * focusLevel.value) },
                    ))
                .clip(outerShape)
                .openDetailsOnKey(video)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = {
                        expanded = true
                    },
                    indication = null,
                    interactionSource = null
                )
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.type == PointerEventType.Enter) {
                                focused = true
                            }
                            if (event.type == PointerEventType.Exit) {
                                focused = false
                            }
                            if (event.type == PointerEventType.Press &&
                                event.buttons.isSecondaryPressed
                            ) {
                                event.changes.forEach { e -> e.consume() }
                                expanded = true
                            }
                        }
                    }
                },
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val thumbShape = VideoThumbnailShape
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9)
                    .clip(thumbShape)
                    .background(if (cinema) CinemaGlass.copy(alpha = .42f) else MaterialTheme.colorScheme.surfaceVariant)
            ) {
                if (image != null) {
                    Image(
                        bitmap = image,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Image(
                        painter = painterResource(id = R.drawable.ic_video),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(WhiteTransparent70),
                        modifier = Modifier
                            .then(if (cinema) Modifier.align(Alignment.Center).size(44.dp)
                                else Modifier.padding(24.dp).fillMaxSize())
                    )
                }
                if (video is MediaWrapper && video.seen > 0) {
                    Box(
                        modifier = Modifier
                            .padding(8.dp)
                            .align(Alignment.TopEnd)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_check),
                            contentDescription = stringResource(R.string.media_seen),
                            modifier = Modifier
                                .background(BlackTransparent50, VideoBadgeShape)
                                .padding(4.dp),
                        )
                    }
                }
                if (video is MediaWrapper) generateResolutionClass(video.width, video.height)?.let {
                    Box(
                        modifier = Modifier
                            .padding(8.dp)
                            .align(Alignment.BottomEnd)
                    ) {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier
                                .background(BlackTransparent50, VideoBadgeShape)
                                .padding(4.dp),
                        )
                    }
                }
                val lastTime = (video as? MediaWrapper)?.displayTime ?: -1
                val duration = (video as? MediaWrapper)?.length ?: 0L
                if (lastTime > 0 && duration > 0) {
                    val progress = (lastTime.toDouble() / duration).toFloat().coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        trackColor = WhiteTransparent50,
                        gapSize = 0.dp,
                        strokeCap = StrokeCap.Butt,
                        progress = { progress },
                        drawStopIndicator = {},
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter),
                    )
                }
            }

            if (expanded)
                ItemOptions(video, position, entry, onDismiss = {
                    expanded = false
                })

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            ) {
                Column(
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        video.title ?: "",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium,
                        color = if (focused) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .fadingMarquee(edgeWidth = 4.dp, marqueeOnlyOnFocus = true, isFocused = focused, fadeEdges = !cinema)
                    )
                    val descriptionText = rememberVideoDescription(video, inList = false)
                    if (descriptionText.isNotEmpty()) {
                        Text(
                            remember(video, descriptionText) { video.annotatedVideoDescription(descriptionText) },
                            inlineContent = presenceInlineContentMap,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 2.dp)
                        )
                    }
                }
                if (video.isFavorite || (video as? MediaWrapper)?.hasFlag(FAVORITE_FLAG) == true) {
                    Icon(
                        painterResource(R.drawable.ic_favorite),
                        contentDescription = stringResource(R.string.favorite),
                        modifier = Modifier
                            .padding(start = 8.dp)
                            .size(16.dp),
                        tint = if (focused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/**
 * Video groups with missing media describe their presence with markers ([getPresenceDescription]):
 * turn them into the present / missing icons of [presenceInlineContentMap], like the phone.
 */
private fun MediaLibraryItem.annotatedVideoDescription(description: String) =
    if (this is VideoGroup) description.getDescriptionAnnotated() else AnnotatedString(description)

private val VideoThumbnailShape = RoundedCornerShape(8.dp)
private val VideoBadgeShape = RoundedCornerShape(4.dp)

@Composable
private fun rememberVideoDescription(video: MediaLibraryItem, inList: Boolean): String {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    if (video !is Folder && video !is VideoGroup) {
        return remember(video, inList, configuration) { video.getVideoDescription(context, inList).orEmpty() }
    }
    val description by produceState("", video, inList, configuration) {
        value = withContext(Dispatchers.IO) { video.getVideoDescription(context, inList).orEmpty() }
    }
    return description
}

fun MediaLibraryItem.getVideoDescription(context: Context, inList: Boolean) = when (this) {
    is Folder -> {
        val count = mediaCount(Folder.TYPE_FOLDER_VIDEO)
        context.resources.getQuantityString(org.videolan.vlc.R.plurals.videos_quantity, count, count)
    }

    is VideoGroup -> {
        val count = mediaCount()
        if (count < 2)
            this.description
        else if (presentCount == count)
            context.resources.getQuantityString(org.videolan.vlc.R.plurals.videos_quantity, count, count)
        else if (presentCount == 0)
            context.resources.getString(org.videolan.vlc.R.string.no_video)
        else getPresenceDescription()
    }

    is MediaWrapper -> {
        if (length > 0) {
            val resolution = generateResolutionClass(width, height)
            if (inList && resolution !== null) {
                "${Tools.millisToString(length)}  •  $resolution"
            } else Tools.millisToString(length)
        } else null
    }

    else -> null
}


@Composable
fun VideoItemList(video: MediaLibraryItem, position: Int, entry: MediaListEntry, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val thumbnail = rememberThumbnail(video, 480)
    val image = remember(thumbnail) { thumbnail?.asImageBitmap() }
    val description = rememberVideoDescription(video, inList = true)
    var focused by remember { mutableStateOf(false) }
    var expanded by remember { mutableStateOf(false) }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .onFocusChanged {
                focused = it.isFocused
            }
            .openDetailsOnKey(video)
            .combinedClickable(
                onClick = {
                    onClick()
                },
                onLongClick = {
                    expanded = true
                },
                indication = null,
                interactionSource = null
            )
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type == PointerEventType.Enter) {
                            focused = true
                        }
                        if (event.type == PointerEventType.Exit) {
                            focused = false
                        }
                        if (event.type == PointerEventType.Press &&
                            event.buttons.isSecondaryPressed
                        ) {
                            event.changes.forEach { e -> e.consume() }
                            expanded = true
                        }
                    }
                }
            }
            .background(color = if (focused) WhiteTransparent10 else WhiteTransparent05, shape = MaterialTheme.shapes.medium)
    ) {
        Card {
            Box(
                modifier = Modifier
                    .padding(0.dp)
                    .fillMaxHeight()
                    .aspectRatio(16f / 9)
            ) {
                if (image != null) {
                    Image(
                        bitmap = image,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxHeight()
                            .aspectRatio(16f / 9)
                    )
                } else {
                    Image(
                        painter = painterResource(id = R.drawable.ic_video),
                        contentDescription = null,
                        modifier = Modifier
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .aspectRatio(16f / 9)
                    )
                }
                if (video is MediaWrapper && video.seen > 0) {
                    Box(
                        modifier = Modifier
                            .padding(4.dp)
                            .align(Alignment.TopEnd)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_check),
                            contentDescription = stringResource(R.string.media_seen),
                            modifier = Modifier
                                .background(BlackTransparent50, VideoBadgeShape)
                                .padding(4.dp),
                        )
                    }
                }
                val lastTime = (video as? MediaWrapper)?.displayTime ?: -1
                val duration = (video as? MediaWrapper)?.length ?: 0L
                if (lastTime > 0 && duration > 0) {
                    val progress = (lastTime.toDouble() / duration).toFloat().coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        trackColor = WhiteTransparent50,
                        gapSize = 0.dp,
                        strokeCap = StrokeCap.Butt,
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                    )
                }
            }
            if (expanded)
                ItemOptions(video, position, entry, onDismiss = {
                    expanded = false
                })
        }
        Column(
            modifier = Modifier
                .wrapContentHeight()
                .weight(1f)
                .align(Alignment.CenterVertically)
        ) {
            Text(
                video.title ?: "",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .padding(horizontal = 8.dp)
                    .fillMaxWidth()
            )

            Text(
                remember(video, description) { video.annotatedVideoDescription(description) },
                inlineContent = presenceInlineContentMap,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                modifier = Modifier
                    .padding(horizontal = 8.dp)
                    .fillMaxWidth()
            )
        }
        if (video.isFavorite || (video as? MediaWrapper)?.hasFlag(FAVORITE_FLAG) == true) {
            Icon(
                painterResource(R.drawable.ic_favorite),
                contentDescription = stringResource(R.string.favorite),
                modifier = Modifier
                    .padding(8.dp)
                    .size(16.dp)
            )
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun VideoItemPreview() {
    VlcPreview {
        Box(modifier = Modifier
            .padding(32.dp)
            .size(200.dp)) {
            VideoItem(
                video = DummyItem(1, "Video Title", "1:20:30"),
                entry = MediaListEntry.VIDEO,
                position = 0,
                onClick = {},
            )
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun VideoItemGridPreview() {
    val sampleVideos = listOf(
        DummyItem(1, "A Place of Peace and Beauty Movie", "1:42:00"),
        DummyItem(2, "A really long video title to test the UI of VLC and see if it causes issues", "2:15:30"),
        DummyItem(3, "Archangel Live Concert", "0:58:12"),
    )
    VlcPreview {
        Row(
            horizontalArrangement = Arrangement.spacedBy(28.dp),
            modifier = Modifier.padding(32.dp)
        ) {
            sampleVideos.forEachIndexed { index, item ->
                Box(modifier = Modifier.weight(1f)) {
                    VideoItem(
                        video = item,
                        entry = MediaListEntry.VIDEO,
                        position = index,
                        initialFocused = (index == 1),
                        onClick = {}
                    )
                }
            }
        }
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun VideoItemListPreview() {
    VlcPreview {
        VideoItemList(
            video = DummyItem(1, "Video Title", "1:20:30"),
            entry = MediaListEntry.VIDEO,
            position = 0,
            onClick = {}
        )
    }
}
