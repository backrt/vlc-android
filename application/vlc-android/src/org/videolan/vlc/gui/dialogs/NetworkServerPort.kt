package org.videolan.vlc.gui.dialogs

internal fun defaultNetworkServerPort(protocol: String): Int? = when (protocol) {
    "FTP", "FTPES" -> 21
    "FTPS" -> 990
    "SFTP" -> 22
    "HTTP" -> 80
    "HTTPS" -> 443
    "SMB" -> 445
    else -> null
}

internal fun includeNetworkServerPort(protocol: String, port: String): Boolean =
    port.isNotEmpty() && (defaultNetworkServerPort(protocol)?.let { it != port.toIntOrNull() } ?: true)
