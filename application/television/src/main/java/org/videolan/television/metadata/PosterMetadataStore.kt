package org.videolan.television.metadata

import android.util.AtomicFile
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

internal fun posterHash(value: String): String {
    val hex = "0123456789abcdef"
    val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
    return buildString(digest.size * 2) {
        digest.forEach {
            append(hex[it.toInt() ushr 4 and 0x0f])
            append(hex[it.toInt() and 0x0f])
        }
    }
}

internal interface PosterAtomicFile {
    fun read(): ByteArray
    fun write(data: ByteArray)
}

internal class AndroidPosterAtomicFile(private val file: File) : PosterAtomicFile {
    private val atomic = AtomicFile(file)
    override fun read(): ByteArray = atomic.openRead().use {
        if (it.channel.size() > 2L * 1024 * 1024) throw IOException("Metadata file too large")
        it.readBytes()
    }

    override fun write(data: ByteArray) {
        file.parentFile?.mkdirs()
        val stream = atomic.startWrite()
        try {
            stream.write(data)
            // Surface sync failures before AtomicFile's finishWrite, which can only log them.
            stream.fd.sync()
            atomic.finishWrite(stream)
        } catch (error: IOException) {
            atomic.failWrite(stream)
            throw error
        }
    }
}

@Serializable
internal data class StoredPosterMetadata(
    val schema: Int = 1,
    val manual: PosterCandidate? = null,
    val revision: MediaRevision? = null,
    val local: PosterMetadata = PosterMetadata(),
    val tmdb: PosterMetadata = PosterMetadata(),
    val itunes: PosterMetadata = PosterMetadata(),
    val localPosters: List<PosterImage> = emptyList(),
    val localBackdrops: List<PosterImage> = emptyList(),
    val onlinePosters: List<PosterImage> = emptyList(),
    val onlineBackdrops: List<PosterImage> = emptyList(),
    val fetchedAt: Long = 0L,
    val onlineProfile: String? = null,
    val retryAt: Long = 0L,
    val onlineIdentity: ParsedIdentity? = null,
)

@Serializable
internal data class ParsedIdentity(
    val title: String,
    val aliases: List<String>,
    val year: Int?,
    val season: Int?,
    val episode: Int?,
    val imdb: String?,
    val tmdb: Int?,
    val isTv: Boolean,
)

internal class PosterMetadataStore(
    private val directory: File,
    private val files: (File) -> PosterAtomicFile = ::AndroidPosterAtomicFile,
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private fun file(key: MediaKey): PosterAtomicFile {
        val digest = posterHash(key.value)
        return files(File(directory, "${digest.take(2)}/$digest.json"))
    }

    fun read(key: MediaKey): StoredPosterMetadata = try {
        file(key).read().decodeToString().let { json.decodeFromString<StoredPosterMetadata>(it) }
            .takeIf { it.schema == 1 } ?: StoredPosterMetadata()
    } catch (_: SerializationException) {
        StoredPosterMetadata()
    } catch (_: IOException) {
        StoredPosterMetadata()
    }

    fun write(key: MediaKey, record: StoredPosterMetadata) {
        file(key).write(json.encodeToString(record).encodeToByteArray())
    }
}
