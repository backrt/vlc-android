package org.videolan.television.ui.compose.composable.lists

import android.content.Context
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.recyclerview.widget.RecyclerView
import kotlin.math.roundToInt
import org.videolan.television.metadata.MediaArtwork
import org.videolan.television.ui.compose.theme.CinemaTextPrimary

internal data class CinemaNativeShelf(
    val key: String,
    val title: String,
    val cards: List<CinemaShelfCard>,
    val artworkHeight: Dp,
    val loadArtwork: suspend (CinemaShelfCard) -> MediaArtwork? = { null },
    val onFocus: (String, Boolean) -> Unit = { _, _ -> },
    val onOptions: (String, Int) -> Boolean = { _, _ -> false },
    val onDetails: (String, Boolean) -> Boolean = { _, _ -> false },
    val onTitleClick: (() -> Unit)? = null,
    val onOpen: (String) -> Unit,
) {
    fun sameContent(other: CinemaNativeShelf) =
        title == other.title && cards == other.cards && artworkHeight == other.artworkHeight &&
            (onTitleClick != null) == (other.onTitleClick != null)
}

internal class CinemaShelvesMemory {
    val vertical = CinemaVerticalSelection()
    val horizontal = mutableMapOf<String, CinemaShelfSelection>()
    var scrolling by mutableStateOf(false)
    var lastMotion by mutableStateOf(0L)
    val horizontalScrolling get() = horizontal.values.any { it.isScrollInProgress }
    val lastHorizontalMotion get() = horizontal.values.maxOfOrNull { it.lastHorizontalActivity } ?: 0L

    fun enter(firstCard: Boolean = false): Boolean {
        val view = vertical.view as? CinemaShelvesView ?: return false
        return view.enterShelf(firstCard)
    }
}

@Composable
internal fun rememberCinemaShelvesMemory(): CinemaShelvesMemory = rememberSaveable(
    saver = listSaver(
        save = { state ->
            buildList<Any> {
                add(state.vertical.memory.key.orEmpty())
                add(state.vertical.memory.position)
                state.horizontal.forEach { (lane, selection) ->
                    add(lane)
                    add(selection.key)
                    add(selection.position)
                }
            }
        },
        restore = { saved ->
            CinemaShelvesMemory().apply {
                vertical.memory.key = (saved[0] as String).ifEmpty { null }
                vertical.memory.position = saved[1] as Int
                for (index in 2 until saved.size step 3) {
                    horizontal[saved[index] as String] = CinemaShelfSelection(saved[index + 1] as String, saved[index + 2] as Int)
                }
            }
        },
    ),
) { CinemaShelvesMemory() }

private class CinemaShelfRow(context: Context) : LinearLayout(context) {
    val title = TextView(context).apply {
        setTextColor(CinemaTextPrimary.toArgb())
        textSize = 21f
        includeFontPadding = false
        maxLines = 1
        if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
    }
    val grid = CinemaGridView(context)
    var shelfKey: String? = null

    init {
        orientation = VERTICAL
        clipChildren = false
        clipToPadding = false
        grid.itemAnimator = null
        addView(title)
        addView(grid, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }
}

private class CinemaShelfRowHolder(val row: CinemaShelfRow) : RecyclerView.ViewHolder(row)

private class CinemaShelvesView(context: Context) : CinemaVerticalView<CinemaNativeShelf>(
    context, CinemaNativeShelf::key, CinemaNativeShelf::sameContent,
) {
    var memory: CinemaShelvesMemory? = null
    var inset = 0.dp
    var rowWidth = 0
    var shelvesEnabled = false
    @Volatile private var latest = emptyMap<String, CinemaNativeShelf>()
    private var submittedShelves = emptyList<CinemaNativeShelf>()
    private var firstCardOnEntry = false

    fun enterShelf(firstCard: Boolean): Boolean {
        firstCardOnEntry = firstCard
        return enterRemembered()
    }
    var dockFocus: () -> Boolean = { false }

    init {
        setRecycledViewPool(RecyclerView.RecycledViewPool().apply { setMaxRecycledViews(0, 6) })
        addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                memory?.scrolling = newState != SCROLL_STATE_IDLE
                memory?.lastMotion = SystemClock.uptimeMillis()
            }

            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (dy != 0) memory?.lastMotion = SystemClock.uptimeMillis()
            }
        })
    }

    fun setShelves(shelves: List<CinemaNativeShelf>, nextInset: Dp, width: Int, enabled: Boolean): List<CinemaNativeShelf> {
        latest = shelves.associateBy(CinemaNativeShelf::key)
        val changed = inset != nextInset || rowWidth != width || shelvesEnabled != enabled
        inset = nextInset
        rowWidth = width
        shelvesEnabled = enabled
        if (changed) dimensionsChanged()
        if (shelves.size != submittedShelves.size || shelves.indices.any { index ->
                val prior = submittedShelves[index]
                val next = shelves[index]
                prior.key != next.key || !prior.sameContent(next)
            }
        ) submittedShelves = shelves
        return submittedShelves
    }

    override fun viewType(item: CinemaNativeShelf) = 0

    override fun createHolder(parent: ViewGroup, type: Int): RecyclerView.ViewHolder =
        CinemaShelfRowHolder(CinemaShelfRow(parent.context).apply {
            layoutParams = parent.cinemaChildParams(rowWidth, ViewGroup.LayoutParams.WRAP_CONTENT)
        })

    override fun bindHolder(holder: RecyclerView.ViewHolder, item: CinemaNativeShelf, position: Int) {
        val row = (holder as CinemaShelfRowHolder).row
        val state = memory ?: return
        if (row.shelfKey != item.key) row.grid.reset()
        row.shelfKey = item.key
        val shelfSelection = state.horizontal.getOrPut(item.key) { CinemaShelfSelection() }
        val titleAction = item.onTitleClick != null
        row.title.text = if (titleAction) "${item.title} ›" else item.title
        row.title.visibility = if (item.title.isEmpty()) View.GONE else View.VISIBLE
        row.title.setPaddingRelative(px(inset), px(3.dp), px(inset), px(3.dp))
        row.title.background = if (titleAction) cinemaNativeFocusBackground(row.context) else null
        row.title.setOnClickListener(if (titleAction) View.OnClickListener { latest[item.key]?.onTitleClick?.invoke() } else null)
        row.title.isFocusable = titleAction
        row.title.isClickable = titleAction
        row.grid.visibility = if (item.cards.isEmpty()) View.GONE else View.VISIBLE
        val device = item.cards.firstOrNull()?.device != null
        val artworkHeight = item.artworkHeight
        val cardHeight = if (device) 104.dp else artworkHeight + 28.dp + if (item.cards.any { it.detail != null }) 16.dp else 0.dp
        val railHeight = px(cardHeight + 22.dp)
        if (row.grid.layoutParams.height != railHeight || row.layoutParams.width != rowWidth) {
            row.grid.layoutParams.height = railHeight
            row.layoutParams.width = rowWidth
            row.requestLayout()
        }
        row.grid.moveUp = {
            if (row.title.isFocusable) row.title.requestFocus() else moveShelf(item.key, -1)
        }
        row.grid.moveDown = { moveShelf(item.key, 1) }
        row.grid.movePastEnd = { dockFocus() }
        row.grid.onCardFocus = { key, focused -> latest[item.key]?.onFocus?.invoke(key, focused) }
        row.grid.onCardClick = { key -> latest[item.key]?.onOpen?.invoke(key) }
        row.grid.onCardOptions = { key, index -> latest[item.key]?.onOptions?.invoke(key, index) == true }
        row.grid.onCardDetails = { key, released -> latest[item.key]?.onDetails?.invoke(key, released) == true }
        row.grid.artwork = { card -> latest[item.key]?.loadArtwork?.invoke(card) }
        row.grid.updateFocusAvailability(shelvesEnabled, item.cards)
        row.grid.update(item.cards, shelfSelection, inset, 11.dp, if (device) 16.dp else 18.dp, artworkHeight, cardHeight)
    }

    private fun moveShelf(key: String, step: Int): Boolean {
        val from = entries.indexOfFirst { it.key == key }
        return if (from < 0) true else moveDirection(from, step)
    }

    private fun moveDirection(from: Int, step: Int): Boolean {
        val next = from + step
        return when {
            next < 0 -> onTop()
            next >= entries.size -> onBottom()
            else -> moveTo(next)
        }
    }

    override fun handleDirection(index: Int, key: Int): Boolean = when (key) {
        KeyEvent.KEYCODE_DPAD_UP -> if (index >= 0) {
            val row = layoutManager?.findViewByPosition(index) as? CinemaShelfRow
            if (row?.title?.isFocusable == true && row.grid.hasFocus()) row.title.requestFocus()
            else moveDirection(index, -1)
        } else onTop()
        KeyEvent.KEYCODE_DPAD_DOWN -> if (index >= 0) {
            val row = layoutManager?.findViewByPosition(index) as? CinemaShelfRow
            if (row?.title?.isFocused == true && row.grid.visibility == View.VISIBLE) row.grid.restoreSelectedCardFocus()
            else moveDirection(index, 1)
        } else onBottom()
        else -> false
    }

    override fun focusItem(position: Int): Boolean {
        val row = layoutManager?.findViewByPosition(position) as? CinemaShelfRow ?: return false
        val focused = if (row.title.isFocusable && !firstCardOnEntry) row.title.requestFocus()
            else row.grid.restoreSelectedCardFocus(firstCardOnEntry) ||
                (row.grid.visibility == View.GONE && row.title.requestFocus())
        if (focused) firstCardOnEntry = false
        return focused
    }

    override fun recycleHolder(holder: RecyclerView.ViewHolder) {
        val row = (holder as CinemaShelfRowHolder).row
        if (row.title.hasFocus()) row.title.clearCinemaFocus()
        row.grid.reset()
        row.shelfKey = null
    }

    override fun disarmFocus(restoreFocus: Boolean) {
        super.disarmFocus(restoreFocus)
        for (index in 0 until childCount) (getChildAt(index) as? CinemaShelfRow)?.grid?.disarmFocus(false)
        memory?.scrolling = false
    }

    private fun px(dp: Dp) = (dp.value * resources.displayMetrics.density).roundToInt()

    fun configureWidth(width: Dp, bottom: Dp) = configure(1, px(width), 0, px(8.dp), 0, 0, px(bottom))
    fun widthPx(width: Dp) = px(width)
}

@Composable
internal fun LeanbackVerticalShelves(
    shelves: List<CinemaNativeShelf>,
    memory: CinemaShelvesMemory,
    horizontalInset: Dp,
    bottomInset: Dp,
    modifier: Modifier = Modifier,
    onFocus: (Boolean) -> Unit,
    onUp: () -> Boolean,
    fallback: () -> Boolean = onUp,
) {
    val attachment = remember { CinemaVerticalAttachment() }
    val enabled = LocalCinemaShelfFocusEnabled.current
    val end = LocalCinemaShelfEndFocus.current
    BoxWithConstraints(modifier.then(CinemaVerticalBoundary(attachment))) {
        val width = maxWidth
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = ::CinemaShelvesView,
            onReset = { it.reset() },
            onRelease = { it.release() },
            update = { view ->
                view.memory = memory
                view.onTop = onUp
                view.fallback = fallback
                view.onGridFocus = onFocus
                view.onBottom = { true }
                view.dockFocus = { end?.requestFocus() == true }
                view.configureWidth(width, bottomInset)
                val stableShelves = view.setShelves(shelves, horizontalInset, view.widthPx(width), enabled)
                view.update(stableShelves, memory.vertical, attachment, enabled)
            },
        )
    }
}
