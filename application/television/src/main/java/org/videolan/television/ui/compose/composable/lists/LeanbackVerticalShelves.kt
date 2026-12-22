package org.videolan.television.ui.compose.composable.lists

import android.content.Context
import android.os.SystemClock
import org.videolan.vlc.gui.view.TvEdgeBump
import org.videolan.vlc.gui.view.TvEdgeDirection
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
        return view.enterRemembered(firstItem = firstCard)
    }

    fun enterFirstCard(timeoutMillis: Long): CinemaFocusAttempt =
        vertical.view?.enterRememberedResult(firstItem = true, timeoutMillis = timeoutMillis)
            ?: CinemaFocusAttempt.Unavailable

    fun firstCardHasFocus(): Boolean = (vertical.view as? CinemaShelvesView)?.firstCardHasFocus() == true

    fun cancelPendingEntry() {
        vertical.view?.cancelPendingEntry()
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
    val grid = CinemaGridView(context, ownsVerticalNavigation = false)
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
    context, CinemaNativeShelf::key, CinemaNativeShelf::sameContent, alignToTop = true,
) {
    var memory: CinemaShelvesMemory? = null
    var inset = 0.dp
    var rowWidth = 0
    var shelvesEnabled = false
    var requireFirstCard = false
    @Volatile private var latest = emptyMap<String, CinemaNativeShelf>()
    private var submittedShelves = emptyList<CinemaNativeShelf>()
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

    fun firstCardHasFocus(): Boolean {
        val position = entries.indexOfFirst(::canEnterFirstItem)
        if (position == RecyclerView.NO_POSITION) return false
        val row = layoutManager?.findViewByPosition(position) as? CinemaShelfRow
        return row?.shelfKey == entries[position].key && row.grid.firstCardHasFocus()
    }

    override fun canEnterFirstItem(item: CinemaNativeShelf) = !requireFirstCard || item.cards.isNotEmpty()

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
        row.grid.onFocusLayoutChanged = ::retryPendingFocus
        row.grid.onCardFocus = { key, focused -> latest[item.key]?.onFocus?.invoke(key, focused) }
        row.grid.onCardClick = { key -> latest[item.key]?.onOpen?.invoke(key) }
        row.grid.onCardOptions = { key, index -> latest[item.key]?.onOptions?.invoke(key, index) == true }
        row.grid.onCardDetails = { key, released -> latest[item.key]?.onDetails?.invoke(key, released) == true }
        row.grid.artwork = { card -> latest[item.key]?.loadArtwork?.invoke(card) }
        row.grid.updateFocusAvailability(shelvesEnabled, item.cards)
        row.grid.update(item.cards, shelfSelection, inset, 11.dp, if (device) 16.dp else 18.dp, artworkHeight, cardHeight)
    }

    override fun handleDirection(index: Int, direction: TvEdgeDirection): Boolean {
        if (index !in entries.indices) return false
        val row = layoutManager?.findViewByPosition(index) as? CinemaShelfRow
        if (direction.horizontal) {
            // The inner grid owns horizontal movement whenever a card has focus.
            return row?.title?.isFocused == true && super.handleDirection(index, direction)
        }
        if (direction == TvEdgeDirection.Up) {
            if (row?.title?.isFocusable == true && row.grid.hasFocus() && row.title.requestCinemaNativeFocus()) return true
            if (index > 0) return moveTo(index - 1)
            return focusAbove()
        }
        if (row?.title?.isFocused == true && row.grid.visibility == View.VISIBLE &&
            row.grid.restoreSelectedCardFocus()
        ) return true
        if (index < entries.lastIndex) return moveTo(index + 1)
        return handleCinemaEdge(CinemaGridEdge.Bottom, direction, onBottom)
    }

    override fun focusItem(position: Int, firstItem: Boolean): CinemaFocusAttempt {
        val row = layoutManager?.findViewByPosition(position) as? CinemaShelfRow
        if (row == null || row.shelfKey != entries.getOrNull(position)?.key || !row.isLaidOut || row.isLayoutRequested) return CinemaFocusAttempt.WaitingForLayout
        return if (row.title.isFocusable && (!firstItem || row.grid.visibility == View.GONE)) {
            row.title.focusCinemaItem()
        } else row.grid.focusCard(firstItem)
    }

    override fun recycleHolder(holder: RecyclerView.ViewHolder) {
        val row = (holder as CinemaShelfRowHolder).row
        TvEdgeBump.clear(row.title)
        if (row.title.hasFocus()) row.title.clearCinemaFocus()
        row.grid.onFocusLayoutChanged = null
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
    requireFirstCard: Boolean = false,
) {
    val attachment = remember { CinemaVerticalAttachment() }
    val enabled = LocalCinemaShelfFocusEnabled.current
    BoxWithConstraints(modifier.then(CinemaVerticalBoundary(attachment))) {
        val width = maxWidth
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = ::CinemaShelvesView,
            onReset = { it.reset() },
            onRelease = { it.release() },
            update = { view ->
                view.memory = memory
                view.requireFirstCard = requireFirstCard
                view.onTop = onUp
                view.fallback = fallback
                view.onGridFocus = onFocus
                view.configureWidth(width, bottomInset)
                val stableShelves = view.setShelves(shelves, horizontalInset, view.widthPx(width), enabled)
                view.update(stableShelves, memory.vertical, attachment, enabled)
            },
        )
    }
}
