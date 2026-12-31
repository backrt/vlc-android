package org.videolan.vlc.remoteaccessserver

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TvRemoteAccessOnboardingTest {
    private val root = generateSequence(File(".").canonicalFile) { it.parentFile }
        .map { it.resolve("application/remote-access-server/src/main") }
        .first { it.resolve("res").isDirectory }
    private val source = root.resolve("java/org/videolan/vlc/remoteaccessserver/gui/remoteaccess/onboarding")

    @Test
    fun otpAndIllustrationsResolveTheIceBlueAccentFromTheTvTheme() {
        val otp = source.resolve("RemoteAccessOnboardingOtpFragment.kt").readText()
        assertFalse("orange500" in otp)
        assertTrue("R.attr.remoteAccessArtworkAccent" in otp)
        assertTrue("code.setTextColor(code.context.tvPalette.ink(accent))" in otp)
        val base = source.resolve("RemoteAccessOnboardingFragment.kt").readText()
        assertTrue("it.id != R.id.otpDevice && it.id != R.id.otpBrowser" in base)
        val tv = root.resolve("res/values/onboarding_styles.xml").readText()
            .substringAfter("""name="Theme.RemoteAccess.Onboarding.Tv"""").substringBefore("</style>")
        assertTrue("""name="remoteAccessArtworkAccent">@color/tv_player_copper""" in tv)
        assertTrue("""name="remoteAccessCardColor">@drawable/tv_glass_card_normal""" in tv)
    }

    @Test
    fun fiveStepsShareTheSafeAreaChromeWithBackSkipAndNext() {
        val activity = source.resolve("RemoteAccessOnboardingActivity.kt").readText()
        assertTrue("setPadding(px(48), px(48), px(48), px(48))" in activity)
        assertTrue("applyTvModalButton" in activity && "previousStep()" in activity)
        assertTrue("R.id.skip_button" in activity && "R.id.next_button" in activity)
        for (step in listOf("WELCOME", "HOW", "SSL", "OTP", "CONTENT")) {
            assertTrue(step, "FragmentName.$step -> RemoteAccessOnboarding" in activity)
        }
        val fragment = source.resolve("RemoteAccessOnboardingFragment.kt").readText()
        assertTrue("body.background = null" in fragment && "tvUiInflater(inflater)" in fragment)
    }
}
