package org.videolan.television.update

import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.net.URI
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.io.encoding.Base64

class ManifestQueryTest {
    private val sources = manifestSources("")
    private val officialThenMirrors = listOf(sources.first(), sources.last()) + sources.drop(1).dropLast(1)
    private val workers = Executors.newFixedThreadPool(4)
    private val seen = ConcurrentLinkedQueue<UpdateRequest>()

    @After fun stop() { workers.shutdownNow() }

    @Test fun primaryWinsBeforeAnyHedge() {
        val match = check(transport { request, _ -> json(request.uri) }, hedgeMillis = 1_500)
        assertEquals("raw.githubusercontent.com", match.source.host)
        assertEquals(sources.take(1), seen.map(UpdateRequest::uri))
    }

    @Test fun officialHedgeCancelsSlowRawWithoutStartingMirrors() {
        val rawCancelled = CountDownLatch(1)
        val match = check(transport { request, cancel ->
            if (request.uri == sources.first()) {
                try {
                    cancel.pause(10_000)
                } finally {
                    rawCancelled.countDown()
                }
            }
            assertEquals(sources.last(), request.uri)
            json(request.uri)
        })
        assertEquals("api.github.com", match.source.host)
        assertTrue(rawCancelled.await(1, TimeUnit.SECONDS))
        assertEquals(listOf(sources.first(), sources.last()), seen.map(UpdateRequest::uri))
    }

    @Test fun fastMirrorWithHigherVersionCannotReplaceSlowSuccessfulOfficialManifest() {
        val apiStarted = CountDownLatch(1)
        val officialBody = updateJson("versionCode" to JsonPrimitive(100),
            "sha256" to JsonPrimitive("a".repeat(64)))
        val match = check(transport { request, _ ->
            when (request.uri) {
                sources.first() -> {
                    assertTrue(apiStarted.await(1, TimeUnit.SECONDS))
                    response(request.uri, bytes = officialBody.encodeToByteArray())
                }
                sources.last() -> {
                    apiStarted.countDown()
                    response(request.uri, 404)
                }
                else -> json(request.uri, 999)
            }
        })
        assertEquals(sources.first(), match.source)
        assertEquals(installed.versionCode, match.value.artifact.versionCode)
        assertEquals("a".repeat(64), match.value.artifact.sha256)
        assertEquals(listOf(sources.first(), sources.last()), seen.map(UpdateRequest::uri))
    }

    @Test fun highestStaleMirrorIsUsedOnlyWhenBothOfficialSourcesFail() {
        val match = check(transport { request, _ ->
            when (request.uri) {
                sources.first(), sources.last() -> response(request.uri, 404)
                sources[1] -> json(request.uri, 90)
                sources[2] -> json(request.uri, 99)
                else -> json(request.uri, 89)
            }
        })
        assertEquals(officialThenMirrors, seen.map(UpdateRequest::uri))
        assertEquals(sources[2], match.source)
        assertEquals(99L, match.value.artifact.versionCode)
    }

    @Test fun contentsApiWinsBeforeAnyMirrorAfterRawFails() {
        val match = check(transport { request, _ ->
            when (request.uri) {
                sources.first() -> response(request.uri, 404)
                sources.last() -> json(request.uri)
                else -> json(request.uri, 999)
            }
        })
        assertEquals(sources.last(), match.source)
        assertEquals(106L, match.value.artifact.versionCode)
        assertEquals(officialThenMirrors.take(2), seen.map(UpdateRequest::uri))
    }

    @Test fun secondaryJsDelivrFollowsFailedFirstPair() {
        val match = check(transport { request, _ ->
            if (request.uri == sources[2]) json(request.uri) else response(request.uri, 404)
        })
        assertEquals("cdn.jsdelivr.net", match.source.host)
        assertEquals(officialThenMirrors.take(4), seen.map(UpdateRequest::uri))
    }

    @Test fun proxyManifestFallbacksFollowOfficialAndJsDelivrFailures() {
        for ((index, prefix) in defaultProxyPrefixes.asReversed().withIndex()) {
            seen.clear()
            val target = URI.create(prefix + RAW_MANIFEST_URL)
            val match = check(transport { request, _ ->
                if (request.uri == target) json(request.uri) else response(request.uri, 404)
            })
            assertEquals(target, match.source)
            assertEquals(officialThenMirrors.take(5 + index), seen.map(UpdateRequest::uri))
            assertEquals(prefix, seen.last().proxyPrefix)
            assertTrue(UpdateHttp.validProxyRequest(seen.last()))
            assertFalse(trustedManifestSource(match.source))
        }
    }

    @Test fun contentsApiDecodesBase64AndSubsequent304UsesSameSourceBody() {
        val text = updateJson("releaseNotes" to kotlinx.serialization.json.JsonPrimitive("播放\n修复"))
        val encoded = Base64.encode(text.encodeToByteArray()).chunked(50).joinToString("\\n")
        val tag = "\"manifest-v1\""
        val match = check(transport { request, _ ->
            if (request.uri.host == "api.github.com") {
                assertEquals("application/vnd.github+json", request.headers["Accept"])
                val envelope = """{"encoding":"base64","content":"$encoded"}"""
                response(request.uri, headers = mapOf("ETag" to tag), bytes = envelope.encodeToByteArray())
            } else response(request.uri, 404)
        })
        assertEquals(sources.last(), match.source)
        assertEquals(officialThenMirrors.take(2), seen.map(UpdateRequest::uri))
        assertEquals("播放\n修复", match.value.notes)
        assertEquals(tag, match.etag)
        val cached = check(transport { request, _ ->
            if (request.uri == match.source) {
                assertEquals(tag, request.headers["If-None-Match"])
                response(request.uri, 304)
            } else {
                assertFalse("If-None-Match" in request.headers)
                response(request.uri, 404)
            }
        }, cache = { if (it == match.source) CachedManifest(text, tag) else null })
        assertEquals(match, cached)
    }

    @Test fun invalidOrOversizedResponsesNeverWinRace() {
        val match = check(transport { request, _ -> when (request.uri) {
            sources[0] -> response(request.uri, bytes = ByteArray(MAX_MANIFEST_BYTES + 1))
            sources[1] -> response(request.uri, bytes = updateJson("sha256" to kotlinx.serialization.json.JsonPrimitive("wrong")).encodeToByteArray())
            sources[2] -> response(request.uri, open = { ByteArrayInputStream(byteArrayOf(0xc3.toByte(), 0x28)) })
            sources.last() -> response(request.uri, 404)
            else -> json(request.uri)
        } })
        assertEquals(sources[3], match.source)
        val error = assertThrows(UpdateFailure::class.java) {
            check(transport { request, _ -> response(request.uri, bytes = "[]".encodeToByteArray()) })
        }
        assertEquals(UpdateError.INCOMPATIBLE, error.kind)
    }

    @Test fun oldOrMutatedManifestCannotReplaceGitHubSnapshotAndJsDelivrDoesNotPinIt() {
        assertTrue(trustedManifestSource(sources.first()))
        assertTrue(trustedManifestSource(sources.last()))
        assertFalse(trustedManifestSource(sources[1]))
        assertFalse(trustedManifestSource(sources[2]))
        val previous = AppUpdateManifest.parse(updateJson(), installed)
        val stale = AppUpdateManifest.parse(updateJson("versionCode" to kotlinx.serialization.json.JsonPrimitive(105)), installed)
        assertThrows(SecurityException::class.java) { validateManifestContinuity(stale, previous) }
        val changed = AppUpdateManifest.parse(updateJson("sha256" to kotlinx.serialization.json.JsonPrimitive("0".repeat(64))), installed)
        assertThrows(SecurityException::class.java) { validateManifestContinuity(changed, previous) }
        validateManifestContinuity(previous, previous)
        validateManifestContinuity(stale, null)
    }

    @Test fun localSourceUsesItsOwnPortWithoutPublicFallback() {
        val local = manifestSources("http://127.0.0.1:18071/")
        val query = ManifestQuery(transport { request, _ ->
            assertTrue(request.loopback)
            json(request.uri)
        }, workers)
        assertEquals(local.single(), query.check(local, installed.versionCode, { null }, ::parse).source)
        assertEquals("http://127.0.0.1:18071/vlc-tv/config.json", seen.single().uri.toString())
    }

    private fun transport(body: (UpdateRequest, UpdateCancel) -> UpdateResponse) = UpdateTransport { request, cancel ->
        seen += request
        body(request, cancel)
    }

    private fun json(uri: URI, versionCode: Long = 106) =
        response(uri, bytes = updateJson("versionCode" to JsonPrimitive(versionCode)).encodeToByteArray())

    private fun parse(source: URI, body: String): AppUpdateManifest {
        assertTrue(source.host.isNotEmpty())
        return AppUpdateManifest.parse(body, installed)
    }

    private fun check(
        transport: UpdateTransport,
        hedgeMillis: Long = 40,
        cache: (URI) -> CachedManifest? = { null },
        parse: (URI, String) -> AppUpdateManifest = ::parse,
    ) =
        ManifestQuery(transport, workers, hedgeMillis = hedgeMillis, totalMillis = 3_000,
            pairMillis = 2_000, cdnMillis = 500).check(sources, installed.versionCode, cache, parse)
}
