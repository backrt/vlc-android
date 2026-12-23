package org.videolan.television.update

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.ByteArrayOutputStream
import java.net.SocketTimeoutException
import java.net.URI
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.ExecutorService
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.io.encoding.Base64

private val manifestProxyPrefixes = defaultProxyPrefixes.asReversed()

internal fun manifestSources(testBase: String): List<URI> {
    if (testBase.isNotEmpty()) return listOf(URI.create(testBase + MANIFEST_PATH))
    val cdn = "/gh/backrt/vlc-android@update-manifest/$MANIFEST_PATH"
    return listOf(
        RAW_MANIFEST_URL,
        "https://fastly.jsdelivr.net$cdn",
        "https://cdn.jsdelivr.net$cdn",
        *manifestProxyPrefixes.map { it + RAW_MANIFEST_URL }.toTypedArray(),
        "https://api.github.com/repos/backrt/vlc-android/contents/$MANIFEST_PATH?ref=update-manifest",
    ).map(URI::create)
}

private fun manifestProxyPrefix(source: URI): String? =
    manifestProxyPrefixes.firstOrNull { source.toASCIIString() == it + RAW_MANIFEST_URL }

internal fun trustedManifestSource(uri: URI): Boolean =
    uri.host in setOf("raw.githubusercontent.com", "api.github.com", "127.0.0.1")

internal fun validateManifestContinuity(candidate: AppUpdateManifest, trusted: AppUpdateManifest?) {
    if (trusted != null && (candidate.artifact.versionCode < trusted.artifact.versionCode ||
            candidate.artifact.versionCode == trusted.artifact.versionCode && !candidate.sameApk(trusted)))
        throw SecurityException("Older or changed update artifact")
}

internal data class CachedManifest(val body: String, val etag: String?)
internal data class ManifestMatch(val source: URI, val value: AppUpdateManifest, val etag: String?)

internal class ManifestQuery(
    private val transport: UpdateTransport,
    private val executor: ExecutorService,
    private val delay: UpdateDelay = UpdateDelay(UpdateCancel::pause),
    private val hedgeMillis: Long = 1_500,
    private val totalMillis: Long = 22_000,
    private val pairMillis: Long = 8_000,
    private val cdnMillis: Long = 4_000,
    private val proxyMillis: Long = 3_000,
) {
    private class Attempt(val token: UpdateCancel, val future: Future<Result<ManifestMatch>>) {
        fun cancel() {
            if (!future.isDone) {
                token.cancel()
                future.cancel(true)
            }
        }
    }

    fun check(
        sources: List<URI>,
        installedVersionCode: Long,
        cache: (URI) -> CachedManifest?,
        parse: (URI, String) -> AppUpdateManifest,
    ): ManifestMatch {
        require(sources.isNotEmpty())
        val deadline = deadlineAfter(totalMillis)
        val retry = AtomicBoolean(true)
        var failure: Throwable? = null
        var best: ManifestMatch? = null

        fun race(group: List<URI>, end: Long): ManifestMatch? {
            val completion = ExecutorCompletionService<Result<ManifestMatch>>(executor)
            val attempts = mutableListOf<Attempt>()
            fun start(source: URI) {
                val cancel = UpdateCancel()
                val future = completion.submit {
                    runCatching { fetch(source, cache(source), parse, end, retry, cancel) }
                }
                attempts += Attempt(cancel, future)
            }
            fun accept(future: Future<Result<ManifestMatch>>): ManifestMatch? {
                val result = future.get()
                val error = result.exceptionOrNull()
                if (error != null && failure?.updateError() != UpdateError.INCOMPATIBLE) failure = error
                val match = result.getOrNull() ?: return null
                val version = match.value.artifact.versionCode
                if (version > installedVersionCode) return match
                val previous = best
                if (previous == null || version > previous.value.artifact.versionCode ||
                    version == previous.value.artifact.versionCode &&
                    trustedManifestSource(match.source) && !trustedManifestSource(previous.source)) {
                    best = match
                }
                return null
            }
            try {
                start(group[0])
                var waiting = 1
                if (group.size == 2) {
                    completion.poll(minOf(hedgeMillis, remainingMillis(end)), TimeUnit.MILLISECONDS)?.let {
                        accept(it)?.let { match -> return match }
                        waiting--
                    }
                    start(group[1])
                    waiting++
                }
                repeat(waiting) {
                    val finished = completion.poll(remainingMillis(end), TimeUnit.MILLISECONDS) ?: return null
                    accept(finished)?.let { return it }
                }
                return null
            } finally {
                attempts.forEach(Attempt::cancel)
            }
        }

        val first = sources.take(2)
        val firstEnd = if (first.size == 1) deadline else minOf(deadline, deadlineAfter(pairMillis))
        race(first, firstEnd)?.let { return it }
        for (index in 2 until sources.size) {
            if (remainingMillis(deadline) == 0L) break
            val source = sources[index]
            val budget = if (manifestProxyPrefix(source) == null) cdnMillis else proxyMillis
            val end = if (index == sources.lastIndex) deadline else minOf(deadline, deadlineAfter(budget))
            race(listOf(source), end)?.let { return it }
        }
        return best ?: throw (failure ?: SocketTimeoutException("Update check timed out"))
    }

    private fun fetch(
        source: URI,
        cached: CachedManifest?,
        parse: (URI, String) -> AppUpdateManifest,
        deadline: Long,
        retry: AtomicBoolean,
        cancel: UpdateCancel,
    ): ManifestMatch {
        val contentsApi = source.host == "api.github.com"
        val headers = buildMap {
            if (contentsApi) put("Accept", "application/vnd.github+json")
            cached?.etag?.takeIf(::validEtag)?.let { put("If-None-Match", it) }
        }
        val request = UpdateRequest(source, deadline, 6_000, headers,
            loopback = source.scheme == "http", proxyPrefix = manifestProxyPrefix(source))
        while (true) {
            var status = 0
            var retryAfter: String? = null
            val error = try {
                transport.open(request, cancel).use { response ->
                    status = response.status
                    retryAfter = response.header("Retry-After")
                    when {
                        status == 304 && cached != null && "If-None-Match" in headers ->
                            return manifest(source, cached.body, cached.etag, parse)
                        status == 200 -> {
                            val body = readBody(response, cancel, deadline, contentsApi)
                            val tag = response.header("ETag")?.takeIf(::validEtag)
                            return manifest(source, body, tag, parse)
                        }
                        else -> UpdateFailure(UpdateError.NETWORK, "Update manifest HTTP $status")
                    }
                }
            } catch (failure: Exception) {
                failure
            }
            val transient = isTransient(status) || status in listOf(0, 200) && error.updateError() == UpdateError.NETWORK
            val wait = retryDelay(retryAfter, 0)
            if (!transient || wait >= remainingMillis(deadline) || !retry.compareAndSet(true, false)) throw error
            delay.pause(cancel, wait)
        }
    }

    private fun manifest(
        source: URI, body: String, tag: String?, parse: (URI, String) -> AppUpdateManifest,
    ): ManifestMatch = try {
        ManifestMatch(source, parse(source, body), tag)
    } catch (invalid: Exception) {
        throw UpdateFailure(UpdateError.INCOMPATIBLE, "Invalid update manifest", invalid)
    }

    private fun readBody(response: UpdateResponse, cancel: UpdateCancel, deadline: Long, contents: Boolean): String {
        val maxBytes = if (contents) MAX_MANIFEST_BYTES * 2 else MAX_MANIFEST_BYTES
        val bytes = response.body().use { input ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8_192)
            while (true) {
                cancel.check()
                if (remainingMillis(deadline) == 0L) throw SocketTimeoutException("Update check timed out")
                val count = input.readUpdateBody(buffer)
                if (count == -1) break
                if (output.size() + count > maxBytes) throw UpdateFailure(UpdateError.INCOMPATIBLE, "Manifest too large")
                output.write(buffer, 0, count)
            }
            output.toByteArray()
        }
        return try {
            val raw = bytes.decodeToString(throwOnInvalidSequence = true)
            if (contents) unpackContents(raw) else raw
        } catch (invalid: Exception) {
            throw UpdateFailure(UpdateError.INCOMPATIBLE, "Invalid manifest encoding", invalid)
        }
    }

    private fun unpackContents(raw: String): String {
        val envelope = Json.parseToJsonElement(raw) as? JsonObject ?: error("Expected Contents object")
        if ("content" !in envelope && "encoding" !in envelope) return raw
        val encoding = envelope["encoding"] as? JsonPrimitive
        val content = envelope["content"] as? JsonPrimitive
        require(encoding?.isString == true && encoding.content == "base64")
        require(content?.isString == true)
        val bytes = Base64.decode(content.content.replace("\n", "").replace("\r", ""))
        require(bytes.size <= MAX_MANIFEST_BYTES)
        return bytes.decodeToString(throwOnInvalidSequence = true)
    }
}
