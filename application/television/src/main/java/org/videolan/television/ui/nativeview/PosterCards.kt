package org.videolan.television.ui.nativeview

import android.os.SystemClock
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.delay
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.television.metadata.ArtworkRole
import org.videolan.television.metadata.MediaArtwork
import org.videolan.television.metadata.MediaKey
import org.videolan.television.metadata.MediaMetadataProvider
import org.videolan.television.metadata.PosterMedia
import org.videolan.television.metadata.PosterMetadataRepository
import org.videolan.television.metadata.PosterMetadataSnapshot
import org.videolan.television.metadata.from

internal data class VideoCardMetadata(
    val snapshot: PosterMetadataSnapshot?, val cacheVersion: Long, val mediaKey: MediaKey? = null,
)

internal fun MediaLibraryItem.posterInput() = (this as? MediaWrapper)?.let { PosterMedia.from(it) }

internal suspend fun PosterMetadataRepository.cardMetadata(media: PosterMedia): VideoCardMetadata =
    VideoCardMetadata(media.key?.let { readSnapshot(it, media) }, artworkCacheVersion, media.key)

/** Paging can append cells while scrolling. Existing cells keep their applied metadata until the idle commit. */
internal class PosterTileMetadata {
    private var applied = emptyMap<String, VideoCardMetadata>()

    suspend fun project(
        tiles: List<CinemaGridItem>,
        media: Map<String, PosterMedia>,
        refreshExisting: Boolean,
        resolve: suspend (PosterMedia) -> VideoCardMetadata,
    ): List<CinemaGridItem> {
        val previous = applied
        val next = HashMap<String, VideoCardMetadata>(media.size)
        val result = tiles.map { tile ->
            val input = media[tile.card.key] ?: return@map tile
            val value = previous[tile.card.key]?.takeIf { !refreshExisting && it.mediaKey == input.key } ?: resolve(input)
            next[tile.card.key] = value
            tile.copy(card = tile.card.withVideoMetadata(value, allowPortrait = true))
        }
        applied = next
        return result
    }
}

internal fun CinemaShelfCard.withVideoMetadata(value: VideoCardMetadata, allowPortrait: Boolean): CinemaShelfCard {
    val snapshot = value.snapshot
    val metadata = snapshot?.metadata
    val portrait = allowPortrait && snapshot?.hasValidPoster == true
    val role = if (portrait) ArtworkRole.Poster else ArtworkRole.Backdrop
    val image = if (portrait) metadata?.poster else metadata?.backdrop
    return copy(
        title = metadata?.title ?: title,
        badge = metadata?.year?.toString() ?: badge,
        artworkRole = role,
        artKey = "${artKey.orEmpty()}|${value.mediaKey?.value.orEmpty()}|$role|${image.orEmptyKey()}|${value.cacheVersion}",
    )
}

private fun org.videolan.television.metadata.PosterImage?.orEmptyKey() =
    this?.let { "${it.location}|${it.fallbackLocation}|${it.revision}" }.orEmpty()

internal fun cinemaArtworkHeight(width: Int, role: ArtworkRole?, default: Int): Int =
    if (role == ArtworkRole.Poster) (width * 1.5f + .5f).toInt() else default

internal suspend fun MediaMetadataProvider.loadVideoCardArtwork(
    item: MediaLibraryItem, card: CinemaShelfCard, pixels: Int,
): MediaArtwork? {
    val role = card.artworkRole ?: return item.catalogArtwork(card.wideArtwork)
    val resolved = loadArtwork(item, role, pixels)
    if (role == ArtworkRole.Poster) return resolved?.takeIf { it.bitmap.width < it.bitmap.height }
    if (resolved != null) return resolved
    return item.catalogArtwork(wide = true)?.takeIf { it.bitmap.width > it.bitmap.height }
}

internal suspend fun RecyclerView.awaitPosterLayoutIdle(lastNavigation: () -> Long) {
    while (true) {
        val quiet = SystemClock.uptimeMillis() - lastNavigation()
        if (!isComputingLayout && scrollState == RecyclerView.SCROLL_STATE_IDLE && quiet >= 160L) return
        delay(40L)
    }
}
