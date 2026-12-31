package org.videolan.vlc.gui.video

import android.net.Uri
import java.util.Locale
import org.videolan.resources.AppContextProvider
import org.videolan.tools.displayLocation

internal class TvPlaybackDetails(
    val title: String = "",
    location: Uri? = null,
    val width: Int = 0,
    val height: Int = 0,
    val videoCodec: String? = null,
    val frameRate: Double? = null,
    val bitrate: Int = 0,
    val audioCodec: String? = null,
    val audioChannels: Int = 0,
    val audioSampleRate: Int = 0,
    val audioName: String? = null,
    val subtitleName: String? = null,
    val embeddedSubtitles: Set<String> = emptySet(),
    val externalSubtitles: Set<String> = emptySet(),
    val trackDetails: List<String> = emptyList(),
) {
    val path: String = location?.displayLocation().orEmpty()

    val audioFormat: String?
        get() {
            val layout = when (audioChannels) {
                1 -> "1.0"
                2 -> "2.0"
                6 -> "5.1"
                8 -> "7.1"
                else -> null
            }
            return listOfNotNull(audioCodec, layout).joinToString(" ").ifEmpty { audioName }
        }
}

internal fun tvResolutionBadge(width: Int, height: Int): String? = when {
    width <= 0 || height <= 0 -> null
    width >= 7680 || height >= 4320 -> "8K"
    width >= 3840 || height >= 2160 -> "4K"
    width >= 2560 || height >= 1440 -> "1440P"
    width >= 1920 || height >= 1080 -> "1080P"
    width >= 1280 || height >= 720 -> "720P"
    height >= 576 -> "576P"
    height >= 480 -> "480P"
    else -> "${height}P"
}

private val compactCodecId = Regex("[A-Z0-9][A-Z0-9.+-]{0,9}")
private val profiledCodecs = setOf("AVC1", "AVC3", "HEV1", "HVC1", "AV01", "VP09", "MP4A")

internal fun tvCodecBadge(codec: String?): String? {
    val label = codec?.trim()?.uppercase(Locale.ROOT)?.takeIf(String::isNotEmpty) ?: return null
    val description = label.substringBefore(" - ").substringBefore(" (")
    val fourCc = description.substringBefore('.')
    val id = if (fourCc in profiledCodecs) fourCc else description
    return when (id) {
        "AVC", "AVC1", "AVC3", "H264", "H.264", "X264", "MPEG-4 AVC" -> "H.264"
        "HEV1", "HVC1", "HEVC", "H265", "H.265", "X265" -> "HEVC"
        "AV01", "AV1" -> "AV1"
        "VP08", "VP8" -> "VP8"
        "VP09", "VP9" -> "VP9"
        "MP4V", "MPEG4" -> "MPEG-4"
        "MPG2", "MP2V", "MPEG2" -> "MPEG-2"
        "MP4A", "AAC", "AAC LC", "HE-AAC" -> "AAC"
        "AC-3", "AC3", "A52", "DOLBY DIGITAL" -> "AC-3"
        "E-AC-3", "EC-3", "EAC3", "DOLBY DIGITAL PLUS" -> "E-AC-3"
        "MLP", "TRHD", "TRUEHD", "DOLBY TRUEHD" -> "TrueHD"
        "DTS", "DCA" -> "DTS"
        "MPGA", "MP3" -> "MP3"
        "VORB", "VORBIS" -> "Vorbis"
        else -> id.takeIf(compactCodecId::matches)
    }
}

internal fun tvRateLabel(rate: Float): String =
    String.format(AppContextProvider.effectiveLocale, if (rate * 10f % 1f < .001f) "%.1f×" else "%.2f×", rate)
