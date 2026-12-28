package org.videolan.television.ui.nativeview

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.videolan.television.ui.AboutEntry
import org.videolan.vlc.R

class NativeAboutTest {
    @Test
    fun aboutRowsKeepVersionUpdateLicensesAndCommunityActions() {
        assertEquals(listOf("Version", "Update", "License", "Authors", "Libraries", "Feedback", "Logs", "Source", "Project"),
            AboutEntry.entries.map { it.name })
        assertEquals(R.string.debug_logs, AboutEntry.Logs.label)
        assertEquals(R.string.about_license, AboutEntry.License.label)
    }

    @Test
    fun aboutMountsNativeRowsAndRoutesTheRequiredDestinations() {
        val source = mediaPageSource("AboutActivity.kt")
        listOf("CinemaToolPage(", "CinemaNativeRowsView(", "setContentView(page)", "cinevault_mark",
            "AppUpdateActivity::class.java", "AuthorsActivity::class.java", "LibrariesActivity::class.java",
            "LicenseDialog.newInstance", "FeedbackUtil.openCommunityIssues", "DebugLogActivity::class.java").forEach {
            assertTrue(it, it in source)
        }
    }
}
