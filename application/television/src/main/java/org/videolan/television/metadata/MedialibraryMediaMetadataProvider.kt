package org.videolan.television.metadata

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import javax.inject.Inject
import javax.inject.Singleton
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

/** Presents repository snapshots and retains the existing VLC artwork fallback. */
@Singleton
class MedialibraryMediaMetadataProvider @Inject constructor(
    private val posters: PosterMetadataRepository,
) : MediaMetadataProvider {
    private val decoder = Semaphore(2)
    private val cache = object : LruCache<ArtworkKey, Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: ArtworkKey, value: Bitmap) = value.allocationByteCount
    }

    override suspend fun describe(item: MediaLibraryItem): MediaPresentation {
        val media = item as? MediaWrapper
        val resolution = media?.let {
            if (it.width > 0 && it.height > 0) "${it.width}×${it.height}" else null
        }
        val movie = media?.let { PosterMedia.from(it) }
        val snapshot = movie?.key?.let { posters.readSnapshot(it, movie) }
        if (movie != null) posters.enqueueIfNeeded(movie)
        val metadata = snapshot?.metadata
        return MediaPresentation(
            title = metadata?.title ?: item.title.orEmpty(),
            durationMs = media?.length?.takeIf { it > 0 },
            year = metadata?.year ?: item.getYear().toIntOrNull(),
            resolution = resolution,
            synopsis = metadata?.synopsis,
            rating = metadata?.rating,
            poster = metadata?.poster?.let { ArtworkReference(it.location) },
            backdrop = metadata?.backdrop?.let { ArtworkReference(it.location) },
            hasValidPoster = snapshot?.hasValidPoster == true,
            originalTitle = metadata?.originalTitle,
        )
    }

    override suspend fun loadArtwork(
        item: MediaLibraryItem,
        role: ArtworkRole,
        targetPixels: Int,
    ): MediaArtwork? = withContext(Dispatchers.IO) {
        val media = item as? MediaWrapper
        val movie = media?.let { PosterMedia.from(it) }
        if (movie != null) {
            posters.enqueueIfNeeded(movie)
            val artwork = movie.key?.let { posters.loadArtwork(it, role, targetPixels) }
            if (artwork != null) {
                val tint = if (role == ArtworkRole.Thumbnail) ArtworkPalette.color(artwork.image, artwork.bitmap)
                    else ArtworkPalette.fallback
                return@withContext MediaArtwork(artwork.bitmap, tint)
            }
        }
        val indexed = localFile(item.artworkMrl)
        val frame = media?.takeIf {
            it.id > 0 && ThumbnailsProvider.isMediaVideo(it)
        }?.let { localFile(ThumbnailsProvider.getMediaCacheKey(true, it)) }
        val wideVideo = role == ArtworkRole.Backdrop && media?.type == MediaWrapper.TYPE_VIDEO
        val files = if (wideVideo) listOfNotNull(frame, indexed) else listOfNotNull(indexed, frame)
        for (file in files.distinct()) {
            val revision = FileRevision(file.path, file.lastModified(), file.length())
            val key = ArtworkKey(revision, targetPixels.coerceIn(64, 1440))
            val bitmap = cache.get(key) ?: decoder.withPermit {
                cache.get(key) ?: decode(file, key.size)?.also {
                    it.prepareToDraw()
                    cache.put(key, it)
                }
            } ?: continue
            if (wideVideo && bitmap.width <= bitmap.height) continue
            val tint = if (role == ArtworkRole.Thumbnail) ArtworkPalette.color(revision, bitmap)
                else ArtworkPalette.fallback
            return@withContext MediaArtwork(bitmap, tint)
        }
        null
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
