package org.videolan.television.ui.nativeview

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NativeApi22Test {
    private val project = generateSequence(File(".").canonicalFile) { it.parentFile }
        .first { it.resolve("application/television/src/main").isDirectory }
    private val ui = project.resolve("application/television/src/main/java/org/videolan/television/ui")

    @Test
    fun nativeActivitiesAndViewsAvoidNewerUnguardedApis() {
        val sources = ui.resolve("nativeview").listFiles().orEmpty().filter { it.extension == "kt" } +
            listOf(ui.resolve("BrowserActivity.kt"), ui.resolve("StreamActivity.kt"))
        sources.forEach { file ->
            val code = file.readText()
            assertFalse(file.name, Regex("\\b(?:context|activity)\\.getColor\\s*\\(").containsMatchIn(code))
            assertFalse(file.name, listOf("setLayerInsetStart", "setLayerInsetEnd", "outlineSpotShadowColor", "outlineAmbientShadowColor")
                .any(code::contains))
            code.lineSequence().filter { "isAccessibilityHeading =" in it }.forEach {
                assertTrue(file.name, "SDK_INT >= 28" in it)
            }
            val api26 = code.lineSequence().filter { "defaultFocusHighlightEnabled" in it || "tooltipText =" in it }
            api26.forEach { assertTrue(file.name, "SDK_INT >=" in it && ("26" in it || "VERSION_CODES.O" in it)) }
            if ("actionButton" in code) assertTrue(file.name,
                Regex("SDK_INT >= 23[^\\n]*\\n\\s*actionButton").containsMatchIn(code))
        }
        val card = ui.resolve("nativeview/CinemaShelfCardView.kt").readText()
        assertTrue("background = rim.outlineOnly" in card)
        val foreground = Regex("\\bforeground\\s*=|setForeground\\s*\\(")
        card.lineSequence().filter(foreground::containsMatchIn).forEach {
            assertTrue(it, "SDK_INT >= 23" in it)
        }
        val cover = card.substringAfter("internal class CinemaCoverView").substringBefore("internal class InfuseFavoriteTileView")
        assertTrue("cardFocusOutline(14f, 1.75f)" in cover)
        val favorites = card.substringAfter("internal class InfuseFavoriteTileView").substringBefore("internal class CinemaDeviceView")
        assertTrue("cardFocusOutline(16f, 1.75f)" in favorites)
        assertFalse("Drawable.getLayoutDirection starts at API 23",
            "layoutDirection" in card.substringAfter("class CardFilm(").substringBefore("class CardProgress"))
        assertFalse(card.contains("saveLayer"))
    }

    @Test
    fun storageRootProbesRunInsideTheIoBlockAndPublishAfterwards() {
        val storage = project.resolve("application/vlc-android/src/org/videolan/vlc/providers/StorageProvider.kt").readText()
        val io = storage.indexOf("withContext(Dispatchers.IO)")
        val publish = storage.indexOf("dataset.value = storagesList")
        assertTrue(io >= 0 && publish > io)
        listOf("getMediaDirectories()", "getCustomDirectories()", "file.exists()", "file.canRead()").forEach {
            assertTrue(it, storage.indexOf(it) in (io + 1) until publish)
        }
    }
}
