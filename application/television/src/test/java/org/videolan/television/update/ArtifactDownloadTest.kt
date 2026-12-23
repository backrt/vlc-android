package org.videolan.television.update

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.IOException
import java.net.URI

class ArtifactDownloadTest {
    @get:Rule val tmp = TemporaryFolder()
    private val artifact = AppUpdateManifest.parse(updateJson(), installed).artifact
    private val canonical = URI.create(artifact.url)
    private val mirror = "https://mirror.example/vlc-tv/"
    private val mirrored = URI.create(mirror + artifact.url.removePrefix(RELEASE_PREFIX))
    private val percent = mutableListOf<Int>()
    private var verifies = 0
    private var identities = 0
    private val progress = object : DownloadProgress {
        override fun transferred(percent: Int) { this@ArtifactDownloadTest.percent += percent }
        override fun verifying() { verifies++ }
    }

    @Test fun mirrorWinsWithVerifiedReadOnlyApk() {
        val target = tmp.newFile("ready.apk").also { assertTrue(it.delete()) }
        val routes = downloadRoutes(artifact, "", mirror)
        assertEquals(listOf(mirrored, canonical), routes.map(DownloadRoute::uri))
        val engine = downloader { request, _ ->
            assertEquals(mirrored, request.uri)
            assertFalse(request.githubAsset)
            response(mirrored)
        }
        assertEquals(target, engine.download(target, artifact, routes, UpdateCancel(), progress))
        assertArrayEquals(payload, target.readBytes())
        assertFalse(target.canWrite())
        assertEquals(listOf(0, 100), percent)
        assertEquals(1, verifies)
        assertEquals(1, identities)
        assertEquals(listOf(target.name), tmp.root.list()!!.toList())
    }

    @Test fun incompleteMirrorResumesOnGitHubRedirectedOriginUsingStrongEtagAndRetryAfter() {
        val target = tmp.newFile("ready.apk").also { assertTrue(it.delete()) }
        val cdn = URI.create("https://release-assets.githubusercontent.com/release?token=example")
        val requests = mutableListOf<URI>()
        val waits = mutableListOf<Long>()
        val routes = downloadRoutes(artifact, "", mirror)
        val tag = "\"immutable\""
        val engine = ArtifactDownload(UpdateTransport { request, _ ->
            requests += request.uri
            when (requests.size) {
                1 -> response(mirrored, 429, headers = mapOf("Retry-After" to "3"))
                2 -> response(mirrored, 404)
                3 -> {
                    assertTrue(request.githubAsset)
                    response(cdn, bytes = payload.copyOf(40), headers = mapOf("ETag" to tag, "Content-Length" to "100"))
                }
                else -> {
                    assertEquals("bytes=40-", request.headers["Range"])
                    assertEquals(tag, request.headers["If-Range"])
                    assertEquals(UpdateHttp.origin(cdn), request.rangeOrigin)
                    response(cdn, 206, payload.copyOfRange(40, 100), mapOf(
                        "Content-Range" to "bytes 40-99/100", "Content-Length" to "60", "ETag" to tag))
                }
            }
        }, UpdateDelay { _, delay -> waits += delay }) { identities++ }
        engine.download(target, artifact, routes, UpdateCancel(), progress)
        assertEquals(listOf(mirrored, mirrored, canonical, canonical), requests)
        assertEquals(listOf(3_000L, 300L), waits)
        assertTrue(40 in percent)
        assertEquals(1, identities)
        assertArrayEquals(payload, target.readBytes())
        assertEquals(listOf(target.name), tmp.root.list()!!.toList())
    }

    @Test fun invalidContentRangeRestartsAndChangedEntityMayReturnFull200() {
        for (invalidRange in listOf(true, false)) {
            val target = tmp.newFolder().resolve("ready.apk")
            var attempt = 0
            val engine = downloader { request, _ ->
                attempt++
                when (attempt) {
                    1 -> response(canonical, bytes = payload.copyOf(50), headers = mapOf("ETag" to "\"first\""))
                    2 -> {
                        assertEquals("bytes=50-", request.headers["Range"])
                        if (invalidRange) response(canonical, 206, payload.copyOfRange(50, 100), mapOf(
                            "Content-Range" to "bytes 40-89/100", "ETag" to "\"first\""))
                        else response(canonical, headers = mapOf("ETag" to "\"changed\""))
                    }
                    else -> {
                        assertNull(request.headers["Range"])
                        response(canonical)
                    }
                }
            }
            engine.download(target, artifact, downloadRoutes(artifact, "", ""), UpdateCancel(), progress)
            assertArrayEquals(payload, target.readBytes())
            assertEquals(if (invalidRange) 3 else 2, attempt)
        }
    }

    @Test fun networkFailureKeepsStrongPartForNextAttemptButWeakTagDiscardsIt() {
        for (strong in listOf(true, false)) {
            val target = tmp.newFolder().resolve("ready.apk")
            val tag = if (strong) "\"first\"" else "W/\"first\""
            var attempt = 0
            val engine = downloader { request, _ ->
                attempt++
                if (attempt == 1) response(canonical, bytes = payload.copyOf(50), headers = mapOf("ETag" to tag))
                else if (attempt == 2) response(canonical, 429, headers = mapOf("Retry-After" to "86400"))
                else {
                    assertEquals(if (strong) "bytes=50-" else null, request.headers["Range"])
                    if (strong) response(canonical, 206, payload.copyOfRange(50, 100),
                        mapOf("Content-Range" to "bytes 50-99/100"))
                    else response(canonical)
                }
            }
            val routes = downloadRoutes(artifact, "", "")
            assertThrows(UpdateFailure::class.java) { engine.download(target, artifact, routes, UpdateCancel(), progress) }
            assertFalse(target.exists())
            assertEquals(strong, target.parentFile!!.resolve("0.part").exists())
            engine.download(target, artifact, routes, UpdateCancel(), progress)
            assertArrayEquals(payload, target.readBytes())
        }
    }

    @Test fun cancellationDuringBodyClearsDataAndValidator() {
        val token = UpdateCancel()
        val target = tmp.newFile("ready.apk").also { assertTrue(it.delete()) }
        val engine = downloader { request, _ ->
            response(request.uri, headers = mapOf("ETag" to "\"apk\""), open = {
                object : ByteArrayInputStream(payload) {
                    override fun read(b: ByteArray, off: Int, len: Int): Int {
                        if (pos == 0) return super.read(b, off, 30)
                        token.cancel()
                        throw IOException("socket closed")
                    }
                }
            })
        }
        val error = assertThrows(UpdateFailure::class.java) {
            engine.download(target, artifact, downloadRoutes(artifact, "", mirror), token, progress)
        }
        assertEquals(UpdateError.CANCELLED, error.kind)
        assertEquals(0, tmp.root.list()!!.size)
        assertEquals(0, identities)
    }

    @Test fun wrongHashOrSizeNeverPublishesAndMirrorIntegrityFailureFallsBack() {
        val target = tmp.newFile("ready.apk").also { assertTrue(it.delete()) }
        val visits = mutableListOf<URI>()
        val engine = downloader { request, _ ->
            visits += request.uri
            response(request.uri, bytes = if (request.uri == mirrored) ByteArray(100) else ByteArray(101))
        }
        val error = assertThrows(UpdateFailure::class.java) {
            engine.download(target, artifact, downloadRoutes(artifact, "", mirror), UpdateCancel(), progress)
        }
        assertEquals(UpdateError.INTEGRITY, error.kind)
        assertEquals(listOf(mirrored, canonical), visits)
        assertEquals(0, tmp.root.list()!!.size)
        assertEquals(0, identities)
    }

    @Test fun wrongApkIdentityCannotBePromotedEvenWithCorrectHash() {
        val target = tmp.newFile("ready.apk").also { assertTrue(it.delete()) }
        val engine = ArtifactDownload(UpdateTransport { request, _ -> response(request.uri) }) {
            throw UpdateFailure(UpdateError.INCOMPATIBLE, "wrong signer")
        }
        val error = assertThrows(UpdateFailure::class.java) {
            engine.download(target, artifact, downloadRoutes(artifact, "", ""), UpdateCancel(), progress)
        }
        assertEquals(UpdateError.INCOMPATIBLE, error.kind)
        assertEquals(0, tmp.root.list()!!.size)
    }

    @Test fun finalSizeAndDigestFailuresIdentifyTheFieldBeforeCheckingSigner() {
        val target = tmp.newFile("ready.apk").apply { writeBytes(payload) }
        val warnings = mutableListOf<String>()
        val engine = ArtifactDownload(UpdateTransport { _, _ -> error("No download expected") }, warn = { warnings += it }) {
            error("APK identity should be checked only after integrity passes")
        }
        for (invalid in listOf(artifact.copy(size = artifact.size + 1), artifact.copy(sha256 = "0".repeat(64)))) {
            val error = assertThrows(UpdateFailure::class.java) { engine.verify(target, invalid, UpdateCancel()) }
            assertEquals(UpdateError.INTEGRITY, error.kind)
        }
        assertEquals(listOf("APK integrity check failed field=sizeBytes fileMissing=false", "APK integrity check failed field=sha256"), warnings)
    }

    @Test fun loopbackOverridesBothPublicRoutesAndRedirectsStayOnAuthorizedHosts() {
        val loopback = downloadRoutes(artifact, "http://127.0.0.1:18071/", mirror).single()
        assertEquals("127.0.0.1", loopback.uri.host)
        assertTrue(loopback.loopback)
        val github = UpdateRequest(canonical, 0, 1, githubAsset = true)
        val trusted = URI.create("https://release-assets.githubusercontent.com/path?sig=1")
        assertTrue(UpdateHttp.redirectAllowed(github, canonical, trusted))
        val range = github.copy(headers = mapOf("Range" to "bytes=40-", "If-Range" to "\"tag\"",
            "Accept-Encoding" to "identity"), rangeOrigin = UpdateHttp.origin(trusted))
        assertEquals(setOf("Accept-Encoding"), UpdateHttp.headersFor(range, canonical).keys)
        assertEquals("bytes=40-", UpdateHttp.headersFor(range, trusted)["Range"])
        assertEquals("\"tag\"", UpdateHttp.headersFor(range, trusted)["If-Range"])
        assertTrue(UpdateHttp.redirectAllowed(github, trusted, URI.create("https://objects.githubusercontent.com/path")))
        for (wrong in listOf("https://release-assets.githubusercontent.com.evil.test/path",
            "https://raw.githubusercontent.com/path", "http://github.com/path",
            "https://objects.githubusercontent.com:443/path", "https://x@objects.githubusercontent.com/path",
            "https://objects.githubusercontent.com/path#bad", "https://objects.githubusercontent.com/%2e%2e/path")) {
            assertFalse(wrong, UpdateHttp.redirectAllowed(github, canonical, URI.create(wrong)))
        }
        val mirrorRequest = UpdateRequest(mirrored, 0, 1)
        assertFalse(UpdateHttp.redirectAllowed(mirrorRequest, mirrored, canonical))
        assertTrue(UpdateHttp.redirectAllowed(mirrorRequest, mirrored, mirrored.resolve("other.apk")))
        assertFalse(UpdateHttp.redirectAllowed(UpdateRequest(loopback.uri, 0, 1, loopback = true), loopback.uri,
            URI.create("http://127.0.0.1:18072/other.apk")))
        assertEquals("", loopbackBase("http://127.0.0.1:65536/"))
        assertEquals("", loopbackBase("http://localhost:18769/"))
        assertEquals("", mirrorBase("http://mirror.example/"))
        assertEquals("", mirrorBase("https://mirror.example/%2e%2e/"))
        assertEquals(mirror, mirrorBase(mirror))
    }

    @Test fun retryDelaySupportsHttpDateAndOverflow() {
        assertEquals(600L, retryDelay(null, 1, 0))
        assertEquals(3_000L, retryDelay("Thu, 01 Jan 1970 00:00:03 GMT", 0, 0))
        assertEquals(Long.MAX_VALUE, retryDelay("100000000000000000000", 0, 0))
    }

    private fun downloader(open: (UpdateRequest, UpdateCancel) -> UpdateResponse) =
        ArtifactDownload(UpdateTransport(open), UpdateDelay { _, _ -> }) { identities++ }
}
