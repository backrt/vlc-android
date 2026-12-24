package org.videolan.television.util

import java.net.URLDecoder

internal fun tvAudioTitle(encodedPath: String?, vararg titles: String?): String {
    val decodedPath = encodedPath?.let(::decodePath)
    val candidates = titles.mapNotNull { it?.trim()?.takeIf(String::isNotEmpty) }
    val metadata = candidates.firstOrNull { title ->
        !title.startsWith('/') && !title.startsWith("file://", ignoreCase = true) &&
            (decodedPath == null || '/' !in title ||
                (title.trimStart('/') != decodedPath.trimStart('/') &&
                    decodePath(title).trimStart('/') != decodedPath.trimStart('/')))
    }
    if (metadata != null) return metadata

    val path = encodedPath?.takeIf { it.substringAfterLast('/').isNotEmpty() }
        ?: candidates.firstOrNull()?.let { title ->
            if (title.startsWith("file://", ignoreCase = true))
                title.substring(7).substringAfter('/', "").substringBefore('?').substringBefore('#')
            else title
        }
    return path?.substringAfterLast('/')?.let(::decodePath)?.substringAfterLast('/').orEmpty()
}

private fun decodePath(path: String): String =
    try {
        URLDecoder.decode(path.replace("+", "%2B"), Charsets.UTF_8.name())
    } catch (_: IllegalArgumentException) {
        path
    }
