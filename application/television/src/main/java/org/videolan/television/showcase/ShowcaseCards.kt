package org.videolan.television.showcase

import android.content.Context
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.resources.AndroidDevices
import org.videolan.television.R
import org.videolan.television.ui.AudioPlayerActivity
import org.videolan.television.ui.MediaInfoActivity
import org.videolan.television.ui.nativeview.CinemaShelfCard
import org.videolan.television.ui.nativeview.CinemaShelfDevice
import org.videolan.television.ui.nativeview.CinemaSource
import org.videolan.television.ui.nativeview.SourceKind
import org.videolan.television.ui.nativeview.showcaseProtocol

internal fun ShowcaseMedia.shelfCard(
    catalog: TvShowcaseCatalog,
    width: Float,
    showDetail: Boolean = true,
    showProgress: Boolean = false,
    showBadge: Boolean = true,
) = CinemaShelfCard(
    id, title, width, R.drawable.ic_video, detail = detail.takeIf { showDetail },
    image = catalog.artwork(art)?.bitmap,
    progress = progress.takeIf { showProgress },
    badge = badge?.let { if (it.startsWith("4K ·")) "4K HDR" else it }.takeIf { showBadge },
)

internal fun TvShowcaseCatalog.openMedia(context: Context, item: ShowcaseMedia) {
    when {
        detail(item.id) != null -> MediaInfoActivity.startShowcase(context, item.id)
        audio(item.id) != null -> AudioPlayerActivity.startShowcase(context, item.id)
        else -> showSelection(context, item.title)
    }
}

internal fun ShowcaseDevice.shelfCard(width: Float): CinemaShelfCard {
    val icon = when (protocol) {
        ShowcaseProtocol.Local -> R.drawable.ic_storage
        ShowcaseProtocol.Smb, ShowcaseProtocol.WebDav, ShowcaseProtocol.Upnp -> R.drawable.ic_network_big
        else -> R.drawable.ic_folder
    }
    return CinemaShelfCard(
        "showcase:$id", title, width, icon, detail,
        device = CinemaShelfDevice(status, usage, usageLabel),
    )
}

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
