package org.videolan.vlc.gui.dialogs

import android.app.Activity
import android.app.AlertDialog
import android.app.Application
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.widget.NestedScrollView
import androidx.recyclerview.widget.RecyclerView
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.videolan.vlc.R
import org.videolan.vlc.databinding.DialogPermissionsBindingImpl
import org.videolan.vlc.gui.TvModalAction
import org.videolan.vlc.gui.TvModalDialog
import org.videolan.vlc.gui.applyTvDialogChrome
import org.videolan.vlc.gui.applyTvModalAction
import org.videolan.vlc.gui.applyTvModalGroup
import org.videolan.vlc.gui.applyTvModalInput
import org.videolan.vlc.gui.applyTvModalRow
import org.videolan.vlc.gui.showTvModalChoice
import org.videolan.vlc.gui.styleTvModalControls
import org.videolan.vlc.gui.tv.infuse.InfuseFocusAnimator
import org.videolan.vlc.gui.tv.infuse.InfuseRowAppearance
import org.videolan.vlc.gui.tv.infuse.InfuseTokens
import org.videolan.vlc.gui.tv.infuse.styleInfuseControl
import org.videolan.vlc.gui.tv.infuse.TvTheme
import org.videolan.vlc.gui.tv.infuse.TvThemeManager
import org.videolan.vlc.gui.tv.infuse.tvPalette
import org.videolan.vlc.gui.tvModalActions
import org.videolan.vlc.gui.tvModalScroll
import org.videolan.vlc.gui.view.drawerPx
import org.videolan.vlc.gui.view.tvPlayerDrawerList
import org.w3c.dom.Element

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE, application = Application::class)
class TvModalClippingTest {
    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun radioChoiceOpensOnTheSelectedRowWithoutScrollingTheHeading() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val origin = Button(activity)
        activity.setContentView(origin)
        var chosen = -1
        activity.showTvModalChoice("Options", List(76) { "Option $it" }, 71, origin) { chosen = it }
        val dialog = ShadowDialog.getLatestDialog()
        try {
            shadowOf(Looper.getMainLooper()).idle()
            val selected = dialog.currentFocus as RadioButton
            val group = selected.parent as LinearLayout
            val scroll = group.parent as NestedScrollView
            val heading = (scroll.parent as LinearLayout).getChildAt(0) as TextView
            assertViewport(scroll)
            assertEquals("Options", heading.text.toString())
            assertTrue(heading.isShown && heading.bottom <= scroll.top)
            assertTrue(selected.isChecked && scroll.scrollY > 0)
            assertTrue(group.top + selected.top - scroll.scrollY >= scroll.paddingTop)
            assertTrue(group.top + selected.bottom - scroll.scrollY <= scroll.height - scroll.paddingBottom)
            selected.performClick()
            assertEquals(71, chosen)
            assertFalse(dialog.isShowing)
        } finally {
            dialog.dismiss()
        }
    }

    @Test
    @Config(qualifiers = "w960dp-h540dp-land-xhdpi")
    fun filePermissionsHeadingStaysInsideThePanelAboveTheScrollableFormInBothThemes() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val preferences = TvThemeManager.preferences(activity)
        try {
            for (theme in TvTheme.entries) {
                TvThemeManager.setTheme(preferences, theme)
                val dialog = TvModalDialog(activity, 720)
                val context = dialog.contentInflater.context
                // Use the module's generated binding directly, without the app-wide data mapper.
                val form = dialog.contentInflater.inflate(R.layout.dialog_permissions, null, false)
                val binding = DialogPermissionsBindingImpl(null, form)
                val done = Button(context).apply { setText(R.string.done) }
                val column = binding.tvPermissionPanel(done, showNotifications = false)
                dialog.setContentView(column)
                val panel = column.parent as FrameLayout
                val scroll = binding.root as NestedScrollView
                val heading = column.getChildAt(0) as TextView
                val footer = done.parent as LinearLayout
                panel.measureAndLayout(context.drawerPx(720), context.drawerPx(320))
                assertTrue(panel.clipToOutline)
                assertEquals(context.tvPalette.dialogSurface, (panel.background as GradientDrawable).color!!.defaultColor)
                assertEquals(context.getString(R.string.manage_storage_permission), heading.text.toString())
                assertEquals(context.tvPalette.primary, heading.currentTextColor)
                assertEquals(24f * context.resources.displayMetrics.scaledDensity, heading.textSize, .01f)
                assertEquals(View.GONE, binding.permissionTitle.visibility)
                assertEquals(View.GONE, binding.textView37.visibility)
                assertEquals(View.GONE, binding.notificationPermissionContainer.visibility)
                assertViewport(scroll)
                assertTrue(binding.fileAccessExplanation.top >= 0 && binding.fileAccessExplanation.height > 0)
                assertTrue(binding.fileAccessExplanation.bottom <= binding.noAccessCheck.top)
                assertTrue(binding.noAccessCheck.bottom <= binding.manageMediaPermsCheck.top)
                assertTrue(binding.manageMediaPermsCheck.bottom <= binding.manageAllPermsCheck.top)
                scroll.scrollTo(0, scroll.getChildAt(0).height)
                assertTrue(scroll.scrollY > 0)
                assertEquals(context.drawerPx(20), column.top + heading.top)
                assertTrue(heading.height > 0 && heading.bottom <= scroll.top)
                assertTrue(scroll.height > 0 && scroll.bottom <= footer.top)
                assertTrue(column.top + footer.bottom <= panel.height - panel.paddingBottom)
            }
        } finally {
            preferences.edit().remove(TvThemeManager.KEY).commit()
        }
    }

    @Test
    fun focusedModalControlsKeepWhiteInkOnDarkGlass() {
        val context = Robolectric.buildActivity(Activity::class.java).setup().get()
        val controls = listOf(
            Button(context).apply { applyTvModalAction() },
            CheckBox(context).apply { applyTvModalRow() },
            EditText(context).apply { applyTvModalInput() },
        )
        for (control in controls) {
            assertTrue(control.requestFocus())
            val fill = (control.background.current as GradientDrawable).color?.defaultColor
            assertEquals(if (control is EditText) InfuseTokens.INPUT_SURFACE else InfuseTokens.FOCUS_SURFACE, fill)
            assertEquals(Color.WHITE, control.currentTextColor)
        }
        val danger = Button(context).apply { applyTvModalAction(TvModalAction.DANGER) }
        assertTrue(danger.requestFocus())
        assertEquals(Color.WHITE, danger.currentTextColor)
        val darkRed = (danger.background.current as GradientDrawable).color!!.defaultColor
        assertTrue(Color.alpha(darkRed) < 255 && Color.red(darkRed) < 128)
        assertTrue(Color.red(darkRed) > Color.green(darkRed))
    }

    @Test
    fun modalRowsReuseThePageListenerAndApplyTheRightScale() {
        val context = Robolectric.buildActivity(Activity::class.java).setup().get()
        for ((control, scale) in listOf(Button(context) to 1.01f, CheckBox(context) to 1.008f)) {
            control.styleInfuseControl()
            val listener = control.onFocusChangeListener
            control.applyTvModalRow()
            control.applyTvModalRow()
            assertSame(listener, control.onFocusChangeListener)
            assertTrue(control.requestFocus())
            assertEquals(scale, InfuseFocusAnimator.targetScale(control), .0001f)
        }
    }

    @Test
    fun modalFormsAndBothSubtitleListsReserveFocusInsetsInsideTheirViewports() {
        val context = Robolectric.buildActivity(Activity::class.java).setup().get()
        val lists = List(2) { RecyclerView(context) }
        val form = LinearLayout(context).apply { lists.forEach { addView(it) } }
        val scroll = NestedScrollView(context).apply { addView(form) }
        repeat(2) { scroll.styleTvModalControls() }
        for (viewport in listOf<ViewGroup>(scroll, TextView(context).tvModalScroll()) + lists) {
            assertViewport(viewport)
            assertEquals(context.drawerPx(10), viewport.paddingStart)
            assertEquals(context.drawerPx(10), viewport.paddingEnd)
            assertEquals(context.drawerPx(8), viewport.paddingTop)
            assertEquals(context.drawerPx(8), viewport.paddingBottom)
        }
    }

    @Test
    fun displaySettingsDialogRetainsItsViewportWhenSortRowsTakeFocus() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val inflater = TvModalDialog(activity, 620).contentInflater
        val scroll = inflater.inflate(R.layout.dialog_display_settings, null, false) as NestedScrollView
        val rows = checkNotNull(scroll.findViewById<LinearLayout>(R.id.sorts_container))
        repeat(16) { index ->
            rows.addView(CheckBox(rows.context).apply { text = "Sort $index" })
        }
        scroll.styleTvModalControls()
        scroll.measureAndLayout(scroll.context.drawerPx(520), scroll.context.drawerPx(240))
        val last = rows.getChildAt(rows.childCount - 1)
        last.isFocusableInTouchMode = true
        assertTrue(last.requestFocus())
        scroll.scrollTo(0, scroll.getChildAt(0).height)
        assertTrue(scroll.scrollY > 0)
        assertFalse(rows.clipChildren)
        assertViewport(scroll)
        scroll.styleTvModalControls()
        assertViewport(scroll)
    }

    @Test
    fun longMenuClipsOnlyTheViewportBetweenTitleAndClose() {
        val context = Robolectric.buildActivity(Activity::class.java).setup().get()
        val rows = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            applyTvModalGroup()
            repeat(16) { addView(CheckBox(context).apply { text = "Option $it" }) }
        }
        val scroll = ScrollView(context).apply {
            clipChildren = false
            addView(rows)
        }
        val title = TextView(context).apply { text = "Display settings" }
        val close = Button(context).apply { text = "Close" }
        val panel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            addView(title)
            addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(close)
            styleTvModalControls()
        }
        panel.measureAndLayout(context.drawerPx(520), context.drawerPx(320))
        assertEquals(title.bottom, scroll.top)
        assertEquals(close.top, scroll.bottom)
        val last = rows.getChildAt(rows.childCount - 1)
        assertTrue(last.top + rows.top > scroll.height)
        last.isFocusableInTouchMode = true
        assertTrue(last.requestFocus())
        scroll.scrollTo(0, rows.height)
        assertTrue(rows.top + rows.getChildAt(0).bottom - scroll.scrollY < 0)
        assertTrue(rows.top + last.bottom - scroll.scrollY <= scroll.height - scroll.paddingBottom)
        assertViewport(scroll)
        close.isFocusableInTouchMode = true
        assertTrue(close.requestFocus())
        panel.styleTvModalControls()
        assertViewport(scroll)
        assertFalse(rows.clipChildren)
    }

    @Test
    fun alertChoicesKeepTheirLargerInsetsWhenChromeIsReapplied() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val dialog = AlertDialog.Builder(activity).setItems(Array(20) { "Option $it" }, null).show()
        try {
            val list = checkNotNull(dialog.listView)
            val inset = activity.drawerPx(16)
            list.setPadding(inset, inset, inset, inset)
            repeat(2) { dialog.applyTvDialogChrome(activity) }
            assertViewport(list)
            assertEquals(inset, list.paddingTop)
            assertEquals(inset, list.paddingEnd)
        } finally {
            dialog.dismiss()
        }
    }

    private fun assertViewport(viewport: ViewGroup) = with(viewport) {
        assertTrue(clipChildren)
        assertFalse(clipToPadding)
        assertTrue(clipToOutline)
        assertSame(ViewOutlineProvider.BOUNDS, outlineProvider)
        assertTrue(minOf(paddingStart, paddingEnd) >= context.drawerPx(10))
        assertTrue(minOf(paddingTop, paddingBottom) >= context.drawerPx(8))
    }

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
        assertViewport(list)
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
