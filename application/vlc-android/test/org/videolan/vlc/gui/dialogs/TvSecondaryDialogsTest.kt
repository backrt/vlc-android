package org.videolan.vlc.gui.dialogs

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.videolan.vlc.gui.TvModalAppearance
import org.w3c.dom.Element

class TvSecondaryDialogsTest {
    private val module = generateSequence(File(".").canonicalFile) { it.parentFile }
        .map { it.resolve("application/vlc-android") }
        .first { it.resolve("res").isDirectory }

    @Test
    fun contextSheetUsesOnePanelWithWhiteFocusForEveryAction() {
        val code = source("dialogs/ContextSheet")
        usesTvModal(code)
        assertTrue("applyTvModalListRow()" in code && "binding.ctxList.applyTvModalGroup()" in code)
        assertTrue(code.indexOf("menuItems = populateMenuItems") < code.indexOf("binding.ctxList.adapter ="))
        val tvBranch = code.substringAfter("val danger = menuItems[position].id == CTX_DELETE")
            .substringBefore("companion object")
        assertTrue("R.color.tv_player_text" in tvBranch && "tvModalRowInk" in tvBranch)
        assertNoLegacyColors(tvBranch)
    }

    @Test
    fun subtitlesHaveTvSearchLanguageResultsAndCloseControls() {
        val code = source("dialogs/SubtitleDownloaderDialogFragment")
        usesTvModal(code)
        assertTrue("createTvSearchView()" in code && "requireActivity()" in code)
        assertTrue("showTvLanguagePicker(requireActivity())" in code && "tvModalButton(R.string.close)" in code)
        assertEquals(2, Regex("""SubtitlesAdapter\(listEventActor, tvModalRows = useTvModal\)""").findAll(code).count())
        val rows = source("dialogs/SubtitlesAdapter")
        assertTrue("R.color.tv_player_copper" in rows && "itemView.isSelected = subtitleItem?.state == State.Downloaded" in rows)
        assertNoLegacyColors(code + rows + source("view/LanguageSelector"))
    }

    @Test
    fun subtitleResultRowsAndDeleteActionsHaveRoomInsideTheirContainers() {
        val subtitles = source("dialogs/SubtitleDownloaderDialogFragment").substringAfter("private fun createTvSearchView")
        assertTrue("listOf(binding.subsDownloadList, binding.subsHistoryList)" in subtitles)
        val horizontal = Regex("val horizontal = context.drawerPx\\((\\d+)\\)").find(subtitles)!!.groupValues[1].toInt()
        val vertical = Regex("val vertical = context.drawerPx\\((\\d+)\\)").find(subtitles)!!.groupValues[1].toInt()
        assertTrue((720 - 2 * horizontal) * .009f < horizontal)
        assertTrue(vertical >= 6)
        assertTrue("list.setPaddingRelative(horizontal, vertical, horizontal, vertical)" in subtitles)

        val layout = xml("layout/tv_dialog_confirm_delete.xml")
        val row = elementWithId(layout, "Button", "delete_button").parentNode as Element
        for (edge in listOf("Start", "End")) assertEquals("10dp", row.getAttribute("android:padding$edge"))
        for (edge in listOf("Top", "Bottom")) assertEquals("6dp", row.getAttribute("android:padding$edge"))
        assertEquals("false", row.getAttribute("android:clipChildren"))
        assertEquals("false", row.getAttribute("android:clipToPadding"))
    }

    @Test
    fun cancelGetsDeleteFocusInXmlAndWhenTheFragmentResumes() {
        val layout = xml("layout/tv_dialog_confirm_delete.xml")
        val cancel = elementWithId(layout, "Button", "cancel_button")
        val delete = elementWithId(layout, "Button", "delete_button")
        val warning = elementWithId(layout, "ImageView", "delete_animation")
        assertEquals("true", cancel.getAttribute("android:focusableInTouchMode"))
        assertEquals(1, cancel.getElementsByTagName("requestFocus").length)
        assertEquals(0, delete.getElementsByTagName("requestFocus").length)
        assertEquals("false", warning.getAttribute("android:focusable"))
        val code = source("dialogs/ConfirmDeleteDialog")
        usesTvModal(code)
        assertTrue("if (useTvModal) cancelButton else deleteAnimation" in code)
        assertTrue("cancelButton.requestFocus()" in code)
        assertTrue("deleteButton.applyTvModalButton(TvModalAction.DANGER)" in code)
        assertTrue("initialFocusedView().requestFocus()" in source("dialogs/VLCBottomSheetDialogFragment"))
        assertNoLegacyColors(code)
    }

    @Test
    fun playlistAndDuplicateWarningUseSharedChromeAndIceBlueSelection() {
        val save = source("dialogs/SavePlaylistDialog")
        val duplicates = source("dialogs/DuplicationWarningDialog")
        usesTvModal(save)
        usesTvModal(duplicates)
        assertTrue("SimpleAdapter(this, tvModalRows = useTvModal)" in save)
        assertTrue("styleTvModalControls()" in save && "tvModalActions(" in save)
        assertTrue("applyTvModalButton" in duplicates && "contentInflater(inflater)" in duplicates)
        val rows = source("SimpleAdapter")
        assertTrue("R.color.tv_player_copper" in rows && "itemView.isSelected = selected" in rows)
        assertNoLegacyColors(save + duplicates + rows)
    }

    @Test
    fun videoGroupsAndRenameUseTvListAndInputControls() {
        val groups = source("dialogs/AddToGroupDialog")
        val rename = source("dialogs/RenameDialog")
        usesTvModal(groups)
        usesTvModal(rename)
        assertTrue("SimpleAdapter(this, tvModalRows = useTvModal)" in groups)
        assertTrue("if (useTvModal) createTvForm" in rename)
        assertTrue("field.styleTvModalControls()" in rename && "tvModalActions(cancel, rename)" in rename)
        assertNoLegacyColors(groups + rename)
    }

    @Test
    fun libVlcLoginQuestionAndProgressInheritTheActivityOwnedModal() {
        val base = source("dialogs/VlcDialog")
        assertTrue("if (Settings.showTvUi) TvModalDialog(requireActivity()," in base)
        assertTrue("AppCompatDialog(requireActivity(), theme)" in base)
        assertTrue("content.styleTvModalControls()" in base && "tvModalActions(" in base)
        for (name in listOf("Login", "Question", "Progress")) {
            val code = source("dialogs/Vlc${name}Dialog")
            assertTrue(code.contains(Regex(""":\s+VlcDialog<""")))
            assertNoLegacyColors(code)
        }
        assertNoLegacyColors(base)
    }

    @Test
    fun newlyMountedDeviceUsesTheSafeWindowAndKeepsScanOptional() {
        val code = source("dialogs/DeviceDialog")
        assertTrue("if (Settings.showTvUi) TvModalDialog(requireActivity()," in code)
        assertTrue("tvModalActions(ignore, scanButton, browse)" in code)
        assertTrue("if (scan) View.VISIBLE else View.GONE" in code && "R.drawable.ic_storage" in code)
        assertNoLegacyColors(code)
    }

    @Test
    fun videoResumeUsesTvActionsAndHandlesBackThroughBothDispatchPaths() {
        val code = source("video/VideoPlayerActivity")
            .substringAfter("private fun showConfirmResumeDialog")
            .substringBefore("fun toggleOrientationLock")
        assertTrue("if (Settings.showTvUi)" in code && "TvModalDialog(this," in code)
        assertTrue("tvModalCheckBox(R.string.apply_playqueue)" in code)
        assertTrue("chooseResume(true, check.isChecked)" in code && "chooseResume(false, check.isChecked)" in code)
        assertTrue("KEYCODE_BACK" in code && "onBackPressedDispatcher.addCallback" in code)
        assertNoLegacyColors(code)
    }

    @Test
    fun activityOwnsTheWindowAndModalBlurSkipsVideoSurfaces() {
        val bottomSheet = source("dialogs/VLCBottomSheetDialogFragment")
        assertTrue("TvModalDialog(requireActivity(), tvModalWidth ?: 620)" in bottomSheet)
        assertTrue("BottomSheetDialog(requireActivity(), R.style.Theme_CineVault_Tv_BottomSheet)" in bottomSheet)
        val modal = source("TvModalDialog")
        assertTrue("AppCompatDialog(activity, R.style.Theme_CineVault_Tv_Modal)" in modal)
        assertTrue("val safeInset = context.drawerPx(48)" in modal)
        assertTrue("R.color.tv_player_top_scrim" in modal && "background = context.tvModalPanel()" in modal)

        assertTrue("activity !is VideoPlayerActivity" in modal)
        assertTrue("TvDialogBlurHelper.modalFrame(activity, panel, widthDp)" in modal)
        assertTrue("TvDialogBlurHelper.applyWindow(window)" in modal)
    }

    @Test
    fun modalActionsUseExactFocusColorsAndKeepTheDestructiveTextLegible() {
        val colors = TvModalAppearance
        assertEquals(0x1FFFFFFF, colors.actionSurface(focused = false, danger = false))
        assertEquals(0xFFFFFFFF.toInt(), colors.actionSurface(focused = true, danger = false))
        assertEquals(0xFF0A0C10.toInt(), colors.actionInk(focused = true, danger = false))
        assertEquals(0x2EF26D7D, colors.actionSurface(focused = false, danger = true))
        assertEquals(0xFFFF8B99.toInt(), colors.actionInk(focused = false, danger = true))
        assertEquals(0xFFF25468.toInt(), colors.actionSurface(focused = true, danger = true))
        assertEquals(0xFFFFFFFF.toInt(), colors.actionInk(focused = true, danger = true))
        assertEquals(0x0CFFFFFF, colors.GROUP)
        assertEquals(0x14FFFFFF, colors.INPUT)

        val chrome = source("TvDialogChrome")
        assertTrue("context.modalShape(InfuseTokens.FOCUS_WHITE, 14f)" in chrome)
        assertTrue("InfuseFocusAnimator.applyGroupedRowLift" in chrome)
        assertTrue("y + 1f" in chrome)
        assertTrue("boxStrokeWidth = 0" in chrome)
        assertTrue("boxStrokeWidthFocused = (1.5f" in chrome)
    }

    private fun usesTvModal(code: String) {
        assertTrue(code.contains(Regex("""override val tvModalWidth = \d+""")))
        assertTrue("useTvModal" in code)
    }

    private fun assertNoLegacyColors(code: String) {
        assertFalse(Regex("""#DF7C60|#090709|#181214|orange500""", RegexOption.IGNORE_CASE).containsMatchIn(code))
    }

    private fun source(path: String): String = module.resolve("src/org/videolan/vlc/gui/$path.kt").readText()

    private fun xml(path: String): Element =
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(module.resolve("res/$path")).documentElement

    private fun elementWithId(layout: Element, tag: String, id: String): Element {
        val elements = layout.getElementsByTagName(tag)
        return (0 until elements.length).map { elements.item(it) as Element }
            .single { it.getAttribute("android:id") == "@id/$id" }
    }
}
