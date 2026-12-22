package org.videolan.television.ui.compose.composable.lists

import android.content.Context
import android.view.KeyEvent
import org.videolan.vlc.gui.view.TvEdgeBump
import org.videolan.vlc.gui.view.TvEdgeDirection
import org.videolan.vlc.gui.view.TvEdgeKeys
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.leanback.widget.BaseGridView
import androidx.leanback.widget.VerticalGridView
import androidx.paging.compose.LazyPagingItems
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.television.metadata.MediaArtwork

internal class CinemaGridMemory(
    var key: String? = null,
    var position: Int = 0,
    var scrollOffset: Int = 0,
) {
    fun resolve(size: Int, keyAt: (Int) -> String): Int {
        if (size == 0) return RecyclerView.NO_POSITION
        if (key != null) {
            for (index in 0 until size) if (keyAt(index) == key) return index
        }
        return position.coerceIn(0, size - 1)
    }
}

internal class CinemaVerticalSelection(val memory: CinemaGridMemory = CinemaGridMemory()) {
    internal var view: CinemaVerticalView<*>? = null
    val hasFocus get() = view?.hasFocus() == true
    fun requestFocus() = view?.focusRemembered() == true

    fun select(key: String?, position: Int) {
        memory.key = key
        memory.position = position
        memory.scrollOffset = 0
        view?.alignRemembered()
    }
    fun enter(): Boolean = view?.enterRemembered() == true
    fun cancelPendingEntry() { view?.cancelPendingEntry() }
    fun scrollToTop() {
        memory.key = null
        memory.position = 0
        memory.scrollOffset = 0
        view?.setSelectedPositionSmooth(0)
    }
}

@Composable
internal fun rememberCinemaVerticalSelection(): CinemaVerticalSelection = rememberSaveable(
    saver = listSaver(
        save = { listOf(it.memory.key.orEmpty(), it.memory.position) },
        restore = { CinemaVerticalSelection(CinemaGridMemory((it[0] as String).ifEmpty { null }, it[1] as Int)) },
    ),
) { CinemaVerticalSelection() }

internal class CinemaVerticalAttachment {
    var view: CinemaVerticalView<*>? = null
}

internal data class CinemaVerticalBoundary(private val attachment: CinemaVerticalAttachment) :
    ModifierNodeElement<CinemaVerticalBoundaryNode>() {
    override fun create() = CinemaVerticalBoundaryNode(attachment)
    override fun update(node: CinemaVerticalBoundaryNode) { node.attachment = attachment }
    override fun InspectorInfo.inspectableProperties() { name = "cinemaVerticalBoundary" }
}

internal class CinemaVerticalBoundaryNode(var attachment: CinemaVerticalAttachment) : Modifier.Node() {
    override fun onDetach() { attachment.view?.disarmFocus() }
}

private val verticalPools = WeakHashMap<Context, WeakReference<RecyclerView.RecycledViewPool>>()

private fun verticalPool(context: Context): RecyclerView.RecycledViewPool =
    verticalPools[context]?.get() ?: RecyclerView.RecycledViewPool().also { pool ->
        repeat(3) { pool.setMaxRecycledViews(it, 18) }
        verticalPools[context] = WeakReference(pool)
    }

internal abstract class CinemaVerticalView<T : Any>(
    context: Context,
    private val keyOf: (T) -> String,
    sameContent: (T, T) -> Boolean,
    private val alignToTop: Boolean = false,
) : VerticalGridView(context), CinemaNativeFocus {
    protected val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val ids = mutableMapOf<String, Long>()
    private var nextId = 0L
    private var submitted: List<T>? = null
    private var pending: Runnable? = null
    private var layoutTarget: Int? = null
    private var activationOwner: View? = null
    private var pendingFirstItem = false
    private var entryPending = false
    private var requestObserver: ViewTreeObserver? = null
    private val requestFocusListener = ViewTreeObserver.OnGlobalFocusChangeListener { _, next ->
        if (!stillOwnsCinemaRequest(activationOwner, next, hasFocus(), hasWindowFocus())) clearRequest()
    }
    private var awaiting = false
    private var focusAllowed = false
    private var columnWidth = 0
    private val edgeKeys = TvEdgeKeys()
    private var attachment: CinemaVerticalAttachment? = null
    private var selection: CinemaVerticalSelection? = null
    private val scrollOffsets = IntArray(2)

    var rememberScrollOffset = false

    var fallback: (() -> Boolean)? = null
    var onGridFocus: (Boolean) -> Unit = {}
    var onTop: (() -> Boolean)? = null
    var onBottom: () -> Boolean = { false }
    var onStart: () -> Boolean = { false }
    var onEnd: () -> Boolean = { false }
    protected var columns = 1
        private set
    protected val entries: List<T> get() = itemAdapter.currentList

    private val itemAdapter = object : ListAdapter<T, RecyclerView.ViewHolder>(object : DiffUtil.ItemCallback<T>() {
        override fun areItemsTheSame(oldItem: T, newItem: T) = keyOf(oldItem) == keyOf(newItem)
        override fun areContentsTheSame(oldItem: T, newItem: T) = sameContent(oldItem, newItem)
    }) {
        init { setHasStableIds(true) }
        override fun getItemId(position: Int) = ids.getOrPut(keyOf(getItem(position))) { nextId++ }
        override fun getItemViewType(position: Int) = viewType(getItem(position))
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = createHolder(parent, viewType)
        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) = bindHolder(holder, getItem(position), position)
        override fun onViewRecycled(holder: RecyclerView.ViewHolder) {
            val item = holder.itemView
            item.findFocus()?.takeUnless { it === item }?.let(TvEdgeBump::clear)
            TvEdgeBump.clear(item)
            if (item.hasFocus()) item.clearCinemaFocus()
            recycleHolder(holder)
        }
    }

    init {
        windowAlignment = BaseGridView.WINDOW_ALIGN_BOTH_EDGE
        setWindowAlignmentPreferKeyLineOverHighEdge(false)
        windowAlignmentOffset = 0
        windowAlignmentOffsetPercent = if (alignToTop) BaseGridView.WINDOW_ALIGN_OFFSET_PERCENT_DISABLED else 50f
        itemAlignmentOffsetPercent = if (alignToTop) 0f else 50f
        isItemAlignmentOffsetWithPadding = !alignToTop
        focusScrollStrategy = BaseGridView.FOCUS_SCROLL_ALIGNED
        setFocusDrawingOrderEnabled(true)
        setNumColumns(1)
        setInitialPrefetchItemCount(6)
        setHasFixedSize(true)
        setItemViewCacheSize(6)
        itemAnimator = null
        isSaveEnabled = false
        clipChildren = false
        clipToPadding = false
        isFocusable = false
        descendantFocusability = FOCUS_BLOCK_DESCENDANTS
        setOnKeyInterceptListener(::intercept)
        adapter = itemAdapter
        addOnScrollListener(object : OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (dy != 0) recordScrollOffset()
            }
        })
    }

    protected open fun canFocus(item: T) = true
    protected open fun canEnterFirstItem(item: T) = canFocus(item)
    protected abstract fun viewType(item: T): Int
    protected abstract fun createHolder(parent: ViewGroup, type: Int): RecyclerView.ViewHolder
    protected abstract fun bindHolder(holder: RecyclerView.ViewHolder, item: T, position: Int)
    protected abstract fun recycleHolder(holder: RecyclerView.ViewHolder)

    fun configure(columns: Int, width: Int, horizontalGap: Int, verticalGap: Int, inset: Int, top: Int, bottom: Int) {
        if (this.columns != columns) {
            this.columns = columns
            setNumColumns(columns)
        }
        if (columnWidth != width) {
            columnWidth = width
            setColumnWidth(width)
        }
        if (horizontalSpacing != horizontalGap) horizontalSpacing = horizontalGap
        if (verticalSpacing != verticalGap) verticalSpacing = verticalGap
        if (paddingStart != inset || paddingTop != top || paddingBottom != bottom) setPaddingRelative(inset, top, inset, bottom)
        if (alignToTop && windowAlignmentOffset != top) windowAlignmentOffset = top
    }

    protected fun dimensionsChanged() { if (itemAdapter.itemCount > 0) itemAdapter.notifyItemRangeChanged(0, itemAdapter.itemCount) }

    fun update(items: List<T>, state: CinemaVerticalSelection, boundary: CinemaVerticalAttachment, enabled: Boolean) {
        if (boundary !== attachment) {
            attachment?.view = null
            attachment = boundary
            boundary.view = this
        }
        if (selection !== state) {
            clearRequest()
            selection?.view = null
            selection = state
        }
        state.view = this
        val allow = enabled && items.isNotEmpty()
        if (!allow && focusAllowed) disarmFocus(restoreFocus = true)
        focusAllowed = allow
        if (submitted == items) {
            publish()
            return
        }
        submitted = items
        awaiting = true
        val memoryKey = state.memory.key
        val hadFocus = hasFocus()
        val losesSelection = hadFocus && (memoryKey == null || items.none { keyOf(it) == memoryKey })
        if (losesSelection) {
            descendantFocusability = FOCUS_BLOCK_DESCENDANTS
            clearCinemaFocus()
            onGridFocus(false)
        }
        val recoveryOwner = if (losesSelection) rootView.findFocus() else null
        itemAdapter.submitList(items) {
            if (submitted !== items || selection !== state) return@submitList
            awaiting = false
            val first = entryPending && pendingFirstItem
            val target = entryPosition(first)
            if (target != NO_POSITION) {
                if (!hasFocus()) {
                    if (first) setSelectedPosition(target) else scrollToRemembered(target)
                }
                if (losesSelection && focusAllowed && pending == null &&
                    stillOwnsCinemaRequest(recoveryOwner, rootView.findFocus(), hasFocus())
                ) enterRemembered()
            }
            publish()
            retryPendingFocus()
        }
    }

    private fun rememberedPosition(): Int {
        val position = selection?.memory?.resolve(entries.size) { keyOf(entries[it]) } ?: NO_POSITION
        return (position until entries.size).firstOrNull { it >= 0 && canFocus(entries[it]) }
            ?: (position downTo 0).firstOrNull { canFocus(entries[it]) }
            ?: NO_POSITION
    }

    fun alignRemembered() {
        if (!awaiting) rememberedPosition().takeIf { it != NO_POSITION }?.let(::scrollToRemembered)
    }

    private fun scrollToRemembered(position: Int) {
        val memory = selection?.memory
        if (rememberScrollOffset && memory?.key == entries.getOrNull(position)?.let(keyOf)) {
            setSelectedPosition(position, memory?.scrollOffset ?: 0)
        } else if (selectedPosition != position) setSelectedPosition(position)
    }

    private fun recordScrollOffset() {
        if (!rememberScrollOffset || awaiting) return
        val memory = selection?.memory ?: return
        val item = entries.getOrNull(selectedPosition) ?: return
        if (memory.key != keyOf(item)) return
        val view = layoutManager?.findViewByPosition(selectedPosition) ?: return
        getViewSelectedOffsets(view, scrollOffsets)
        memory.scrollOffset = -scrollOffsets[1]
    }

    protected fun record(position: Int) {
        val item = entries.getOrNull(position) ?: return
        selection?.memory?.apply {
            val nextKey = keyOf(item)
            if (key != nextKey) scrollOffset = 0
            key = nextKey
            this.position = position
        }
    }

    private fun publish() {
        if (!focusAllowed || awaiting || !isAttachedToWindow || entries.isEmpty()) return
        descendantFocusability = FOCUS_AFTER_DESCENDANTS
        isFocusable = true
    }

    protected open fun focusItem(position: Int, firstItem: Boolean = false): CinemaFocusAttempt =
        layoutManager?.findViewByPosition(position).focusCinemaItem()

    fun focusRemembered(): Boolean {
        if (!focusAllowed || awaiting || hasPendingAdapterUpdates() || !isAttachedToWindow || !hasWindowFocus()) return false
        val index = rememberedPosition()
        return index != NO_POSITION && focusItem(index) == CinemaFocusAttempt.Focused
    }

    private fun entryPosition(firstItem: Boolean): Int =
        if (firstItem) entries.indexOfFirst(::canEnterFirstItem) else rememberedPosition()

    fun enterRemembered(firstItem: Boolean = false): Boolean =
        enterRememberedResult(firstItem) != CinemaFocusAttempt.Unavailable

    fun enterRememberedResult(firstItem: Boolean, timeoutMillis: Long = 220L): CinemaFocusAttempt {
        if (!focusAllowed || !isAttachedToWindow || !hasWindowFocus() || !isShown) return CinemaFocusAttempt.Unavailable
        val position = if (awaiting) NO_POSITION else entryPosition(firstItem)
        if (!awaiting && position == NO_POSITION) return CinemaFocusAttempt.Unavailable
        if (position != NO_POSITION && !hasPendingAdapterUpdates()) {
            val attempt = focusItem(position, firstItem)
            if (attempt != CinemaFocusAttempt.WaitingForLayout) {
                clearRequest()
                return attempt
            }
        }
        if (entryPending && pendingFirstItem == firstItem) return CinemaFocusAttempt.WaitingForLayout
        awaitFocusLayout(position.takeIf { it != NO_POSITION }, firstItem, entering = true, timeoutMillis = timeoutMillis)
        if (position != NO_POSITION) {
            if (firstItem) setSelectedPosition(position) else scrollToRemembered(position)
        }
        requestLayout()
        return CinemaFocusAttempt.WaitingForLayout
    }

    fun cancelPendingEntry() {
        if (entryPending) clearRequest()
    }

    protected fun moveTo(position: Int): Boolean {
        if (position !in entries.indices || !focusAllowed) return false
        if (rememberScrollOffset) setSelectedPosition(position, 0)
        if (!hasPendingAdapterUpdates()) {
            when (focusItem(position)) {
                CinemaFocusAttempt.Focused -> {
                    clearRequest()
                    return true
                }
                CinemaFocusAttempt.Unavailable -> {
                    clearRequest()
                    return false
                }
                CinemaFocusAttempt.WaitingForLayout -> Unit
            }
        }
        if (layoutTarget == position && pending != null) return true
        awaitFocusLayout(position)
        setSelectedPosition(position)
        requestLayout()
        return true
    }

    private fun awaitFocusLayout(
        position: Int?, firstItem: Boolean = false, entering: Boolean = false, timeoutMillis: Long = 220L,
    ) {
        clearRequest()
        val token = Runnable(::clearRequest)
        pending = token
        layoutTarget = position
        pendingFirstItem = firstItem
        entryPending = entering
        activationOwner = rootView.findFocus()
        requestObserver = viewTreeObserver.also { it.addOnGlobalFocusChangeListener(requestFocusListener) }
        postDelayed(token, timeoutMillis)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        publish()
        retryPendingFocus()
    }

    protected fun retryPendingFocus() {
        val request = pending ?: return
        if (awaiting) return
        post {
            if (pending !== request || awaiting || hasPendingAdapterUpdates()) return@post
            if (!focusAllowed || !stillOwnsCinemaRequest(activationOwner, rootView.findFocus(), hasFocus(), hasWindowFocus())) {
                clearRequest()
                return@post
            }
            val index = layoutTarget ?: entryPosition(pendingFirstItem)
            if (index == NO_POSITION || focusItem(index, pendingFirstItem) != CinemaFocusAttempt.WaitingForLayout) {
                clearRequest()
            } else if (layoutTarget == null) {
                layoutTarget = index
                if (pendingFirstItem) setSelectedPosition(index) else scrollToRemembered(index)
            }
        }
    }

    private fun clearRequest() {
        pending?.let(::removeCallbacks)
        requestObserver?.takeIf { it.isAlive }?.removeOnGlobalFocusChangeListener(requestFocusListener)
        requestObserver = null
        pending = null
        layoutTarget = null
        activationOwner = null
        pendingFirstItem = false
        entryPending = false
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (!hasWindowFocus) clearRequest()
    }

    private fun intercept(event: KeyEvent?): Boolean = edgeKeys.intercept(event) handle@{ direction ->
        val focused = findFocus() ?: return@handle false
        val child = findContainingViewHolder(focused)
        val index = child?.bindingAdapterPosition ?: selectedPosition
        handleDirection(index, direction)
    }

    protected open fun handleDirection(index: Int, direction: TvEdgeDirection): Boolean {
        val edge = cinemaGridEdge(index, entries.size, columns, direction, layoutDirection == LAYOUT_DIRECTION_RTL)
        val exit = when (edge) {
            CinemaGridEdge.Top -> return focusAbove()
            null -> return false
            CinemaGridEdge.Bottom -> onBottom
            CinemaGridEdge.Start -> onStart
            CinemaGridEdge.End -> onEnd
        }
        return handleCinemaEdge(edge, direction, exit)
    }

    protected fun focusAbove(): Boolean =
        onTop?.invoke() ?: handleCinemaEdge(CinemaGridEdge.Top, TvEdgeDirection.Up)

    override fun requestChildFocus(child: View?, focused: View?) {
        super.requestChildFocus(child, focused)
        if (child != null) {
            record(getChildAdapterPosition(child))
            onGridFocus(true)
        }
    }

    override fun clearChildFocus(child: View?) {
        super.clearChildFocus(child)
        post { if (!hasFocus()) onGridFocus(false) }
    }

    override fun disarmFocus(restoreFocus: Boolean) {
        val hadFocus = hasFocus()
        val windowRoot = rootView
        recordScrollOffset()
        focusAllowed = false
        descendantFocusability = FOCUS_BLOCK_DESCENDANTS
        clearRequest()
        clearCinemaFocus()
        onGridFocus(false)
        if (hadFocus && restoreFocus) {
            val next = fallback
            windowRoot.post {
                val owner = windowRoot.findFocus()
                if (windowRoot.hasWindowFocus() && (owner == null || owner === windowRoot)) next?.invoke()
            }
        }
    }

    override fun onDetachedFromWindow() {
        edgeKeys.reset()
        clearRequest()
        super.onDetachedFromWindow()
    }

    fun reset() {
        disarmFocus()
        selection?.view = null
        selection = null
        attachment?.view = null
        attachment = null
        submitted = null
        awaiting = false
        edgeKeys.reset()
        stopScroll()
        itemAdapter.submitList(null)
    }

    fun release() {
        reset()
        scope.cancel()
        adapter = null
    }
}

internal data class CinemaGridItem(val card: CinemaShelfCard, val sourceIndex: Int)

private class CinemaCatalogGridView(context: Context) : CinemaVerticalView<CinemaGridItem>(
    context, { it.card.key }, { old, new -> old.card == new.card },
) {
    private var cellWidth = 0
    private var artHeight = 0
    private var height = 0
    private var rows = false
    var onClick: (CinemaGridItem) -> Unit = {}
    var onOptions: (CinemaGridItem) -> Boolean = { false }
    var onDetails: (CinemaGridItem, Boolean) -> Boolean = { _, _ -> false }
    var onAccess: (Int) -> Unit = {}
    var loadArtwork: suspend (CinemaShelfCard) -> MediaArtwork? = { null }

    init { setRecycledViewPool(verticalPool(context)) }

    fun sizeCells(width: Int, artwork: Int, height: Int, rows: Boolean) {
        val changed = cellWidth != width || artHeight != artwork || this.height != height || this.rows != rows
        cellWidth = width
        artHeight = artwork
        this.height = height
        this.rows = rows
        if (changed) dimensionsChanged()
    }

    override fun viewType(item: CinemaGridItem) = if (rows) 1 else if (item.card.device != null) 2 else 0

    override fun createHolder(parent: ViewGroup, type: Int): CinemaCardHolder {
        val view = when (type) {
            1 -> CinemaCatalogRowView(parent.context)
            2 -> CinemaDeviceView(parent.context, focusWidth = 3f)
            else -> CinemaCoverView(parent.context, coverBorder = true)
        }
        view.layoutParams = parent.cinemaChildParams(cellWidth, height)
        return CinemaCardHolder(view)
    }

    override fun bindHolder(holder: RecyclerView.ViewHolder, item: CinemaGridItem, position: Int) {
        val cardHolder = holder as CinemaCardHolder
        val previous = cardHolder.card
        val card = item.card
        cardHolder.card = card
        holder.itemView.isFocusable = true
        cardHolder.render(card, cellWidth, artHeight, height + if (rows && card.sectionTitle != null) px(28.dp) else 0)
        fun itemAtBinding() = entries.getOrNull(holder.bindingAdapterPosition)
        holder.itemView.setOnClickListener { itemAtBinding()?.let(onClick) }
        holder.itemView.setOnLongClickListener { itemAtBinding()?.let(onOptions) == true }
        holder.itemView.setOnGenericMotionListener { _, event ->
            event.actionMasked == MotionEvent.ACTION_BUTTON_PRESS && event.actionButton == MotionEvent.BUTTON_SECONDARY &&
                itemAtBinding()?.let(onOptions) == true
        }
        holder.itemView.setOnKeyListener { _, key, event ->
            (key == KeyEvent.KEYCODE_BUTTON_Y || key == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) &&
                itemAtBinding()?.let { onDetails(it, event.action == KeyEvent.ACTION_UP) } == true
        }
        holder.itemView.setOnFocusChangeListener { _, focused ->
            cardHolder.applyFocus(focused, animate = true)
            if (focused) itemAtBinding()?.let { onAccess(it.sourceIndex) }
        }
        onAccess(item.sourceIndex)
        cardHolder.bindArtwork(previous, card, scope, loadArtwork)
    }

    override fun recycleHolder(holder: RecyclerView.ViewHolder) = (holder as CinemaCardHolder).recycle()

    fun px(dp: Dp) = (dp.value * resources.displayMetrics.density).roundToInt()
}

@Composable
internal fun LeanbackVerticalGrid(
    items: List<CinemaGridItem>,
    selection: CinemaVerticalSelection,
    modifier: Modifier = Modifier,
    listMode: Boolean = false,
    minimumCardWidth: Dp = 158.dp,
    aspectRatio: Float = 1f,
    fixedColumns: Int? = null,
    cardHeight: Dp? = null,
    inset: Dp = 12.dp,
    bottomInset: Dp = 16.dp,
    topInset: Dp = 12.dp,
    up: (() -> Boolean)? = null,
    down: (() -> Boolean)? = null,
    left: (() -> Boolean)? = null,
    right: (() -> Boolean)? = null,
    fallback: (() -> Boolean)? = up,
    onGridFocus: (Boolean) -> Unit = {},
    onOptions: (CinemaGridItem) -> Boolean = { false },
    onDetails: (CinemaGridItem, Boolean) -> Boolean = { _, _ -> false },
    onAccess: (Int) -> Unit = {},
    loadArtwork: suspend (CinemaShelfCard) -> MediaArtwork? = { null },
    onClick: (CinemaGridItem) -> Unit,
) {
    val attachment = remember { CinemaVerticalAttachment() }
    val enabled = LocalCinemaShelfFocusEnabled.current
    BoxWithConstraints(modifier.then(CinemaVerticalBoundary(attachment))) {
        val horizontalGap = if (listMode) 0.dp else 18.dp
        val verticalGap = if (listMode) 8.dp else 17.dp
        val safeInset = inset.coerceAtLeast(12.dp)
        val available = (maxWidth - safeInset * 2).coerceAtLeast(1.dp)
        val columns = if (listMode) 1 else fixedColumns ?: ((available + horizontalGap) / (minimumCardWidth + horizontalGap)).toInt().coerceAtLeast(1)
        val width = (available - horizontalGap * (columns - 1)) / columns
        val artHeight = if (listMode) 0.dp else width / aspectRatio
        val height = cardHeight ?: if (listMode) 60.dp else artHeight + 46.dp
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = ::CinemaCatalogGridView,
            onReset = { it.reset() },
            onRelease = { it.release() },
            update = { grid ->
                grid.fallback = fallback
                grid.onTop = up
                grid.onBottom = down ?: { false }
                grid.onStart = left ?: { false }
                grid.onEnd = right ?: { false }
                grid.onGridFocus = onGridFocus
                grid.onClick = onClick
                grid.onOptions = onOptions
                grid.onDetails = onDetails
                grid.onAccess = onAccess
                grid.loadArtwork = loadArtwork
                grid.configure(columns, grid.px(width), grid.px(horizontalGap), grid.px(verticalGap), grid.px(safeInset), grid.px(topInset), grid.px(bottomInset))
                grid.sizeCells(grid.px(width), grid.px(artHeight), grid.px(height), listMode)
                grid.update(items, selection, attachment, enabled)
            },
        )
    }
}

@Composable
internal fun <T : MediaLibraryItem> rememberPagingGridItems(
    paging: LazyPagingItems<T>,
    card: (T) -> CinemaShelfCard,
): List<CinemaGridItem> {
    val snapshot = paging.itemSnapshotList
    return remember(snapshot, card) {
        snapshot.items.mapIndexed { index, item -> CinemaGridItem(card(item), snapshot.placeholdersBefore + index) }
            .distinctBy { it.card.key }
    }
}

internal fun LazyPagingItems<*>.accessCinemaItem(index: Int) {
    if (index in 0 until itemCount) get(index)
}
