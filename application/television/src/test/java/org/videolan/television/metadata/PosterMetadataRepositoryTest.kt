package org.videolan.television.metadata

import android.graphics.Bitmap
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PosterMetadataRepositoryTest {
    @get:Rule val temp = TemporaryFolder()
    private val media = PosterMedia("smb://user:secret@nas/movies/Film.2014.mkv", "Film.2014.mkv",
        PosterMetadata(title = "VLC", originalTitle = "VLC original", synopsis = "VLC synopsis", episodeTitle = "VLC episode"))
    private val key = media.key!!
    private val image = PosterImage("https://art.example/cover.jpg")
    private val candidate = PosterCandidate(PosterSource.TMDB, "42", false,
        PosterMetadata(title = "Manual", rating = 9f, poster = image))

    @Test fun mergesAcrossAllFiveSourcesAndRestoresAutomaticAfterUnlock() = runTest {
        val fixture = fixture()
        val automatic = fixture.repo.refreshSingle(media).snapshot!!
        assertEquals("NFO", automatic.metadata.title)
        assertEquals("TMDB original", automatic.metadata.originalTitle)
        assertEquals("iTunes plot", automatic.metadata.synopsis)
        assertEquals("VLC episode", automatic.metadata.episodeTitle)
        assertEquals(7f, automatic.metadata.rating)
        fixture.repo.lockManualMatch(key, candidate)
        val manual = fixture.repo.snapshot(key)!!
        assertEquals("Manual", manual.metadata.title)
        assertEquals("iTunes plot", manual.metadata.synopsis)
        assertEquals(9f, manual.metadata.rating)
        assertTrue(manual.hasValidPoster)
        val unlocked = fixture.repo.clearManualMatch(key)!!
        assertNull(unlocked.manualMatch)
        assertEquals("NFO", unlocked.metadata.title)
        assertTrue(fixture.repo.metadataVersionFlow.value >= 3L)
    }

    @Test fun bulkRefreshRespectsLocksAndClearImagesKeepsLocksAcrossRestart() = runTest {
        val fixture = fixture()
        fixture.repo.refreshSingle(media)
        fixture.repo.lockManualMatch(key, candidate)
        val before = fixture.online.calls.get()
        val skip = fixture.repo.rescrapeAll(listOf(media), skipLocked = true)
        skip.join()
        assertEquals(PosterRescrapeProgress(1, 1, 1, state = PosterRescrapeState.Completed), skip.progress.value)
        assertEquals(before, fixture.online.calls.get())
        val update = fixture.repo.rescrapeAll(listOf(media), skipLocked = false)
        update.join()
        assertEquals(PosterRescrapeState.Completed, update.progress.value.state)
        assertEquals(before + 1, fixture.online.calls.get())
        assertEquals(candidate, fixture.repo.snapshot(key)?.manualMatch)
        fixture.repo.clearPosterCache()
        assertEquals(1, fixture.artwork.clears.get())
        val restarted = repository(fixture.runtime)
        assertEquals(candidate, restarted.refreshSingle(media).snapshot?.manualMatch)
        val persisted = fixture.dir.walk().filter { it.isFile }.single()
        assertTrue(persisted.parentFile.name.length == 2)
        assertFalse(persisted.readText().contains("secret"))
    }

    @Test fun overlappingAutomaticAndForcedWorkCannotOverwriteANewManualLock() = runTest {
        val fixture = fixture()
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        fixture.online.intercept = {
            started.complete(Unit)
            release.await()
        }
        fixture.repo.enqueueIfNeeded(media)
        started.await()
        fixture.repo.lockManualMatch(key, candidate)
        val refresh = async { fixture.repo.refreshSingle(media) }
        release.complete(Unit)
        assertEquals(candidate, refresh.await().snapshot?.manualMatch)
        assertEquals("Manual", fixture.repo.snapshot(key)?.metadata?.title)
    }

    @Test fun concurrentEnqueueCoalescesAndSnapshotsArePublishedOnce() = runTest {
        val fixture = fixture()
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        fixture.online.intercept = {
            entered.complete(Unit)
            release.await()
        }
        coroutineScope {
            (1..30).map { async(Dispatchers.Default) { fixture.repo.enqueueIfNeeded(media) } }.awaitAll()
        }
        entered.await()
        assertEquals(1, fixture.online.calls.get())
        release.complete(Unit)
        val version = fixture.repo.metadataVersionFlow.first { it > 0L }
        assertEquals(1L, version)
        assertNotNull(fixture.repo.cachedSnapshot(key))
        assertEquals(1, fixture.online.calls.get())
    }

    @Test fun bulkRefreshMergesInvalidationsAndEvictedSnapshotsReloadFromDisk() = runTest {
        val fixture = fixture()
        val limit = PosterMetadataRepository.SNAPSHOT_CAPACITY
        val batchSize = PosterMetadataRepository.SNAPSHOT_BATCH_SIZE
        val movies = (1..limit + 1).map { index ->
            PosterMedia("file:///library/Film$index.mkv", "Film$index.mkv")
        }
        fixture.repo.rescrapeAll(movies.dropLast(1)).join()
        val first = movies.first().key!!
        val second = movies[1].key!!
        assertNotNull(fixture.repo.cachedSnapshot(first)) // Refresh its LRU position.
        fixture.repo.rescrapeAll(movies.takeLast(1)).join()
        assertNotNull(fixture.repo.cachedSnapshot(first))
        assertNull(fixture.repo.cachedSnapshot(second))
        val version = ((limit + batchSize - 1) / batchSize + 1).toLong()
        assertEquals(version, fixture.repo.metadataVersionFlow.value)
        assertEquals("NFO", fixture.repo.snapshot(second)?.metadata?.title)
        assertNotNull(fixture.repo.cachedSnapshot(second))
        assertNull(fixture.repo.cachedSnapshot(movies[2].key!!))
        assertEquals(version, fixture.repo.metadataVersionFlow.value)
        assertEquals(limit + 1, fixture.online.calls.get())
    }

    @Test fun rescrapeCancellationReleasesItsInFlightFetch() = runTest {
        val fixture = fixture()
        val entered = CompletableDeferred<Unit>()
        val finished = CompletableDeferred<Unit>()
        fixture.online.intercept = {
            entered.complete(Unit)
            try {
                CompletableDeferred<Unit>().await()
            } finally {
                finished.complete(Unit)
            }
        }
        val batch = fixture.repo.rescrapeAll(listOf(media))
        entered.await()
        batch.cancel()
        batch.join()
        finished.await()
        assertEquals(PosterRescrapeState.Cancelled, batch.progress.value.state)
        assertEquals(0, batch.progress.value.completed)
        fixture.online.intercept = {}
        assertNotNull(fixture.repo.refreshSingle(media).snapshot)
    }

    @Test fun interruptedAtomicWriteLeavesPreviousRecordReadable() = runTest {
        val fixture = fixture()
        fixture.repo.lockManualMatch(key, candidate)
        fixture.disk.interrupt = true
        val failed = try {
            fixture.repo.lockManualMatch(key, candidate.copy(id = "43"))
            false
        } catch (_: IOException) {
            true
        }
        assertTrue(failed)
        fixture.disk.interrupt = false
        assertEquals(candidate, repository(fixture.runtime).refreshSingle(media).snapshot?.manualMatch)
    }

    @Test fun corruptedOrUnsupportedJsonIsSafelyReplacedOnRefresh() = runTest {
        val fixture = fixture()
        fixture.repo.refreshSingle(media)
        val persisted = fixture.dir.walk().filter { it.isFile }.single()
        for (bad in listOf("{broken", """{"schema":999,"local":{"title":"Wrong"}}""")) {
            persisted.writeText(bad)
            val restored = repository(fixture.runtime).refreshSingle(media).snapshot
            assertEquals("NFO", restored?.metadata?.title)
            assertTrue(persisted.readText().contains(""""schema":1"""))
        }
    }

    private fun TestScope.fixture(): Fixture {
        val directory = temp.newFolder()
        val disk = FakeDisk()
        val online = FakeOnline()
        val artwork = FakeArtwork()
        val runtime = PosterRuntime(PosterMetadataStore(directory, disk::file), object : SidecarScanner {
            override suspend fun scan(media: PosterMedia, enabled: Boolean, newerThan: Long?) =
                LocalPosterScan(media.filename!!, null, null, MediaRevision(100, 20, "test"),
                    PosterMetadata(title = "NFO", year = 2014))
        }, online, artwork, { PosterScraperConfig() })
        return Fixture(repository(runtime), runtime, directory, online, artwork, disk)
    }

    private fun TestScope.repository(runtime: PosterRuntime) =
        PosterMetadataRepository(lazyOf(runtime), backgroundScope) { 8 * 24 * 60 * 60_000L }

    private data class Fixture(val repo: PosterMetadataRepository, val runtime: PosterRuntime, val dir: File,
        val online: FakeOnline, val artwork: FakeArtwork, val disk: FakeDisk)

    private class FakeDisk {
        @Volatile var interrupt = false

        fun file(base: File) = object : PosterAtomicFile {
            override fun read() = if (base.isFile) base.readBytes() else throw FileNotFoundException()
            override fun write(data: ByteArray) {
                base.parentFile.mkdirs()
                val staging = File(base.parentFile, "${base.name}.tmp")
                staging.writeBytes(data)
                if (interrupt) throw IOException("Interrupted before rename")
                Files.move(staging.toPath(), base.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            }
        }
    }

    private class FakeOnline : PosterOnlineSource {
        val calls = AtomicInteger()
        var intercept: suspend () -> Unit = {}

        override suspend fun match(identity: ParsedIdentity, config: PosterScraperConfig,
            posterAvailable: suspend (PosterImage) -> Boolean): AutomaticPosterMatch {
            calls.incrementAndGet()
            intercept()
            return AutomaticPosterMatch(PosterMetadata(title = "TMDB", originalTitle = "TMDB original", rating = 7f),
                PosterMetadata(title = "iTunes", originalTitle = "iTunes original", synopsis = "iTunes plot"))
        }

        override suspend fun search(query: String, year: Int?, isTv: Boolean, config: PosterScraperConfig) =
            PosterSearchResult(emptyList(), emptyMap())

        override suspend fun enrich(candidate: PosterCandidate, identity: ParsedIdentity?, config: PosterScraperConfig) = candidate
    }

    private class FakeArtwork : PosterArtworkAccess {
        val clears = AtomicInteger()
        override suspend fun inspect(image: PosterImage, role: ArtworkRole, wifiOnly: Boolean, allowDownload: Boolean) = PosterImageQuality.Portrait
        override suspend fun load(image: PosterImage, role: ArtworkRole, targetPixels: Int, wifiOnly: Boolean, allowDownload: Boolean, waitForAccess: Boolean): Bitmap? = null
        override suspend fun clear() { clears.incrementAndGet() }
    }
}
