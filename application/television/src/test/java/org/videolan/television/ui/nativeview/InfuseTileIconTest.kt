package org.videolan.television.ui.nativeview

import android.app.Application
import android.graphics.drawable.VectorDrawable
import android.widget.ImageView
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.videolan.television.R
import org.xmlpull.v1.XmlPullParser

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE, application = Application::class)
class InfuseTileIconTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val icons = listOf(
        R.drawable.ic_infuse_tile_all_media, R.drawable.ic_infuse_tile_movies,
        R.drawable.ic_infuse_tile_files_nas, R.drawable.ic_infuse_tile_music, R.drawable.ic_infuse_tile_streams,
    )

    @Test
    fun eachHomeIconInflatesNativelyWithTheApi23DefaultWindingRule() {
        assertEquals(icons, homeFavoriteTiles.map { it.icon })
        for (res in icons) {
            val vector = context.getDrawable(res)
            assertTrue(vector is VectorDrawable)
            assertEquals(context.dp(48), vector!!.intrinsicWidth)
            assertEquals(vector.intrinsicWidth, vector.intrinsicHeight)
            val android = "http://schemas.android.com/apk/res/android"
            context.resources.getXml(res).use { xml ->
                var paths = 0
                while (xml.next() != XmlPullParser.END_DOCUMENT) {
                    if (xml.eventType != XmlPullParser.START_TAG) continue
                    if (xml.name == "vector") {
                        assertEquals(48f, xml.getAttributeFloatValue(android, "viewportWidth", 0f), 0f)
                        assertEquals(48f, xml.getAttributeFloatValue(android, "viewportHeight", 0f), 0f)
                    } else if (xml.name == "path") {
                        paths++
                        assertNull(xml.getAttributeValue(android, "fillType"))
                        assertTrue(!xml.getAttributeValue(android, "pathData").isNullOrEmpty())
                    }
                }
                assertTrue(paths >= 2)
            }
        }
    }

    @Test
    fun favoritesAndViewAllUseTheUntintedArtworkWithoutAnIconFrame() {
        val tile = InfuseFavoriteTileView(context)
        val icon = tile.getChildAt(0) as ImageView
        val cards = homeFavoriteTiles.map {
            CinemaShelfCard(it.section.name, "Title", 214f, it.icon, tilePreset = it.preset)
        }
        for (card in cards + HomeLibraryCategory.entries.map { it.viewAllCard("See all", cards.first()) }) {
            assertTrue(card.icon in icons)
            tile.bind(card, 0)
            assertEquals(context.dp(34), icon.layoutParams.width)
            assertEquals(icon.layoutParams.width, icon.layoutParams.height)
            assertTrue(icon.drawable is VectorDrawable)
            assertNull(icon.imageTintList)
            assertNull(icon.background)
            assertNull(icon.foreground)
        }
    }
}
