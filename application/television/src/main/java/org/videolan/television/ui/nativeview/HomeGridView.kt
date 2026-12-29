package org.videolan.television.ui.nativeview

import android.content.Context
import android.graphics.Rect
import android.graphics.Typeface
import android.os.SystemClock
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import androidx.leanback.widget.VerticalGridView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import org.videolan.television.R
import org.videolan.television.ui.TvRoute
import org.videolan.television.ui.TvSection
import org.videolan.vlc.gui.tv.infuse.InfuseTokens.TilePreset
import org.videolan.vlc.gui.tv.infuse.InfuseCodecBadgeRow
import org.videolan.vlc.gui.tv.infuse.InfuseTokens
import org.videolan.vlc.gui.view.TvEdgeDirection
import org.videolan.vlc.gui.view.TvEdgeKeys

internal const val HomeUpNext = "up-next"
internal const val HomeFavorites = "favorites"
internal const val HomeRecent = "recent"

internal data class HomeFocusInfo(
    val title: String,
    val year: Int?,
    val remainingMs: Long?,
    val badges: List<String>,
)

internal data class HomeShelf(
    val shelf: CinemaNativeShelf,
    val headers: Map<String, HomeFocusInfo> = emptyMap(),
    val hint: String? = null,
    val onPlay: ((String) -> Unit)? = null,
) {
    val key get() = shelf.key

    fun headerFor(focusedKey: String) = headers[focusedKey] ?: shelf.cards.firstOrNull()?.let { headers[it.key] }
}

internal object HomeGridDiff : DiffUtil.ItemCallback<HomeShelf>() {
    override fun areItemsTheSame(oldItem: HomeShelf, newItem: HomeShelf) = oldItem.key == newItem.key

    override fun areContentsTheSame(oldItem: HomeShelf, newItem: HomeShelf) =
        oldItem.headers == newItem.headers && oldItem.hint == newItem.hint && oldItem.shelf.sameContent(newItem.shelf)
}

internal fun TvRoute.homeShelves(upNext: HomeShelf?, favorites: HomeShelf?, library: List<HomeShelf>): List<HomeShelf> {
    val sections = if (this == TvRoute.Home) listOfNotNull(upNext, favorites) + library else library
    return sections.filter { it.shelf.cards.isNotEmpty() }
}

internal fun <T> mergeUpNext(resume: List<T>, recent: List<T>, limit: Int, key: (T) -> String): List<T> =
    (resume.asSequence() + recent.asSequence()).distinctBy(key).take(limit).toList()

internal data class HomeFavoriteTile(val section: TvSection, val preset: TilePreset, val title: Int, val icon: Int)

internal val homeFavoriteTiles = listOf(
    HomeFavoriteTile(TvSection.ALL_LIBRARY, TilePreset.LIBRARY, R.string.tv_section_all_library, R.drawable.ic_playlist),
    HomeFavoriteTile(TvSection.MOVIES, TilePreset.MOVIES, R.string.tv_home_movies, R.drawable.ic_play),
    HomeFavoriteTile(TvSection.SOURCES, TilePreset.FILES, R.string.tv_section_files_nas, R.drawable.ic_folder),
    HomeFavoriteTile(TvSection.MUSIC, TilePreset.MUSIC, R.string.tv_home_music_albums, R.drawable.ic_menu_audio),
    HomeFavoriteTile(TvSection.STREAM, TilePreset.STREAM, R.string.tv_section_network_streams, R.drawable.ic_stream_add),
)

internal fun homeAdjacentPosition(position: Int, itemCount: Int, direction: TvEdgeDirection): Int? =
    (position + direction.sign).takeIf { !direction.horizontal && position in 0 until itemCount && it in 0 until itemCount }

internal data class HomeFocusTarget(val row: String? = null, val firstCard: Boolean = false, val coldStart: Boolean = false)

internal fun homeColdStartFocusTarget(previousFirstRow: String?, firstRow: String?, hasUserNavigated: Boolean) =
    if (!hasUserNavigated && previousFirstRow != HomeUpNext && firstRow == HomeUpNext)
        HomeFocusTarget(HomeUpNext, firstCard = true, coldStart = true)
    else null

internal fun homeRowNeedsAlignment(row: View?, viewportHeight: Int, coldStart: Boolean): Boolean =
    coldStart || row == null || row.top < 0 || row.bottom > viewportHeight

internal fun homeVerticalFocusTarget(rows: List<String>, position: Int, focusDirection: Int): HomeFocusTarget? {
    val direction = when (focusDirection) {
        View.FOCUS_UP -> TvEdgeDirection.Up
        View.FOCUS_DOWN -> TvEdgeDirection.Down
        else -> return null
    }
    val next = homeAdjacentPosition(position, rows.size, direction) ?: return null
    return HomeFocusTarget(rows[next], firstCard = direction == TvEdgeDirection.Down && rows[position] == HomeFavorites)
}

internal class HomeGridView(
    context: Context,
    private val memory: CinemaShelvesMemory,
    private val onTop: () -> Boolean,
    private val onBottom: () -> Boolean,
    private val libraryOnly: Boolean,
) : VerticalGridView(context) {
    private val edgeKeys = TvEdgeKeys()
    private val homeAdapter = HomeGridAdapter()
    private var latest = emptyMap<String, HomeShelf>()
    private var rememberedShelf: String? = null
    private var pendingFocus: HomeFocusTarget? = null
    private var pendingLayoutPosition = RecyclerView.NO_POSITION
    private var ready = false
    private var hasUserNavigated = false
    private var focusedBadges: Pair<String, List<String>>? = null
    private val retryFocus = Runnable(::retryPendingFocus)

    init {
        configureCinemaVerticalAlignment()
        setNumColumns(1)
        setPaddingRelative(0, context.dp(4), 0, context.dp(32))
        verticalSpacing = context.dp(22)
        itemAnimator = null
        isSaveEnabled = false
        setItemViewCacheSize(6)
        setOnKeyInterceptListener { event -> edgeKeys.intercept(event, ::moveFocus) }
        adapter = homeAdapter
        addOnChildAttachStateChangeListener(object : OnChildAttachStateChangeListener {
            override fun onChildViewAttachedToWindow(view: View) = scheduleFocus()
            override fun onChildViewDetachedFromWindow(view: View) = Unit
        })
        addOnScrollListener(object : OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                memory.scrolling = newState != SCROLL_STATE_IDLE
                memory.lastMotion = SystemClock.uptimeMillis()
                if (newState == SCROLL_STATE_IDLE) scheduleFocus()
            }

            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (dy != 0) memory.lastMotion = SystemClock.uptimeMillis()
            }
        })
    }

    fun submit(shelves: List<HomeShelf>, ready: Boolean) {
        latest = shelves.associateBy(HomeShelf::key)
        this.ready = ready
        homeAdapter.submitList(shelves, ::scheduleFocus)
    }

    fun onFocusWindowReady() = scheduleFocus()

    fun onUserNavigated() {
        hasUserNavigated = true
        // A late adapter/layout callback must never undo a newer remote action.
        if (pendingFocus != null) cancelFocusRequest()
    }

    fun focusFirst() = requestRow(HomeFocusTarget(firstCard = true))

    fun restoreShelf(): Boolean = requestRow(HomeFocusTarget(rememberedShelf))

    fun restoreTile(key: String): Boolean {
        // Keep an explicit return target when the Home rows have not loaded yet.
        onUserNavigated()
        val selection = memory.lane(HomeFavorites)
        selection.key = key
        return requestRow(HomeFocusTarget(HomeFavorites))
    }

    fun setFocusedBadges(key: String, badges: List<String>) {
        focusedBadges = key to badges
        val rowIndex = homeAdapter.currentList.indexOfFirst { it.key == HomeUpNext }
        if (rowIndex >= 0 && memory.lane(HomeUpNext).key == key) {
            (findViewHolderForAdapterPosition(rowIndex) as? HomeRowHolder)?.showHeader(latest[HomeUpNext]?.headerFor(key))
        }
    }

    fun cancelFocusRequest() {
        pendingFocus = null
        pendingLayoutPosition = RecyclerView.NO_POSITION
        removeCallbacks(retryFocus)
    }

    fun release() {
        cancelFocusRequest()
        stopScroll()
        adapter = null
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        clipBounds = Rect(0, 0, w, h)
    }

    override fun requestChildFocus(child: View, focused: View) {
        super.requestChildFocus(child, focused)
        homeAdapter.currentList.getOrNull(getChildAdapterPosition(child))?.let { rememberedShelf = it.key }
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        scheduleFocus()
    }

    override fun onDetachedFromWindow() {
        cancelFocusRequest()
        edgeKeys.reset()
        super.onDetachedFromWindow()
    }

    private fun requestRow(target: HomeFocusTarget): Boolean {
        if (!isShown || ready && latest.isEmpty()) return false
        cancelFocusRequest()
        pendingFocus = target
        // Resolve an attached card during the key down. Only a missing row/card needs
        // the adapter, attachment or layout callbacks to finish the handoff.
        retryPendingFocus()
        return true
    }

    private fun scheduleFocus() {
        if (pendingFocus == null) return
        removeCallbacks(retryFocus)
        post(retryFocus)
    }

    private fun retryPendingFocus() {
        val target = pendingFocus ?: return
        if (!isShown || !hasWindowFocus() || isComputingLayout || hasPendingAdapterUpdates()) return
        val rows = homeAdapter.currentList
        if (rows.isEmpty()) {
            if (ready) {
                cancelFocusRequest()
                onTop()
            }
            return
        }
        val position = rows.indexOfFirst { it.key == target.row }.coerceAtLeast(0)
        var holder = findViewHolderForAdapterPosition(position) as? HomeRowHolder
        if (pendingLayoutPosition != position && homeRowNeedsAlignment(holder?.itemView, height, target.coldStart)) {
            pendingLayoutPosition = position
            // An attached row can still be clipped by the viewport. Bring it into view before entering its shelf.
            if (selectedPosition == position) setSelectedPosition(position, 1)
            setSelectedPosition(position, 0)
            holder = findViewHolderForAdapterPosition(position) as? HomeRowHolder
        }
        val grid = holder?.grid ?: return
        when (grid.focusCard(target.firstCard)) {
            CinemaFocusAttempt.Focused -> {
                if (selectedPosition != position) selectedPosition = position
                cancelFocusRequest()
            }
            CinemaFocusAttempt.WaitingForLayout -> Unit
            CinemaFocusAttempt.Unavailable -> cancelFocusRequest()
        }
    }

    private fun moveFocus(direction: TvEdgeDirection): Boolean {
        if (direction.horizontal) return false // The inner Leanback grid owns both horizontal edges.
        if (!hasFocus()) return false
        val rows = homeAdapter.currentList.map(HomeShelf::key)
        val position = focusedChild?.let(::getChildAdapterPosition)
            ?.takeUnless { it == RecyclerView.NO_POSITION }
            ?: rows.indexOf(rememberedShelf).takeIf { it >= 0 } ?: selectedPosition
        val focusDirection = if (direction == TvEdgeDirection.Up) View.FOCUS_UP else View.FOCUS_DOWN
        homeVerticalFocusTarget(rows, position, focusDirection)?.let { return requestRow(it) }

        cancelFocusRequest()
        return if (direction == TvEdgeDirection.Up) handleCinemaEdge(CinemaGridEdge.Top, direction, onTop)
        else handleCinemaEdge(CinemaGridEdge.Bottom, direction, onBottom)
    }

    private inner class HomeGridAdapter : ListAdapter<HomeShelf, HomeRowHolder>(HomeGridDiff) {
        private val ids = mutableMapOf<String, Long>()

        init { setHasStableIds(true) }

        override fun getItemId(position: Int) = ids.getOrPut(getItem(position).key) { ids.size.toLong() }
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = HomeRowHolder(parent)
        override fun onBindViewHolder(holder: HomeRowHolder, position: Int) = holder.bind(getItem(position))
        override fun onViewRecycled(holder: HomeRowHolder) = holder.recycle()

        override fun onCurrentListChanged(previousList: List<HomeShelf>, currentList: List<HomeShelf>) {
            if (libraryOnly) return
            homeColdStartFocusTarget(previousList.firstOrNull()?.key, currentList.firstOrNull()?.key, hasUserNavigated)
                ?.let(::requestRow)
        }
    }

    private inner class HomeRowHolder(parent: ViewGroup) : RecyclerView.ViewHolder(LinearLayout(parent.context)) {
        private val row = (itemView as LinearLayout).apply {
            layoutParams = parent.cinemaChildParams(MATCH_PARENT, WRAP_CONTENT)
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
        }
        private val title = context.cinemaText(size = 19f, color = 0xEBFFFFFF.toInt()).apply {
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            if (android.os.Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
        }
        private val focusedTitle = context.cinemaText(size = 14f, color = InfuseTokens.FOCUS_WHITE).apply {
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            maxWidth = context.dp(242)
        }
        private val focusedFacts = context.cinemaText(size = 14f, color = InfuseTokens.TEXT_SECONDARY).apply {
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        private val badges = InfuseCodecBadgeRow(context)
        private val heading = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            val inset = context.dp(InfuseTokens.SCREEN_MARGIN_H)
            setPaddingRelative(inset, 0, inset, context.dp(4))
            addView(title, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(focusedTitle, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = context.dp(12) })
            addView(focusedFacts, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
            addView(badges, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = context.dp(10) })
        }
        val grid = CinemaGridView(context, ownsVerticalNavigation = false, infuseCards = true)
        private val hint = context.cinemaText(size = 15f, color = InfuseTokens.TEXT_SECONDARY).apply {
            val inset = context.dp(InfuseTokens.SCREEN_MARGIN_H)
            setPaddingRelative(inset, context.dp(16), inset, 0)
        }
        private var boundKey: String? = null

        init {
            row.addView(heading, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            row.addView(grid, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            row.addView(hint, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }

        fun bind(item: HomeShelf) {
            val key = item.key
            val shelf = item.shelf
            if (boundKey != key) grid.reset()
            boundKey = key
            val selection = memory.lane(key)
            title.text = shelf.title
            hint.text = item.hint
            hint.visibility = if (item.hint == null) View.GONE else View.VISIBLE
            showHeader(item.headerFor(selection.key))
            grid.onFocusLayoutChanged = ::scheduleFocus
            grid.onCardFocus = { card, focused ->
                latest[key]?.let {
                    if (focused) showHeader(it.headerFor(card))
                    it.shelf.onFocus(card, focused)
                }
            }
            grid.onCardClick = { latest[key]?.shelf?.onOpen?.invoke(it) }
            grid.onCardDetails = { card, released -> latest[key]?.shelf?.onDetails?.invoke(card, released) == true }
            grid.onCardPlay = if (item.onPlay == null) null else { card -> latest[key]?.onPlay?.invoke(card) }
            grid.onCardOptions = if (shelf.onOptions == null) null else { card, index ->
                latest[key]?.shelf?.onOptions?.invoke(card, index) == true
            }
            grid.artwork = { card -> latest[key]?.shelf?.loadArtwork?.invoke(card) }
            grid.update(shelf.cards, selection, InfuseTokens.SCREEN_MARGIN_H.toFloat(),
                if (key == HomeFavorites) 22f else 24f, shelf.artworkHeight)
        }

        fun showHeader(info: HomeFocusInfo?) {
            focusedTitle.text = info?.title
            focusedTitle.visibility = if (info == null) View.GONE else View.VISIBLE
            focusedFacts.text = listOfNotNull(
                info?.year?.toString(),
                info?.remainingMs?.let { context.homeRemainingTime(it) },
            ).joinToString(separator = "   ·   ").takeIf(String::isNotEmpty)?.let { "   ·   $it" }
            focusedFacts.visibility = if (focusedFacts.text.isNullOrEmpty()) View.GONE else View.VISIBLE
            val enriched = focusedBadges?.takeIf {
                boundKey == HomeUpNext && it.first == memory.lane(HomeUpNext).key
            }?.second
            badges.setBadges(if (info == null) emptyList() else (enriched ?: info.badges).map(::normalizeCodecLabel))
        }

        fun recycle() {
            grid.reset()
            grid.onFocusLayoutChanged = null
            boundKey = null
        }
    }
}
