package org.videolan.television.ui.nativeview

import java.util.Locale
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.television.R
import org.videolan.television.showcase.ShowcaseProtocol
import org.videolan.television.util.homeMediaKey

internal data class BrowseSources(
    val favorites: List<MediaLibraryItem>?,
    val storages: List<MediaLibraryItem>?,
    val networks: List<MediaLibraryItem>,
    val favoritesDescription: Pair<Int, String>?,
    val storagesDescription: Pair<Int, String>?,
)

internal enum class SourceKind { Storage, Network, Favorite }

internal data class CinemaSource(
    val item: MediaLibraryItem,
    val kind: SourceKind,
    val detail: String?,
    val discovered: Boolean = false,
) {
    val key = item.homeMediaKey()
}

internal fun BrowseSources.asCinemaSources(): List<CinemaSource> {
    val discoveredDevices = networks.filterIsInstance<MediaWrapper>()
    val discoveredKeys = discoveredDevices.mapTo(mutableSetOf()) { it.homeMediaKey() }
    return storages.orEmpty().mapIndexed { index, item ->
        CinemaSource(item, SourceKind.Storage, storagesDescription?.takeIf { it.first == index }?.second)
    } + discoveredDevices.map { CinemaSource(it, SourceKind.Network, it.description, discovered = true) } +
        favorites.orEmpty().mapIndexed { index, item ->
            CinemaSource(item, SourceKind.Favorite, favoritesDescription?.takeIf { it.first == index }?.second,
                discovered = item.homeMediaKey() in discoveredKeys)
        }
}

internal fun CinemaSource.shelfCard(width: Float, discoveredLabel: String) = CinemaShelfCard(
    key, item.title.orEmpty(), width, icon(), detail = description(),
    device = CinemaShelfDevice(discoveredLabel.takeIf { discovered }),
)

internal fun CinemaSource.description(): String {
    val uri = (item as? MediaWrapper)?.uri
    val host = uri?.host?.takeIf { it.isNotBlank() }
    val protocol = uri?.scheme?.uppercase(Locale.ROOT)?.takeUnless { it == "FILE" || it == "CONTENT" }
    val location = listOfNotNull(protocol, host).joinToString(" · ").ifBlank { uri?.path.orEmpty() }
    return detail?.takeIf { it.isNotBlank() } ?: item.description?.takeIf { it.isNotBlank() } ?: location
}

internal fun CinemaSource.icon() = when (kind) {
    SourceKind.Storage -> R.drawable.ic_storage
    SourceKind.Network -> R.drawable.ic_network_big
    SourceKind.Favorite -> R.drawable.ic_folder
}

internal fun CinemaSource.showcaseProtocol(): ShowcaseProtocol? {
    if (kind == SourceKind.Storage) return ShowcaseProtocol.Local
    val scheme = (item as? MediaWrapper)?.uri?.scheme
    return when (scheme?.lowercase(Locale.ROOT)) {
        "file", "content" -> ShowcaseProtocol.Local
        "smb", "cifs" -> ShowcaseProtocol.Smb
        "webdav", "webdavs", "dav", "davs" -> ShowcaseProtocol.WebDav
        "upnp", "dlna" -> ShowcaseProtocol.Upnp
        else -> null
    }
}
