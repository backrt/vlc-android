package org.videolan.vlc.remoteaccessserver

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class TvRemoteAccessShareTest {
    private val main = generateSequence(File(".").canonicalFile) { it.parentFile }
        .map { it.resolve("application/remote-access-server/src/main") }
        .first(File::isDirectory)

    @Test
    fun tvScreenKeepsTheSafeAreaAndUsesSharedFrostedGlass() {
        val page = parseLayout("tv_remote_access_share")
        assertEquals("48dp", page.getAttribute("android:paddingHorizontal"))
        assertEquals("48dp", page.getAttribute("android:paddingTop"))
        assertEquals("@color/tv_player_onyx", page.getAttribute("android:background"))
        val styles = main.resolve("res/values/tv_remote_access_styles.xml").readText()
        val view = source("TvRemoteAccessShareView")
        assertTrue("@drawable/tv_drawer_surface" in styles)
        assertTrue("TvAmbientBackdropView.install(activity)" in view)
        assertTrue("TvGlassLevel.BUTTON" in view && "radiusDp = 18f" in view)
        assertFalse(Regex("orange[0-9]+|#(?:df7c60|090709|181214)", RegexOption.IGNORE_CASE)
            .containsMatchIn(styles + view + source("TvRemoteAccessQrDialog")))
    }

    @Test
    fun qrDialogUsesAnActivityWindowAndAnOpaqueWhiteQuietZone() {
        val qr = parseLayout("tv_remote_access_qr")
        val image = qr.getElementsByTagName("ImageView").item(0) as Element
        assertEquals("@android:color/white", image.getAttribute("android:background"))
        assertEquals("12dp", image.getAttribute("android:padding"))
        val dialog = source("TvRemoteAccessQrDialog")
        assertTrue("val activity = requireActivity()" in dialog)
        assertTrue("TvModalDialog(activity, 460)" in dialog && "useFrostedGlass()" in dialog)
        assertTrue("UrlUtils.generateQRCode(address)" in dialog)
        assertTrue("tv_remote_access_qr_close).requestFocus()" in dialog)
    }

    private fun parseLayout(name: String): Element = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        .parse(main.resolve("res/layout/$name.xml")).documentElement

    private fun source(name: String) = main.resolve(
        "java/org/videolan/vlc/remoteaccessserver/gui/remoteaccess/$name.kt",
    ).readText()
}
