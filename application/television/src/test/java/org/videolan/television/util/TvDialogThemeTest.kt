package org.videolan.television.util

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.videolan.television.ui.nativeview.CinemaStyle
import org.w3c.dom.Element

class TvDialogThemeTest {
    private val applicationDir = generateSequence(File(".").canonicalFile) { it.parentFile }
        .map { it.resolve("application") }
        .first { it.resolve("vlc-android/res").isDirectory }
    private val sharedRes = applicationDir.resolve("vlc-android/res")
    private val styles = listOf("values", "values-v19", "values-v21", "values-v23", "values-v27")
        .map(sharedRes::resolve)
        .plus(applicationDir.resolve("television/src/main/res/values"))
        .plus(applicationDir.resolve("remote-access-server/src/main/res/values"))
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
    fun androidNineDialogThemeKeepsAllEighteenRequiredAttributes() {
        val required = setOf(
            "actionBarItemBackground", "audio_seek_bar", "background_audio_tips", "background_default_darker",
            "card_border", "colorControlNormal", "colorPrimary", "default_divider", "default_separator",
            "font_audio_light", "font_default", "font_light", "list_title", "materialButtonOutlinedStyle",
            "mini_visualizer_color", "selectableItemBackground", "selectableItemBackgroundBorderless", "video_list_background",
        )
        for (theme in listOf(
            "Theme.CineVault.Tv.BottomSheet", "Theme.CineVault.Tv.Modal",
            "Theme.RemoteAccess.Onboarding.Tv", "Theme.VLC.Player.Tv",
        )) {
            verifyTheme(theme, required)
        }
    }

    @Test
    fun tvModalResolvesAllSecondaryDialogLayoutAttributes() {
        val layouts = listOf(
            "contextual_sheet", "context_item", "subtitle_downloader_dialog", "subtitle_download_item",
            "language_spinner", "tv_dialog_confirm_delete", "dialog_playlist", "simple_item",
            "dialog_duplication_warning", "dialog_add_to_group", "dialog_rename", "vlc_login_dialog",
            "vlc_question_dialog", "vlc_progress_dialog", "dialog_ext_device", "dialog_video_resume",
        )
        verifyTheme("Theme.CineVault.Tv.Modal", layouts.flatMap { layoutAttributes(it) }.toSet())
    }

    @Test
    fun tvDialogThemeUsesFrostedGlassAndOneDpHighlight() {
        val panel = parse(sharedRes.resolve("drawable/tv_infuse_modal_panel.xml"))
        assertEquals("20dp", elements(panel, "corners").single().getAttribute("android:radius"))
        assertEquals("#141B29", elements(panel, "solid").single().getAttribute("android:color"))
        val rim = elements(panel, "stroke").single()
        assertEquals("1dp", rim.getAttribute("android:width"))
        assertEquals("#2EFFFFFF", rim.getAttribute("android:color"))
        for ((theme, attribute) in listOf(
            "ThemeOverlay.CineVault.Tv.Alert" to "android:windowBackground",
            "Theme.CineVault.Tv.PlatformAlert" to "android:windowBackground",
            "CineVault.Tv.BottomSheet" to "android:background",
        )) {
            val surface = elements(checkNotNull(styles[theme]), "item").single { it.getAttribute("name") == attribute }
            assertEquals(if (attribute == "android:windowBackground") "@android:color/transparent"
                else "@drawable/tv_infuse_modal_panel", surface.textContent.trim())
        }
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
            "Theme.CineVault.Tv", "Theme.CineVault.Tv.DialogHost", "Theme.VLC.TV.Copper", "Theme.VLC.TV.Copper.Black",
            "Theme.VLC.TV.Copper.Home",
            "Theme.VLC.TV.Copper.Material", "Theme.VLC.TV.Copper.Onboarding", "Theme.VLC.TV.Copper.Update",
            "Theme.VLC.TV.Onboarding", "Theme.VLC.Material.TV", "Theme.VLC.Player", "Theme.VLC.Black.BottomSheet",
        )) verifyTheme(theme, attrs + setOf("font_default", "card_border"))
    }

    @Test
    fun nativeViewsAndResourcesShareTheLiquidObsidianColors() {
        val colors = elements(parse(sharedRes.resolve("values/tv_player_palette.xml")), "color")
            .associate { it.getAttribute("name") to it.textContent.trim() }
        fun assertToken(token: String, hex: String, nativeColor: Int) {
            assertEquals(token, "#$hex", colors["tv_player_$token"])
            assertEquals(token, hex.padStart(8, 'F').toLong(16).toInt(), nativeColor)
        }
        assertToken("onyx", "080A0F", CinemaStyle.Canvas)
        assertToken("depth", "0D1017", CinemaStyle.Depth)
        assertToken("glass", "141821", CinemaStyle.Glass)
        assertToken("glass_focus", "1F2636", CinemaStyle.Raised)
        assertToken("rim", "11FFFFFF", CinemaStyle.Rim)
        assertToken("copper", "7EB6FF", CinemaStyle.Accent)
        assertToken("primary_idle", "1B283D", CinemaStyle.AccentSurface)
        assertToken("glass_activated", "267EB6FF", CinemaStyle.alpha(CinemaStyle.Accent, .15f))
        assertToken("text", "F5F7FA", CinemaStyle.Text)
        assertToken("text_muted", "A4B0C2", CinemaStyle.Muted)
        assertToken("text_weak", "6C778A", CinemaStyle.Weak)
        assertToken("ivory_rim", "F5F7FA", CinemaStyle.Text)
        assertToken("danger", "F26D7D", CinemaStyle.Danger)
        assertToken("danger_surface", "2D171C", CinemaStyle.DangerSurface)
        assertEquals("@color/tv_player_depth", colors["tv_player_rail"])

        val splash = parse(sharedRes.resolve("drawable/vlc_splash_window.xml"))
        assertEquals("@color/tv_player_onyx", elements(splash, "item").first().getAttribute("android:drawable"))
    }

    @Test
    fun p0DrawersReuseTheTvThemeAndKeepPhoneInflaters() {
        val vlcSource = applicationDir.resolve("vlc-android/src/org/videolan/vlc/gui")
        val speed = vlcSource.resolve("dialogs/PlaybackSpeedDialog.kt").readText()
        val resize = vlcSource.resolve("video/VideoPlayerResizeDelegate.kt").readText()
        assertTrue("TV speed drawer must use the Activity-owned bottom sheet path",
            "override val cinemaTvDialog = true" in speed && "override val floatingTvPanel = true" in speed)
        assertTrue("Phone speed dialog still uses its binding", "DialogPlaybackSpeedBinding.inflate" in speed)
        assertTrue("Phone resize list still uses its binding", "VideoScaleItemBinding.inflate" in resize)
        assertEquals(0, parse(sharedRes.resolve("layout/player_resize.xml")).childNodes.length)
        val surface = parse(sharedRes.resolve("drawable/tv_drawer_surface.xml"))
        assertEquals("@drawable/tv_glass_modal", surface.getAttribute("android:drawable"))
        val focus = parse(sharedRes.resolve("drawable/tv_drawer_focus.xml"))
        assertEquals("true", elements(focus, "item").first().getAttribute("android:state_focused"))
        val ring = elements(focus, "stroke").single()
        assertEquals("@android:color/white", ring.getAttribute("android:color"))
        assertEquals("@dimen/tv_player_control_focus_stroke", ring.getAttribute("android:width"))
        val dims = parse(sharedRes.resolve("values/tv_player_hud_styles.xml"))
        assertEquals("4dp", elements(dims, "dimen").single {
            it.getAttribute("name") == "tv_player_control_focus_stroke"
        }.textContent.trim())
    }

    @Test
    fun tvSpeedReadoutHasDedicatedSpaceAndCanShrinkToFit() {
        val readout = parse(sharedRes.resolve("layout/tv_playback_speed_readout.xml"))
        assertEquals("false", readout.getAttribute("android:focusable"))
        assertEquals("54dp", readout.getAttribute("android:layout_height"))
        assertEquals("132dp", readout.getAttribute("android:minWidth"))
        assertEquals("1", readout.getAttribute("android:layout_weight"))
        assertEquals("uniform", readout.getAttribute("app:autoSizeTextType"))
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
