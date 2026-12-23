package org.videolan.television.update

import okhttp3.Request
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.IOException
import java.net.InetAddress
import java.net.URI
import java.net.UnknownHostException

class ArtifactDownloadTest {
    @get:Rule val tmp = TemporaryFolder()
    private val artifact = AppUpdateManifest.parse(updateJson(), installed).artifact
    private val canonical = URI.create(artifact.url)
    private val mirror = "https://mirror.example/vlc-tv/"
    private val mirrored = URI.create(mirror + artifact.url.removePrefix(RELEASE_PREFIX))
    private val direct = listOf(DownloadRoute(canonical, github = true))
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
        assertEquals(listOf(mirrored) + defaultProxyPrefixes.map { URI.create(it + canonical) } + canonical, routes.map(DownloadRoute::uri))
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
        val routes = listOf(DownloadRoute(mirrored)) + direct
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
            engine.download(target, artifact, direct, UpdateCancel(), progress)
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
            val routes = direct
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
        assertEquals(downloadRoutes(artifact, "", mirror).map(DownloadRoute::uri), visits)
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
        val loopback = downloadRoutes(artifact, "http://127.0.0.1:18071/", mirror, defaultProxyPrefixes).single()
        assertEquals("127.0.0.1", loopback.uri.host)
        assertTrue(loopback.loopback)
        assertNull(loopback.proxyPrefix)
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

    @Test fun routePriorityDeduplicatesAndReservesBothBuiltInsAndGitHub() {
        val routes = downloadRoutes(artifact, "", mirror, listOf("https://GH-PROXY.COM", "https://one.example.org/cache",
            "https://two.example.org/", "https://gh-proxy.com/", "https://127.0.0.1/"))
        assertEquals(listOf(mirrored.toString(), "https://gh-proxy.com/$canonical", "https://one.example.org/cache/$canonical",
            "https://gh-proxy.org/$canonical", canonical.toString()), routes.map { it.uri.toString() })
        assertEquals(listOf(null, "https://gh-proxy.com/", "https://one.example.org/cache/", "https://gh-proxy.org/", null),
            routes.map(DownloadRoute::proxyPrefix))
    }

    @Test fun fallbacksNeverReuseOtherProxyPartialEvenWhenBothHaveTheSameValidator() {
        for (directFallback in listOf(false, true)) {
            val directory = tmp.newFolder()
            val target = directory.resolve("ready.apk")
            directory.resolve("9.part").writeBytes(payload)
            directory.resolve("9.etag").writeText("old")
            val visits = mutableListOf<String>()
            val logs = mutableListOf<String>()
            val etag = "\"shared\""
            val routes = downloadRoutes(artifact, "", "")
            val engine = ArtifactDownload(UpdateTransport { request, _ ->
                val host = request.uri.host
                visits += host
                val attempt = visits.count { it == host }
                when {
                    host == "gh-proxy.org" && attempt == 1 -> {
                        assertNull(request.headers["Range"])
                        response(request.uri, bytes = ByteArray(30), headers = mapOf("ETag" to etag))
                    }
                    host == "gh-proxy.org" -> {
                        assertEquals("bytes=30-", request.headers["Range"])
                        response(request.uri, 404)
                    }
                    host == "gh-proxy.com" && attempt == 1 -> {
                        assertNull(request.headers["Range"])
                        assertEquals(30L, directory.resolve("0.part").length())
                        response(request.uri, bytes = payload.copyOf(45), headers = mapOf("ETag" to etag))
                    }
                    host == "gh-proxy.com" -> {
                        assertEquals("bytes=45-", request.headers["Range"])
                        assertEquals(etag, request.headers["If-Range"])
                        if (directFallback) response(request.uri, 404)
                        else response(request.uri, 206, payload.copyOfRange(45, 100), mapOf("Content-Range" to "bytes 45-99/100"))
                    }
                    else -> {
                        assertNull(request.headers["Range"])
                        response(request.uri)
                    }
                }
            }, delay = UpdateDelay { _, _ -> }, info = { logs += it }) { identities++ }
            engine.download(target, artifact, routes, UpdateCancel(), progress)
            assertArrayEquals(payload, target.readBytes())
            assertEquals(listOf("gh-proxy.org", "gh-proxy.org", "gh-proxy.com", "gh-proxy.com") +
                if (directFallback) listOf("github.com") else emptyList(), visits)
            assertTrue(logs.contains("Update download fallback host=gh-proxy.com"))
            assertTrue(logs.last().contains("host=${visits.last()}"))
            assertEquals(listOf(target.name), directory.list()!!.toList())
        }
    }

    @Test fun proxyInitialTargetAndRedirectsAreRestricted() {
        val prefix = defaultProxyPrefixes.first()
        val proxy = URI.create(prefix + canonical)
        val request = UpdateRequest(proxy, 0, 1, githubAsset = true, proxyPrefix = prefix)
        assertTrue(UpdateHttp.validProxyRequest(request))
        assertEquals("/$canonical", Request.Builder().url(proxy.toString()).build().url.encodedPath)
        assertFalse(UpdateHttp.validProxyRequest(request.copy(uri = URI.create(prefix + "https://evil.test/file.apk"))))
        assertFalse(UpdateHttp.validProxyRequest(request.copy(uri = URI.create(prefix + canonical + "?redirect=1"))))
        assertTrue(UpdateHttp.redirectAllowed(request, proxy, proxy.resolve("/signed/path?token=1")))
        assertTrue(UpdateHttp.redirectAllowed(request, proxy, URI.create("$proxy?token=1")))
        assertTrue(UpdateHttp.redirectAllowed(request, proxy, canonical))
        assertTrue(UpdateHttp.redirectAllowed(request, proxy, URI.create("https://release-assets.githubusercontent.com/file?token=1")))
        assertTrue(UpdateHttp.redirectAllowed(request, proxy, URI.create("https://objects.githubusercontent.com/file")))
        for (denied in listOf(
            "https://gh-proxy.com/file", "https://gh-proxy.org:443/file", "http://gh-proxy.org/file",
            "https://gh-proxy.org/https://evil.test/file", "https://gh-proxy.org/https%3a//evil.test/file",
            "https://objects.githubusercontent.com.evil.test/file", "https://objects.githubusercontent.com:443/file",
            "https://objects.githubusercontent.com:/file",
        )) assertFalse(denied, UpdateHttp.redirectAllowed(request, proxy, URI.create(denied)))
    }

    @Test fun proxyDnsKeepsOnlyPublicConnectionAddresses() {
        val privateAddresses = listOf("127.0.0.1", "10.0.0.1", "172.16.0.1", "192.168.1.1", "100.64.1.1",
            "169.254.169.254", "::1", "fc00::1", "fe80::1").map(InetAddress::getByName)
        assertThrows(UnknownHostException::class.java) { publicMirrorAddresses(privateAddresses) }
        val publicAddresses = listOf("1.1.1.1", "2606:4700::1111").map(InetAddress::getByName)
        assertEquals(publicAddresses, publicMirrorAddresses(privateAddresses + publicAddresses))
    }

    @Test fun retryDelaySupportsHttpDateAndOverflow() {
        assertEquals(600L, retryDelay(null, 1, 0))
        assertEquals(3_000L, retryDelay("Thu, 01 Jan 1970 00:00:03 GMT", 0, 0))
        assertEquals(Long.MAX_VALUE, retryDelay("100000000000000000000", 0, 0))
    }

    private fun downloader(open: (UpdateRequest, UpdateCancel) -> UpdateResponse) =
        ArtifactDownload(UpdateTransport(open), UpdateDelay { _, _ -> }) { identities++ }
}
