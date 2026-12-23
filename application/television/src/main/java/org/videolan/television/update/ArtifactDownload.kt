package org.videolan.television.update

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.URI
import java.security.MessageDigest
import java.util.Properties
import java.util.concurrent.TimeUnit

private const val MAX_DOWNLOAD_ROUTES = 5
internal val updatePartialName = Regex("[0-9]+\\.(part|etag)")
internal data class DownloadRoute(
    val uri: URI,
    val github: Boolean = false,
    val loopback: Boolean = false,
    val proxyPrefix: String? = null,
)

internal fun downloadRoutes(
    artifact: UpdateArtifact, testBase: String, mirror: String, mirrorPrefixes: List<String> = emptyList(),
): List<DownloadRoute> {
    require(canonicalReleaseUrl(artifact.url))
    val path = artifact.url.removePrefix(RELEASE_PREFIX)
    if (testBase.isNotEmpty()) return listOf(DownloadRoute(URI.create(testBase + path), loopback = true))
    val directory = mirrorBase(mirror)
    // Reserve both built-ins and the GitHub direct route when the manifest supplies a long list.
    val customSlots = MAX_DOWNLOAD_ROUTES - defaultProxyPrefixes.size - 1 - if (directory.isEmpty()) 0 else 1
    val requested = mirrorPrefixes.mapNotNull(::proxyPrefix).distinct()
    val custom = requested.filterNot { it in defaultProxyPrefixes }.take(customSlots).toSet()
    val prefixes = (requested.filter { it in defaultProxyPrefixes || it in custom } + defaultProxyPrefixes).distinct()
    return buildList {
        if (directory.isNotEmpty()) add(DownloadRoute(URI.create(directory + path)))
        prefixes.forEach { prefix -> add(DownloadRoute(URI.create(prefix + artifact.url), github = true, proxyPrefix = prefix)) }
        add(DownloadRoute(URI.create(artifact.url), github = true))
    }
}

internal interface DownloadProgress {
    fun transferred(percent: Int)
    fun verifying()
}

internal class ArtifactDownload(
    private val transport: UpdateTransport,
    private val delay: UpdateDelay = UpdateDelay(UpdateCancel::pause),
    private val warn: (String) -> Unit = {},
    private val info: (String) -> Unit = {},
    private val verifyIdentity: (File) -> Unit,
) {
    private data class Partial(val data: File, val metadata: File) {
        fun clear() {
            for (file in listOf(metadata, data)) {
                if (file.exists() && !file.delete()) throw storage(IOException("Cannot remove update partial"))
            }
        }
    }

    private data class Resume(val origin: String, val tag: String) {
        companion object {
            fun read(partial: Partial, route: DownloadRoute): Resume? {
                return try {
                    val saved = Properties().apply { partial.metadata.inputStream().use(::load) }
                    val origin = saved.getProperty("origin") ?: return null
                    val tag = saved.getProperty("etag") ?: return null
                    if (!strongTag(tag) || saved.getProperty("source") != route.uri.toASCIIString()) return null
                    Resume(origin, tag)
                } catch (_: IOException) {
                    null
                } catch (_: IllegalArgumentException) {
                    null
                }
            }
        }

        fun save(partial: Partial, route: DownloadRoute) = disk {
            val values = Properties().apply {
                setProperty("origin", origin)
                setProperty("etag", tag)
                setProperty("source", route.uri.toASCIIString())
            }
            FileOutputStream(partial.metadata).use {
                values.store(it, null)
                it.fd.sync()
            }
        }
    }

    private class Attempt {
        var status = 0
        var retryAfter: String? = null
        var reset = false
        var responseHost: String? = null
    }

    fun download(
        file: File,
        artifact: UpdateArtifact,
        routes: List<DownloadRoute>,
        cancel: UpdateCancel,
        progress: DownloadProgress,
    ): File {
        val directory = checkNotNull(file.parentFile)
        require(routes.size in 1..MAX_DOWNLOAD_ROUTES)
        val partials = routes.indices.map { index ->
            Partial(File(directory, "$index.part"), File(directory, "$index.etag"))
        }
        try {
            cancel.check()
            val activeParts = partials.flatMap { listOf(it.data.name, it.metadata.name) }.toSet()
            for (old in directory.listFiles().orEmpty()) {
                if (old.isFile && updatePartialName.matches(old.name) && old.name !in activeParts && !old.delete())
                    throw storage(IOException("Cannot remove inactive update partial"))
            }
            if (file.isFile) {
                progress.verifying()
                try {
                    verify(file, artifact, cancel)
                    partials.forEach(Partial::clear)
                    return file
                } catch (error: UpdateFailure) {
                    if (error.kind !in listOf(UpdateError.INCOMPATIBLE, UpdateError.INTEGRITY)) throw error
                    if (!file.delete()) throw storage(IOException("Cannot remove invalid APK"))
                }
            }
            if (!directory.isDirectory && !directory.mkdirs() && !directory.isDirectory)
                throw storage(IOException("Cannot create update directory"))
            var failure: Exception? = null
            for ((index, route) in routes.withIndex()) {
                if (index > 0) info("Update download fallback host=${route.uri.host}")
                val partial = partials[index]
                val deadline = deadlineAfter(TimeUnit.MINUTES.toMillis(30))
                var retries = 0
                var reset = false
                while (true) {
                    cancel.check()
                    val attempt = Attempt()
                    try {
                        val streamed = transfer(partial, artifact.size, route, cancel, progress, attempt, deadline)
                        progress.verifying()
                        verify(partial.data, artifact, cancel, streamed)
                        cancel.check()
                        // Final paths contain only verified files and are suitable for read-only URI grants.
                        if (!partial.data.setReadOnly() || !partial.data.renameTo(file))
                            throw storage(IOException("Cannot publish verified APK"))
                        partials.forEach(Partial::clear)
                        info("Update download verified host=${attempt.responseHost} routeHost=${route.uri.host}")
                        return file
                    } catch (error: Exception) {
                        cancel.check()
                        val kind = error.updateError()
                        if (kind == UpdateError.STORAGE || kind == UpdateError.CANCELLED) throw error
                        if (failure?.updateError() != UpdateError.INTEGRITY) failure = error
                        if (kind != UpdateError.NETWORK || !strongTagFrom(partial, route)) partial.clear()
                        if (attempt.reset && !reset) {
                            reset = true
                            continue
                        }
                        val transient = isTransient(attempt.status) ||
                            attempt.status in listOf(0, 200, 206) && kind == UpdateError.NETWORK
                        val wait = retryDelay(attempt.retryAfter, retries)
                        if (!transient || retries >= 2 || wait > 20_000 || wait >= remainingMillis(deadline)) break
                        delay.pause(cancel, wait)
                        retries++
                    }
                }
            }
            throw failure ?: UpdateFailure(UpdateError.NETWORK, "No update download route")
        } catch (error: Exception) {
            val cancelled = runCatching(cancel::check).isFailure || error.updateError() == UpdateError.CANCELLED
            if (cancelled || error.updateError() != UpdateError.NETWORK)
                partials.forEach { partial -> runCatching(partial::clear) }
            if (cancelled) throw UpdateFailure(UpdateError.CANCELLED, "Update cancelled", error)
            throw error
        }
    }

    private fun strongTagFrom(partial: Partial, route: DownloadRoute): Boolean =
        partial.data.length() > 0 && Resume.read(partial, route) != null

    private fun transfer(
        partial: Partial, size: Long, route: DownloadRoute, cancel: UpdateCancel,
        progress: DownloadProgress, attempt: Attempt, deadline: Long,
    ): ByteArray? {
        var offset = partial.data.length()
        val resume = if (offset in 1 until size) Resume.read(partial, route) else null
        if (resume == null) {
            partial.clear()
            offset = 0
        }
        val headers = buildMap {
            put("Accept-Encoding", "identity")
            if (resume != null) {
                put("Range", "bytes=$offset-")
                put("If-Range", resume.tag)
            }
        }
        val request = UpdateRequest(route.uri, deadline, 30_000, headers, route.github, route.loopback, resume?.origin, route.proxyPrefix)
        transport.open(request, cancel).use { response ->
            attempt.responseHost = response.uri.host
            val status = response.status
            attempt.status = status
            attempt.retryAfter = response.header("Retry-After")
            val tag = response.header("ETag")
            val encoding = response.header("Content-Encoding")
            val identity = encoding == null || encoding.equals("identity", ignoreCase = true)
            when {
                status == 206 || status == 416 && resume != null -> {
                    if (status != 206 || resume == null || resume.origin != UpdateHttp.origin(response.uri) ||
                        response.header("Content-Range") != "bytes $offset-${size - 1}/$size" ||
                        tag != null && tag != resume.tag || !response.lengthMatches(size - offset) || !identity) {
                        attempt.reset = resume != null
                        throw integrity("Unexpected APK byte range")
                    }
                }
                status == 200 -> {
                    partial.clear()
                    offset = 0
                    if (!identity || !response.lengthMatches(size)) throw integrity("Unexpected APK response length or encoding")
                }
                else -> throw UpdateFailure(UpdateError.NETWORK, "Update APK HTTP $status")
            }

            val digest = if (offset == 0L) MessageDigest.getInstance("SHA-256") else null
            response.body().use { input ->
                disk { FileOutputStream(partial.data, offset > 0) }.use { output ->
                    if (offset == 0L && strongTag(tag)) Resume(UpdateHttp.origin(response.uri), checkNotNull(tag)).save(partial, route)
                    val buffer = ByteArray(64 * 1024)
                    var received = offset
                    var percent = (received * 100 / size).toInt()
                    progress.transferred(percent)
                    while (true) {
                        cancel.check()
                        if (remainingMillis(deadline) == 0L) throw SocketTimeoutException("APK transfer timed out")
                        val count = input.readUpdateBody(buffer)
                        if (count == -1) break
                        cancel.check()
                        if (count > size - received) throw integrity("APK exceeds advertised size")
                        disk { output.write(buffer, 0, count) }
                        digest?.update(buffer, 0, count)
                        received += count
                        val next = (received * 100 / size).toInt()
                        if (next != percent) {
                            progress.transferred(next)
                            percent = next
                        }
                    }
                    if (received != size) throw UpdateFailure(UpdateError.NETWORK, "APK download interrupted")
                    disk { output.fd.sync() }
                }
            }
            return digest?.digest()
        }
    }

    fun verify(file: File, artifact: UpdateArtifact, cancel: UpdateCancel, streamed: ByteArray? = null) {
        cancel.check()
        val missing = !file.isFile
        if (missing || file.length() != artifact.size) {
            warn("APK integrity check failed field=sizeBytes fileMissing=$missing")
            throw integrity("Missing or changed update APK")
        }
        val digest = streamed ?: disk {
            val sha256 = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    cancel.check()
                    val count = input.read(buffer)
                    if (count == -1) break
                    sha256.update(buffer, 0, count)
                }
            }
            sha256.digest()
        }
        val expected = ByteArray(32) { i -> artifact.sha256.substring(2 * i, 2 * i + 2).toInt(16).toByte() }
        if (!MessageDigest.isEqual(digest, expected)) {
            warn("APK integrity check failed field=sha256")
            throw integrity("APK SHA-256 mismatch")
        }
        cancel.check()
        verifyIdentity(file)
        cancel.check()
    }

    private fun UpdateResponse.lengthMatches(size: Long) =
        header("Content-Length")?.let { it.toLongOrNull() == size } ?: true

    companion object {
        private fun strongTag(tag: String?) = validEtag(tag) && tag?.startsWith("W/") == false
        private fun integrity(message: String) = UpdateFailure(UpdateError.INTEGRITY, message)
        private fun storage(error: IOException) = UpdateFailure(UpdateError.STORAGE, "Update cache I/O error", error)
        private inline fun <T> disk(action: () -> T): T = try {
            action()
        } catch (error: UpdateFailure) {
            throw error
        } catch (error: IOException) {
            throw storage(error)
        }
    }
}
