package org.videolan.television.util

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TvLegacyColorAuditTest {
    private val application = generateSequence(File(".").canonicalFile) { it.parentFile }
        .map { it.resolve("application") }
        .first { it.resolve("vlc-android/res").isDirectory }

    private val oldHex = Regex("""#(?:[\da-f]{2})?(?:090709|181214|130e10|df7c60|c86a4f)\b""", RegexOption.IGNORE_CASE)
    private val oldOrange = Regex("""(?:@color/|R\.color\.)orange_?(?:400|500|800)\w*""")
    private val legacyDrawable = Regex("""@drawable/rounded_corners[^/" ]*orange""")
    private val launcherArtwork = Regex("""(?:launcher|banner|(?:^|_)ic_tv_icon)(?:_|\.|$)""")
    private val sourceRoots = listOf(
        "television/src/main", "vlc-android/src", "vlc-android/res", "remote-access-server/src/main",
    )

    @Test
    fun productionScreensHaveNoObsoleteBrownOrCopperHexValues() {
        val hits = productionFiles().filter { oldHex.containsMatchIn(it.readText()) }
            .map { it.relativeTo(application).invariantSeparatorsPath }.toList()
        assertTrue(hits.joinToString("\n"), hits.isEmpty())
    }

    @Test
    fun tvOnlyResourcesAndNativeEntryPointsHaveNoOrangeReferences() {
        val nativeTv = sourceRoots.filter { it != "vlc-android/src" && it != "vlc-android/res" }
        val hits = productionFiles().filter { file ->
            val path = file.relativeTo(application).invariantSeparatorsPath
            val explicitlyTv = file.name.startsWith("tv_") || file.name.startsWith("Tv")
            val remotePhoneTheme = path == "remote-access-server/src/main/res/values/onboarding_styles.xml"
            (explicitlyTv || nativeTv.any { path.startsWith("$it/") }) && !remotePhoneTheme
        }.filter { oldOrange.containsMatchIn(it.readText()) || legacyDrawable.containsMatchIn(it.readText()) }
            .map { it.relativeTo(application).invariantSeparatorsPath }.toList()
        assertTrue(hits.joinToString("\n"), hits.isEmpty())
    }

    @Test
    fun legacyColorsInSharedSourceStayBehindPhoneBranches() {
        val gui = application.resolve("vlc-android/src/org/videolan/vlc/gui")
        val branches = mapOf(
            "EqualizerSettingsActivity.kt" to "if (Settings.showTvUi) R.color.tv_player_copper else R.color.orange500focus",
            "helpers/SelectorViewHolder.kt" to "if (Settings.showTvUi) R.color.tv_player_control_focus else R.color.orange500transparent",
            "dialogs/EqualizerFragmentDialog.kt" to "if (useCinemaTvDialog) R.color.tv_player_glass_activated else R.color.orange_800_transparent_10",
            "view/FocusableTextView.kt" to "if (Settings.showTvUi) R.color.tv_player_control_focus else R.color.orange500focus",
            "helpers/UiTools.kt" to "else listOf(R.color.orange200, R.color.orange800, R.color.orange500)",
        )
        branches.forEach { (file, branch) -> assertTrue(file, branch in gui.resolve(file).readText()) }

        val delay = gui.resolve("video/VideoDelayDelegate.kt").readText()
        val tvDelay = delay.substringAfter("if (!::delayFirstButton.isInitialized) return")
            .substringBefore("if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP)")
        assertTrue("R.color.tv_player_copper" in tvDelay && "return" in tvDelay)
        assertFalse(oldOrange.containsMatchIn(tvDelay))
        val feedback = gui.resolve("FeedbackActivity.kt").readText()
        assertTrue("""listOf(binding.emailWarningExplanation, binding.logsWarning, binding.mlWarning)""" in feedback)
        assertTrue("TvFrostedGlass.drawable(" in feedback && "TvGlassTone.DANGER" in feedback)
        assertFalse("R.drawable.tv_glass_pill_destructive" in feedback)
    }

    @Test
    fun sharedProductionFilesCannotIntroduceNewExceptionsToTheTvColorAudit() {
        val res = "vlc-android/res"
        val gui = "vlc-android/src/org/videolan/vlc/gui"
        val audited = mapOf(
            "remote-access-server/src/main/res/values/onboarding_styles.xml" to 1,
            "$res/layout/onboarding_permission.xml" to 1,
            "$res/layout-land/onboarding_permission.xml" to 1,
            "$res/layout/about_feedback_activity.xml" to 2,
            "$res/layout/player_overlay_settings.xml" to 1,
            "$res/layout/player_screenshot.xml" to 1,
            "$res/layout/preference_item.xml" to 1,
            "$res/layout/widget_micro.xml" to 1,
            "$res/values/styles.xml" to 40,
            "$gui/EqualizerSettingsActivity.kt" to 1,
            "$gui/dialogs/ContextSheet.kt" to 1,
            "$gui/dialogs/EqualizerFragmentDialog.kt" to 1,
            "$gui/dialogs/PickTimeFragment.kt" to 1,
            "$gui/helpers/SelectorViewHolder.kt" to 1,
            "$gui/helpers/UiTools.kt" to 2,
            "$gui/onboarding/OnboardingPermissionFragment.kt" to 3,
            "$gui/video/VideoDelayDelegate.kt" to 2,
            "$gui/view/FocusableTextView.kt" to 1,
        )
        val violations = productionFiles().mapNotNull { file ->
            val path = file.relativeTo(application).invariantSeparatorsPath
            val xmlOrSource = file.readText()
            val count = oldOrange.findAll(xmlOrSource).count() + legacyDrawable.findAll(xmlOrSource).count()
            if (count > (audited[path] ?: 0)) "$path ($count)" else null
        }.toList()
        assertTrue(violations.joinToString("\n"), violations.isEmpty())
    }

    @Test
    fun tvThemeOverridesColorsInheritedFromTheMobileTheme() {
        val native = application.resolve("vlc-android/res/values/tv_dialog_styles.xml").readText()
        val tvTheme = native.substringAfter("""<style name="Theme.CineVault.Tv"""").substringBefore("</style>")
        val roles = mapOf(
            "colorAccent" to "tv_player_copper", "primary_focus" to "tv_player_glass_activated",
            "audio_browser_separator" to "tv_player_copper", "about_text_primary" to "tv_player_copper",
            "donate_card" to "tv_player_primary_idle",
        )
        roles.forEach { (attribute, color) ->
            assertTrue(attribute, """<item name="$attribute">@color/$color</item>""" in tvTheme)
        }
        val drawables = mapOf(
            "audio_seek_bar" to "audio_seekbar", "gridview_progressbar" to "grid_progress",
            "progress_mini_player" to "mini_progress", "fast_scroller_bubble" to "fastscroller_bubble",
            "fast_scroller_handle" to "fastscroller_handle", "ic_tips_tap" to "tips_tap",
            "ic_tips_double_tap" to "tips_double_tap",
        )
        drawables.forEach { (attribute, drawable) ->
            assertTrue(attribute, """<item name="$attribute">@drawable/tv_native_$drawable</item>""" in tvTheme)
        }
        val player = native.substringAfter("""<style name="Theme.VLC.Player.Tv"""").substringBefore("</style>")
        assertTrue("""<item name="audio_seek_bar">@drawable/tv_native_audio_seekbar</item>""" in player)
        assertTrue("""<item name="video_list_background">@drawable/video_list_background_dark</item>""" in player)
        assertFalse(oldOrange.containsMatchIn(native))
        assertEquals(2, Regex("""name="(?:actionModeTheme|actionModeStyle)"""").findAll(tvTheme).count())
    }

    private fun productionFiles(): Sequence<File> = sourceRoots.asSequence()
        .flatMap { application.resolve(it).walkTopDown() }
        .filter { it.isFile && it.extension in setOf("kt", "java", "xml", "css", "html", "js") }
        .filterNot { launcherArtwork.containsMatchIn(it.name) }
}
