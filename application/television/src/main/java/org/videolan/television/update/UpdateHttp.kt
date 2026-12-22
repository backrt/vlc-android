package org.videolan.television.update

import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.net.HttpURLConnection
import java.net.ProtocolException
import java.net.Proxy
import java.net.SocketTimeoutException
import java.net.URI
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException

internal enum class UpdateError { NETWORK, INCOMPATIBLE, INTEGRITY, STORAGE, CANCELLED }

internal class UpdateFailure(val kind: UpdateError, message: String, cause: Throwable? = null) :
    IOException(message, cause)

internal fun Throwable.updateError(): UpdateError = when (this) {
    is UpdateFailure -> kind
    is SocketTimeoutException -> UpdateError.NETWORK
    is InterruptedIOException, is InterruptedException -> UpdateError.CANCELLED
    is ProtocolException, is SSLException, is SecurityException -> UpdateError.INCOMPATIBLE
    is IOException -> UpdateError.NETWORK
    else -> UpdateError.INCOMPATIBLE
}

internal class UpdateCancel {
    private val lock = Object()
    @Volatile private var cancelled = false
    private var connection: HttpURLConnection? = null

    fun attach(value: HttpURLConnection) = synchronized(lock) {
        check()
        connection = value
    }

    fun detach(value: HttpURLConnection) = synchronized(lock) {
        if (connection !== value) false else {
            connection = null
            true
        }
    }

    fun cancel() {
        val active = synchronized(lock) {
            cancelled = true
            lock.notifyAll()
            connection.also { connection = null }
        }
        // Some Android connections block in disconnect while a read is unwinding.
        if (active != null) Thread({ active.disconnect() }, "VlcUpdate-Cancel").apply {
            isDaemon = true
            start()
        }
    }

    fun check() {
        if (cancelled || Thread.currentThread().isInterrupted)
            throw UpdateFailure(UpdateError.CANCELLED, "Update cancelled")
    }

    fun pause(millis: Long) = synchronized(lock) {
        val deadline = deadlineAfter(millis)
        while (true) {
            check()
            val left = remainingMillis(deadline)
            if (left == 0L) break
            lock.wait(left)
        }
    }
}

internal data class UpdateRequest(
    val uri: URI,
    val deadline: Long,
    val readMillis: Int,
    val headers: Map<String, String> = emptyMap(),
    val githubAsset: Boolean = false,
    val loopback: Boolean = false,
    val rangeOrigin: String? = null,
)

internal interface UpdateResponse : AutoCloseable {
    val uri: URI
    val status: Int
    fun header(name: String): String?
    fun body(): InputStream
}

internal fun interface UpdateTransport {
    fun open(request: UpdateRequest, cancel: UpdateCancel): UpdateResponse
}

internal fun interface UpdateDelay {
    fun pause(cancel: UpdateCancel, millis: Long)
}

internal fun deadlineAfter(millis: Long): Long = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(millis)
internal fun remainingMillis(deadline: Long): Long {
    val nanos = deadline - System.nanoTime()
    return if (nanos <= 0) 0 else TimeUnit.NANOSECONDS.toMillis(nanos).coerceAtLeast(1)
}

internal fun retryDelay(value: String?, attempt: Int, now: Long = System.currentTimeMillis()): Long {
    val backoff = 300L shl attempt
    val retryAfter = value?.trim().orEmpty()
    if (retryAfter.matches(Regex("[0-9]+"))) {
        val seconds = retryAfter.toLongOrNull() ?: return Long.MAX_VALUE
        return maxOf(backoff, TimeUnit.SECONDS.toMillis(seconds))
    }
    val format = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US).apply {
        isLenient = false
        timeZone = TimeZone.getTimeZone("GMT")
    }
    val end = ParsePosition(0)
    val date = format.parse(retryAfter, end)
    return if (date != null && end.index == retryAfter.length) maxOf(backoff, date.time - now) else backoff
}

internal fun isTransient(status: Int) = status == 429 || status in 500..599
internal fun validEtag(value: String?) =
    value != null && value.length <= 512 && value.matches(Regex("(W/)?\"[!#-~\\u0080-\\u00ff]*\""))

internal fun InputStream.readUpdateBody(buffer: ByteArray): Int = try {
    read(buffer)
} catch (error: EOFException) {
    throw UpdateFailure(UpdateError.NETWORK, "Update transfer interrupted", error)
} catch (error: ProtocolException) {
    throw UpdateFailure(UpdateError.NETWORK, "Update transfer interrupted", error)
}

internal object UpdateHttp : UpdateTransport {
    private val githubHosts = setOf("github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com")

    fun origin(uri: URI): String =
        "${uri.scheme}://${uri.host.lowercase(Locale.ROOT)}" + if (uri.port == -1) "" else ":${uri.port}"

    fun allowed(uri: URI, loopback: Boolean): Boolean {
        if (uri.host == null || uri.rawUserInfo != null || uri.rawFragment != null ||
            uri.path.split('/').any { it == "." || it == ".." } || '\\' in uri.path) return false
        return if (loopback) uri.scheme == "http" && uri.host == "127.0.0.1" && uri.port in 1..65535
        else uri.scheme == "https" && (uri.port == -1 || uri.port in 1..65535)
    }

    fun headersFor(request: UpdateRequest, uri: URI): Map<String, String> =
        if (origin(uri) == request.rangeOrigin) request.headers
        else request.headers.filterKeys { it != "Range" && it != "If-Range" }

    fun redirectAllowed(request: UpdateRequest, from: URI, to: URI?): Boolean {
        if (to == null || !allowed(to, request.loopback)) return false
        if (request.githubAsset) return to.port == -1 && from.host in githubHosts && to.host in githubHosts
        return origin(from) == origin(to)
    }

    override fun open(request: UpdateRequest, cancel: UpdateCancel): UpdateResponse {
        var uri = request.uri
        repeat(5) {
            cancel.check()
            if (!allowed(uri, request.loopback))
                throw UpdateFailure(UpdateError.INCOMPATIBLE, "Invalid update endpoint")
            val left = remainingMillis(request.deadline)
            if (left == 0L) throw SocketTimeoutException("Update time budget expired")
            val url = uri.toURL()
            val connection = (if (request.loopback) url.openConnection(Proxy.NO_PROXY) else url.openConnection()) as HttpURLConnection
            var retained = false
            var attached = false
            try {
                cancel.attach(connection)
                attached = true
                connection.instanceFollowRedirects = false
                connection.useCaches = false
                connection.connectTimeout = minOf(4_000, left).toInt()
                connection.readTimeout = minOf(request.readMillis.toLong(), left).toInt()
                connection.setRequestProperty("User-Agent", "VLC-Community-TV-Update/1")
                headersFor(request, uri).forEach(connection::setRequestProperty)
                val status = connection.responseCode
                cancel.check()
                if (status !in setOf(301, 302, 303, 307, 308)) {
                    retained = true
                    val resolved = uri
                    return object : UpdateResponse {
                        override val uri = resolved
                        override val status = status
                        override fun header(name: String): String? = connection.getHeaderField(name)
                        override fun body(): InputStream = connection.inputStream
                        override fun close() {
                            if (cancel.detach(connection)) connection.disconnect()
                        }
                    }
                }
                val next = runCatching { connection.getHeaderField("Location")?.let(uri::resolve) }.getOrNull()
                if (!redirectAllowed(request, uri, next))
                    throw UpdateFailure(UpdateError.INCOMPATIBLE, "Unexpected update redirect")
                uri = checkNotNull(next)
            } finally {
                if (!retained && (!attached || cancel.detach(connection))) connection.disconnect()
            }
        }
        throw UpdateFailure(UpdateError.INCOMPATIBLE, "Too many update redirects")
    }
}
