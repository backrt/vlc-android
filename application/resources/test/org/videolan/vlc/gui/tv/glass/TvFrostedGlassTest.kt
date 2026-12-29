package org.videolan.vlc.gui.tv.glass

import java.io.File
import javax.imageio.ImageIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TvFrostedGlassTest {
    @Test
    fun idleGlassUsesFlatFillsAndUniformHairlineRims() {
        val expected = mapOf(
            TvGlassLevel.TROUGH to TvGlassSpec(0xBD0F141E.toInt(), 0x1AFFFFFF),
            TvGlassLevel.CARD to TvGlassSpec(0xC7131823.toInt(), 0x11FFFFFF),
            TvGlassLevel.BUTTON to TvGlassSpec(0xC2151B28.toInt(), 0x1CFFFFFF),
            TvGlassLevel.MODAL to TvGlassSpec(0xE0121722.toInt(), 0x21FFFFFF, 1f),
        )
        for ((level, spec) in expected) {
            assertEquals(spec, TvGlassPalette.spec(level, TvGlassTone.NEUTRAL, false))
        }
        assertEquals(expected[TvGlassLevel.BUTTON], TvGlassPalette.chipSpec(TvGlassTone.NEUTRAL, false))
        assertEquals(TvGlassSpec(0xD1131823.toInt(), 0x11FFFFFF),
            TvGlassPalette.spec(TvGlassLevel.CARD, TvGlassTone.ACCENT, false))
        assertEquals(0xFF080A0F.toInt(), TvGlassPalette.CANVAS)
    }

    @Test
    fun focusUsesPearlButtonsAndWhiteRingOnTranslucentCards() {
        val card = TvGlassPalette.spec(TvGlassLevel.CARD, TvGlassTone.NEUTRAL, true)
        assertEquals(TvGlassSpec(0xE01E283B.toInt(), -1, 2.5f), card)
        val button = TvGlassPalette.spec(TvGlassLevel.BUTTON, TvGlassTone.NEUTRAL, true)
        assertEquals(-1, button.fill)
        assertEquals(0xFFF5F7FA.toInt(), button.bottom)
        assertEquals(button, TvGlassPalette.chipSpec(TvGlassTone.NEUTRAL, true))
        assertEquals(TvGlassSpec(0xBD0F141E.toInt(), 0x24FFFFFF),
            TvGlassPalette.spec(TvGlassLevel.TROUGH, TvGlassTone.NEUTRAL, true))
        assertEquals(0xFF080A0F.toInt(), TvGlassPalette.INK)
    }

    @Test
    fun accentAndDangerStayTranslucentWithTheirOwnTintedRims() {
        val accent = TvGlassPalette.spec(TvGlassLevel.BUTTON, TvGlassTone.ACCENT, false)
        val danger = TvGlassPalette.spec(TvGlassLevel.BUTTON, TvGlassTone.DANGER, false)
        assertEquals(TvGlassSpec(0xCD2D3E58.toInt(), 0x577EB6FF), accent)
        assertEquals(accent, TvGlassPalette.chipSpec(TvGlassTone.ACCENT, false))
        assertEquals(TvGlassSpec(0xC9341B24.toInt(), 0x4DF26D7D), danger)
    }

    @Test
    fun bakedPatchesRetainZeroPaddingAndKeepTheirCornersOutsideTheStretchArea() {
        val res = generateSequence(File(".").canonicalFile) { it.parentFile }
            .map { it.resolve("application/resources/src/main/res") }
            .first(File::isDirectory)
        val sizes = mapOf(
            102 to listOf("trough", "trough_focused"),
            22 to listOf("trough_compact"),
            74 to listOf("card_normal", "card_focused", "card_selected"),
            78 to listOf("pill_normal", "pill_accent", "pill_focused", "pill_destructive"),
            42 to listOf("chip_normal", "chip_focused", "chip_accent"),
            90 to listOf("modal"),
        )
        for ((size, names) in sizes) for (name in names) {
            val image = ImageIO.read(res.resolve("drawable-xhdpi/tv_glass_$name.9.png"))
            val edge = size - 1
            val black = 0xFF000000.toInt()
            assertEquals(name, size, image.width)
            assertEquals(name, size, image.height)
            for (i in 0..edge) {
                val stretch = if (i in size / 2 - 4 until size / 2 + 4) black else 0
                val content = if (i in 1 until edge) black else 0
                assertEquals("$name top at $i", stretch, image.getRGB(i, 0))
                assertEquals("$name left at $i", stretch, image.getRGB(0, i))
                assertEquals("$name bottom at $i", content, image.getRGB(i, edge))
                assertEquals("$name right at $i", content, image.getRGB(edge, i))
            }
            val middle = size / 2
            when (name) {
                "card_focused" -> {
                    for (inset in 1..5) assertEquals(-1, image.getRGB(middle, inset))
                    assertTrue(image.getRGB(middle, 6) ushr 24 < 255)
                }
                "pill_focused", "chip_focused" -> {
                    val fill = image.getRGB(middle, middle)
                    assertTrue(fill in 0xFFF5F7FA.toInt()..-1)
                }
                else -> {
                    val rim = image.getRGB(middle, 1)
                    assertEquals("$name matches top and bottom rims", rim, image.getRGB(middle, edge - 1))
                    assertEquals("$name matches top and side rims", rim, image.getRGB(1, middle))
                }
            }
        }
        val ambient = ImageIO.read(res.resolve("drawable-nodpi/tv_ambient_frosted_base.png"))
        assertEquals(640, ambient.width)
        assertEquals(360, ambient.height)
        assertFalse(ambient.colorModel.hasAlpha())
        assertEquals(TvGlassPalette.CANVAS, ambient.getRGB(639, 359))
        var withinRange = 0
        for (y in 0 until ambient.height) for (x in 0 until ambient.width) {
            val pixel = ambient.getRGB(x, y)
            val red = pixel ushr 16 and 255
            val green = pixel ushr 8 and 255
            val blue = pixel and 255
            assertTrue(red <= 0x12 && green <= 0x1B && blue <= 0x2D)
            if (red in 0x07..0x0B && green in 0x09..0x0F && blue in 0x0E..0x18) withinRange++
        }
        assertTrue(withinRange >= .8 * ambient.width * ambient.height)
    }

    @Test
    fun capsTexturesAndKeepsThinRimsInsideBounds() {
        assertEquals(128 to 72, TvGlassPalette.scaledSize(1920, 1080, divisor = 8))
        assertEquals(80 to 45, TvGlassPalette.scaledSize(640, 360, divisor = 8))
        assertEquals(72 to 128, TvGlassPalette.scaledSize(1080, 1920))
        assertEquals(1 to 128, TvGlassPalette.scaledSize(1, 1920))
        assertNull(TvGlassPalette.scaledSize(0, 1920))
        assertEquals(2.5f, TvGlassPalette.rimInset(5f, 64f, 36f))
        assertEquals(.5f, TvGlassPalette.rimInset(5f, 64f, 1f))
    }

    @Test
    fun secureSurfacesAndUnavailableGeometryUseTheVeil() {
        assertTrue(TvGlassPalette.dialogCaptureAllowed(false, false, 1920, 1080))
        assertFalse(TvGlassPalette.dialogCaptureAllowed(true, false, 1920, 1080))
        assertFalse(TvGlassPalette.dialogCaptureAllowed(false, true, 1920, 1080))
        assertFalse(TvGlassPalette.dialogCaptureAllowed(false, false, 0, 1080))
        assertEquals(220, TvGlassPalette.dialogVeilColor(hasCapture = false) ushr 24)
        assertEquals(171, TvGlassPalette.dialogVeilColor(hasCapture = true) ushr 24)
    }
}
