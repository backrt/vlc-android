package org.videolan.television.metadata

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.Locale
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class SidecarEntry(
    val name: String,
    val location: String,
    val size: Long?,
    val modifiedAt: Long?,
    val directory: Boolean = false,
) {
    fun image() = PosterImage(location, local = true, revision = "$size:$modifiedAt")
}

internal data class SidecarLocation(val media: SidecarEntry, val parents: List<SidecarEntry>)

internal interface SidecarFiles {
    fun locate(media: PosterMedia): SidecarLocation?
    fun list(directory: SidecarEntry): List<SidecarEntry>?
    fun open(entry: SidecarEntry): InputStream?
}

internal open class LocalSidecarFiles : SidecarFiles {
    override fun locate(media: PosterMedia): SidecarLocation? {
        val file = MediaKey.localFile(media.location) ?: return null
        val parents = generateSequence(file.parentFile) { it.parentFile }.take(3).map(::entry).toList()
        return SidecarLocation(entry(file), parents)
    }

    override fun list(directory: SidecarEntry): List<SidecarEntry>? {
        val dir = File(directory.location)
        val root = dir.canonicalFile
        return dir.listFiles()?.mapNotNull { file ->
            // Keep video symlinks in the count, but only resolve sidecars inside the enumerated directory.
            if (file.canonicalFile.parentFile == root) entry(file)
            else if (MediaFilenameParser.isVideo(file.name)) entry(file)
            else null
        }
    }

    override fun open(entry: SidecarEntry): InputStream? = File(entry.location).inputStream()

    private fun entry(file: File) = SidecarEntry(file.name, file.path,
        file.length().takeIf { it > 0 }, file.lastModified().takeIf { it > 0 }, file.isDirectory)
}

internal data class LocalPosterScan(
    val filename: String,
    val parentName: String?,
    val seriesDirectoryName: String?,
    val revision: MediaRevision,
    val metadata: PosterMetadata = PosterMetadata(),
    val posterOptions: List<PosterImage> = emptyList(),
    val backdropOptions: List<PosterImage> = emptyList(),
    val isTv: Boolean = false,
)

internal interface SidecarScanner {
    suspend fun scan(media: PosterMedia, enabled: Boolean, newerThan: Long? = null): LocalPosterScan
}

internal class LocalSidecarAndNfoScanner(
    private val files: SidecarFiles = LocalSidecarFiles(),
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis,
) : SidecarScanner {
    private data class Listing(val loadedAt: Long, val entries: Map<String, List<SidecarEntry>>, val videoCount: Int)
    private val directories = object : LinkedHashMap<String, Listing>(32, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Listing>?) = size > 64
    }

    private data class NfoCacheEntry(val size: Long?, val modifiedAt: Long, val data: KodiNfo?)
    private val nfos = object : LinkedHashMap<String, NfoCacheEntry>(32, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, NfoCacheEntry>?) = size > 128
    }

    override suspend fun scan(media: PosterMedia, enabled: Boolean, newerThan: Long?) = withContext(dispatcher) {
        val location = fileOperation { files.locate(media) }
        val filename = location?.media?.name ?: (media.filename ?: media.location.substringBefore('?')).substringAfterLast('/')
        val folder = location?.parents?.firstOrNull()
        val parent = location?.parents?.getOrNull(1)
        val base = LocalPosterScan(filename, folder?.name, parent?.name, MediaRevision(
            location?.media?.size ?: media.size, location?.media?.modifiedAt ?: media.modifiedAt,
        ))
        if (!enabled || folder == null) return@withContext base
        val directory = listing(folder, newerThan) ?: return@withContext base
        val current = directory.entries
        val stem = MediaFilenameParser.videoStem(filename)
        val parsed = MediaFilenameParser().parse(filename, folder.name, parent?.name)
        val versions = mutableListOf<String>()
        fun readNfo(entry: SidecarEntry?): KodiNfo? {
            entry ?: return null
            versions.add("${entry.name}:${entry.size}:${entry.modifiedAt}")
            if (entry.size != null && entry.size > KodiNfoReader.MAX_SIZE) return null
            val timestamp = entry.modifiedAt?.takeIf { it > 0 }
                ?: return fileOperation { files.open(entry)?.use(KodiNfoReader::read) }
            return synchronized(nfos) {
                val cached = nfos[entry.location]
                if (cached != null && cached.size == entry.size && cached.modifiedAt == timestamp) {
                    return@synchronized cached.data
                }
                fileOperation { files.open(entry)?.use(KodiNfoReader::read) }.also {
                    nfos[entry.location] = NfoCacheEntry(entry.size, timestamp, it)
                }
            }
        }
        val exact = readNfo(current.named("$stem.nfo"))
        val isTv = exact?.isTv ?: (parsed.isTv ||
            (directory.videoCount == 1 && current.named("tvshow.nfo") != null))
        val series: KodiNfo?
        val seriesEntries: Map<String, List<SidecarEntry>>
        if (isTv) {
            val here = readNfo(current.named("tvshow.nfo"))
            val above = if (here == null && parent != null) listing(parent, newerThan)?.entries.orEmpty() else emptyMap()
            series = here ?: readNfo(above.named("tvshow.nfo"))
            seriesEntries = if (here != null) current else above
        } else {
            series = null
            seriesEntries = emptyMap()
        }
        val singleMovie = !isTv && directory.videoCount == 1 &&
            current.named(filename)?.directory == false
        val movie = if (singleMovie && !stem.equals("movie", true)) readNfo(current.named("movie.nfo")) else null
        val episodeMetadata = exact?.metadata ?: PosterMetadata()
        val metadata = if (isTv && series != null) {
            val show = series.metadata
            show.copy(
                title = show.title ?: parsed.title.takeIf(String::isNotBlank),
                synopsis = episodeMetadata.synopsis ?: show.synopsis,
                season = episodeMetadata.season ?: parsed.season,
                episode = episodeMetadata.episode ?: parsed.episode,
                episodeTitle = episodeMetadata.title,
            ).fillFrom(episodeMetadata.copy(imdbId = null, tmdbId = null, year = null))
        } else if (exact?.isEpisode == true) {
            episodeMetadata.copy(title = parsed.title.takeIf(String::isNotBlank), originalTitle = null,
                year = null, imdbId = null, tmdbId = null, episodeTitle = episodeMetadata.title)
        } else episodeMetadata.fillFrom(movie?.metadata ?: PosterMetadata())
        // Only the matching sidecar and the item's own NFO can identify artwork in a shared directory.
        val allowFolderArt = directory.videoCount == 1 && current.named(filename) != null
        fun artwork(
            exactStems: List<String>, explicit: List<String>, show: List<String>, generic: List<String>,
        ) = images(current, exactStems) + references(explicit, current, newerThan) +
            if (allowFolderArt) references(show, seriesEntries, newerThan) + images(current, generic) +
                (if (seriesEntries !== current) images(seriesEntries, generic) else emptyList())
            else emptyList()
        val posters = artwork(listOf("$stem-poster", stem), exact?.poster.orEmpty() + movie?.poster.orEmpty(),
            series?.poster.orEmpty(), listOf("poster", "folder", "cover"))
        val backdrops = artwork(listOf("$stem-fanart", "$stem-backdrop", "$stem-background"),
            exact?.backdrop.orEmpty() + movie?.backdrop.orEmpty(), series?.backdrop.orEmpty(),
            listOf("fanart", "backdrop", "background"))
        (posters + backdrops).forEach { versions.add("${it.location.substringAfterLast('/')}:${it.revision}") }
        base.copy(revision = base.revision.copy(sidecars = posterHash(versions.joinToString("\n"))),
            metadata = metadata, posterOptions = posters.distinct(), backdropOptions = backdrops.distinct(),
            isTv = isTv)
    }

    private fun listing(directory: SidecarEntry, newerThan: Long?): Listing? =
        synchronized(directories) {
            val cached = directories[directory.location]
            val now = clock()
            if (cached != null && (if (newerThan == null) now - cached.loadedAt in 0 until 30_000
                else cached.loadedAt >= newerThan)) return@synchronized cached
            val entries = fileOperation { files.list(directory) } ?: return@synchronized null
            val byName = entries.groupBy { it.name.lowercase(Locale.ROOT) }
            Listing(now, byName, entries.count { !it.directory && MediaFilenameParser.isVideo(it.name) }).also {
                directories[directory.location] = it
            }
        }

    private fun images(entries: Map<String, List<SidecarEntry>>, stems: List<String>) = stems.flatMap { stem ->
        imageExtensions.mapNotNull { entries.named("$stem.$it")?.image() }
    }

    private fun references(paths: List<String>, listing: Map<String, List<SidecarEntry>>, newerThan: Long?) =
        paths.mapNotNull { path ->
            // Resolve by enumeration instead of interpreting user-authored paths as URIs.
            val parts = path.trim().split('/')
            if (parts.size > 8 || parts.any {
                    it.isBlank() || it == "." || it == ".." || it.any { c -> c in "%\\:?#" || c.isISOControl() }
                } || parts.last().substringAfterLast('.', "").lowercase(Locale.ROOT) !in imageExtensions) {
                return@mapNotNull null
            }
            var entries = listing
            parts.dropLast(1).forEach { part ->
                val child = entries.matching(part)?.takeIf { it.directory } ?: return@mapNotNull null
                entries = listing(child, newerThan)?.entries ?: return@mapNotNull null
            }
            entries.named(parts.last())?.image()
        }

    private fun Map<String, List<SidecarEntry>>.named(name: String) = matching(name)?.takeUnless { it.directory }

    private fun Map<String, List<SidecarEntry>>.matching(name: String): SidecarEntry? {
        val matches = get(name.lowercase(Locale.ROOT)) ?: return null
        return matches.firstOrNull { it.name == name } ?: matches.singleOrNull()
    }

    companion object {
        private val imageExtensions = listOf("jpg", "jpeg", "png", "webp")
    }
}

internal inline fun <T> fileOperation(action: () -> T): T? = try {
    action()
} catch (_: IOException) {
    null
} catch (_: SecurityException) {
    null
}
