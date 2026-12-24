package org.videolan.television.util

import android.content.ActivityNotFoundException
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TvVoiceSearchTest {
    @Test
    fun reportsSuccessfulLaunch() {
        var launches = 0
        assertTrue(tryLaunchTvVoiceSearch { launches++ })
        assertEquals(1, launches)
    }

    @Test
    fun reportsMissingOrInaccessibleRecognizer() {
        assertFalse(tryLaunchTvVoiceSearch { throw mockk<ActivityNotFoundException>() })
        assertFalse(tryLaunchTvVoiceSearch { throw SecurityException() })
    }

    @Test(expected = IllegalStateException::class)
    fun leavesUnexpectedLauncherErrorsVisible() {
        tryLaunchTvVoiceSearch { error("Activity result launcher is unregistered") }
    }
}
