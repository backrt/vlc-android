package org.videolan.television.util

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class TvDialogThemeTest {
    private val applicationDir = generateSequence(File(".").canonicalFile) { it.parentFile }
        .map { it.resolve("application") }
        .first { it.resolve("vlc-android/res").isDirectory }
    private val sharedRes = applicationDir.resolve("vlc-android/res")
    private val styles = listOf("values", "values-v19", "values-v21", "values-v23", "values-v27")
        .map(sharedRes::resolve)
        .plus(applicationDir.resolve("television/src/main/res/values"))
        .flatMap { dir -> dir.listFiles { file -> file.extension == "xml" }.orEmpty().toList() }
        .flatMap { file -> elements(parse(file), "style") }
        .associateBy { it.getAttribute("name") }
    private val appAttribute = Regex("""\?attr/([\w]+)""")
    private val layoutResource = Regex("""@layout/([\w]+)""")
    private val styleResource = Regex("""@style/([\w.]+)""")

    private val sharedLayouts = listOf(
        "network_server_dialog", "dropdown_item", "dialog_equalizer", "equalizer_bar", "equalizer_setting_item",
        "dialog_playlist", "playlist_item", "dialog_confirm_delete", "subtitle_downloader_dialog",
        "subtitle_download_item", "dialog_time_picker", "dialog_playback_speed",
        "dialog_display_settings", "sort_display_setting", "dialog_add_to_group", "simple_item",
    )

    @Test
    fun sharedDialogLayoutsHaveACompleteTvTheme() {
        verifyTheme("Theme.CineVault.Tv.BottomSheet", sharedLayouts.flatMap { layoutAttributes(it) }.toSet() + "card_border")
    }

    @Test
    fun tvBottomSheetWindowUsesTheAttachedActivityAndFullTheme() {
        val fragmentSource = applicationDir.resolve(
            "vlc-android/src/org/videolan/vlc/gui/dialogs/VLCBottomSheetDialogFragment.kt",
        ).readText()
        val constructors = Regex("""\bBottomSheetDialog\s*\(""")
        val activityConstructor = Regex(
            """\bBottomSheetDialog\s*\(\s*requireActivity\(\)\s*,\s*R\.style\.Theme_CineVault_Tv_BottomSheet\s*,?\s*\)""",
        )
        assertEquals(1, constructors.findAll(fragmentSource).count())
        assertTrue("The TV bottom sheet must get its WindowManager from the attached Activity",
            activityConstructor.containsMatchIn(fragmentSource))
    }

    @Test
    fun tvDialogHostAndActivityThemesResolveTheAttributesUsedByStandaloneDialogs() {
        val attrs = (sharedLayouts + listOf("vlc_login_dialog", "vlc_question_dialog", "vlc_progress_dialog",
            "dialog_renderers", "item_renderer"))
            .flatMap { layoutAttributes(it) }.toSet()
        for (theme in listOf(
            "Theme.CineVault.Tv.DialogHost", "Theme.VLC.TV.Copper", "Theme.VLC.TV.Copper.Black",
            "Theme.VLC.TV.Copper.Material", "Theme.VLC.TV.Copper.Onboarding", "Theme.VLC.TV.Copper.Update",
            "Theme.VLC.TV.Onboarding", "Theme.VLC.Material.TV", "Theme.VLC.Player", "Theme.VLC.Black.BottomSheet",
        )) verifyTheme(theme, attrs + setOf("font_default", "card_border"))
    }

    private fun layoutAttributes(name: String): Set<String> {
        val xml = sharedRes.resolve("layout/$name.xml").readText()
        return attributesIn(xml) +
            layoutResource.findAll(xml).flatMap { layoutAttributes(it.groupValues[1]) } +
            styleResource.findAll(xml).flatMap { reference ->
                styleChain(reference.groupValues[1]).flatMap { attributesIn(it.textContent) }
            }
    }

    private fun verifyTheme(name: String, attrs: Set<String>) {
        val chain = styleChain(name).toList()
        assertTrue("$name must inherit a full Material theme", parentOf(chain.last()).startsWith("Theme.MaterialComponents."))
        val items = chain.asReversed().flatMap { elements(it, "item") }.associateBy { it.getAttribute("name") }
        // These widget attributes come from the full AppCompat/Material parent.
        val inheritedWidgetAttrs = setOf(
            "actionBarItemBackground", "colorControlNormal", "materialButtonOutlinedStyle",
            "selectableItemBackground", "selectableItemBackgroundBorderless",
        )
        fun resolves(attr: String, seen: Set<String> = emptySet()): Boolean {
            if (attr in seen) return false
            val value = items[attr]?.textContent?.trim() ?: return attr in inheritedWidgetAttrs
            val alias = appAttribute.matchEntire(value)?.groupValues?.get(1)
            return if (alias == null) value.isNotEmpty() && value != "@null" else resolves(alias, seen + attr)
        }
        val missing = attrs.filterNot { resolves(it) }
        assertTrue("$name has unresolved attributes: $missing", missing.isEmpty())
        assertTrue("$name must resolve font_default to a color",
            items["font_default"]?.textContent?.trim()?.startsWith("@color/") == true)
    }

    private fun attributesIn(value: String) = appAttribute.findAll(value).map { it.groupValues[1] }.toSet()

    private fun styleChain(name: String) = generateSequence(styles[name]) { styles[parentOf(it)] }

    private fun parentOf(style: Element): String = style.getAttribute("parent").removePrefix("@style/").ifEmpty {
        style.getAttribute("name").substringBeforeLast('.', "")
    }

    private fun parse(file: File) = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement

    private fun elements(root: Element, tag: String): List<Element> =
        root.getElementsByTagName(tag).let { children -> List(children.length) { children.item(it) as Element } }
}
