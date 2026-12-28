package org.videolan.television.metadata

import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.resources.util.getYear

/** Creates a scraper input using only fields already held by the medialibrary item. */
fun PosterMedia.Companion.from(media: MediaWrapper): PosterMedia? {
    if (media.type != MediaWrapper.TYPE_VIDEO) return null
    val uri = media.uri ?: return null
    val location = media.location
    // Android accepts unescaped characters in file and network locations.
    val encoded = if (location.startsWith('/')) location else location.replace(" ", "%20")
    val localUri = uri.scheme.equals("file", ignoreCase = true) &&
        (uri.authority.isNullOrEmpty() || uri.authority.equals("localhost", ignoreCase = true))
    val keyedLocation = encoded.takeIf { MediaKey.from(it) != null }
        ?: uri.path?.takeIf { localUri && it.startsWith('/') }
        ?: return null
    return PosterMedia(keyedLocation, media.fileName, PosterMetadata(
        title = media.title,
        year = media.getYear().toIntOrNull(),
        synopsis = media.description?.takeIf(String::isNotBlank),
        poster = media.artworkMrl?.let { MediaKey.localFile(it) }?.let { PosterImage(it.path, local = true) },
    ), modifiedAt = media.lastModified.takeIf { it > 0 })
}
