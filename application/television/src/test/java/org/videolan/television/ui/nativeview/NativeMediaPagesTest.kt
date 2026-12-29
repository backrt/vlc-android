package org.videolan.television.ui.nativeview

import java.io.File
import java.util.Locale
import org.videolan.libvlc.interfaces.IMedia
import org.videolan.television.viewmodel.TrackData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

internal fun mediaPageSource(path: String): String = generateSequence(File(".").canonicalFile) { it.parentFile }
    .flatMap { sequenceOf(it, it.resolve("application/television")) }
    .map { it.resolve("src/main/java/org/videolan/television/ui/$path") }
    .first(File::isFile).readText()

class NativeMediaPagesTest {
    @Test
    fun fourActivityEntryPointsMountNativeViews() {
        val activities = listOf("MediaInfoActivity", "VideoGroupFolderActivity", "AudioCategoryActivity", "AudioPlayerActivity")
        for (name in activities) {
            val source = mediaPageSource("$name.kt")
            assertTrue(name, "setContentView(" in source)
        }
    }

    @Test
    fun detailSeparatesThePlainFactsFromTheTrackBadgesAndSummaries() {
        val specs = mediaDetailSpecs(listOf(
            TrackData(IMedia.Track.Type.Video, "avc1", 0, null, null, width = 1920, height = 1080,
                frameRateNum = 24000, frameRateDen = 1001),
            TrackData(IMedia.Track.Type.Audio, "mp4a", 0, null, null, channels = 2, rate = 48000),
        ), subtitleLabel = "中文", locale = Locale.US)
        assertEquals(listOf("1080P", "H.264", "AAC 2.0", "中文"), specs.badges)
        assertEquals("1920×1080  ·  H.264  ·  23.98 fps", specs.videoSummary)
        assertEquals("AAC  ·  2.0  ·  48 kHz", specs.audioSummary)
        assertEquals("2025  ·  0:30  ·  4 MB",
            MediaDetailContent("Film", 2025, duration = "0:30", fileSize = "4 MB", specs = specs).facts)
        assertEquals(listOf("4K"), mediaDetailSpecs(emptyList(), 3840, 1600).badges)
        assertEquals(emptyList<String>(), mediaDetailSpecs(emptyList()).badges)
        assertEquals("HEVC", videoCodecBadge(" hvc1 "))
    }

    @Test
    fun labelsNormalizeVlcDescriptionsAndFourCcAliases() {
        val cases = mapOf(
            "H264 - MPEG-4 AVC (PART 10)" to "H.264", "avc1" to "H.264",
            "HEVC" to "HEVC", "H265" to "HEVC", "hvc1" to "HEVC",
            "MPEG AAC Audio" to "AAC", "mp4a" to "AAC",
            "A52" to "AC3", "E-AC-3" to "EAC3", "DTS" to "DTS",
            "VP9" to "VP9", "AV1" to "AV1", "OPUS" to "OPUS", "FLAC" to "FLAC",
        )
        cases.forEach { (input, expected) -> assertEquals(input, expected, videoCodecBadge(" $input ")) }
        assertEquals("4K HDR", normalizeCodecLabel("4K HDR"))
    }

    @Test
    fun descriptionOnlyAppearsWhenItAddsInformation() {
        assertEquals(null, visibleDetailSynopsis(null, "2:15"))
        assertEquals(null, visibleDetailSynopsis("  ", "2:15"))
        assertEquals(null, visibleDetailSynopsis(" 2:15 ", "2:15"))
        assertEquals("A short film", visibleDetailSynopsis(" A short film ", "2:15"))
    }

    @Test
    fun detailShowsAtMostFiveActionsAndOnlyOffersRestartWhenResuming() {
        assertEquals(MediaDetailAction.entries, mediaDetailActions(8000, hasTracks = true, favorite = false))
        assertEquals(listOf(MediaDetailAction.Play, MediaDetailAction.Tracks, MediaDetailAction.Favorite, MediaDetailAction.More),
            mediaDetailActions(0, hasTracks = true, favorite = true))
        assertEquals(listOf(MediaDetailAction.Play, MediaDetailAction.More),
            mediaDetailActions(null, hasTracks = false, favorite = null))
    }

    @Test
    fun detailFocusLinksThePrimaryActionWithTheShelvesAndFullScreenArtwork() {
        val page = mediaPageSource("nativeview/MediaDetailPage.kt")
        assertTrue(page.contains("view.addView(backdrop, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))"))
        assertTrue(page.contains("play.doOnLayout { play.requestFocus() }"))
        assertTrue(page.contains("related.enter() || chapters.enter()"))
        assertTrue(page.contains("related.grid.moveUp = ::focusPlay"))
        assertTrue(page.contains("origin::requestCinemaNativeFocus"))
    }

    @Test
    fun groupFocusRestoresTheSameItemAfterReorderOrTheNearestRemainingPosition() {
        val focus = CinemaGridMemory("kept", 2)
        val sorted = listOf("kept", "another", "last")
        assertEquals(0, focus.resolve(sorted.size, sorted::get))
        val remaining = listOf("another", "last")
        assertEquals(1, focus.resolve(remaining.size, remaining::get))
    }

    @Test
    fun groupPageUsesNativePagingSortingAndFocusRestoration() {
        val group = mediaPageSource("nativeview/VideoGroupPage.kt")
        for (entry in listOf("CinemaToolPage(", "CinemaCatalogGridView(", "grid.collectPaging(", "DisplaySettings.show(",
            "showCinemaItemOptions(", "selection::enter", "group_item", "forceAll = true")) {
            assertTrue(entry, group.contains(entry))
        }
    }
}
