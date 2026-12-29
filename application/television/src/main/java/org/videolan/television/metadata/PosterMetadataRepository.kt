package org.videolan.television.metadata

import android.content.Context
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

data class PosterRefreshResult(
    val snapshot: PosterMetadataSnapshot?,
    val attempts: Map<PosterSource, PosterSearchAttempt> = emptyMap(),
    val skippedLocked: Boolean = false,
)

enum class PosterRescrapeState { Running, Completed, Cancelled, Failed }

data class PosterRescrapeProgress(
    val total: Int,
    val completed: Int = 0,
    val skippedLocked: Int = 0,
    val failed: Int = 0,
    val state: PosterRescrapeState = PosterRescrapeState.Running,
)

class PosterRescrape internal constructor(val progress: StateFlow<PosterRescrapeProgress>, private val job: Job) {
    fun cancel() = job.cancel()
    suspend fun join() = job.join()
}

internal data class LoadedPosterArtwork(val image: PosterImage, val bitmap: Bitmap)

internal data class PosterRuntime(
    val store: PosterMetadataStore,
    val sidecars: SidecarScanner,
    val online: PosterOnlineSource,
    val artwork: PosterArtworkAccess,
    val config: suspend () -> PosterScraperConfig,
)

@Singleton
class PosterMetadataRepository internal constructor(
    private val runtime: Lazy<PosterRuntime>,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    @Inject
    constructor(@ApplicationContext context: Context, preferences: PosterScraperPreferences) : this(
        lazy { androidRuntime(context, preferences) },
        CoroutineScope(SupervisorJob() + Dispatchers.IO),
    )

    private val snapshotGate = Any()
    private val snapshots = object : LinkedHashMap<MediaKey, PosterMetadataSnapshot>(64, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<MediaKey, PosterMetadataSnapshot>?) =
            size > SNAPSHOT_CAPACITY
    }
    private var activeBatches = 0
    private var pendingChanges = 0
    private var lastPublication = 0L
    private val versions = MutableStateFlow(0L)
    private val cacheVersions = MutableStateFlow(0L)
    val metadataVersionFlow: StateFlow<Long> = versions.asStateFlow()
    internal val artworkCacheVersion: Long get() = cacheVersions.value

    private val refreshSlots = Semaphore(2)
    private val writes = Array(32) { Mutex() }
    private val parser = MediaFilenameParser()
    private val gate = Any()
    private val active = mutableMapOf<MediaKey, Work>()
    private val manualDetails = mutableMapOf<MediaKey, Job>()
    private val recent = object : LinkedHashMap<MediaKey, Long>(256, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<MediaKey, Long>?) = size > 4096
    }
    private val mediaByKey = object : LinkedHashMap<MediaKey, PosterMedia>(256, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<MediaKey, PosterMedia>?) = size > 4096
    }

    private class Work(val deferred: Deferred<PosterRefreshResult>, val force: Boolean) {
        var owners = 0
        var background = false
    }

    internal fun cachedSnapshot(mediaKey: MediaKey): PosterMetadataSnapshot? =
        synchronized(snapshotGate) { snapshots[mediaKey] }

    suspend fun snapshot(mediaKey: MediaKey): PosterMetadataSnapshot? = readSnapshot(mediaKey, knownMedia(mediaKey))

    internal suspend fun readSnapshot(mediaKey: MediaKey, media: PosterMedia?): PosterMetadataSnapshot? =
        cachedSnapshot(mediaKey) ?: withContext(Dispatchers.IO) {
            val record = mutex(mediaKey).withLock { runtime.value.store.read(mediaKey) }
            if (record == StoredPosterMetadata()) return@withContext null
            resolveAndPublish(mediaKey, media, record, runtime.value.config(), allowDownload = false, notify = false)
        }

    fun enqueueIfNeeded(media: PosterMedia) {
        val key = media.key ?: return
        synchronized(gate) {
            if (active[key] == null && recent[key]?.let { clock() - it in 0 until foregroundScanInterval } == true) return
            work(key, media, force = false, skipLocked = false, scanSince = null).apply {
                background = true
                deferred.start()
            }
        }
    }

    suspend fun searchCandidates(query: String, year: Int? = null, isTv: Boolean = false): PosterSearchResult =
        withContext(Dispatchers.IO) {
            val dependencies = runtime.value
            dependencies.online.search(query, year, isTv, dependencies.config())
        }

    suspend fun lockManualMatch(mediaKey: MediaKey, candidate: PosterCandidate): PosterMetadataSnapshot? =
        withContext(Dispatchers.IO) {
            val dependencies = runtime.value
            val config = dependencies.config()
            val media = knownMedia(mediaKey)
            val initial = mutex(mediaKey).withLock {
                val previous = dependencies.store.read(mediaKey)
                commit(mediaKey, previous.copy(manual = candidate), previous)
            }
            val selected = resolveAndPublish(mediaKey, media, initial, config,
                allowDownload = false, changedRecord = true, immediate = true)
            val detailJob = scope.launch(start = CoroutineStart.LAZY) {
                try {
                    val identity = initial.onlineIdentity ?: media?.let {
                        val local = dependencies.sidecars.scan(it, config.settings.localSidecars)
                        identity(parser.parse(local.filename, local.parentName, local.seriesDirectoryName), local)
                    }
                    val enriched = dependencies.online.enrich(candidate, identity, config)
                    ensureActive()
                    val record = mutex(mediaKey).withLock {
                        val previous = dependencies.store.read(mediaKey)
                        if (previous.manual != candidate) return@launch
                        commit(mediaKey, previous.copy(manual = enriched), previous)
                    }
                    resolveAndPublish(mediaKey, media, record, config, immediate = true)
                } catch (_: IOException) {
                    // The selected candidate is already durable and can be enriched during a later refresh.
                }
            }
            mutex(mediaKey).withLock {
                if (dependencies.store.read(mediaKey).manual != candidate) {
                    detailJob.cancel()
                } else synchronized(gate) {
                    manualDetails.put(mediaKey, detailJob)?.cancel()
                    detailJob.invokeOnCompletion {
                        synchronized(gate) {
                            if (manualDetails[mediaKey] === detailJob) manualDetails.remove(mediaKey)
                        }
                    }
                    detailJob.start()
                }
            }
            selected
        }

    suspend fun clearManualMatch(mediaKey: MediaKey): PosterMetadataSnapshot? = withContext(Dispatchers.IO) {
        val dependencies = runtime.value
        val media = knownMedia(mediaKey)
        val record = mutex(mediaKey).withLock {
            val previous = dependencies.store.read(mediaKey)
            commit(mediaKey, previous.copy(manual = null), previous).also {
                synchronized(gate) { manualDetails.remove(mediaKey)?.cancel() }
            }
        }
        val snapshot = resolveAndPublish(mediaKey, media, record, dependencies.config(),
            allowDownload = false, changedRecord = true, immediate = true)
        if (media != null) {
            synchronized(gate) { recent.remove(mediaKey) }
            enqueueIfNeeded(media)
        }
        snapshot
    }

    suspend fun refreshSingle(media: PosterMedia): PosterRefreshResult =
        awaitRefresh(media, force = true, skipLocked = false, scanSince = clock())

    fun rescrapeAll(medias: Collection<PosterMedia>, skipLocked: Boolean = true): PosterRescrape {
        val progress = MutableStateFlow(PosterRescrapeProgress(medias.size))
        val job = scope.launch {
            synchronized(snapshotGate) {
                if (activeBatches++ == 0) lastPublication = clock()
            }
            try {
                val scanSince = clock()
                for (media in medias) {
                    try {
                        val result = awaitRefresh(media, force = true, skipLocked = skipLocked, scanSince = scanSince)
                        val failed = result.snapshot == null && !result.skippedLocked || result.attempts.values.any {
                            it.status != PosterSearchStatus.Success && it.status != PosterSearchStatus.Empty
                        } && result.attempts.values.none { it.status == PosterSearchStatus.Success }
                        progress.update { it.copy(completed = it.completed + 1,
                            skippedLocked = it.skippedLocked + if (result.skippedLocked) 1 else 0,
                            failed = it.failed + if (failed) 1 else 0) }
                    } catch (_: IOException) {
                        progress.update { it.copy(completed = it.completed + 1, failed = it.failed + 1) }
                    } catch (_: SecurityException) {
                        progress.update { it.copy(completed = it.completed + 1, failed = it.failed + 1) }
                    }
                }
            } finally {
                synchronized(snapshotGate) {
                    if (--activeBatches == 0) publishSnapshotChanges()
                }
            }
        }
        job.invokeOnCompletion { error ->
            progress.update { it.copy(state = when (error) {
                null -> PosterRescrapeState.Completed
                is CancellationException -> PosterRescrapeState.Cancelled
                else -> PosterRescrapeState.Failed
            }) }
        }
        return PosterRescrape(progress.asStateFlow(), job)
    }

    suspend fun clearPosterCache() = withContext(Dispatchers.IO) {
        runtime.value.artwork.clear()
        cacheVersions.update { it + 1 }
        versions.update { it + 1 }
    }

    internal suspend fun loadCandidatePoster(candidate: PosterCandidate, pixels: Int): Bitmap? =
        withContext(Dispatchers.IO) {
            val image = candidate.metadata.poster ?: return@withContext null
            val dependencies = runtime.value
            dependencies.artwork.load(image, ArtworkRole.Poster, pixels, dependencies.config().settings.wifiOnly,
                allowDownload = true, waitForAccess = true)
        }

    internal suspend fun onPreferencesChanged() = withContext(Dispatchers.IO) {
        val known = synchronized(gate) {
            recent.clear()
            mediaByKey.values.toList().takeLast(96)
        }
        known.forEach(::enqueueIfNeeded)
    }

    internal suspend fun loadArtwork(mediaKey: MediaKey, role: ArtworkRole, pixels: Int): LoadedPosterArtwork? {
        val metadata = snapshot(mediaKey)?.metadata ?: return null
        val dependencies = withContext(Dispatchers.IO) { runtime.value }
        val settings = dependencies.config().settings
        val art = when (role) {
            ArtworkRole.Poster -> listOf(ArtworkRole.Poster to metadata.poster)
            ArtworkRole.Backdrop -> listOf(ArtworkRole.Backdrop to metadata.backdrop)
            ArtworkRole.Thumbnail -> listOf(ArtworkRole.Backdrop to metadata.backdrop, ArtworkRole.Poster to metadata.poster)
        }
        for ((imageRole, image) in art) {
            if (image != null && (settings.localSidecars || !image.local)) {
                dependencies.artwork.load(image, imageRole, pixels, settings.wifiOnly, settings.onlineAutomatic,
                    waitForAccess = role != ArtworkRole.Thumbnail)?.let { return LoadedPosterArtwork(image, it) }
            }
        }
        return null
    }

    private suspend fun awaitRefresh(
        media: PosterMedia, force: Boolean, skipLocked: Boolean, scanSince: Long?,
    ): PosterRefreshResult {
        val key = media.key ?: return PosterRefreshResult(null)
        if (skipLocked && withContext(Dispatchers.IO) {
                mutex(key).withLock { runtime.value.store.read(key).manual != null }
            }) return PosterRefreshResult(snapshot(key), skippedLocked = true)
        while (true) {
            val work = synchronized(gate) {
                work(key, media, force, skipLocked, scanSince).apply {
                    owners++
                    deferred.start()
                }
            }
            try {
                val result = work.deferred.await()
                if (!force || work.force) return result
            } finally {
                synchronized(gate) {
                    work.owners--
                    if (work.owners == 0 && !work.background && !work.deferred.isCompleted) {
                        removeWork(key, work)
                        work.deferred.cancel()
                    } else if (work.deferred.isCompleted) removeWork(key, work)
                }
            }
        }
    }

    // Called under gate. Async work belongs to the repository, with explicit waiter ownership for cancellation.
    private fun work(key: MediaKey, media: PosterMedia, force: Boolean, skipLocked: Boolean, scanSince: Long?): Work {
        mediaByKey[key] = media
        active[key]?.takeUnless { it.deferred.isCompleted }?.let { return it }
        return Work(scope.async(start = CoroutineStart.LAZY) {
            refreshSlots.withPermit { refresh(key, media, force, skipLocked, scanSince) }
        }, force).also { work ->
            active[key] = work
            work.deferred.invokeOnCompletion { error ->
                synchronized(gate) {
                    if (removeWork(key, work) && error == null) recent[key] = clock()
                }
            }
        }
    }

    private fun removeWork(key: MediaKey, work: Work): Boolean {
        if (active[key] !== work) return false
        active.remove(key)
        return true
    }

    private suspend fun refresh(
        key: MediaKey, media: PosterMedia, force: Boolean, skipLocked: Boolean, scanSince: Long?,
    ): PosterRefreshResult {
        val dependencies = runtime.value
        val previous = mutex(key).withLock { dependencies.store.read(key) }
        if (skipLocked && previous.manual != null) return PosterRefreshResult(snapshot(key), skippedLocked = true)
        val cfg = dependencies.config()
        if (cachedSnapshot(key) == null && (previous.revision != null || previous.manual != null)) {
            resolveAndPublish(key, media, previous, cfg, allowDownload = false)
        }
        val local = dependencies.sidecars.scan(media, cfg.settings.localSidecars, scanSince)
        val parsed = parser.parse(local.filename, local.parentName, local.seriesDirectoryName)
        val identity = identity(parsed, local)
        val now = clock()
        val fileChanged = previous.revision?.let {
            it.size != local.revision.size || it.modifiedAt != local.revision.modifiedAt
        } ?: true
        val identityChanged = previous.onlineIdentity != identity || fileChanged
        val allowed = !MediaFilenameParser.isRecording(local.filename) && (!parsed.skipOnline ||
            local.metadata.title != null || local.metadata.tmdbId != null || local.metadata.imdbId != null)
        val shouldFetch = allowed && (force || cfg.settings.onlineAutomatic && previous.manual == null) &&
            (force || identityChanged || previous.onlineProfile != cfg.profile ||
                now >= previous.retryAt && now - previous.fetchedAt >= refreshInterval)
        val canKeep = allowed && previous.onlineIdentity == identity
        val result = if (shouldFetch) dependencies.online.match(identity, cfg) {
            dependencies.artwork.inspect(it, ArtworkRole.Poster, cfg.settings.wifiOnly) != PosterImageQuality.Missing
        } else null
        val transient = result?.attempts?.values.orEmpty().filter {
            it.status !in listOf(PosterSearchStatus.Success, PosterSearchStatus.Empty)
        }
        val retry = transient.maxOfOrNull {
            when (it.status) {
                PosterSearchStatus.RateLimited -> (it.retryAfterSeconds ?: 120L).coerceIn(30L, 7 * 24 * 3600L) * 1000
                PosterSearchStatus.WifiRequired -> foregroundScanInterval
                PosterSearchStatus.Unauthorized, PosterSearchStatus.InvalidConfiguration -> 60 * 60_000L
                else -> 5 * 60_000L
            }
        } ?: 0L
        val keepOnFailure = canKeep && transient.isNotEmpty()
        val record = mutex(key).withLock {
            val current = dependencies.store.read(key)
            val next = current.copy(
                revision = local.revision,
                local = local.metadata,
                localPosters = local.posterOptions,
                localBackdrops = local.backdropOptions,
                tmdb = result?.tmdb?.let { if (keepOnFailure) it.fillFrom(current.tmdb) else it }
                    ?: if (canKeep) current.tmdb else PosterMetadata(),
                itunes = result?.itunes?.let { if (keepOnFailure) it.fillFrom(current.itunes) else it }
                    ?: if (canKeep) current.itunes else PosterMetadata(),
                onlinePosters = if (result == null && canKeep) current.onlinePosters else
                    (result?.posters.orEmpty() + if (keepOnFailure) current.onlinePosters else emptyList()).distinct(),
                onlineBackdrops = if (result == null && canKeep) current.onlineBackdrops else
                    (result?.backdrops.orEmpty() + if (keepOnFailure) current.onlineBackdrops else emptyList()).distinct(),
                fetchedAt = if (result != null) {
                    if (transient.isEmpty()) now else now - refreshInterval
                } else if (canKeep) current.fetchedAt else 0L,
                retryAt = if (result != null) now + retry else if (canKeep) current.retryAt else 0L,
                onlineProfile = if (result != null) cfg.profile else if (canKeep) current.onlineProfile else null,
                onlineIdentity = identity,
            )
            commit(key, next, current)
        }
        return PosterRefreshResult(resolveAndPublish(key, media, record, cfg, force || cfg.settings.onlineAutomatic,
            changedRecord = record != previous),
            result?.attempts.orEmpty())
    }

    private fun identity(parsed: ParsedMediaFilename, local: LocalPosterScan) = ParsedIdentity(
        local.metadata.title ?: parsed.title, (listOfNotNull(local.metadata.originalTitle) + parsed.title + parsed.aliases)
            .filter(String::isNotBlank).distinct(),
        local.metadata.year ?: parsed.year, local.metadata.season ?: parsed.season,
        local.metadata.episode ?: parsed.episode, local.metadata.imdbId ?: parsed.imdbId, local.metadata.tmdbId ?: parsed.tmdbId,
        local.isTv || parsed.isTv || local.metadata.episode != null,
    )

    private fun commit(
        key: MediaKey, record: StoredPosterMetadata, previous: StoredPosterMetadata,
    ): StoredPosterMetadata {
        if (record != previous) runtime.value.store.write(key, record)
        return record
    }

    private suspend fun resolveAndPublish(
        key: MediaKey, media: PosterMedia?, record: StoredPosterMetadata, config: PosterScraperConfig,
        allowDownload: Boolean = true, notify: Boolean = true, changedRecord: Boolean = false, immediate: Boolean = false,
    ): PosterMetadataSnapshot? {
        val local = if (config.settings.localSidecars) record.local else PosterMetadata()
        val manual = record.manual?.metadata ?: PosterMetadata()
        val vlc = media?.vlc ?: PosterMetadata()
        val vlcPoster = vlc.poster?.let { image ->
            if (!image.local || image.revision != null) image
            else MediaKey.localFile(image.location)?.let { file ->
                image.copy(revision = "${file.length()}:${file.lastModified()}")
            } ?: image
        }
        val wifiOnly = config.settings.wifiOnly
        val localPosters = if (config.settings.localSidecars) record.localPosters else emptyList()
        val localBackdrops = if (config.settings.localSidecars) record.localBackdrops else emptyList()
        val posters = listOfNotNull(manual.poster, local.poster) +
            localPosters + listOfNotNull(record.tmdb.poster) +
            record.onlinePosters + listOfNotNull(record.itunes.poster, vlcPoster)
        val backdrops = listOfNotNull(manual.backdrop, local.backdrop) +
            localBackdrops + listOfNotNull(record.tmdb.backdrop) +
            record.onlineBackdrops + listOfNotNull(record.itunes.backdrop, vlc.backdrop)
        val artwork = runtime.value.artwork
        var quality = PosterImageQuality.Missing
        val poster = posters.distinct().firstOrNull {
            quality = artwork.inspect(it, ArtworkRole.Poster, wifiOnly, allowDownload)
            quality != PosterImageQuality.Missing
        }
        val backdrop = backdrops.distinct().firstOrNull {
            artwork.inspect(it, ArtworkRole.Backdrop, wifiOnly, allowDownload) != PosterImageQuality.Missing
        }
        val filename = record.onlineIdentity?.let { parsed ->
            PosterMetadata(year = parsed.year, season = parsed.season, episode = parsed.episode,
                imdbId = parsed.imdb, tmdbId = parsed.tmdb)
        } ?: PosterMetadata()
        val merged = manual.fillFrom(local).fillFrom(record.tmdb).fillFrom(record.itunes).fillFrom(vlc)
            .fillFrom(filename).copy(poster = poster, backdrop = backdrop)
        val snapshot = PosterMetadataSnapshot(merged, record.manual, quality == PosterImageQuality.Portrait)
        return mutex(key).withLock {
            if (runtime.value.store.read(key) != record) return@withLock cachedSnapshot(key)
            synchronized(snapshotGate) {
                if (!notify) snapshots[key]?.let { return@synchronized it }
                val previous = snapshots.put(key, snapshot)
                if (notify && (previous != snapshot || changedRecord)) {
                    pendingChanges++
                    if (immediate || activeBatches == 0 || pendingChanges >= SNAPSHOT_BATCH_SIZE ||
                        clock() - lastPublication >= SNAPSHOT_PUBLISH_INTERVAL_MS) publishSnapshotChanges()
                }
                snapshot
            }
        }
    }

    private fun publishSnapshotChanges() {
        if (pendingChanges == 0) return
        pendingChanges = 0
        lastPublication = clock()
        versions.update { it + 1 }
    }

    private fun knownMedia(key: MediaKey): PosterMedia? = synchronized(gate) { mediaByKey[key] }
    private fun mutex(key: MediaKey) = writes[(key.hashCode() and Int.MAX_VALUE) % writes.size]

    companion object {
        internal const val SNAPSHOT_CAPACITY = 512
        internal const val SNAPSHOT_BATCH_SIZE = 32
        private const val SNAPSHOT_PUBLISH_INTERVAL_MS = 1_000L
        private const val foregroundScanInterval = 30_000L
        private const val refreshInterval = 7 * 24 * 60 * 60_000L

        private fun androidRuntime(context: Context, preferences: PosterScraperPreferences): PosterRuntime {
            val connectivity = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val transport = OkHttpPosterTransport(connectivity)
            val resolver = context.contentResolver
            val artwork = PosterArtworkCache(File(context.cacheDir, "poster_cache"), transport, { location ->
                if (location.startsWith("content:")) resolver.openInputStream(Uri.parse(location))
                else MediaKey.localFile(location)?.inputStream()
            })
            return PosterRuntime(
                PosterMetadataStore(File(context.noBackupFilesDir, "movie_metadata")),
                LocalSidecarAndNfoScanner(AndroidSidecarFiles(resolver)),
                OnlinePosterScraper(transport), artwork, preferences::config,
            )
        }
    }
}
