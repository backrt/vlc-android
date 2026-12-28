package org.videolan.vlc.gui.dialogs

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class TvSecondaryDialogsTest {
    private val module = generateSequence(File(".").canonicalFile) { it.parentFile }
        .map { it.resolve("application/vlc-android") }
        .first { it.resolve("res").isDirectory }

    @Test
    fun directContextSheetUsesGlassRowsWithASeparateDestructiveState() {
        val code = source("dialogs/ContextSheet")
        usesTvModal(code)
        assertTrue("applyTvModalListRow()" in code && "TvModalAction.DANGER" in code)
        assertTrue(code.indexOf("menuItems = populateMenuItems") < code.indexOf("binding.ctxList.adapter ="))
        val tvBranch = code.substringAfter("val danger = menuItems[position].id == CTX_DELETE")
            .substringBefore("companion object")
        assertTrue("R.color.tv_player_text" in tvBranch && "R.color.tv_player_danger" in tvBranch)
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
    fun sharedModalKeepsTheActivityTokenAndLiquidObsidianTokens() {
        val bottomSheet = source("dialogs/VLCBottomSheetDialogFragment")
        assertTrue("TvModalDialog(requireActivity(), width)" in bottomSheet)
        assertTrue("BottomSheetDialog(requireActivity(), R.style.Theme_CineVault_Tv_BottomSheet)" in bottomSheet)
        val modal = source("TvModalDialog")
        assertTrue("AppCompatDialog(activity, R.style.Theme_CineVault_Tv_Modal)" in modal)
        assertTrue("val safeInset = context.drawerPx(48)" in modal)
        assertTrue("R.color.tv_player_top_scrim" in modal && "setBackgroundResource(R.drawable.tv_drawer_surface)" in modal)

        val palette = xml("values/tv_player_palette.xml").getElementsByTagName("color")
        val values = (0 until palette.length).map { palette.item(it) as Element }
            .associate { it.getAttribute("name") to it.textContent.trim() }
        val expected = mapOf(
            "onyx" to "#080A0F", "glass" to "#141821", "rim" to "#1CFFFFFF", "glass_focus" to "#1F2636",
            "copper" to "#7EB6FF", "text" to "#F5F7FA", "text_muted" to "#A4B0C2",
            "text_weak" to "#6C778A", "danger" to "#F26D7D", "danger_surface" to "#2D171C",
        )
        expected.forEach { (name, value) -> assertEquals(name, value, values["tv_player_$name"]) }

        val chrome = source("TvDialogChrome").substringAfter("enum class TvModalAction")
        assertTrue("TvFrostedGlass.drawable(context, level" in chrome && "TvGlassLevel.BUTTON" in chrome)
        assertTrue("TvGlassTone.DANGER" in chrome && "TvGlassLevel.TROUGH" in chrome)
        assertNoLegacyColors(chrome + modal)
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
