package org.videolan.vlc.gui.browser

import android.app.Application
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import androidx.fragment.app.FragmentActivity
import androidx.recyclerview.widget.RecyclerView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.videolan.vlc.gui.applyTvDocumentList

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "w960dp-h540dp-land-xhdpi", manifest = Config.NONE, application = Application::class)
class TvStorageFocusTest {
    private val activity = Robolectric.buildActivity(FragmentActivity::class.java).setup().get()

    @Test
    fun navigationKeepsTheBreadcrumbGuttersInsideTheScrollViewport() {
        val navigation = TvStorageNavigation(activity, activity.supportFragmentManager, "Storage", {}) {}
        navigation.showPath("Folder")
        navigation.measure(View.MeasureSpec.makeMeasureSpec(activity.storagePx(864), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        navigation.layout(0, 0, navigation.measuredWidth, navigation.measuredHeight)
        val actions = navigation.getChildAt(0) as LinearLayout
        val scroll = actions.getChildAt(1) as HorizontalScrollView
        val trail = scroll.getChildAt(0) as LinearLayout
        for (group in listOf(navigation, actions, trail)) {
            assertFalse(group.clipChildren)
            assertFalse(group.clipToPadding)
        }
        assertTrue(scroll.clipChildren && scroll.clipToOutline)
        assertFalse(scroll.clipToPadding)
        assertEquals(activity.storagePx(10), trail.paddingStart)
        assertEquals(activity.storagePx(10), trail.paddingEnd)
        val pill = trail.getChildAt(0)
        assertEquals(activity.storagePx(4), pill.top)
        assertEquals(activity.storagePx(4), scroll.height - pill.bottom)
    }

    @Test
    fun storageAndDocumentListsKeepBothGuttersAndPreserveDocumentFooters() {
        val storage = RecyclerView(activity).apply { repeat(2) { applyTvStorageList() } }
        val authors = RecyclerView(activity).apply {
            setPadding(0, 0, 0, activity.storagePx(54))
            applyTvDocumentList()
        }
        for (list in listOf(storage, authors)) {
            assertTrue(list.clipChildren && list.clipToOutline)
            assertFalse(list.clipToPadding)
            assertEquals(activity.storagePx(12), list.paddingStart)
            assertEquals(activity.storagePx(12), list.paddingEnd)
            assertEquals(activity.storagePx(8), list.paddingTop)
        }
        assertEquals(activity.storagePx(8), storage.paddingBottom)
        assertEquals(activity.storagePx(54), authors.paddingBottom)
    }
}
