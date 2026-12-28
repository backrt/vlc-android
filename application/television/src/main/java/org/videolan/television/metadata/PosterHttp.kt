package org.videolan.television.metadata

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.ConnectionPool
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

internal class PosterHttpRequest(
    val url: HttpUrl,
    val wifiOnly: Boolean,
    val headers: Map<String, String> = emptyMap(),
)

internal data class PosterHttpResponse(
    val code: Int,
    val location: String? = null,
    val retryAfter: String? = null,
)

internal fun interface PosterHttpTransport {
    suspend fun get(request: PosterHttpRequest, readBody: (InputStream) -> Unit): PosterHttpResponse
}

internal class PosterNetworkRestricted : IOException()

internal class OkHttpPosterTransport(private val connectivity: ConnectivityManager) : PosterHttpTransport {
    private val base = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .retryOnConnectionFailure(false).callTimeout(15, TimeUnit.SECONDS)
        .connectTimeout(5, TimeUnit.SECONDS).readTimeout(8, TimeUnit.SECONDS).build()
    private var wifi: Pair<Network, OkHttpClient>? = null

    @Synchronized
    private fun client(wifiOnly: Boolean): OkHttpClient {
        if (!wifiOnly) return base
        val network = connectivity.activeNetwork ?: throw PosterNetworkRestricted()
        if (connectivity.getNetworkCapabilities(network)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) != true) {
            throw PosterNetworkRestricted()
        }
        wifi?.takeIf { it.first == network }?.let { return it.second }
        // A request started on Wi-Fi cannot switch to a cellular socket or DNS lookup.
        val bound = base.newBuilder().socketFactory(network.socketFactory).dns(object : Dns {
            override fun lookup(hostname: String) = network.getAllByName(hostname).toList()
        }).connectionPool(ConnectionPool()).build()
        wifi?.second?.connectionPool?.evictAll()
        wifi = network to bound
        return bound
    }

    override suspend fun get(request: PosterHttpRequest, readBody: (InputStream) -> Unit): PosterHttpResponse {
        val builder = Request.Builder().url(request.url)
        request.headers.forEach { (name, value) -> builder.header(name, value) }
        val call = client(request.wifiOnly).newCall(builder.build())
        return suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e)

                override fun onResponse(call: Call, response: Response) {
                    try {
                        val result = response.use {
                            if (it.isSuccessful) it.body?.byteStream()?.let(readBody)
                            PosterHttpResponse(it.code, it.header("Location"), it.header("Retry-After"))
                        }
                        continuation.resume(result)
                    } catch (error: IOException) {
                        continuation.resumeWithException(error)
                    }
                }
            })
        }
    }
}

internal fun InputStream.copyPosterBytes(output: OutputStream, limit: Int) {
    val buffer = ByteArray(8192)
    var total = 0
    while (true) {
        val count = read(buffer)
        if (count < 0) return
        total += count
        if (total > limit) throw IOException("Poster response exceeds size limit")
        output.write(buffer, 0, count)
    }
}
