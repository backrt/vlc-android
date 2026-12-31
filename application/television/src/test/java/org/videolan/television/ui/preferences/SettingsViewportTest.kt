package org.videolan.television.ui.preferences

import android.app.Activity
import android.app.Application
import android.content.res.Configuration
import android.graphics.Rect
import android.os.Looper
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.TextClock
import android.widget.TextView
import androidx.core.view.descendants
import java.util.Locale
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.videolan.television.ui.nativeview.CinemaNativeRow
import org.videolan.television.ui.nativeview.CinemaNativeRowsView
import org.videolan.television.ui.nativeview.CinemaVerticalSelection
import org.videolan.television.ui.nativeview.dp
import org.videolan.vlc.R
import org.videolan.vlc.gui.tv.infuse.InfuseRowAppearance
import org.videolan.vlc.gui.tv.infuse.TvTheme
import org.videolan.vlc.gui.tv.infuse.TvThemeManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE, application = Application::class, qualifiers = "w960dp-h540dp-land-xhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
class SettingsViewportTest {
    @Test
    fun generalHasTwelveDpBetweenRowsOnTheFirstLayoutInBothThemes() = inBothThemes { page ->
        val rows = listOf(
            CinemaNativeRow("library", "Media library", heading = true),
            CinemaNativeRow(KEY_ACTION_DIRECTORIES, "Media library folders"),
            CinemaNativeRow(PosterSettingKey.Sidecars, "Local sidecar posters and NFO", checked = true),
            CinemaNativeRow(PosterSettingKey.Online, "Automatically scrape posters online", checked = false),
            CinemaNativeRow(PosterSettingKey.WifiOnly, "Scrape only on Wi-Fi", checked = true, enabled = false),
        )
        // Submit before the first measure. Do not idle, rebind, switch categories or scroll.
        page.searchPane.visibility = View.GONE
        page.detail.update(rows, CinemaVerticalSelection())
        page.layoutAt(960)
        val views = rows.indices.map { page.detail.row(it) }
        views.zipWithNext().forEach { (above, below) ->
            assertEquals(page.context.dp(12), below.top - above.bottom)
            assertEquals(page.context.dp(488), below.width)
            assertEquals(page.context.dp(68), below.height)
        }
        assertEquals(0, page.detail.itemDecorationCount)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun cardsAndSearchAlignWithHeaderAndKeepCategoryLabelsIntact() = inBothThemes { page ->
        val context = page.context
        val categories = listOf(Locale.US, Locale.CHINA, Locale.TAIWAN).flatMap { locale ->
            val config = Configuration(context.resources.configuration).apply { setLocale(locale) }
            val localized = context.createConfigurationContext(config)
            listOf(R.string.parental_control, R.string.remote_access).map { id ->
                CinemaNativeRow("$locale-$id", categoryLabel(localized, id), icon = R.drawable.ic_settings, category = true)
            }
        }
        page.sidebar.update(categories, CinemaVerticalSelection())
        page.detail.update(listOf(CinemaNativeRow("detail", "Setting", checked = true)), CinemaVerticalSelection())
        page.results.update(listOf(CinemaNativeRow("match", "Result")), CinemaVerticalSelection())
        page.empty.visibility = View.GONE
        val clock = page.descendants.filterIsInstance<TextClock>().single()

        for (widthDp in listOf(960, 640, 480, 1280)) {
            page.detail.visibility = View.VISIBLE
            page.searchPane.visibility = View.GONE
            page.layoutAt(widthDp)
            val left = page.boundsOf(page.sidebar.row(0))
            val right = page.boundsOf(page.detail.row(0))
            val total = right.right - left.left
            if (widthDp == 960) {
                assertTrue(total.toFloat() / page.width in 0.74f..0.78f)
                assertEquals(context.dp(112), left.left)
                assertEquals(context.dp(488), right.width())
            }
            assertEquals(context.dp(minOf(736, widthDp - 32)), total)
            assertEquals(left.left, page.width - right.right)
            assertEquals(left.left, page.boundsOf(page.back).left)
            assertEquals(right.right, page.boundsOf(clock).right)
            assertEquals(context.dp(216), left.width())
            assertEquals(context.dp(32), right.left - left.right)
            assertTrue(right.width() >= context.dp(200))
            assertTrue(page.boundsOf(page.sidebar).left >= 0)
            assertTrue(page.boundsOf(page.detail).right <= page.width)

            categories.forEachIndexed { index, category ->
                val row = page.sidebar.row(index) as ViewGroup
                val label = row.descendants.filterIsInstance<TextView>().single { it.text == category.title }
                assertEquals(category.title, 1, label.lineCount)
                assertEquals(category.title, 0, label.layout.getEllipsisCount(0))
                assertEquals(category.title, category.title.length, label.layout.getLineEnd(0))
                assertTrue(category.title, label.paint.measureText(category.title) <= label.width)
            }

            page.detail.visibility = View.GONE
            page.searchPane.visibility = View.VISIBLE
            page.layoutAt(widthDp)
            val field = page.boundsOf(page.searchField)
            val result = page.boundsOf(page.results.row(0))
            assertEquals(right.left, field.left)
            assertEquals(right.top, field.top)
            assertEquals(right.right, field.right)
            assertEquals(right.left, result.left)
            assertEquals(right.right, result.right)
        }
    }

    @Test
    fun categoriesStayBelowHeader() = checkViewport(50) { it.sidebar }

    @Test
    fun detailRowsStayBelowHeader() = checkViewport(68) { it.detail }

    @Test
    fun searchResultsStayBelowHeader() = checkViewport(58) { it.results }

    private fun checkViewport(rowHeight: Int, pane: (SettingsLayout) -> CinemaNativeRowsView) = inBothThemes { page ->
        val activity = page.context as Activity
        val grid = pane(page)
        val sidebar = grid === page.sidebar
        page.detail.visibility = if (grid === page.results) View.GONE else View.VISIBLE
        page.searchPane.visibility = if (grid === page.results) View.VISIBLE else View.GONE
        page.empty.visibility = View.GONE
        activity.setContentView(page, FrameLayout.LayoutParams(activity.dp(960), activity.dp(540)))
        fun frames() = shadowOf(Looper.getMainLooper()).idleFor(500, TimeUnit.MILLISECONDS)
        frames()
        val rows = List(24) { CinemaNativeRow(it.toString(), "Row $it", category = sidebar) }
        val selection = CinemaVerticalSelection()
        grid.update(rows, selection)
        frames()
        for (index in listOf(0, rows.lastIndex, 0)) {
            selection.select(rows[index].key, index)
            frames()
            assertTrue(selection.requestFocus())
            frames()
            val row = grid.row(index)
            assertTrue(row.hasFocus())
            assertTrue(page.boundsOf(grid).top >= page.boundsOf(page.back.parent as View).bottom)
            assertTrue(grid.clipChildren)
            assertTrue(grid.clipToOutline)
            assertSame(ViewOutlineProvider.BOUNDS, grid.outlineProvider)
            assertFalse(grid.clipToPadding)
            assertEquals(activity.dp(16), grid.paddingStart)
            assertEquals(activity.dp(16), grid.paddingEnd)
            assertEquals(activity.dp(10), grid.paddingTop)
            assertEquals(activity.dp(36), grid.paddingBottom)
            assertEquals(activity.dp(rowHeight), row.height)
            val expansion = (InfuseRowAppearance.scale(sidebar) - 1f) / 2
            val ring = activity.dp(2.5f + 4f) // Proposal B gap and full stroke, outside the scaled card.
            assertTrue(row.width * expansion + ring < minOf(row.left, grid.width - row.right))
            assertTrue(row.height * expansion + ring < minOf(row.top, grid.height - row.bottom))
        }
    }

    private fun SettingsLayout.layoutAt(widthDp: Int) {
        measure(MeasureSpec.makeMeasureSpec(context.dp(widthDp), MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(context.dp(540), MeasureSpec.EXACTLY))
        layout(0, 0, measuredWidth, measuredHeight)
    }

    private fun SettingsLayout.boundsOf(child: View) = Rect(0, 0, child.width, child.height).also {
        offsetDescendantRectToMyCoords(child, it)
    }

    private fun CinemaNativeRowsView.row(index: Int) = requireNotNull(findViewHolderForAdapterPosition(index)).itemView

    private fun inBothThemes(check: (SettingsLayout) -> Unit) {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = controller.get()
        val prefs = TvThemeManager.preferences(activity)
        val original = TvThemeManager.read(prefs)
        try {
            controller.windowFocusChanged(true)
            for (theme in TvTheme.entries) {
                TvThemeManager.setTheme(prefs, theme)
                val page = SettingsLayout(activity)
                try {
                    check(page)
                } finally {
                    page.release()
                }
            }
        } finally {
            TvThemeManager.setTheme(prefs, original)
            controller.pause().stop().destroy()
        }
    }
}
