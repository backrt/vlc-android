package org.videolan.television.metadata

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.resources.util.getYear
import org.videolan.vlc.util.ThumbnailsProvider
import java.io.File

/** Uses existing VLC artwork files. Decoding cannot dispatch a cover download or a thumbnail request. */
class MedialibraryMediaMetadataProvider @Inject constructor() : MediaMetadataProvider {
    private val decoder = Semaphore(2)
    private val cache = object : LruCache<ArtworkKey, Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: ArtworkKey, value: Bitmap) = value.allocationByteCount
    }

    override suspend fun describe(item: MediaLibraryItem): MediaPresentation {
        val media = item as? MediaWrapper
        val resolution = media?.let {
            if (it.width > 0 && it.height > 0) "${it.width}×${it.height}" else null
        }
        return MediaPresentation(
            title = item.title.orEmpty(),
            durationMs = media?.length?.takeIf { it > 0 },
            year = item.getYear().toIntOrNull(),
            resolution = resolution,
        )
    }

    override suspend fun loadArtwork(
        item: MediaLibraryItem,
        role: ArtworkRole,
        targetPixels: Int,
    ): MediaArtwork? = withContext(Dispatchers.IO) {
        val media = item as? MediaWrapper
        val file = localFile(item.artworkMrl) ?: media?.takeIf {
            it.id > 0 && ThumbnailsProvider.isMediaVideo(it)
        }?.let { localFile(ThumbnailsProvider.getMediaCacheKey(true, it)) }
            ?: return@withContext null
        // All artwork roles fall back to the indexed image until another provider supplies richer art.
        val revision = FileRevision(file.path, file.lastModified(), file.length())
        val key = ArtworkKey(revision, targetPixels.coerceIn(64, 1440))
        val bitmap = cache.get(key) ?: decoder.withPermit {
            cache.get(key) ?: decode(file, key.size)?.also {
                it.prepareToDraw()
                cache.put(key, it)
            }
        } ?: return@withContext null
        val tint = if (role == ArtworkRole.Thumbnail) ArtworkPalette.color(revision, bitmap)
            else ArtworkPalette.fallback
        MediaArtwork(bitmap, tint)
    }

    private fun localFile(location: String?): File? {
        if (location.isNullOrBlank()) return null
        val uri = Uri.parse(location)
        val path = when {
            uri.scheme == null -> Uri.decode(location)
            uri.scheme.equals("file", ignoreCase = true) && uri.authority.isNullOrEmpty() -> uri.path
            else -> null
        }
        return path?.takeIf { it.startsWith('/') }?.let(::File)?.takeIf { it.isFile && it.canRead() }
    }

    private fun decode(file: File, size: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val longestEdge = maxOf(bounds.outWidth, bounds.outHeight)
        val options = BitmapFactory.Options().apply {
            inSampleSize = 1
            while (longestEdge / inSampleSize / 2 >= size) inSampleSize *= 2
        }
        val decoded = BitmapFactory.decodeFile(file.path, options) ?: return null
        val ratio = size.toFloat() / maxOf(decoded.width, decoded.height)
        if (ratio >= 1f) return decoded
        val scaled = Bitmap.createScaledBitmap(
            decoded,
            (decoded.width * ratio).roundToInt().coerceAtLeast(1),
            (decoded.height * ratio).roundToInt().coerceAtLeast(1),
            true,
        )
        if (scaled !== decoded) decoded.recycle()
        return scaled
    }

    private data class FileRevision(val path: String, val modified: Long, val bytes: Long)
    private data class ArtworkKey(val file: FileRevision, val size: Int)
}
