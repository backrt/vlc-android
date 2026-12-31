package org.videolan.television.ui.nativeview

import android.app.Application
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.VectorDrawable
import android.view.View
import androidx.test.core.app.ApplicationProvider
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.videolan.television.ui.TvRoute
import org.videolan.vlc.gui.tv.infuse.TvTheme
import org.videolan.vlc.gui.tv.infuse.TvThemeManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE, application = Application::class, qualifiers = "mdpi")
class TvMainHeadingTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val prefs = TvThemeManager.preferences(context)

    @After fun clearTheme() { prefs.edit().remove(TvThemeManager.KEY).commit() }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun theHomeMarkIsBorderlessMonochromeAndCannotReceiveRemoteFocus() {
        for (theme in TvTheme.entries) {
            TvThemeManager.setTheme(prefs, theme)
            val ink = if (theme == TvTheme.LIGHT) 0xFF0F172A.toInt() else 0xFFF5F7FA.toInt()
            val heading = TvMainHeading(context).apply { bind(TvRoute.Home) }
            assertEquals(View.VISIBLE, heading.visibility)
            assertFalse(heading.isFocusable || heading.isClickable || heading.requestFocus())
            assertNull(heading.background)
            assertEquals(0f, heading.elevation, 0f)
            assertEquals(ink, heading.currentTextColor)
            assertEquals(ink, heading.compoundDrawableTintList!!.defaultColor)
            assertEquals(10, heading.compoundDrawablePadding)
            val icon = heading.compoundDrawablesRelative[0]
            assertTrue(icon is VectorDrawable)
            assertEquals(25, icon.bounds.height())
            // TextView resolves its relative drawable and applies its tint during layout.
            heading.measure(View.MeasureSpec.makeMeasureSpec(320, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(46, View.MeasureSpec.EXACTLY))
            heading.layout(0, 0, heading.measuredWidth, heading.measuredHeight)
            val image = Bitmap.createBitmap(icon.bounds.width(), heading.height, Bitmap.Config.ARGB_8888)
            heading.draw(Canvas(image))
            val pixels = IntArray(image.width * image.height)
            image.getPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
            assertTrue(pixels.any { it == ink })
            assertTrue(pixels.filter { Color.alpha(it) == 255 }.all { it == ink })
            val top = (heading.height - icon.bounds.height()) / 2
            assertEquals(Color.TRANSPARENT, image.getPixel(image.width - 1, top))
            assertEquals(Color.TRANSPARENT, image.getPixel(image.width - 1, top + icon.bounds.height() - 1))
        }
    }

    @Test
    fun theLocalizedWordmarkReplacesOnlyTheRootTitleAndReturnsAfterNavigation() {
        for ((locale, brand) in listOf(Locale.US to "VLC Community", Locale.CHINA to "VLC 社区版", Locale.TAIWAN to "VLC 社區版")) {
            val config = Configuration(context.resources.configuration).apply { setLocale(locale) }
            val localized = context.createConfigurationContext(config)
            val heading = TvMainHeading(localized)
            for (route in TvRoute.entries.filter { it.showsHomeButton }) {
                heading.bind(route)
                assertNull(heading.compoundDrawablesRelative[0])
                assertEquals(localized.getString(route.titleRes), heading.text.toString())
                heading.bind(TvRoute.Home)
                assertTrue(heading.compoundDrawablesRelative[0] is VectorDrawable)
                assertEquals(brand, heading.text.toString())
            }
        }
    }
}
