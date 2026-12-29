package org.videolan.vlc.gui.dialogs

import android.app.Activity
import android.app.Application
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.videolan.vlc.gui.tv.infuse.InfuseRowAppearance
import org.videolan.vlc.gui.tvModalActions
import org.videolan.vlc.gui.view.drawerPx
import org.videolan.vlc.gui.view.tvPlayerDrawerList
import org.w3c.dom.Element

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE, application = Application::class)
class TvModalClippingTest {
    @Test
    @Config(qualifiers = "w960dp-h540dp-xhdpi")
    fun actionsAndLongPlaylistNameAt960Dp() = assertModalGeometry(540)

    @Test
    @Config(qualifiers = "w1280dp-h720dp-hdpi")
    fun actionsAndLongPlaylistNameAt1280Dp() = assertModalGeometry(720)

    private fun assertModalGeometry(screenHeight: Int) {
        val context = Robolectric.buildActivity(Activity::class.java).setup().get()
        fun button(label: String) = Button(context).apply { text = label }

        val actions = context.tvModalActions(button("Cancel"), button("Confirm"))
        actions.measureAndLayout(context.drawerPx(680))
        for (index in 0 until actions.childCount) {
            val button = actions.getChildAt(index)
            assertTrue(button.width * .02f < minOf(button.left, actions.width - button.right))
            assertTrue(button.height * .02f < minOf(button.top, actions.height - button.bottom))
        }
        assertFalse(actions.clipChildren)
        assertFalse(actions.clipToPadding)

        val layout = generateSequence(File(".").canonicalFile) { it.parentFile }
            .map { it.resolve("application/vlc-android/res/layout/dialog_playlist.xml") }
            .first(File::isFile)
        val xml = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(layout)
        val messages = xml.getElementsByTagName("TextView")
        val messageSpec = (0 until messages.length).map { messages.item(it) as Element }
            .first { it.getAttribute("android:id") == "@+id/replace_playlist_text" }
        val formSpec = xml.getElementsByTagName("androidx.core.widget.NestedScrollView").item(0) as Element
        assertEquals("0dp", formSpec.getAttribute("android:layout_height"))
        assertEquals("1", formSpec.getAttribute("android:layout_weight"))
        assertEquals("end", messageSpec.getAttribute("android:ellipsize"))
        val message = TextView(context).apply {
            maxLines = messageSpec.getAttribute("android:maxLines").toInt()
            ellipsize = android.text.TextUtils.TruncateAt.END
            text = "Replace playlist ${"A very long playlist name\n".repeat(30)}?"
        }
        val cancel = button("Cancel")
        val confirm = button("Confirm")
        val form = View(context).apply { minimumHeight = context.drawerPx(600) }
        val footer = LinearLayout(context).apply { styleTvPlaylistReplacement(message, cancel, confirm) }
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(form, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(footer, LinearLayout.LayoutParams(-1, -2))
        }
        root.measureAndLayout(context.drawerPx(580), context.drawerPx(screenHeight - 104))
        val footerActions = footer.getChildAt(1) as LinearLayout
        assertEquals(3, message.maxLines)
        assertTrue(message.lineCount in 1..3)
        assertTrue(message.bottom <= footerActions.top)
        assertEquals(form.bottom, footer.top)
        assertEquals(root.height, footer.bottom)
        for (button in listOf(cancel, confirm)) {
            assertTrue(button.height >= context.drawerPx(50))
            assertTrue(footer.top + footerActions.top + button.bottom <= root.height)
        }

        val list = context.tvPlayerDrawerList()
        assertFalse(list.clipChildren)
        assertFalse(list.clipToPadding)
        val scale = InfuseRowAppearance.scale(true)
        for (width in listOf(352, 328)) {
            assertTrue((context.drawerPx(width) - list.paddingLeft - list.paddingRight) * (scale - 1f) / 2f < list.paddingLeft)
            assertTrue(context.drawerPx(80) * (scale - 1f) / 2f + context.drawerPx(6) < list.paddingTop)
        }
    }

    private fun View.measureAndLayout(width: Int, height: Int? = null) {
        measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height ?: 0, if (height == null) View.MeasureSpec.UNSPECIFIED else View.MeasureSpec.EXACTLY))
        layout(0, 0, measuredWidth, measuredHeight)
    }
}
