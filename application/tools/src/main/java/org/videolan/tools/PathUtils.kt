package org.videolan.tools

import android.net.Uri

/**
 *  Checks if the specified (sanitized) path is contained in this collection (of sanitized paths)
 */
fun List<String>.containsPath(path: String) = any { it.sanitizePath() == path.sanitizePath() }

/**
 *  Checks if the specified (sanitized) path is contained in this array (of sanitized paths)
 */
fun Array<String>.containsPath(path: String) = any { it.sanitizePath() == path.sanitizePath() }

/**
 * Sanitize a path [String] to remove leading "file://" and trailing "/"
 */
fun String.sanitizePath(): String {
    var result = this
    if (result.endsWith('/')) {
        result = result.substringBeforeLast("/")
    }
    return result.removeFileScheme()
}

/** Display a media location without URI credentials, query parameters, or fragments. */
fun Uri.displayLocation(): String? {
    val protocol = scheme ?: return path
    if (protocol == "file") return path
    // Opaque URIs may carry arbitrary credentials in their scheme-specific part.
    if (isOpaque) return "$protocol:"
    val authority = encodedAuthority?.substringAfterLast('@')?.takeIf(String::isNotEmpty)
        ?: return lastPathSegment
    return "$protocol://$authority${encodedPath.orEmpty()}"
}
