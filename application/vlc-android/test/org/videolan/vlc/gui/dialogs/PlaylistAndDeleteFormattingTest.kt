package org.videolan.vlc.gui.dialogs

import android.app.Application
import android.content.res.Configuration
import java.util.Locale
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.videolan.vlc.BuildConfig

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class PlaylistAndDeleteFormattingTest {
    private val app = RuntimeEnvironment.getApplication()
    private fun resources(locale: Locale) = app.createConfigurationContext(
        Configuration(app.resources.configuration).apply { setLocale(locale) }
    ).resources

    @Test
    fun oneAndSeveralDuplicatesUseTheSelectedPluralAndActualPlaylistTitle() {
        val title = "Mix 100%"
        for (locale in listOf(Locale.US, Locale.CHINA, Locale.TAIWAN, Locale.forLanguageTag("hi"))) {
            val res = resources(locale)
            for (count in listOf(1, 3)) {
                val partial = res.playlistDuplicateMessage(count, title, partial = true)
                assertTrue(partial, title in partial)
                assertTrue(partial, count.toString() in partial)
                assertTrue(res.playlistDuplicateMessage(count, title, partial = false).contains(title))
                if (locale == Locale.CHINA) assertTrue(partial, "选中内容" in partial)
                if (locale == Locale.TAIWAN) assertTrue(partial, "選定項目" in partial)
            }
        }
    }

    @Test
    fun everyShippedLocaleFormatsTheTitleForAllPluralCategories() {
        for (tag in BuildConfig.TRANSLATION_ARRAY) {
            val res = resources(Locale.forLanguageTag(tag))
            for (count in listOf(1, 2, 3, 5, 11, 21, 101)) {
                val message = res.playlistDuplicateMessage(count, "Test Playlist", partial = true)
                assertTrue("$tag $count $message", "Test Playlist" in message)
            }
            assertFalse(tag, '%' in res.mixedDeleteMessage(2, 7))
        }
    }

    @Test
    fun mixedDeletionFormatsFolderCountBeforeFileCount() {
        for (locale in listOf(Locale.US, Locale.CHINA, Locale.TAIWAN)) {
            val text = resources(locale).mixedDeleteMessage(2, 7)
            assertFalse(text, '%' in text)
            assertTrue(text, text.indexOf('2') >= 0 && text.indexOf('7') > text.indexOf('2'))
            if (locale == Locale.CHINA) assertTrue(text, "2 个文件夹" in text && "7 个文件" in text)
            if (locale == Locale.TAIWAN) assertTrue(text, "2 個資料夾" in text && "7 個檔案" in text)
        }
    }
}
