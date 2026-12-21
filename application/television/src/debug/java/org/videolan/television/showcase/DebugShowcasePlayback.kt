package org.videolan.television.showcase

import android.content.Context
import android.net.Uri
import android.os.Environment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.videolan.medialibrary.MLServiceLocator
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.vlc.media.MediaUtils
import java.io.File

internal object DebugShowcasePlayback {
    private const val DEMO_FILE = "vlc_showcase_demo.mp4"

    suspend fun play(context: Context, fromStart: Boolean): Boolean {
        val file = withContext(Dispatchers.IO) {
            findDemo(context, Environment.DIRECTORY_MOVIES, DEMO_FILE)
        } ?: return false
        return withContext(Dispatchers.Main.immediate) {
            val media = MLServiceLocator.getAbstractMediaWrapper(Uri.fromFile(file)).apply {
                type = MediaWrapper.TYPE_VIDEO
                if (fromStart) addFlags(MediaWrapper.MEDIA_FROM_START)
            }
            MediaUtils.openMedia(context, media)
            true
        }
    }

    suspend fun audioUri(context: Context): Uri? = withContext(Dispatchers.IO) {
        findDemo(context, Environment.DIRECTORY_MUSIC, "vlc_showcase_audio.flac")?.let(Uri::fromFile)
    }

    @Suppress("DEPRECATION")
    private fun findDemo(context: Context, directory: String, fileName: String): File? =
        readableDemo(Environment.getExternalStoragePublicDirectory(directory), fileName)
            ?: readableDemo(context.getExternalFilesDir(directory), fileName)

    private fun readableDemo(directory: File?, fileName: String): File? = directory?.let {
        try {
            File(it, fileName).takeIf { file -> file.isFile && file.length() > 0 && file.canRead() }
        } catch (_: SecurityException) {
            null
        }
    }
}
