package org.videolan.television.ui.compose.composable.lists

import org.videolan.television.ui.compose.theme.CinemaCopperGlow
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import android.content.Context
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.resources.AndroidDevices
import org.videolan.television.R
import org.videolan.television.showcase.LocalTvShowcaseCatalog
import org.videolan.television.showcase.ShowcaseDevice
import org.videolan.television.showcase.ShowcaseFolder
import org.videolan.television.showcase.ShowcaseMedia
import org.videolan.television.showcase.ShowcaseProtocol
import org.videolan.television.showcase.TvShowcaseCatalog
import org.videolan.television.showcase.showSelection
import org.videolan.television.ui.AudioPlayerActivity
import org.videolan.television.ui.MediaInfoActivity
import org.videolan.television.ui.compose.composable.components.SourceGreen
import org.videolan.television.ui.compose.theme.CinemaCopperLight
import org.videolan.television.ui.compose.utils.TvGridBringIntoViewSpec
import java.util.Locale

@Composable
internal fun ShowcaseMediaRow(
    title: String,
    media: List<ShowcaseMedia>,
    inset: Dp,
    aspect: Float,
    cardWidth: Dp,
    progress: Boolean = false,
    showDetail: Boolean = false,
    selection: CinemaShelfSelection = rememberCinemaShelfSelection(),
    onMoveUp: (() -> Boolean)? = null,
    onMoveDown: (() -> Boolean)? = null,
    onFocus: (ShowcaseMedia, Boolean, CinemaShelfSelection) -> Unit = { _, _, _ -> },
) {
    val catalog = LocalTvShowcaseCatalog.current
    val context = LocalContext.current
    val index = remember(media) { media.associateBy { it.id } }
    val cards = remember(index, catalog, cardWidth, showDetail, progress, aspect) {
        index.values.map {
            it.shelfCard(catalog, cardWidth, showDetail, progress, showBadge = !progress && aspect != 1f)
        }
    }
    Column {
        Text(title, Modifier.padding(horizontal = inset), style = MaterialTheme.typography.titleLarge)
        LeanbackCinemaShelf(
            cards, inset, selection = selection, artworkHeight = cardWidth / aspect,
            onMoveUp = onMoveUp, onMoveDown = onMoveDown,
            onFocused = { key, focused -> index[key]?.let { onFocus(it, focused, selection) } },
            onClick = { key -> index[key]?.let { catalog.openMedia(context, it) } },
        )
    }
}

internal fun ShowcaseMedia.shelfCard(
    catalog: TvShowcaseCatalog,
    width: Dp,
    showDetail: Boolean = true,
    showProgress: Boolean = false,
    showBadge: Boolean = true,
): CinemaShelfCard {
    val artwork = catalog.artwork(art)
    return CinemaShelfCard(
        id, title, width, R.drawable.ic_video, detail = detail.takeIf { showDetail },
        image = artwork?.image?.asAndroidBitmap(), tint = CinemaCopperGlow.toArgb(),
        progress = progress.takeIf { showProgress },
        badge = badge?.let { if (it.startsWith("4K ·")) "4K HDR" else it }.takeIf { showBadge },
    )
}

internal fun TvShowcaseCatalog.openMedia(context: Context, item: ShowcaseMedia) {
    when {
        detail(item.id) != null -> MediaInfoActivity.startShowcase(context, item.id)
        audio(item.id) != null -> AudioPlayerActivity.startShowcase(context, item.id)
        else -> showSelection(context, item.title)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ShowcaseMediaGrid(media: List<ShowcaseMedia>, music: Boolean, modifier: Modifier = Modifier) {
    CompositionLocalProvider(LocalBringIntoViewSpec provides TvGridBringIntoViewSpec) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(if (music) 5 else 4),
            modifier = modifier.fillMaxSize().focusRestorer().focusGroup(),
            contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 14.dp, bottom = 28.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            items(media, key = { it.id }, contentType = { "showcase-cover" }) { item ->
                ShowcaseMediaCard(item, if (music) 1f else 16f / 9f)
            }
        }
    }
}

@Composable
internal fun ShowcaseMediaCard(
    item: ShowcaseMedia,
    aspect: Float,
    modifier: Modifier = Modifier,
    showProgress: Boolean = false,
    showDetail: Boolean = true,
    showBadge: Boolean = true,
    onFocus: (Boolean) -> Unit = {},
    onClick: (() -> Unit)? = null,
) {
    val catalog = LocalTvShowcaseCatalog.current
    val context = LocalContext.current
    val art = catalog.artwork(item.art)
    CinemaMediaCard(
        title = item.title, detail = item.detail.takeIf { showDetail }, artwork = art?.image,
        placeholder = R.drawable.ic_video, aspect = aspect, modifier = modifier,
        tint = CinemaCopperGlow, progress = item.progress.takeIf { showProgress },
        badge = item.badge?.let { if (it.startsWith("4K ·")) "4K HDR" else it }.takeIf { showBadge },
        onFocus = onFocus,
        onClick = onClick ?: {
            catalog.openMedia(context, item)
        },
    )
}

internal fun ShowcaseDevice.shelfCard(width: Dp): CinemaShelfCard {
    val icon = when (protocol) {
        ShowcaseProtocol.Local -> R.drawable.ic_storage
        ShowcaseProtocol.Smb, ShowcaseProtocol.WebDav, ShowcaseProtocol.Upnp -> R.drawable.ic_network_big
        else -> R.drawable.ic_folder
    }
    return CinemaShelfCard(
        "showcase:$id", title, width, icon, detail,
        tint = if (status != null) SourceGreen.toArgb() else CinemaCopperLight.toArgb(),
        device = CinemaShelfDevice(status, usage, usageLabel),
    )
}

internal fun ShowcaseFolder.shelfCard(catalog: TvShowcaseCatalog, width: Dp) =
    CinemaShelfCard(id, title, width, R.drawable.ic_folder, detail,
        folderCovers = covers.mapNotNull { catalog.artwork(it)?.image?.asAndroidBitmap() })

internal fun showcaseFallbackDevices(real: List<CinemaSource>, mock: List<ShowcaseDevice>): List<ShowcaseDevice> {
    if (mock.isEmpty()) return emptyList()
    val present = real.mapNotNull { source ->
        val media = source.item as? MediaWrapper
        val internal = source.kind == SourceKind.Storage &&
            media?.uri?.path?.trimEnd('/') == AndroidDevices.EXTERNAL_PUBLIC_DIRECTORY.trimEnd('/')
        source.showcaseProtocol().takeUnless { internal }
    }.toSet()
    return mock.filterNot { it.protocol in present }
}

internal fun CinemaSource.showcaseProtocol(): ShowcaseProtocol? {
    if (kind == SourceKind.Storage) return ShowcaseProtocol.Local
    val scheme = (item as? MediaWrapper)?.uri?.scheme
    return when (scheme?.lowercase(Locale.ROOT)) {
        "smb", "cifs" -> ShowcaseProtocol.Smb
        "webdav", "webdavs", "dav", "davs" -> ShowcaseProtocol.WebDav
        "upnp", "dlna" -> ShowcaseProtocol.Upnp
        else -> null
    }
}
