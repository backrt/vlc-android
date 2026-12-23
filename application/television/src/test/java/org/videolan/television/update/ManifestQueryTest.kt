package org.videolan.television.update

import kotlinx.serialization.json.JsonObject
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
    private val workers = Executors.newFixedThreadPool(4)
    private val seen = ConcurrentLinkedQueue<UpdateRequest>()

    @After fun stop() { workers.shutdownNow() }

    @Test fun primaryWinsBeforeAnyHedge() {
        val match = check(transport { request, _ -> json(request.uri) }, hedgeMillis = 1_500)
        assertEquals("raw.githubusercontent.com", match.source.host)
        assertEquals(sources.take(1), seen.map(UpdateRequest::uri))
    }

    @Test fun fastlyStartsDuringSlowRawAndLosingReadIsCancelled() {
        val rawStarted = CountDownLatch(1)
        val rawCancelled = CountDownLatch(1)
        val match = check(transport { request, cancel ->
            if (request.uri == sources.first()) {
                rawStarted.countDown()
                try {
                    cancel.pause(10_000)
                } finally {
                    rawCancelled.countDown()
                }
            }
            assertTrue(rawStarted.await(1, TimeUnit.SECONDS))
            json(request.uri)
        })
        assertEquals("fastly.jsdelivr.net", match.source.host)
        assertTrue(rawCancelled.await(1, TimeUnit.SECONDS))
        assertEquals(sources.take(2), seen.map(UpdateRequest::uri))
    }

    @Test fun staleFastlyManifestForInstalledAbiDoesNotCancelSlowerRawUpdate() {
        val fastlyParsed = CountDownLatch(1)
        val stale = updateJson("abis" to JsonObject(mapOf("arm64-v8a" to JsonObject(mapOf(
            "versionCode" to JsonPrimitive(installed.versionCode),
            "url" to JsonPrimitive(RELEASE_PREFIX + "vlc-tv-v3.80.0-Alpha-7/vlc-tv-arm64-v8a.apk"),
            "sha256" to JsonPrimitive(digest(payload)),
            "sizeBytes" to JsonPrimitive(payload.size),
        )))))
        val match = check(transport { request, cancel ->
            when (request.uri) {
                sources.first() -> {
                    assertTrue(fastlyParsed.await(1, TimeUnit.SECONDS))
                    cancel.pause(75)
                    json(request.uri)
                }
                sources[1] -> response(request.uri, bytes = stale.encodeToByteArray())
                else -> error("Unexpected fallback: ${request.uri}")
            }
        }, parse = { uri, body ->
            parse(uri, body).also {
                if (uri == sources[1]) {
                    assertEquals(installed.versionCode, it.artifact.versionCode)
                    fastlyParsed.countDown()
                }
            }
        })
        assertEquals(sources.first(), match.source)
        assertEquals(106L, match.value.artifact.versionCode)
    }

    @Test fun staleMirrorsStillReachContentsApiAndHighestVersionBecomesFallback() {
        val match = check(transport { request, _ ->
            when (request.uri) {
                sources[0] -> response(request.uri, 404)
                sources[1] -> json(request.uri, 90)
                sources[2] -> json(request.uri, 99)
                sources.last() -> json(request.uri, 98)
                else -> json(request.uri, 89)
            }
        })
        assertEquals(sources, seen.map(UpdateRequest::uri))
        assertEquals(sources[2], match.source)
        assertEquals(99L, match.value.artifact.versionCode)
    }

    @Test fun staleMirrorsDoNotPreventAnUpdateFromContentsApi() {
        val match = check(transport { request, _ ->
            when (request.uri) {
                sources.first() -> response(request.uri, 404)
                sources.last() -> json(request.uri)
                else -> json(request.uri, installed.versionCode)
            }
        })
        assertEquals(sources.last(), match.source)
        assertEquals(106L, match.value.artifact.versionCode)
    }

    @Test fun secondaryJsDelivrFollowsFailedFirstPair() {
        val match = check(transport { request, _ ->
            if (request.uri == sources[2]) json(request.uri) else response(request.uri, 404)
        })
        assertEquals("cdn.jsdelivr.net", match.source.host)
        assertEquals(sources.take(3), seen.map(UpdateRequest::uri))
    }

    @Test fun proxyManifestFallbacksFollowJsDelivrBeforeContentsApi() {
        for ((index, prefix) in defaultProxyPrefixes.asReversed().withIndex()) {
            seen.clear()
            val target = URI.create(prefix + RAW_MANIFEST_URL)
            val match = check(transport { request, _ ->
                if (request.uri == target) json(request.uri) else response(request.uri, 404)
            })
            assertEquals(target, match.source)
            assertEquals(sources.take(4 + index), seen.map(UpdateRequest::uri))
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
        assertEquals(sources, seen.map(UpdateRequest::uri))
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
            sources[3], sources[4] -> response(request.uri, 404)
            else -> json(request.uri)
        } })
        assertEquals(sources.last(), match.source)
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
