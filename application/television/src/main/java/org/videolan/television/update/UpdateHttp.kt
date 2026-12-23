package org.videolan.television.update

import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ProtocolException
import java.net.Proxy
import java.net.SocketTimeoutException
import java.net.URI
import java.net.UnknownHostException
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
    private var abort: (() -> Unit)? = null

    fun attach(value: () -> Unit) = synchronized(lock) {
        check()
        abort = value
    }

    fun detach(value: () -> Unit) = synchronized(lock) {
        if (abort !== value) false else {
            abort = null
            true
        }
    }

    fun cancel() {
        val active = synchronized(lock) {
            cancelled = true
            lock.notifyAll()
            abort.also { abort = null }
        }
        // Some Android connections block in disconnect while a read is unwinding.
        if (active != null) Thread({ active() }, "VlcUpdate-Cancel").apply {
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
    val proxyPrefix: String? = null,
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

    private val proxyClient by lazy {
        OkHttpClient.Builder()
            .proxy(Proxy.NO_PROXY)
            .dns(object : Dns {
                override fun lookup(hostname: String): List<InetAddress> = publicMirrorAddresses(Dns.SYSTEM.lookup(hostname))
            })
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .build()
    }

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
        if (request.proxyPrefix != null) {
            if (!from.rawAuthority.equals(from.host, ignoreCase = true) || !to.rawAuthority.equals(to.host, ignoreCase = true))
                return false
            val proxyOrigin = origin(request.uri)
            if (origin(from) == proxyOrigin && origin(to) == proxyOrigin)
                return ':' !in to.path || to.rawPath == request.uri.rawPath
            if (!request.githubAsset) return to.toASCIIString() == RAW_MANIFEST_URL
            return to.host in githubHosts && (origin(from) == proxyOrigin || from.host in githubHosts)
        }
        if (request.githubAsset) return to.port == -1 && from.host in githubHosts && to.host in githubHosts
        return origin(from) == origin(to)
    }

    fun validProxyRequest(request: UpdateRequest): Boolean {
        val prefix = request.proxyPrefix ?: return false
        if (request.loopback || proxyPrefix(prefix) != prefix) return false
        val url = request.uri.toASCIIString()
        if (!url.startsWith(prefix)) return false
        val target = url.removePrefix(prefix)
        return if (request.githubAsset) canonicalReleaseUrl(target) else target == RAW_MANIFEST_URL
    }

    override fun open(request: UpdateRequest, cancel: UpdateCancel): UpdateResponse {
        if (request.proxyPrefix != null && !validProxyRequest(request))
            throw UpdateFailure(UpdateError.INCOMPATIBLE, "Invalid update proxy endpoint")
        var uri = request.uri
        repeat(5) {
            cancel.check()
            if (!allowed(uri, request.loopback))
                throw UpdateFailure(UpdateError.INCOMPATIBLE, "Invalid update endpoint")
            val left = remainingMillis(request.deadline)
            if (left == 0L) throw SocketTimeoutException("Update time budget expired")
            val response = if (request.proxyPrefix != null) openProxy(request, uri, cancel, left)
            else openDirect(request, uri, cancel, left)
            val next = try {
                cancel.check()
                if (response.status !in setOf(301, 302, 303, 307, 308)) return response
                runCatching { response.header("Location")?.let(uri::resolve) }.getOrNull()
            } catch (error: Exception) {
                response.close()
                throw error
            }
            response.close()
            if (!redirectAllowed(request, uri, next))
                throw UpdateFailure(UpdateError.INCOMPATIBLE, "Unexpected update redirect")
            uri = checkNotNull(next)
        }
        throw UpdateFailure(UpdateError.INCOMPATIBLE, "Too many update redirects")
    }

    private fun openDirect(request: UpdateRequest, uri: URI, cancel: UpdateCancel, left: Long): UpdateResponse {
        val url = uri.toURL()
        val connection = (if (request.loopback) url.openConnection(Proxy.NO_PROXY) else url.openConnection()) as HttpURLConnection
        val abort = connection::disconnect
        cancel.attach(abort)
        try {
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.connectTimeout = minOf(4_000, left).toInt()
            connection.readTimeout = minOf(request.readMillis.toLong(), left).toInt()
            connection.setRequestProperty("User-Agent", "VLC-Community-TV-Update/1")
            headersFor(request, uri).forEach(connection::setRequestProperty)
            val code = connection.responseCode
            return object : UpdateResponse {
                override val uri = uri
                override val status = code
                override fun header(name: String): String? = connection.getHeaderField(name)
                override fun body(): InputStream = connection.inputStream
                override fun close() {
                    if (cancel.detach(abort)) abort()
                }
            }
        } catch (error: Exception) {
            if (cancel.detach(abort)) abort()
            throw error
        }
    }

    private fun openProxy(request: UpdateRequest, uri: URI, cancel: UpdateCancel, left: Long): UpdateResponse {
        val client = proxyClient.newBuilder()
            .connectTimeout(minOf(4_000, left), TimeUnit.MILLISECONDS)
            .readTimeout(minOf(request.readMillis.toLong(), left), TimeUnit.MILLISECONDS)
            .build()
        val http = Request.Builder().url(uri.toASCIIString()).header("User-Agent", "VLC-Community-TV-Update/1")
        headersFor(request, uri).forEach(http::header)
        val call = client.newCall(http.build())
        val abort = call::cancel
        cancel.attach(abort)
        try {
            val response = call.execute()
            return object : UpdateResponse {
                override val uri = uri
                override val status = response.code
                override fun header(name: String): String? = response.header(name)
                override fun body(): InputStream = response.body?.byteStream() ?: throw IOException("Missing proxy response body")
                override fun close() {
                    cancel.detach(abort)
                    response.close()
                }
            }
        } catch (error: Exception) {
            if (cancel.detach(abort)) abort()
            throw error
        }
    }
}

/** DNS is filtered for the connection itself, including every redirected hop. */
internal fun publicMirrorAddresses(addresses: List<InetAddress>): List<InetAddress> = addresses.filter { address ->
    if (address.isAnyLocalAddress || address.isLoopbackAddress || address.isLinkLocalAddress ||
        address.isSiteLocalAddress || address.isMulticastAddress) return@filter false
    val bytes = address.address
    val first = bytes[0].toInt() and 255
    val second = bytes[1].toInt() and 255
    if (bytes.size == 4) first in 1..223 && !(first == 100 && second in 64..127)
    else first in 0x20..0x3f
}.ifEmpty { throw UnknownHostException("Update proxy has no public address") }
