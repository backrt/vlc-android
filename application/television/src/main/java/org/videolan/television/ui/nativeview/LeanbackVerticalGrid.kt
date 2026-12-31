package org.videolan.television.ui.nativeview

import android.content.Context
import android.os.SystemClock
import android.view.KeyEvent
import org.videolan.vlc.gui.view.TvEdgeBump
import org.videolan.vlc.gui.view.TvEdgeDirection
import org.videolan.vlc.gui.view.TvEdgeKeys
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import androidx.leanback.widget.BaseGridView
import androidx.leanback.widget.VerticalGridView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.videolan.television.metadata.MediaArtwork
import org.videolan.vlc.gui.view.clipTvScrollViewport

internal fun VerticalGridView.configureCinemaVerticalAlignment() {
    windowAlignment = BaseGridView.WINDOW_ALIGN_BOTH_EDGE
    windowAlignmentOffset = 0
    windowAlignmentOffsetPercent = 50f
    itemAlignmentOffset = 0
    itemAlignmentOffsetPercent = 50f
    isItemAlignmentOffsetWithPadding = false
    setWindowAlignmentPreferKeyLineOverLowEdge(false)
    setWindowAlignmentPreferKeyLineOverHighEdge(false)
    focusScrollStrategy = BaseGridView.FOCUS_SCROLL_ALIGNED
    clipTvScrollViewport()
    setPaddingRelative(paddingStart, paddingTop, paddingEnd, context.dp(36))
}

internal class CinemaGridMemory(
    var key: String? = null,
    var position: Int = 0,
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
        view?.alignRemembered()
    }
    fun enter(): Boolean = view?.enterRemembered() == true
    fun cancelPendingEntry() { view?.cancelPendingEntry() }
    fun scrollToTop() {
        memory.key = null
        memory.position = 0
        view?.setSelectedPositionSmooth(0)
    }
}

// A first-card handoff follows the current list even if a different row was selected for layout.
internal fun pendingCinemaVerticalPosition(
    firstItem: Boolean, layoutTarget: Int?, entryPosition: () -> Int,
): Int = if (firstItem) entryPosition() else layoutTarget ?: entryPosition()

private val verticalPools = WeakHashMap<Context, WeakReference<RecyclerView.RecycledViewPool>>()

private fun verticalPool(context: Context): RecyclerView.RecycledViewPool =
    verticalPools[context]?.get() ?: RecyclerView.RecycledViewPool().also { pool ->
        repeat(4) { pool.setMaxRecycledViews(it, 18) }
        verticalPools[context] = WeakReference(pool)
    }

internal abstract class CinemaVerticalView<T : Any>(
    context: Context,
    private val keyOf: (T) -> String,
    sameContent: (T, T) -> Boolean,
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
    private var entryUnavailable: (() -> Unit)? = null
    private var requestObserver: ViewTreeObserver? = null
    private val requestFocusListener = ViewTreeObserver.OnGlobalFocusChangeListener { _, next ->
        if (!stillOwnsCinemaRequest(activationOwner, next, hasFocus(), hasWindowFocus())) clearRequest()
    }
    private val notifyFocusLost = Runnable { if (!hasFocus() && isShown) onGridFocus(false) }
    private var awaiting = false
    private var focusAllowed = false
    private var columnWidth = 0
    private val edgeKeys = TvEdgeKeys()
    private var lastNavigation = 0L
    private var selection: CinemaVerticalSelection? = null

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
        configureCinemaVerticalAlignment()
        setFocusDrawingOrderEnabled(true)
        setNumColumns(1)
        setInitialPrefetchItemCount(6)
        setHasFixedSize(true)
        setItemViewCacheSize(6)
        itemAnimator = null
        isSaveEnabled = false
        isFocusable = false
        descendantFocusability = FOCUS_BLOCK_DESCENDANTS
        setOnKeyInterceptListener(::intercept)
        adapter = itemAdapter
    }

    protected open fun canFocus(item: T) = true
    protected open fun canEnterFirstItem(item: T) = canFocus(item)
    protected abstract fun viewType(item: T): Int
    protected abstract fun createHolder(parent: ViewGroup, type: Int): RecyclerView.ViewHolder
    protected abstract fun bindHolder(holder: RecyclerView.ViewHolder, item: T, position: Int)
    protected abstract fun recycleHolder(holder: RecyclerView.ViewHolder)

    fun configure(columns: Int, width: Int, horizontalGap: Int, verticalGap: Int, inset: Int, top: Int) {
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
        if (paddingStart != inset || paddingTop != top || paddingEnd != inset) {
            setPaddingRelative(inset, top, inset, paddingBottom)
        }
    }

    protected fun dimensionsChanged() { if (itemAdapter.itemCount > 0) itemAdapter.notifyItemRangeChanged(0, itemAdapter.itemCount) }

    fun update(items: List<T>, state: CinemaVerticalSelection, enabled: Boolean = true) {
        if (selection !== state) {
            clearRequest()
            selection?.takeIf { it.view === this }?.view = null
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
                if (!hasFocus()) selectedPosition = target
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
        if (!awaiting) rememberedPosition().takeIf { it != NO_POSITION }?.let(::setSelectedPosition)
    }

    protected fun record(position: Int) {
        val item = entries.getOrNull(position) ?: return
        selection?.memory?.apply {
            key = keyOf(item)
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
        if (!focusAllowed || awaiting || hasPendingAdapterUpdates() || !isAttachedToWindow || !hasWindowFocus() || !isShown) return false
        val index = rememberedPosition()
        return index != NO_POSITION && focusItem(index) == CinemaFocusAttempt.Focused
    }

    protected fun firstEntryPosition(): Int = entries.indexOfFirst(::canEnterFirstItem)

    private fun entryPosition(firstItem: Boolean): Int =
        if (firstItem) firstEntryPosition() else rememberedPosition()

    fun enterRemembered(firstItem: Boolean = false): Boolean =
        enterRememberedResult(firstItem) != CinemaFocusAttempt.Unavailable

    fun enterRememberedResult(
        firstItem: Boolean, timeoutMillis: Long = 220L, onUnavailable: (() -> Unit)? = null,
    ): CinemaFocusAttempt {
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
        awaitFocusLayout(
            position.takeIf { it != NO_POSITION }, firstItem, entering = true,
            timeoutMillis = timeoutMillis, onUnavailable = onUnavailable,
        )
        if (position != NO_POSITION) selectedPosition = position
        requestLayout()
        return CinemaFocusAttempt.WaitingForLayout
    }

    fun cancelPendingEntry() {
        if (entryPending) clearRequest()
    }

    fun cancelFocusRequest() {
        clearRequest()
        removeCallbacks(notifyFocusLost)
        edgeKeys.reset()
    }

    protected fun moveTo(position: Int): Boolean {
        if (position !in entries.indices || !focusAllowed) return false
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
        setSelectedPositionSmooth(position)
        return true
    }

    private fun awaitFocusLayout(
        position: Int?, firstItem: Boolean = false, entering: Boolean = false, timeoutMillis: Long = 220L,
        onUnavailable: (() -> Unit)? = null,
    ) {
        clearRequest()
        val token = Runnable(::failPendingEntry)
        pending = token
        layoutTarget = position
        pendingFirstItem = firstItem
        entryPending = entering
        entryUnavailable = onUnavailable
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
            if (!isShown || !focusAllowed || !stillOwnsCinemaRequest(activationOwner, rootView.findFocus(), hasFocus(), hasWindowFocus())) {
                clearRequest()
                return@post
            }
            val index = pendingCinemaVerticalPosition(pendingFirstItem, layoutTarget) { entryPosition(pendingFirstItem) }
            val attempt = if (index == NO_POSITION) CinemaFocusAttempt.Unavailable else focusItem(index, pendingFirstItem)
            if (pending !== request) return@post
            when (attempt) {
                CinemaFocusAttempt.Focused -> clearRequest()
                CinemaFocusAttempt.Unavailable -> failPendingEntry()
                CinemaFocusAttempt.WaitingForLayout -> if (layoutTarget != index) {
                    layoutTarget = index
                    selectedPosition = index
                }
            }
        }
    }

    private fun failPendingEntry() {
        val fallback = entryUnavailable?.takeIf {
            stillOwnsCinemaRequest(activationOwner, rootView.findFocus(), hasFocus(), hasWindowFocus())
        }
        clearRequest()
        fallback?.invoke()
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
        entryUnavailable = null
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (!hasWindowFocus) clearRequest()
    }

    suspend fun awaitStableArtworkLayout() = awaitPosterLayoutIdle { lastNavigation }

    private fun intercept(event: KeyEvent?): Boolean = edgeKeys.intercept(event) handle@{ direction ->
        lastNavigation = SystemClock.uptimeMillis()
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
        removeCallbacks(notifyFocusLost)
        post(notifyFocusLost)
    }

    override fun disarmFocus(restoreFocus: Boolean) {
        val hadFocus = hasFocus()
        val windowRoot = rootView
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
        cancelFocusRequest()
        super.onDetachedFromWindow()
    }

    fun reset() {
        disarmFocus()
        selection?.takeIf { it.view === this }?.view = null
        selection = null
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

internal class CinemaCatalogGridView(context: Context) : CinemaVerticalView<CinemaGridItem>(
    context, { it.card.key }, { old, new -> old == new },
) {
    private var cellWidth = 0
    private var artHeight = 0
    private var height = 0
    private var rows = false
    private var browserRows = false
    var onClick: (CinemaGridItem) -> Unit = {}
    var onOptions: (CinemaGridItem) -> Boolean = { false }
    var onDetails: (CinemaGridItem, Boolean) -> Boolean = { _, _ -> false }
    var onAccess: (Int) -> Unit = {}
    var onRetryPaging: () -> Unit = {}
    fun retryPaging() = onRetryPaging()
    var menuKeysEnabled = false
    var onItemFocus: (CinemaGridItem) -> Unit = {}
    var onItemBound: (CinemaGridItem) -> Unit = {}
    var loadArtwork: suspend (CinemaShelfCard) -> MediaArtwork? = { null }

    init { setRecycledViewPool(verticalPool(context)) }

    fun sizeCells(width: Int, artwork: Int, height: Int, rows: Boolean, browserRows: Boolean) {
        val changed = cellWidth != width || artHeight != artwork || this.height != height || this.rows != rows || this.browserRows != browserRows
        cellWidth = width
        artHeight = artwork
        this.height = height
        this.rows = rows
        this.browserRows = browserRows
        if (changed) dimensionsChanged()
    }

    override fun viewType(item: CinemaGridItem) = if (browserRows) 3 else if (rows) 1 else if (item.card.device != null) 2 else 0

    override fun createHolder(parent: ViewGroup, type: Int): CinemaCardHolder {
        val view = when (type) {
            1 -> CinemaCatalogRowView(parent.context)
            3 -> CinemaCatalogRowView(parent.context, browserStyle = true)
            2 -> CinemaDeviceView(parent.context)
            else -> CinemaCoverView(parent.context, infuse = true)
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
        val art = if (rows) artHeight else cinemaArtworkHeight(cellWidth, card.artworkRole, artHeight)
        val cardHeight = if (rows || browserRows || card.device != null) {
            height + if (rows && card.sectionTitle != null) context.dp(28) else 0
        } else art + card.coverLabelHeight(coverBorder = false, context::dp)
        cardHolder.render(card, cellWidth, art, cardHeight)
        fun itemAtBinding() = entries.getOrNull(holder.bindingAdapterPosition)
        holder.itemView.setOnClickListener { itemAtBinding()?.let(onClick) }
        holder.itemView.setOnLongClickListener { itemAtBinding()?.let(onOptions) == true }
        holder.itemView.setOnGenericMotionListener { _, event ->
            event.isCinemaOptionsClick() &&
                itemAtBinding()?.let(onOptions) == true
        }
        holder.itemView.setOnKeyListener { _, key, event ->
            when {
                menuKeysEnabled && key.isCinemaOptionsKey() -> {
                    if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) itemAtBinding()?.let(onOptions)
                    true
                }
                key == KeyEvent.KEYCODE_BUTTON_Y || key == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE ->
                    itemAtBinding()?.let { onDetails(it, event.action == KeyEvent.ACTION_UP && !event.isCanceled) } == true
                else -> false
            }
        }
        holder.itemView.setOnFocusChangeListener { _, focused ->
            cardHolder.applyFocus(focused, animate = true)
            if (focused) itemAtBinding()?.let {
                onAccess(it.sourceIndex)
                onItemFocus(it)
            }
        }
        onAccess(item.sourceIndex)
        onItemBound(item)
        cardHolder.bindArtwork(previous, card, scope, loadArtwork)
    }

    override fun recycleHolder(holder: RecyclerView.ViewHolder) = (holder as CinemaCardHolder).recycle()

}
