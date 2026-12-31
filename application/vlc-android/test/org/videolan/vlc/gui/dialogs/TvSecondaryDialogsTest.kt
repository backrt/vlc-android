package org.videolan.vlc.gui.dialogs

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.videolan.vlc.gui.TvModalAppearance
import org.videolan.vlc.gui.tv.infuse.InfuseTokens
import org.w3c.dom.Element

class TvSecondaryDialogsTest {
    private val module = generateSequence(File(".").canonicalFile) { it.parentFile }
        .map { it.resolve("application/vlc-android") }
        .first { it.resolve("res").isDirectory }

    @Test
    fun contextSheetUsesOnePanelWithWhiteInkForEveryAction() {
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
        assertTrue("binding.root.styleTvModalControls()" in subtitles)
        val results = xml("layout/subtitle_downloader_dialog.xml").getElementsByTagName("androidx.recyclerview.widget.RecyclerView")
        assertEquals(setOf("@+id/subs_download_list", "@+id/subs_history_list"),
            (0 until results.length).map { (results.item(it) as Element).getAttribute("android:id") }.toSet())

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
        assertTrue("background = context.tvModalPanel()" in modal)
        assertTrue("TvDialogBlurHelper.modalFrame(activity, panel, widthDp, video = activity is VideoPlayerActivity)" in modal)
        assertTrue("TvDialogBlurHelper.applyWindow(window)" in modal)
    }

    @Test
    fun modalActionsUseExactFocusColorsAndKeepTheDestructiveTextLegible() {
        val colors = TvModalAppearance
        assertEquals(0x1FFFFFFF, colors.actionSurface(focused = false, danger = false))
        assertEquals(InfuseTokens.FOCUS_SURFACE, colors.actionSurface(focused = true, danger = false))
        assertEquals(0xFFFFFFFF.toInt(), colors.actionInk(focused = true, danger = false))
        assertEquals(0x2EF26D7D, colors.actionSurface(focused = false, danger = true))
        assertEquals(0xFFFF8B99.toInt(), colors.actionInk(focused = false, danger = true))
        for (danger in listOf(false, true)) {
            val surface = colors.actionSurface(focused = true, danger = danger)
            assertTrue(surface ushr 24 in 1..254)
            for (shift in listOf(0, 8, 16)) assertTrue((surface ushr shift and 255) < 128)
        }
        assertEquals(0xFFFFFFFF.toInt(), colors.actionInk(focused = true, danger = true))
        assertEquals(0x0CFFFFFF, colors.GROUP)

        val chrome = source("TvDialogChrome")
        val row = chrome.substringAfter("fun View.applyTvModalRow()").substringBefore("internal fun View.applyTvModalListRow()")
        val disabled = row.indexOf("addState(disabled, surfaces.disabledSurface(14f))")
        val focused = row.indexOf("addState(focused, surfaces.focusBar(14f))")
        assertTrue(disabled >= 0 && focused > disabled)
        assertTrue("InfuseFocusAnimator.bindControlLift(this, row = true, scale = scale)" in chrome)
        assertEquals(12, InfuseTokens.MENU_ROW_GAP_DP)
        assertTrue("TvMenuSpacing()" in chrome)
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
