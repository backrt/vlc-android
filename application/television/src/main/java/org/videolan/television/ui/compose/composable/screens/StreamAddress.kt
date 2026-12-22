package org.videolan.television.ui.compose.composable.screens

import java.net.URI
import java.net.URISyntaxException
import java.util.Locale

private val listenAddress = Regex("@?:(\\d{1,5})")
private val listenSchemes = setOf("udp", "rtp", "srt", "rist")
private val localSchemes = setOf("file", "content", "android.resource", "data", "javascript", "intent")

internal fun normalizedStreamAddress(input: String): String? {
    val address = input.trim()
    val uri = try {
        URI(address)
    } catch (_: URISyntaxException) {
        return null
    }
    val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
    if (scheme in localSchemes) return null
    val authority = uri.rawAuthority ?: return null
    if (uri.host != null && !authority.endsWith(':') && (uri.port == -1 || uri.port in 1..65535)) return address

    // VLC also accepts a UDP/RTP listen port without a remote hostname.
    if (scheme in listenSchemes) {
        val port = listenAddress.matchEntire(authority)?.groupValues?.get(1)?.toIntOrNull()
        if (port != null && port in 1..65535) return address
    }
    return null
}
