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
import androidx.recyclerview.widget.RecyclerView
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

    @Test
    fun clippedRowScrollsOverMultipleFramesInBothDirections() {
        val screen = Screen()
        val grid = screen.grid
        val row = requireNotNull(grid.findViewHolderForAdapterPosition(1)).itemView
        grid.layoutParams = grid.layoutParams.apply { height = row.bottom - 24 }
        screen.frames()
        assertEquals(24, row.bottom - grid.height)
        // One idleFor() can drain several Choreographer callbacks on API 28.
        val samples = mutableListOf<Int>()
        grid.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (dy != 0) samples += row.top
            }
        })
        for (key in listOf(DOWN, UP)) {
            samples.clear()
            val start = row.top
            screen.dispatch(key)
            assertEquals("no synchronous displacement", start, row.top)
            assertEquals(RecyclerView.SCROLL_STATE_SETTLING, grid.scrollState)
            screen.frames()
            assertTrue("expected intermediate positions: $samples", samples.distinct().size > 2)
            assertTrue(samples.zipWithNext().all { (a, b) -> if (key == DOWN) a > b else a < b })
            assertTrue(if (key == DOWN) row.top < start else row.top > start)
            assertEquals(RecyclerView.SCROLL_STATE_IDLE, grid.scrollState)
            screen.assertCard(if (key == DOWN) 1 else 0, 0)
        }
    }

    @Test
    fun rapidPressesAndHeldRepeatsAdvanceThePendingRowWithoutRebound() {
        val screen = Screen()
        for (key in listOf(DOWN, UP)) {
            repeat(4) { step ->
                screen.dispatch(key, repeat = if (key == UP) step else 0, release = key == DOWN || step == 3)
                assertEquals(if (key == DOWN) step + 1 else 3 - step, screen.grid.logicalTargetRow)
            }
            screen.frames()
            screen.assertCard(if (key == DOWN) 4 else 0, 0)
            assertEquals(RecyclerView.SCROLL_STATE_IDLE, screen.grid.scrollState)
        }
        screen.press(UP, -1)
        screen.press(DOWN, 0)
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
            repeat(60) { looper.idleFor(16, TimeUnit.MILLISECONDS) }
        }

        fun dispatch(code: Int, repeat: Int = 0, release: Boolean = true) {
            grid.onUserNavigated()
            if (!root.dispatchKeyEvent(KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN, code, repeat))) {
                // ViewRootImpl performs native directional focus search after an unhandled key.
                assertTrue(code == RIGHT || code == LEFT)
                val direction = if (code == RIGHT) View.FOCUS_RIGHT else View.FOCUS_LEFT
                root.findFocus().focusSearch(direction)?.requestFocus(direction)
            }
            if (release) root.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        }

        fun press(code: Int, row: Int, column: Int = 0) {
            dispatch(code)
            frames()
            if (row == -1) assertSame(toolbar, root.findFocus()) else assertCard(row, column)
        }

        fun assertCard(row: Int, column: Int) {
            val focus = requireNotNull(root.findFocus())
            val actual = grid.findContainingViewHolder(focus)?.bindingAdapterPosition
            val lane = root.focusedCinemaGrid()
            assertEquals("focused $focus", row, actual)
            assertTrue(focus is CinemaShelfCardView)
            assertEquals(column, lane?.findContainingViewHolder(focus)?.bindingAdapterPosition)
            assertEquals(row, grid.selectedPosition)
            assertEquals(column, lane?.selectedPosition)
        }
    }
}
