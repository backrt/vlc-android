package org.videolan.television.ui.nativeview

import android.app.Activity
import android.app.Application
import android.os.Looper
import android.view.KeyEvent
import android.view.KeyEvent.KEYCODE_DPAD_DOWN as DOWN
import android.view.KeyEvent.KEYCODE_DPAD_LEFT as LEFT
import android.view.KeyEvent.KEYCODE_DPAD_RIGHT as RIGHT
import android.view.KeyEvent.KEYCODE_DPAD_UP as UP
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.videolan.television.ui.TvRoute

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "w960dp-h540dp-land-xhdpi", manifest = Config.NONE, application = Application::class)
@LooperMode(LooperMode.Mode.PAUSED)
class HomeGridFocusTest {
    @Test
    fun lastFavoriteToSingleAlbumAndBackThroughEveryRow() {
        val screen = Screen()
        screen.assertCard(0, 0)
        screen.press(DOWN, 1, 0)
        for (column in 1..4) screen.press(RIGHT, 1, column)
        screen.press(DOWN, 2, 0)
        screen.press(DOWN, 3, 0)
        screen.press(DOWN, 4, 0)
        screen.press(UP, 3, 0)
        screen.press(UP, 2, 0)
        screen.press(UP, 1, 4)
        screen.press(UP, 0, 0)
        screen.press(DOWN, 1, 4)
        screen.press(DOWN, 2, 0)
        screen.press(DOWN, 3, 0)
        screen.press(DOWN, 4, 0)
        screen.press(UP, 3, 0)
        screen.press(UP, 2, 0)
        screen.press(UP, 1, 4)
        screen.press(UP, 0, 0)
        screen.press(UP, -1)
        screen.press(DOWN, 0, 0)
    }

    private class Screen(val route: TvRoute = TvRoute.Home, albums: Int = 1) {
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        val activity = controller.get()
        val toolbar = View(activity).apply { isFocusable = true }
        val grid = HomeGridView(activity, CinemaShelvesMemory(), toolbar::requestFocus, { false }, route == TvRoute.AllLibrary)
        val root = FrameLayout(activity)
        val looper = shadowOf(Looper.getMainLooper())
        val rows: List<HomeShelf>

        init {
            fun shelf(key: String, cards: List<CinemaShelfCard>, height: Float = 0f) =
                HomeShelf(CinemaNativeShelf(key, key, cards, height) {})
            fun video(key: String, count: Int) = shelf(key, List(count) { index ->
                CinemaShelfCard("film-$index", "Film $index", if (key == HomeUpNext) 316f else 177f,
                    android.R.drawable.ic_media_play, detail = if (key == HomeUpNext) "2026" else null, wideArtwork = true, upNext = key == HomeUpNext)
            })
            val favorites = shelf(HomeFavorites, homeFavoriteTiles.map { tile ->
                CinemaShelfCard(tile.section.name, tile.section.name, 214f, tile.icon, tilePreset = tile.preset)
            })
            val music = shelf("music", List(albums) {
                CinemaShelfCard("album-$it", "Nocturne Sessions", 120f, android.R.drawable.ic_media_play, detail = "Artist")
            }, 120f)
            rows = route.homeShelves(video(HomeUpNext, 3), favorites, listOf(video(HomeRecent, 3), video("video", 3), music))
            toolbar.setOnKeyListener { _, code, event ->
                code == DOWN && (event.action == KeyEvent.ACTION_UP || grid.focusFirst())
            }
            root.addView(toolbar, FrameLayout.LayoutParams(76, 76))
            root.addView(grid, FrameLayout.LayoutParams(-1, -1).apply {
                topMargin = activity.dp(60 + route.contentTopGapDp())
                bottomMargin = activity.dp(8)
            })
            activity.setContentView(root, FrameLayout.LayoutParams(1920, 1080))
            controller.windowFocusChanged(true)
            grid.submit(rows, ready = true)
            if (route == TvRoute.AllLibrary) grid.restoreShelf()
            frames()
            assertEquals(1920, root.width)
            assertEquals(1080, root.height)
        }

        fun frames() {
            repeat(24) { looper.idleFor(16, TimeUnit.MILLISECONDS) }
        }

        fun press(code: Int, row: Int, column: Int = 0) {
            fun showState(msg: String) {
                val target = grid.findViewHolderForAdapterPosition(row)?.itemView as? LinearLayout
                val g = target?.getChildAt(1) as? CinemaGridView
                val v = g?.findViewHolderForAdapterPosition(column)?.itemView
                val pending = HomeGridView::class.java.getDeclaredField("pendingFocus").apply { isAccessible = true }.get(grid)
                println("$msg $code -> $row.$column: focus=${root.findFocus()}, pending=$pending, vsel=${grid.selectedPosition} hsel=${g?.selectedPosition} row=${target?.top}..${target?.bottom}, upd=${grid.hasPendingAdapterUpdates()}/${g?.hasPendingAdapterUpdates()} request=${grid.isLayoutRequested}/${g?.isLayoutRequested}/${v?.isLayoutRequested} shown=${v?.isShown} laid=${v?.isLaidOut} enabled=${v?.isEnabled} focusable=${v?.isFocusable} desc=${g?.descendantFocusability} window=${grid.hasWindowFocus()}")
            }
            if (row>=0) showState("before")
            grid.onUserNavigated()
            if (!root.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))) {
                // ViewRootImpl performs native directional focus search after an unhandled key.
                assertTrue(code == RIGHT || code == LEFT)
                val direction = if (code == RIGHT) View.FOCUS_RIGHT else View.FOCUS_LEFT
                root.findFocus().focusSearch(direction)?.requestFocus(direction)
            }
            root.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
            looper.idle()
            if (row>=0) showState("idle")
            frames()
            if (row>=0) showState("after")
            if (row == -1) assertSame(toolbar, root.findFocus()) else assertCard(row, column)
        }

        fun assertCard(row: Int, column: Int) {
            val focus = requireNotNull(root.findFocus())
            val actual = grid.findContainingViewHolder(focus)?.bindingAdapterPosition
            val lane = root.focusedCinemaGrid()
            println("row=$actual column=${lane?.findContainingViewHolder(focus)?.bindingAdapterPosition} selected=${grid.selectedPosition}/${lane?.selectedPosition}, focus=$focus")
            assertEquals("focused $focus", row, actual)
            assertTrue(focus is CinemaShelfCardView)
            assertEquals(column, lane?.findContainingViewHolder(focus)?.bindingAdapterPosition)
            assertEquals(row, grid.selectedPosition)
            assertEquals(column, lane?.selectedPosition)
        }
    }
}
