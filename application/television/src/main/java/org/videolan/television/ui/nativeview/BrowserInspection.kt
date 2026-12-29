package org.videolan.television.ui.nativeview

import android.net.Uri
import android.content.Context
import android.provider.OpenableColumns
import org.videolan.medialibrary.Tools
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.medialibrary.media.Storage
import java.io.File
import java.util.Locale

internal const val BrowserListWeight = .64f
internal const val BrowserRowGap = 0
internal const val BrowserListInset = 8
internal fun browserRowHeight(bodyHeight: Float): Float =
    ((bodyHeight - 2 * BrowserListInset - 7 * BrowserRowGap) / 8).coerceIn(42f, 74f)

internal fun Int.isBrowserPlayable() = this == MediaWrapper.TYPE_AUDIO || this == MediaWrapper.TYPE_VIDEO
internal fun Int.canOpenBrowserFile() = isBrowserPlayable() || this == MediaWrapper.TYPE_PLAYLIST || this == MediaWrapper.TYPE_STREAM

internal fun browserFileFormat(filename: String?): String? {
    val extension = filename?.substringAfterLast('.', "") ?: return null
    return extension.takeIf { it.length in 1..6 && it.all { c -> c.isLetterOrDigit() } }?.uppercase(Locale.ROOT)
}

internal fun browserMediaFacts(duration: Long, width: Int, height: Int, size: String?) = listOfNotNull(
    duration.takeIf { it > 0 }?.let(Tools::millisToString),
    "${width}×$height".takeIf { width > 0 && height > 0 },
    size?.takeIf(String::isNotBlank),
).distinct()

internal fun MediaLibraryItem.isBrowserFolder() = this is Storage || (this as? MediaWrapper)?.type == MediaWrapper.TYPE_DIR
internal fun MediaLibraryItem.browserUri(): Uri? = when (this) {
    is MediaWrapper -> uri
    is Storage -> uri
    else -> null
}

internal fun Uri.browserDisplayPath(): String? = when (scheme) {
    "file", "content", "otg" -> path
    else -> buildUpon().encodedAuthority(encodedAuthority?.substringAfterLast('@')).clearQuery().fragment(null).build().toString()
}

internal fun Context.browserFileSize(uri: Uri): Long? = try {
    when (uri.scheme) {
        "file" -> uri.path?.let { File(it).length() }?.takeIf { it > 0 }
        "content" -> contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use {
            if (it.moveToFirst() && !it.isNull(0)) it.getLong(0).takeIf { bytes -> bytes >= 0 } else null
        }
        else -> null
    }
} catch (_: SecurityException) {
    null
} catch (_: IllegalArgumentException) {
    null
} catch (_: IllegalStateException) {
    null
}

internal fun <T> resolveBrowserInspection(cells: Map<String, T>, focused: String?, restored: String, first: T?): T? =
    cells[focused] ?: cells[restored] ?: first
