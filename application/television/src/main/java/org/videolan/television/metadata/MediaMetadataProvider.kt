package org.videolan.television.metadata

import android.graphics.Bitmap
import org.videolan.medialibrary.media.MediaLibraryItem

/** Presentation data can be enriched without changing the media item used for playback. */
interface MediaMetadataProvider {
    suspend fun describe(item: MediaLibraryItem): MediaPresentation
    suspend fun loadArtwork(item: MediaLibraryItem, role: ArtworkRole, targetPixels: Int): MediaArtwork?
}

data class MediaPresentation(
    val title: String,
    val durationMs: Long? = null,
    val year: Int? = null,
    val resolution: String? = null,
    val synopsis: String? = null,
    val rating: Float? = null,
    val poster: ArtworkReference? = null,
    val backdrop: ArtworkReference? = null,
    val hasValidPoster: Boolean = false,
    val originalTitle: String? = null,
)

@JvmInline
value class ArtworkReference(val location: String)

enum class ArtworkRole { Thumbnail, Poster, Backdrop }

data class MediaArtwork(val bitmap: Bitmap, val ambientColor: Int)
