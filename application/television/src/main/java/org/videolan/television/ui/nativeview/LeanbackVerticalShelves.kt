package org.videolan.television.ui.nativeview

import org.videolan.vlc.gui.tv.infuse.tvPalette
import org.videolan.vlc.gui.tv.glass.TvFrostedGlass
import android.content.Context
import android.os.SystemClock
import org.videolan.vlc.gui.view.TvEdgeBump
import org.videolan.vlc.gui.view.TvEdgeDirection
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import kotlin.math.roundToInt
import org.videolan.television.metadata.MediaArtwork

internal data class CinemaNativeShelf(
    val key: String,
    val title: String,
    val cards: List<CinemaShelfCard>,
    val artworkHeight: Float,
    val loadArtwork: suspend (CinemaShelfCard) -> MediaArtwork? = { null },
    val onFocus: (String, Boolean) -> Unit = { _, _ -> },
    val onOptions: ((String, Int) -> Boolean)? = null,
    val onDetails: (String, Boolean) -> Boolean = { _, _ -> false },
    val onTitleClick: (() -> Unit)? = null,
    val onOpen: (String) -> Unit,
) {
    fun sameContent(other: CinemaNativeShelf) =
        title == other.title && cards == other.cards && artworkHeight == other.artworkHeight &&
            (onOptions != null) == (other.onOptions != null) &&
            (onTitleClick != null) == (other.onTitleClick != null)
}

internal open class CinemaShelvesMemory(
    private val makeHorizontalSelection: () -> CinemaShelfSelection = { CinemaShelfSelection() },
) {
    val vertical = CinemaVerticalSelection()
    val horizontal = mutableMapOf<String, CinemaShelfSelection>()
    open var scrolling = false
    open var lastMotion = 0L
    val horizontalScrolling get() = horizontal.values.any { it.isScrollInProgress }
    val lastHorizontalMotion get() = horizontal.values.maxOfOrNull { it.lastHorizontalActivity } ?: 0L

    fun lane(key: String) = horizontal.getOrPut(key, makeHorizontalSelection)

    fun enter(firstCard: Boolean = false): Boolean {
        val view = vertical.view as? CinemaShelvesView ?: return false
        return view.enterRemembered(firstItem = firstCard)
    }
}

internal class CinemaShelfRow(context: Context) : LinearLayout(context) {
    val title = TextView(context).apply {
        setTextColor(context.tvPalette.primary)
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

internal class CinemaShelfRowHolder(parent: ViewGroup, width: Int) : RecyclerView.ViewHolder(
    CinemaShelfRow(parent.context).apply {
        layoutParams = parent.cinemaChildParams(width, ViewGroup.LayoutParams.WRAP_CONTENT)
    },
) {
    val row = itemView as CinemaShelfRow

    fun bind(
        item: CinemaNativeShelf, selection: CinemaShelfSelection, inset: Float, rowWidth: Int,
        shelvesEnabled: Boolean, latest: (String) -> CinemaNativeShelf?,
    ) {
        if (row.shelfKey != item.key) row.grid.reset()
        row.shelfKey = item.key
        val titleAction = item.onTitleClick != null
        row.title.text = if (titleAction) "${item.title} ›" else item.title
        row.title.visibility = if (item.title.isEmpty()) View.GONE else View.VISIBLE
        val headingPadding = px(CinemaShelfHeadingPadding)
        row.title.setPaddingRelative(px(inset), headingPadding, px(inset), headingPadding)
        row.title.background = if (titleAction) CinemaStyle.button(row.context, focusable = true) else null
        row.title.setTextColor(if (titleAction) TvFrostedGlass.buttonText(row.context) else android.content.res.ColorStateList.valueOf(row.context.tvPalette.primary))
        row.title.setOnClickListener(if (titleAction) View.OnClickListener { latest(item.key)?.onTitleClick?.invoke() } else null)
        row.title.isFocusable = titleAction
        row.title.isClickable = titleAction
        row.grid.visibility = if (item.cards.isEmpty()) View.GONE else View.VISIBLE
        val device = item.cards.firstOrNull()?.device != null
        if (row.layoutParams.width != rowWidth) {
            row.layoutParams.width = rowWidth
            row.requestLayout()
        }
        row.grid.onCardFocus = { key, focused -> latest(item.key)?.onFocus?.invoke(key, focused) }
        row.grid.onCardClick = { key -> latest(item.key)?.onOpen?.invoke(key) }
        row.grid.onCardOptions = if (item.onOptions == null) null else { key, index ->
            latest(item.key)?.onOptions?.invoke(key, index) == true
        }
        row.grid.onCardDetails = { key, released -> latest(item.key)?.onDetails?.invoke(key, released) == true }
        row.grid.artwork = { card -> latest(item.key)?.loadArtwork?.invoke(card) }
        row.grid.update(item.cards, selection, inset, if (device) 16f else 18f, item.artworkHeight, enabled = shelvesEnabled)
    }

    fun recycle() {
        TvEdgeBump.clear(row.title)
        if (row.title.hasFocus()) row.title.clearCinemaFocus()
        row.grid.onFocusLayoutChanged = null
        row.grid.reset()
        row.shelfKey = null
    }

    private fun px(dp: Float) = (dp * row.resources.displayMetrics.density).roundToInt()
}

internal class CinemaShelvesView(context: Context) : CinemaVerticalView<CinemaNativeShelf>(
    context, CinemaNativeShelf::key, CinemaNativeShelf::sameContent,
) {
    var memory: CinemaShelvesMemory? = null
    var inset = 0f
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

    fun submitShelves(
        shelves: List<CinemaNativeShelf>, state: CinemaShelvesMemory,
        width: Float, horizontalInset: Float, enabled: Boolean = true,
    ) {
        memory = state
        configure(1, px(width), 0, px(CinemaShelfRowSpacing), 0, 0)
        val entries = setShelves(shelves, horizontalInset, px(width), enabled)
        update(entries, state.vertical, enabled)
    }

    private fun setShelves(shelves: List<CinemaNativeShelf>, nextInset: Float, width: Int, enabled: Boolean): List<CinemaNativeShelf> {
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

    override fun canEnterFirstItem(item: CinemaNativeShelf) = !requireFirstCard || item.cards.isNotEmpty()

    override fun viewType(item: CinemaNativeShelf) = 0

    override fun createHolder(parent: ViewGroup, type: Int): RecyclerView.ViewHolder =
        CinemaShelfRowHolder(parent, rowWidth)

    override fun bindHolder(holder: RecyclerView.ViewHolder, item: CinemaNativeShelf, position: Int) {
        val row = holder as CinemaShelfRowHolder
        val state = memory ?: return
        row.row.grid.onFocusLayoutChanged = ::retryPendingFocus
        row.bind(item, state.lane(item.key), inset, rowWidth, shelvesEnabled) { latest[it] }
    }

    override fun handleDirection(index: Int, direction: TvEdgeDirection): Boolean {
        if (index !in entries.indices) return false
        val row = layoutManager?.findViewByPosition(index) as? CinemaShelfRow
        if (direction.horizontal) {
            // The inner grid owns horizontal movement whenever a card has focus.
            return row?.title?.isFocused == true && super.handleDirection(index, direction)
        }
        if (direction == TvEdgeDirection.Up) {
            if (requireFirstCard && index == firstEntryPosition()) return focusAbove()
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
        (holder as CinemaShelfRowHolder).recycle()
    }

    override fun disarmFocus(restoreFocus: Boolean) {
        super.disarmFocus(restoreFocus)
        for (index in 0 until childCount) (getChildAt(index) as? CinemaShelfRow)?.grid?.disarmFocus(false)
        memory?.scrolling = false
    }

    private fun px(dp: Float) = (dp * resources.displayMetrics.density).roundToInt()
}
