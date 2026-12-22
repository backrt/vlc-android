package org.videolan.television.update

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileNotFoundException

/** Exposes only atomically published artifacts through exact, temporary URI grants. */
class AppUpdateProvider : ContentProvider() {
    override fun onCreate() = true

    private fun requireApk(uri: Uri): File {
        val owner = checkNotNull(context)
        val parts = uri.pathSegments
        if (uri.scheme != "content" || uri.encodedAuthority != owner.packageName + ".updates" ||
            uri.encodedQuery != null || uri.encodedFragment != null || parts.size != 3 || parts[2] != UPDATE_APK_NAME ||
            uri.encodedPath != "/${parts.joinToString("/")}")
            throw SecurityException("Unknown update URI")
        val file = try {
            updateApk(owner, parts[0], parts[1])
        } catch (invalid: IllegalArgumentException) {
            throw SecurityException("Unknown update URI", invalid)
        }
        if (!file.isFile || file.canWrite()) throw FileNotFoundException("Verified APK unavailable")
        return file
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException("APK is read-only")
        return ParcelFileDescriptor.open(requireApk(uri), ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri): String {
        requireApk(uri)
        return APK_MIME
    }

    override fun query(
        uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?,
    ): Cursor {
        val file = requireApk(uri)
        val columns = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        return MatrixCursor(columns).apply {
            addRow(columns.map {
                when (it) {
                    OpenableColumns.DISPLAY_NAME -> UPDATE_APK_NAME
                    OpenableColumns.SIZE -> file.length()
                    else -> null
                }
            })
        }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri = throw SecurityException("APK is read-only")
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
        throw SecurityException("APK is read-only")
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int =
        throw SecurityException("APK is read-only")
}
