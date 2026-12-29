package org.videolan.vlc.util

import android.app.Application
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.QRCodeWriter
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE, application = Application::class)
class UrlUtilsQrTest {
    @Test
    fun pixelBatchMatchesTheQrMatrixAndDecodesTheAddress() {
        val address = "https://192.168.1.10:8443/"
        val size = 512
        val bitmap = UrlUtils.generateQRCode(address)
        try {
            assertEquals(size, bitmap.width)
            assertEquals(size, bitmap.height)
            val pixels = IntArray(size * size)
            bitmap.getPixels(pixels, 0, size, 0, 0, size, size)
            val bits = QRCodeWriter().encode(address, BarcodeFormat.QR_CODE, size, size)
            val expected = IntArray(pixels.size) { i -> if (bits[i % size, i / size]) Color.BLACK else Color.WHITE }
            assertArrayEquals(expected, pixels)
            val image = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(size, size, pixels)))
            assertEquals(address, QRCodeReader().decode(image).text)
        } finally {
            bitmap.recycle()
        }
    }
}
