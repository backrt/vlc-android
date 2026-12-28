package org.videolan.television.metadata

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.videolan.libvlc.interfaces.IMedia
import org.videolan.vlc.PlaybackService
import org.videolan.vlc.getAllTracks
import java.io.DataInputStream
import java.io.File
import java.io.InputStream
import java.util.Locale

internal data class AudioTrackDetails(val format: String? = null, val lyrics: List<String> = emptyList())

internal suspend fun inspectAudioTrack(
    context: Context,
    service: PlaybackService?,
    uri: Uri,
    selectedId: String?,
): AudioTrackDetails = withContext(Dispatchers.IO) {
    val tracks = runCatching {
        service?.playlistManager?.player?.getMedia()?.let { media ->
            try {
                if (media.uri == uri) media.getAllTracks().filterIsInstance<IMedia.AudioTrack>() else emptyList()
            } finally {
                media.release()
            }
        }.orEmpty()
    }.getOrDefault(emptyList())
    val selected = selectedId?.toIntOrNull()?.let { id -> tracks.firstOrNull { it.id == id } }
        ?: tracks.singleOrNull()
    val flac = runCatching { readFlacStreamInfo(context, uri) }.getOrNull()
    val codec = selected?.codec?.trim()?.lowercase(Locale.ROOT)
    val label = when (codec) {
        "flac" -> "FLAC"
        "mpga", "mp3" -> "MP3"
        "mp4a", "aac" -> "AAC"
        "alac" -> "ALAC"
        "opus" -> "Opus"
        "vorb" -> "Vorbis"
        "a52", "ac3" -> "AC-3"
        "eac3" -> "E-AC-3"
        "s16l", "s16b", "s24l", "s24b", "s32l", "s32b" -> "PCM"
        null -> if (flac != null) "FLAC" else null
        else -> codec.uppercase(Locale.ROOT).takeIf { codec.length in 2..8 && codec.all(Char::isLetterOrDigit) }
    }
    val depth = when {
        label == "FLAC" -> flac?.second
        label == "PCM" -> codec?.substring(1, 3)?.toIntOrNull()
        else -> null
    }
    val rate = selected?.rate?.takeIf { it > 0 } ?: flac?.first
    val rateLabel = rate?.let { if (it % 1000 == 0) "${it / 1000}kHz" else "${it / 1000.0}kHz" }
    val spec = listOfNotNull(depth?.let { "$it-bit" }, rateLabel).joinToString(" / ").takeIf(String::isNotEmpty)
    AudioTrackDetails(
        listOfNotNull(label, spec).joinToString(" · ").takeIf(String::isNotEmpty),
        runCatching { readLrc(uri) }.getOrDefault(emptyList()),
    )
}

private fun readFlacStreamInfo(context: Context, uri: Uri): Pair<Int, Int>? {
    val source = when (uri.scheme) {
        "file" -> uri.path?.let { File(it).inputStream() }
        "content" -> context.contentResolver.openInputStream(uri)
        else -> null
    } ?: return null
    return source.use(::parseFlacStreamInfo)
}

internal fun parseFlacStreamInfo(source: InputStream): Pair<Int, Int>? {
    val input = DataInputStream(source)
    return try {
        if (input.readInt() != 0x664C6143 || (input.readInt() and Int.MAX_VALUE) != 34) return null
        // STREAMINFO starts with ten bytes of block/frame lengths before sample rate and bit depth.
        if (input.skipBytes(10) != 10) return null
        val packed = input.readInt()
        val rate = packed ushr 12
        val depth = ((packed ushr 4) and 31) + 1
        if (rate > 0 && depth in 4..32) rate to depth else null
    } catch (_: java.io.EOFException) {
        null
    }
}

private val lyricStamp = Regex("^\\[(?:\\d+:\\d+(?:[.:]\\d+)?)\\]")
private val lyricTag = Regex("^\\[[A-Za-z]+:.*\\]$")

private fun readLrc(uri: Uri): List<String> {
    if (uri.scheme != "file") return emptyList()
    val path = uri.path ?: return emptyList()
    val file = File(path.substringBeforeLast('.') + ".lrc")
    if (!file.isFile || file.length() !in 1L..131_072L) return emptyList()
    return file.useLines { lines ->
        lines.map { raw ->
            var line = raw.trim().trimStart('\uFEFF')
            while (lyricStamp.containsMatchIn(line)) line = line.replaceFirst(lyricStamp, "").trim()
            line.takeUnless { it.isBlank() || lyricTag.matches(it) }
        }.filterNotNull().take(256).toList()
    }
}
