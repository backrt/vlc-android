package org.videolan.television.ui.compose.composable.lists

import org.videolan.television.ui.compose.theme.CinemaCardFocusStroke
import org.videolan.television.ui.compose.theme.CinemaGlass
import org.videolan.television.ui.compose.theme.CinemaCopperStart
import org.videolan.television.ui.compose.theme.CinemaCopperEnd
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.foundation.layout.BoxScope
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.television.metadata.MediaArtwork
import org.videolan.television.showcase.LocalTvShowcaseCatalog
import org.videolan.television.showcase.ShowcaseMedia
import org.videolan.television.ui.compose.composable.components.specularRim
import org.videolan.television.ui.compose.composable.items.homeCardGlow
import org.videolan.television.ui.compose.theme.CinemaCopperLight
import org.videolan.television.ui.compose.theme.CinemaTextMuted
import org.videolan.television.ui.compose.theme.CinemaTextPrimary
import org.videolan.television.ui.compose.theme.Gray900
import org.videolan.television.ui.compose.theme.VlcTVTheme
import org.videolan.television.ui.compose.utils.homeMediaKey
import org.videolan.television.viewmodel.resumeProgress

@Composable
internal fun HomeLane(
    title: String,
    items: List<MediaLibraryItem>,
    showcase: List<ShowcaseMedia>,
    horizontalInset: Dp,
    aspect: Float,
    @DrawableRes placeholder: Int,
    revision: Long = 0,
    showProgress: Boolean = false,
    selection: CinemaShelfSelection,
    onMoveUp: () -> Boolean,
    onMoveDown: () -> Boolean,
    loadArtwork: (suspend (MediaLibraryItem, Int) -> MediaArtwork?)? = null,
    onFocus: (MediaLibraryItem, Boolean, CinemaShelfSelection) -> Unit,
    onShowcaseFocus: (ShowcaseMedia, Boolean, CinemaShelfSelection) -> Unit,
    onClick: (MediaLibraryItem) -> Unit,
) {
    val context = LocalContext.current
    val catalog = LocalTvShowcaseCatalog.current
    val index = remember(items, revision) { items.associateBy { it.homeMediaKey() } }
    val showcaseIndex = remember(showcase) { showcase.associateBy { it.id } }
    val dims = VlcTVTheme.dimens
    val width = when {
        items.isEmpty() -> if (showProgress) 212.dp else 128.dp
        aspect > 1f -> dims.cinemaVideoWidth
        else -> dims.cinemaSquareWidth
    }
    val pixels = if (aspect == 1f) 320 else 480
    val cards = remember(index, revision, showcaseIndex, catalog, width, showProgress, aspect) {
        if (index.isEmpty()) showcaseIndex.values.map {
            it.shelfCard(catalog, width, showDetail = false, showProgress = showProgress, showBadge = !showProgress && aspect != 1f)
        } else index.map { (key, item) ->
            CinemaShelfCard(
                key, item.title.orEmpty(), width, placeholder,
                artKey = "home:$key:${item.artworkMrl}:$revision:$pixels",
                progress = if (showProgress) (item as? MediaWrapper)?.resumeProgress else null,
            )
        }
    }
    Column {
        Text(title, color = CinemaTextPrimary, style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = horizontalInset))
        LeanbackCinemaShelf(
            cards, horizontalInset, selection = selection, artworkHeight = width / aspect,
            onMoveUp = onMoveUp, onMoveDown = onMoveDown,
            loadArtwork = { card -> index[card.key]?.let { loadArtwork?.invoke(it, pixels) } },
            onFocused = { key, focused ->
                index[key]?.let { onFocus(it, focused, selection) }
                    ?: showcaseIndex[key]?.let { onShowcaseFocus(it, focused, selection) }
            },
            onClick = { key ->
                index[key]?.let(onClick) ?: showcaseIndex[key]?.let { catalog.openMedia(context, it) }
            },
        )
    }
}

@Composable
internal fun CinemaMediaCard(
    title: String,
    artwork: ImageBitmap?,
    aspect: Float,
    @DrawableRes placeholder: Int,
    modifier: Modifier = Modifier,
    tint: Color = CinemaCopperLight,
    progress: Float? = null,
    detail: String? = null,
    badge: String? = null,
    timestamp: String? = null,
    cover: (@Composable BoxScope.() -> Unit)? = null,
    onFocus: (Boolean) -> Unit = {},
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val focusLevel = animateFloatAsState(if (focused) 1f else 0f, tween(180), label = "Card focus")
    val lift = VlcTVTheme.dimens.cinemaFocusScale - 1f
    val raised by remember { derivedStateOf { focused || focusLevel.value > 0f } }
    Column(
        modifier.zIndex(if (raised) 1f else 0f).onFocusChanged {
            if (focused != it.isFocused) {
                focused = it.isFocused
                onFocus(focused)
            }
        }.clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onClick),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(aspect)) {
            if (raised) {
                Box(Modifier.matchParentSize().homeCardGlow(tint) { focusLevel.value })
            }
            Box(
                Modifier.matchParentSize().graphicsLayer {
                    val scale = 1f + lift * focusLevel.value
                    scaleX = scale
                    scaleY = scale
                }.specularRim(12.dp, focusWidth = CinemaCardFocusStroke, focus = { focusLevel.value }) { 0.25f + 0.75f * focusLevel.value }.clip(HomeCardShape).background(Gray900),
                contentAlignment = Alignment.Center,
            ) {
                if (cover != null) {
                    cover()
                } else if (artwork != null) {
                    Image(artwork, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                } else {
                    Icon(painterResource(placeholder), null, Modifier.size(32.dp), tint = CinemaCopperLight)
                }
                Box(Modifier.matchParentSize().drawWithCache {
                    val film = Brush.verticalGradient(*HomeCardFilmStops)
                    onDrawBehind { drawRect(film) }
                })
                if (badge != null) {
                    Text(
                        badge,
                        Modifier.align(Alignment.TopEnd).padding(6.dp)
                            .background(ShowcaseBadgeBackground, HomeCardShape).padding(horizontal = 7.dp, vertical = 3.dp),
                        style = MaterialTheme.typography.labelSmall, color = Color.White, maxLines = 1,
                    )
                }
                if (timestamp != null) {
                    Text(
                        timestamp,
                        Modifier.align(Alignment.BottomEnd).padding(6.dp)
                            .background(ShowcaseBadgeBackground, HomeCardShape)
                            .padding(horizontal = 7.dp, vertical = 3.dp),
                        style = MaterialTheme.typography.labelSmall, color = Color.White, maxLines = 1,
                    )
                }
                if (progress != null) {
                    Box(
                        Modifier.align(Alignment.BottomCenter).padding(horizontal = 8.dp, vertical = 7.dp)
                            .fillMaxWidth().height(2.dp).progressSemantics(progress)
                            .background(HomeProgressTrack, HomeProgressShape),
                    ) {
                        Box(Modifier.fillMaxWidth(progress).fillMaxHeight().background(Brush.horizontalGradient(listOf(CinemaCopperStart, CinemaCopperEnd)), HomeProgressShape))
                    }
                }
            }
        }
        Text(
            title,
            Modifier.padding(top = 8.dp),
            color = CinemaTextPrimary,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!detail.isNullOrBlank()) {
            Text(detail, style = MaterialTheme.typography.bodySmall,
                color = CinemaTextMuted,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

private val ShowcaseBadgeBackground = CinemaGlass.copy(alpha = .74f)
private val HomeCardShape = RoundedCornerShape(12.dp)
private val HomeProgressShape = RoundedCornerShape(50)
private val HomeProgressTrack = Color(0x8C000000)
private val HomeCardFilmStops = arrayOf(
    0f to CinemaCopperLight.copy(alpha = 0.10f), 0.24f to Color.Transparent,
    0.65f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.34f),
)
