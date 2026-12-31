package org.videolan.vlc.remoteaccessserver

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.videolan.vlc.gui.tv.infuse.InfuseTokens
import org.w3c.dom.Element

class TvRemoteAccessShareTest {
    private val main = generateSequence(File(".").canonicalFile) { it.parentFile }
        .map { it.resolve("application/remote-access-server/src/main") }
        .first(File::isDirectory)

    @Test
    fun tvScreenKeepsTheSafeAreaAndUsesSharedInfuseSurfaces() {
        val page = parseLayout("tv_remote_access_share")
        assertEquals("48dp", page.getAttribute("android:paddingStart"))
        assertEquals("48dp", page.getAttribute("android:paddingEnd"))
        assertEquals("48dp", page.getAttribute("android:paddingTop"))
        assertEquals("@color/tv_player_onyx", page.getAttribute("android:background"))
        val styles = main.resolve("res/values/tv_remote_access_styles.xml").readText()
        val view = source("TvRemoteAccessShareView")
        assertTrue("@drawable/tv_drawer_surface" in styles)
        assertTrue("InfuseSurfaceDrawables(activity).canvas()" in view)
        assertTrue("InfuseGroupedSectionView(activity)" in view && "styleInfuseControl(" in view)
        assertFalse(Regex("orange[0-9]+|#(?:df7c60|090709|181214)", RegexOption.IGNORE_CASE)
            .containsMatchIn(styles + view + source("TvRemoteAccessQrDialog")))
    }

    @Test
    fun shareAndQrActionBarsReserveFocusSpaceOnAllSides() {
        for (name in listOf("tv_remote_access_share", "tv_remote_access_qr")) {
            val root = parseLayout(name)
            val actions = root.getElementsByTagName("LinearLayout").item(0) as Element
            for (group in listOf(root, actions)) {
                assertEquals(name, "false", group.getAttribute("android:clipChildren"))
                assertEquals(name, "false", group.getAttribute("android:clipToPadding"))
            }
            assertEquals(name, "8dp", actions.getAttribute("android:padding"))
        }
        val page = parseLayout("tv_remote_access_share")
        val scroll = page.getElementsByTagName("androidx.core.widget.NestedScrollView").item(0) as Element
        val column = scroll.getElementsByTagName("LinearLayout").item(0) as Element
        assertEquals("8dp", column.getAttribute("android:padding"))
        val connections = page.getElementsByTagName("androidx.recyclerview.widget.RecyclerView").item(0) as Element
        assertEquals("8dp", connections.getAttribute("android:padding"))
    }

    @Test
    fun qrDialogUsesAnActivityWindowAndAnOpaqueWhiteQuietZone() {
        val qr = parseLayout("tv_remote_access_qr")
        val image = qr.getElementsByTagName("ImageView").item(0) as Element
        assertEquals("@android:color/white", image.getAttribute("android:background"))
        assertEquals("12dp", image.getAttribute("android:padding"))
        val dialog = source("TvRemoteAccessQrDialog")
        assertTrue("val activity = requireActivity()" in dialog)
        assertTrue("TvModalDialog(activity, 460)" in dialog && "applyTvModalAction()" in dialog)
        assertTrue("UrlUtils.generateQRCode(address)" in dialog)
        assertTrue("tv_remote_access_qr_close).requestFocus()" in dialog)
    }

    @Test
    fun connectedDeviceTextSharesTheFocusedRowState() {
        val adapter = source("adapters/ConnnectionAdapter").substringAfter("if (tv) {").substringBefore("return ViewHolder")
        assertTrue("binding.root.styleInfuseControl(" in adapter)
        assertTrue("scale = InfuseTokens.WIDE_ROW_SCALE" in adapter)
        assertTrue("binding.connectionTitle.isDuplicateParentStateEnabled = true" in adapter)
        assertTrue("InfuseSurfaceDrawables.controlText(" in adapter)
    }

    @Test
    fun focusedAddressAndStatusFitBothTvWidths() {
        val styles = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(main.resolve("res/values/tv_remote_access_styles.xml"))
        val card = styles.getElementsByTagName("style").item(0) as Element
        val items = card.getElementsByTagName("item")
        val properties = (0 until items.length).map { items.item(it) as Element }
            .associate { it.getAttribute("name") to it.textContent }
        assertEquals("false", properties["android:clipToPadding"])
        assertEquals("false", properties["android:clipChildren"])
        val cardPadding = properties.getValue("android:padding").removeSuffix("dp").toInt()
        val labels = parseLayout("tv_remote_access_share").getElementsByTagName("TextView")
        val status = (0 until labels.length).map { labels.item(it) as Element }
            .first { it.getAttribute("android:id") == "@+id/tv_remote_access_toggle" }
        val statusWidth = status.getAttribute("android:maxWidth").removeSuffix("dp").toInt()
        val addr = source("TvRemoteAccessShareView").substringAfter("val qr = TextView").substringBefore("val share")
        assertTrue("scale = InfuseTokens.WIDE_ROW_SCALE" in addr)
        val addressScale = InfuseTokens.WIDE_ROW_SCALE
        val pillOverhang = (InfuseTokens.PILL_SCALE - 1f) / 2f
        val iconGap = Regex("""marginStart = px\((\d+)\)""")
            .find(source("TvRemoteAccessShareView").substringAfter("row.addView(action,"))!!.groupValues[1].toInt()
        val outerEdge = 4f // 2dp outset plus half the 4dp stroke
        for (screenWidth in listOf(960, 1280)) {
            val innerWidth = screenWidth - 2 * (48 + 8 + cardPadding + 8)
            val addressWidth = innerWidth - 2 * (44 + iconGap)
            assertTrue(addressWidth * (addressScale - 1f) / 2 + outerEdge + 44 * pillOverhang < iconGap)
            assertTrue(statusWidth * pillOverhang + outerEdge < cardPadding)
        }
    }

    @Test
    fun qrGenerationRunsOnTheWorkerAndChecksTheDialogBeforeDelivery() {
        val dialog = source("TvRemoteAccessQrDialog")
        assertTrue("withContext(Dispatchers.Default) { bitmap = UrlUtils.generateQRCode(address) }" in dialog)
        assertTrue("dialog === current && current.isShowing && image.isAttachedToWindow" in dialog)
        assertTrue("bitmap?.recycle()" in dialog.substringAfter("finally"))
        assertTrue("qrJob?.cancel()" in dialog.substringAfter("override fun onStop()"))
    }

    private fun parseLayout(name: String): Element = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        .parse(main.resolve("res/layout/$name.xml")).documentElement

    private fun source(name: String) = main.resolve(
        "java/org/videolan/vlc/remoteaccessserver/gui/remoteaccess/$name.kt",
    ).readText()
}
