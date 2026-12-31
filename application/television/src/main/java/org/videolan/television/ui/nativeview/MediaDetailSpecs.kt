package org.videolan.television.ui.nativeview

import java.text.NumberFormat
import java.util.Locale
import org.videolan.libvlc.interfaces.IMedia
import org.videolan.resources.AppContextProvider
import org.videolan.television.viewmodel.TrackData

internal enum class MediaDetailAction { Play, Restart, Tracks, Favorite, More }

internal fun mediaDetailActions(resumeMs: Long?, hasTracks: Boolean, favorite: Boolean?) = buildList {
    add(MediaDetailAction.Play)
    if (resumeMs != null && resumeMs > 0) add(MediaDetailAction.Restart)
    if (hasTracks) add(MediaDetailAction.Tracks)
    if (favorite != null) add(MediaDetailAction.Favorite)
    add(MediaDetailAction.More)
}

internal data class MediaDetailSpecs(
    val badges: List<String>,
    val videoSummary: String?,
    val audioSummary: String?,
)

internal fun videoResolutionBadge(width: Int, height: Int): String? {
    if (width <= 0 || height <= 0) return null
    val longEdge = maxOf(width, height)
    val shortEdge = minOf(width, height)
    return when {
        longEdge >= 7680 || shortEdge >= 4320 -> "8K"
        longEdge >= 3840 || shortEdge >= 2160 -> "4K"
        longEdge >= 2560 || shortEdge >= 1440 -> "1440P"
        longEdge >= 1920 || shortEdge >= 1080 -> "1080P"
        longEdge >= 1280 || shortEdge >= 720 -> "720P"
        else -> "${shortEdge}P"
    }
}

private fun canonicalCodec(codec: String): String? = when (codec.trim().lowercase(Locale.ROOT)) {
    "h264", "h.264", "avc", "avc1", "h264 - mpeg-4 avc (part 10)" -> "H.264"
    "hevc", "h265", "h.265", "hvc1", "hev1", "mpeg-h part2/hevc (h.265)" -> "HEVC"
    "av1", "av01" -> "AV1"
    "vp9", "vp09" -> "VP9"
    "vp8", "vp08" -> "VP8"
    "mpgv", "mp2v", "mpeg2" -> "MPEG-2"
    "mp4v", "mpeg4" -> "MPEG-4"
    "vc-1", "vc1", "wvc1" -> "VC-1"
    "aac", "mp4a", "mpeg aac audio" -> "AAC"
    "truehd", "mlpa" -> "TrueHD"
    "a52", "ac-3", "ac3", "a52 audio (aka ac3)" -> "AC3"
    "ec-3", "e-ac-3", "e-ac3", "eac3" -> "EAC3"
    "dts", "dtsc", "dtsh", "dtsl" -> "DTS"
    "mpga", "mp3" -> "MP3"
    "opus", "opus audio" -> "OPUS"
    "flac", "flac audio" -> "FLAC"
    else -> null
}

internal fun normalizeCodecLabel(codec: String): String = canonicalCodec(codec) ?: codec.trim()

internal fun videoCodecBadge(codec: String): String? =
    canonicalCodec(codec) ?: codec.trim().uppercase(Locale.ROOT).takeIf(String::isNotBlank)

internal fun visibleDetailSynopsis(synopsis: String?, duration: String?): String? =
    synopsis?.trim()?.takeIf { it.isNotEmpty() && it != duration?.trim() }

internal fun mediaDetailSpecs(
    tracks: List<TrackData>,
    width: Int = 0,
    height: Int = 0,
    subtitleLabel: String? = null,
    locale: Locale = AppContextProvider.effectiveLocale,
): MediaDetailSpecs {
    val video = tracks.firstOrNull { it.type == IMedia.Track.Type.Video && it.width > 0 && it.height > 0 }
        ?: tracks.firstOrNull { it.type == IMedia.Track.Type.Video }
    val audio = tracks.firstOrNull { it.type == IMedia.Track.Type.Audio }
    val videoWidth = video?.width?.takeIf { it > 0 } ?: width
    val videoHeight = video?.height?.takeIf { it > 0 } ?: height
    val resolution = videoResolutionBadge(videoWidth, videoHeight)
    val videoCodec = video?.codec?.let(::videoCodecBadge)
    val audioCodec = audio?.codec?.let(::videoCodecBadge)
    val audioChannels = when (val channels = audio?.channels ?: 0) {
        0 -> null
        1 -> "1.0"
        2 -> "2.0"
        else -> "${channels}ch"
    }
    val number = NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 2 }
    return MediaDetailSpecs(
        badges = listOfNotNull(
            resolution, videoCodec, audioCodec?.let { listOfNotNull(it, audioChannels).joinToString(" ") },
            subtitleLabel?.takeIf(String::isNotBlank),
        ),
        videoSummary = detailSpecLine(
            if (resolution == null) null else "$videoWidth×$videoHeight",
            videoCodec,
            video?.takeIf { it.frameRateNum > 0 && it.frameRateDen > 0 }?.let {
                "${number.format(it.frameRateNum / it.frameRateDen.toDouble())} fps"
            },
        ),
        audioSummary = detailSpecLine(audioCodec, audioChannels, audio?.rate?.takeIf { it > 0 }?.let {
            "${number.format(it / 1000.0)} kHz"
        }),
    )
}

internal fun detailSpecLine(vararg bits: String?) =
    bits.filterNotNull().filter(String::isNotBlank).joinToString("  ·  ").takeIf(String::isNotEmpty)
