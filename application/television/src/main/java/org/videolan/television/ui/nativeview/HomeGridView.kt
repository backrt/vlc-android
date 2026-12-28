package org.videolan.television.ui.nativeview

import android.content.Context
import android.graphics.Rect
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import androidx.leanback.widget.VerticalGridView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.RecyclerView
import kotlin.math.roundToInt
import org.videolan.vlc.gui.view.TvEdgeDirection
import org.videolan.vlc.gui.view.TvEdgeKeys

internal const val HomeHeroPosition = 0
private const val HomeHorizontalInset = 34f

internal sealed interface HomeGridItem {
    data class Hero(val header: HomeHeroHeader) : HomeGridItem
    data class Shelf(val row: CinemaNativeShelf) : HomeGridItem
}

internal fun homeGridItems(header: HomeHeroHeader, shelves: List<CinemaNativeShelf>): List<HomeGridItem> =
    listOf(HomeGridItem.Hero(header)) + shelves.filter { it.cards.isNotEmpty() }.map(HomeGridItem::Shelf)

internal object HomeGridDiff : DiffUtil.ItemCallback<HomeGridItem>() {
    override fun areItemsTheSame(oldItem: HomeGridItem, newItem: HomeGridItem) = when (oldItem) {
        is HomeGridItem.Hero -> newItem is HomeGridItem.Hero
        is HomeGridItem.Shelf -> newItem is HomeGridItem.Shelf && oldItem.row.key == newItem.row.key
    }

    override fun areContentsTheSame(oldItem: HomeGridItem, newItem: HomeGridItem) = when {
        oldItem is HomeGridItem.Hero && newItem is HomeGridItem.Hero -> oldItem.header == newItem.header
        oldItem is HomeGridItem.Shelf && newItem is HomeGridItem.Shelf -> oldItem.row.sameContent(newItem.row)
        else -> false
    }

    override fun getChangePayload(oldItem: HomeGridItem, newItem: HomeGridItem): HomeHeroPayload? {
        if (oldItem !is HomeGridItem.Hero || newItem !is HomeGridItem.Hero) return null
        return HomeHeroPayload(oldItem.header.copy != newItem.header.copy, oldItem.header.artwork !== newItem.header.artwork)
    }
}

internal fun homeAdjacentPosition(position: Int, itemCount: Int, direction: TvEdgeDirection): Int? =
    (position + direction.sign).takeIf { !direction.horizontal && position in 0 until itemCount && it in 0 until itemCount }

internal class HomeGridView(
    context: Context,
    private val memory: CinemaShelvesMemory,
    private val onTop: () -> Boolean,
    private val onBottom: () -> Boolean,
    onHeroAction: (HomeHeroAction) -> Unit,
) : VerticalGridView(context) {
    private val edgeKeys = TvEdgeKeys()
    private var rememberedShelf: String? = null
    private var heroHeight = 0
    private val homeAdapter = HomeGridAdapter(onHeroAction)

    init {
        configureCinemaVerticalAlignment()
        setNumColumns(1)
        verticalSpacing = px(CinemaShelfRowSpacing)
        itemAnimator = null
        isSaveEnabled = false
        setItemViewCacheSize(6)
        setOnKeyInterceptListener { event ->
            edgeKeys.intercept(event, ::moveFocus)
        }
        adapter = homeAdapter
        addOnScrollListener(object : OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                memory.scrolling = newState != SCROLL_STATE_IDLE
                memory.lastMotion = SystemClock.uptimeMillis()
            }

            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (dy != 0) memory.lastMotion = SystemClock.uptimeMillis()
            }
        })
    }

    fun submit(header: HomeHeroHeader, shelves: List<CinemaNativeShelf>) =
        homeAdapter.submit(homeGridItems(header, shelves))

    fun focusHero(): Boolean = focusEntry(HomeHeroPosition)

    fun restoreShelf(): Boolean {
        val position = homeAdapter.items.indexOfFirst { it is HomeGridItem.Shelf && it.row.key == rememberedShelf }
        return if (position == NO_POSITION) focusHero() else focusEntry(position)
    }

    fun release() {
        stopScroll()
        adapter = null
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        // Keep scrolled rows below the floating navigation while allowing focus effects inside the grid.
        clipBounds = Rect(0, 0, w, h)
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val height = (MeasureSpec.getSize(heightSpec) * .49f).toInt().coerceIn(context.dp(112), context.dp(246))
        if (heroHeight != height) {
            heroHeight = height
            findViewHolderForAdapterPosition(HomeHeroPosition)?.itemView?.minimumHeight = height
        }
        super.onMeasure(widthSpec, heightSpec)
    }

    override fun requestChildFocus(child: View, focused: View) {
        super.requestChildFocus(child, focused)
        val shelf = homeAdapter.items.getOrNull(getChildAdapterPosition(child)) as? HomeGridItem.Shelf
        if (shelf != null) rememberedShelf = shelf.row.key
    }

    override fun onDetachedFromWindow() {
        edgeKeys.reset()
        super.onDetachedFromWindow()
    }

    private fun focusEntry(position: Int): Boolean {
        if (position !in homeAdapter.items.indices || !isAttachedToWindow || !isShown || !hasWindowFocus()) return false
        stopScroll()
        selectedPosition = position
        val child = findViewHolderForAdapterPosition(position)?.itemView
        return child?.requestFocus() == true || requestCinemaNativeFocus()
    }

    private fun moveFocus(direction: TvEdgeDirection): Boolean {
        val focused = findFocus() ?: return false
        val holder = findContainingViewHolder(focused)
        if (direction.horizontal) return (holder as? HeroHolder)?.header?.moveHorizontal(direction) == true

        val position = holder?.bindingAdapterPosition?.takeUnless { it == NO_POSITION } ?: selectedPosition
        val target = homeAdjacentPosition(position, homeAdapter.itemCount, direction)
        if (target != null) {
            // Ignore the focused button's X coordinate. Leanback aligns the adjacent row
            // when it gains focus and creates offscreen rows through its smooth selection.
            if (findViewHolderForAdapterPosition(target)?.itemView?.requestFocus() != true) {
                setSelectedPositionSmooth(target)
            }
            return true
        }
        if (position !in homeAdapter.items.indices) return true
        return if (direction == TvEdgeDirection.Up) {
            handleCinemaEdge(CinemaGridEdge.Top, direction, onTop)
        } else {
            handleCinemaEdge(CinemaGridEdge.Bottom, direction, onBottom)
        }
    }

    private class HeroHolder(val header: HomeHeroHeaderView) : ViewHolder(header)

    private inner class HomeGridAdapter(private val onHeroAction: (HomeHeroAction) -> Unit) : Adapter<ViewHolder>() {
        private val shelfIds = mutableMapOf<String, Long>()
        @Volatile private var latestShelves = emptyMap<String, CinemaNativeShelf>()
        var items: List<HomeGridItem> = emptyList()
            private set

        init { setHasStableIds(true) }

        fun submit(next: List<HomeGridItem>) {
            val previous = items
            latestShelves = next.filterIsInstance<HomeGridItem.Shelf>().associate { it.row.key to it.row }
            // Home has only a few rows. Commit the outer diff together with the current Hero state.
            val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
                override fun getOldListSize() = previous.size
                override fun getNewListSize() = next.size
                override fun areItemsTheSame(old: Int, new: Int) = HomeGridDiff.areItemsTheSame(previous[old], next[new])
                override fun areContentsTheSame(old: Int, new: Int) = HomeGridDiff.areContentsTheSame(previous[old], next[new])
                override fun getChangePayload(old: Int, new: Int) = HomeGridDiff.getChangePayload(previous[old], next[new])
            })
            items = next
            diff.dispatchUpdatesTo(this)
        }

        override fun getItemCount() = items.size

        override fun getItemId(position: Int) = when (val item = items[position]) {
            is HomeGridItem.Hero -> 0L
            is HomeGridItem.Shelf -> shelfIds.getOrPut(item.row.key) { shelfIds.size + 1L }
        }

        override fun getItemViewType(position: Int) = if (items[position] is HomeGridItem.Hero) HERO_HEADER else SHELF

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder = when (viewType) {
            HERO_HEADER -> HeroHolder(HomeHeroHeaderView(parent.context, onHeroAction).apply {
                layoutParams = parent.cinemaChildParams(MATCH_PARENT, WRAP_CONTENT)
                minimumHeight = heroHeight
            })
            else -> CinemaShelfRowHolder(parent, MATCH_PARENT)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            when (val item = items[position]) {
                is HomeGridItem.Hero -> (holder as HeroHolder).header.apply {
                    minimumHeight = heroHeight
                    bind(item.header, HomeHeroPayload(copyChanged = true, artworkChanged = true))
                }
                is HomeGridItem.Shelf -> (holder as CinemaShelfRowHolder).bind(
                    item.row, memory.lane(item.row.key), HomeHorizontalInset, MATCH_PARENT, true,
                ) { latestShelves[it] }
            }
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int, payloads: MutableList<Any>) {
            if (holder is HeroHolder && payloads.isNotEmpty()) {
                val changes = payloads.filterIsInstance<HomeHeroPayload>()
                val header = (items[position] as HomeGridItem.Hero).header
                holder.header.bind(header, HomeHeroPayload(changes.any { it.copyChanged }, changes.any { it.artworkChanged }))
            } else onBindViewHolder(holder, position)
        }

        override fun onViewAttachedToWindow(holder: ViewHolder) {
            if (holder is HeroHolder && holder.header.minimumHeight != heroHeight) holder.header.minimumHeight = heroHeight
        }

        override fun onViewRecycled(holder: ViewHolder) {
            (holder as? CinemaShelfRowHolder)?.recycle()
        }
    }

    private fun px(dp: Float) = (dp * resources.displayMetrics.density).roundToInt()

    private companion object {
        const val HERO_HEADER = 0
        const val SHELF = 1
    }
}
