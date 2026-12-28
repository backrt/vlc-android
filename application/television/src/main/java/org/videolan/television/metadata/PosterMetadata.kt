package org.videolan.television.metadata

import java.io.File
import java.net.URI
import java.util.Locale
import kotlinx.serialization.Serializable

@JvmInline
value class MediaKey private constructor(val value: String) {
    companion object {
        fun from(location: String): MediaKey? {
            if (location.startsWith('/')) return local(File(location))
            val uri = try { URI(location).normalize() } catch (_: IllegalArgumentException) {
                return null
            } catch (_: java.net.URISyntaxException) {
                return null
            }
            val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
            if (scheme == "file") {
                if (!uri.rawAuthority.isNullOrEmpty() && !uri.rawAuthority.equals("localhost", true)) return null
                return uri.path?.takeIf { it.startsWith('/') }?.let { local(File(it)) }
            }
            val authority = uri.rawAuthority?.substringAfterLast('@')?.lowercase(Locale.ROOT)
                ?.takeIf(String::isNotBlank) ?: return null
            var path = uri.rawPath.orEmpty()
            if (scheme == "content" && path.startsWith("/tree/") && "/document/" in path) {
                path = "/document/" + path.substringAfter("/document/")
            }
            return MediaKey("$scheme://$authority$path")
        }

        private fun local(file: File) = MediaKey(
            URI("file", "", file.absolutePath, null).normalize().toASCIIString()
        )

        internal fun localFile(location: String): File? {
            val key = from(location)?.value ?: return null
            return if (key.startsWith("file:")) File(URI(key)) else null
        }
    }
}

data class PosterMedia(
    val location: String,
    val filename: String? = null,
    val vlc: PosterMetadata = PosterMetadata(),
    val size: Long? = null,
    val modifiedAt: Long? = null,
) {
    val key: MediaKey? = MediaKey.from(location)

    companion object
}

@Serializable
data class PosterMetadata(
    val title: String? = null,
    val originalTitle: String? = null,
    val year: Int? = null,
    val rating: Float? = null,
    val genres: List<String> = emptyList(),
    val synopsis: String? = null,
    val imdbId: String? = null,
    val tmdbId: Int? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val poster: PosterImage? = null,
    val backdrop: PosterImage? = null,
    val episodeTitle: String? = null,
) {
    internal fun fillFrom(other: PosterMetadata) = PosterMetadata(
        title ?: other.title, originalTitle ?: other.originalTitle, year ?: other.year,
        rating ?: other.rating, genres.ifEmpty { other.genres }, synopsis ?: other.synopsis,
        imdbId ?: other.imdbId, tmdbId ?: other.tmdbId, season ?: other.season,
        episode ?: other.episode, poster ?: other.poster, backdrop ?: other.backdrop,
        episodeTitle ?: other.episodeTitle,
    )
}

@Serializable
data class PosterImage(
    val location: String,
    val fallbackLocation: String? = null,
    val local: Boolean = false,
    val revision: String? = null,
)

@Serializable
enum class PosterSource { TMDB, ITUNES_TW, ITUNES_HK, ITUNES_US }

@Serializable
data class PosterCandidate(
    val source: PosterSource,
    val id: String,
    val isTv: Boolean,
    val metadata: PosterMetadata,
)

data class PosterMetadataSnapshot(
    val metadata: PosterMetadata,
    val manualMatch: PosterCandidate?,
    val hasValidPoster: Boolean,
)

@Serializable
internal data class MediaRevision(val size: Long?, val modifiedAt: Long?, val sidecars: String? = null)
