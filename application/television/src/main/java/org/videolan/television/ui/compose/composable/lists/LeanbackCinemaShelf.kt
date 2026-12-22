package org.videolan.television.ui.compose.composable.lists

import org.videolan.television.ui.compose.theme.CinemaCopperGlow
import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.LruCache
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import org.videolan.vlc.gui.view.TvEdgeBump
import org.videolan.vlc.gui.view.TvEdgeDirection
import org.videolan.vlc.gui.view.TvEdgeKeys
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.leanback.widget.BaseGridView
import androidx.leanback.widget.HorizontalGridView
import androidx.leanback.widget.OnChildViewHolderSelectedListener
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.videolan.television.metadata.MediaArtwork

internal data class CinemaShelfCard(
    val key: String,
    val title: String,
    val width: Dp,
    @DrawableRes val icon: Int,
    val detail: String? = null,
    val image: Bitmap? = null,
    val artKey: String? = null,
    val tint: Int = CinemaCopperGlow.toArgb(),
    val progress: Float? = null,
    val badge: String? = null,
    val timestamp: String? = null,
    val folderCovers: List<Bitmap> = emptyList(),
    val inlineDescription: Boolean = false,
    val roundArtwork: Boolean = false,
    val seen: Boolean = false,
    val favorite: Boolean = false,
    val device: CinemaShelfDevice? = null,
    val badgeAtStart: Boolean = false,
    val sectionTitle: String? = null,
    val wideArtwork: Boolean = false,
)

internal data class CinemaShelfDevice(
    val status: String? = null,
    val usage: Float? = null,
    val usageLabel: String? = null,
)

internal class CinemaShelfSelection(var key: String = "", var position: Int = 0) {
    val bringIntoView = BringIntoViewRequester()
    var isScrollInProgress by mutableStateOf(false)
        internal set
    var lastHorizontalActivity by mutableStateOf(0L)
        internal set
    private var grid by mutableStateOf<CinemaGridView?>(null)

    val isReady: Boolean get() = grid != null
    val hasFocus: Boolean get() = grid?.hasFocus() == true

    fun requestFocus(firstCard: Boolean = false): Boolean = grid?.restoreSelectedCardFocus(firstCard) == true

    internal fun attach(view: CinemaGridView) {
        grid = view
    }

    internal fun detach(view: CinemaGridView) {
        if (grid === view) grid = null
    }
}

private val SelectionSaver = listSaver<CinemaShelfSelection, Any>(
    save = { listOf(it.key, it.position) },
    restore = { CinemaShelfSelection(it[0] as String, it[1] as Int) },
)

@Composable
internal fun rememberCinemaShelfSelection(): CinemaShelfSelection =
    rememberSaveable(saver = SelectionSaver) { CinemaShelfSelection() }

internal val LocalCinemaShelfFocusEnabled = staticCompositionLocalOf { true }
internal val LocalCinemaShelfFocusFallback = staticCompositionLocalOf<FocusRequester?> { null }

internal fun View.focusedCinemaGrid(): CinemaGridView? =
    generateSequence(findFocus()) { it.parent as? View }.filterIsInstance<CinemaGridView>().firstOrNull()

internal class CinemaShelfAttachment {
    var grid: CinemaGridView? = null
}

private data class ShelfFocusBoundary(val shelf: CinemaShelfAttachment) :
    ModifierNodeElement<ShelfFocusBoundaryNode>() {
    override fun create() = ShelfFocusBoundaryNode(shelf)
    override fun update(node: ShelfFocusBoundaryNode) { node.shelf = shelf }
}

private class ShelfFocusBoundaryNode(var shelf: CinemaShelfAttachment) : Modifier.Node() {
    // This is on the parent LayoutNode. Its detach runs before AndroidView's removeAndroidView.
    override fun onDetach() { shelf.grid?.disarmFocus() }
}

@Composable
internal fun LeanbackCinemaShelf(
    cards: List<CinemaShelfCard>,
    inset: Dp,
    modifier: Modifier = Modifier,
    selection: CinemaShelfSelection = rememberCinemaShelfSelection(),
    artworkHeight: Dp = 104.dp,
    verticalInset: Dp = 12.dp,
    spacing: Dp = 18.dp,
    enabled: Boolean = true,
    onMoveUp: (() -> Boolean)? = null,
    onMoveDown: (() -> Boolean)? = null,
    onMoveStart: (() -> Boolean)? = null,
    loadArtwork: (suspend (CinemaShelfCard) -> MediaArtwork?)? = null,
    onFocused: (String, Boolean) -> Unit = { _, _ -> },
    onOptions: ((String, Int) -> Boolean)? = null,
    onDetails: ((String, Boolean) -> Boolean)? = null,
    onClick: (String) -> Unit,
) {
    val shelf = remember { CinemaShelfAttachment() }
    val focusEnabled = enabled && LocalCinemaShelfFocusEnabled.current
    val fallback = LocalCinemaShelfFocusFallback.current
    val device = cards.firstOrNull()?.device != null
    val hasDetail = cards.any { !it.detail.isNullOrBlank() }
    val cardHeight = if (device) 104.dp else artworkHeight + 28.dp + if (hasDetail) 16.dp else 0.dp
    // Keep room for the lifted artwork and glow, including compact detail rows.
    val gutter = maxOf(verticalInset, 10.dp)
    Box(modifier.then(ShelfFocusBoundary(shelf)).bringIntoViewRequester(selection.bringIntoView)) {
        AndroidView(
            modifier = Modifier.fillMaxWidth().height(cardHeight + gutter * 2)
                .onPreviewKeyEvent {
                    (it.key == Key.DirectionUp || it.key == Key.DirectionDown) &&
                        shelf.grid?.interceptShelfKey(it.nativeKeyEvent) == true
                },
            factory = { CinemaGridView(it) },
            onReset = CinemaGridView::reset,
            onRelease = CinemaGridView::release,
            update = { grid ->
                grid.bind(shelf)
                grid.focusFallback = fallback
                grid.updateFocusAvailability(focusEnabled, cards)
                grid.moveUp = onMoveUp
                grid.moveDown = onMoveDown
                grid.moveStart = onMoveStart
                grid.onCardFocus = onFocused
                grid.onCardClick = onClick
                grid.onCardOptions = { key, position -> onOptions?.invoke(key, position) == true }
                grid.onCardDetails = { key, released -> onDetails?.invoke(key, released) == true }
                grid.artwork = { loadArtwork?.invoke(it) }
                grid.update(cards, selection, inset, gutter, spacing, artworkHeight, cardHeight)
            },
        )
    }
}

private val recycledPools = WeakHashMap<Context, WeakReference<RecyclerView.RecycledViewPool>>()

private fun shelfPool(context: Context): RecyclerView.RecycledViewPool =
    recycledPools[context]?.get() ?: RecyclerView.RecycledViewPool().also {
        it.setMaxRecycledViews(0, 12)
        it.setMaxRecycledViews(1, 8)
        recycledPools[context] = WeakReference(it)
    }

internal class CinemaGridView(
    context: Context,
    private val ownsVerticalNavigation: Boolean = true,
) : HorizontalGridView(context), CinemaNativeFocus {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val cardsAdapter = CinemaCardAdapter(scope, this)
    private var submitted: List<CinemaShelfCard>? = null
    private var selection: CinemaShelfSelection? = null
    private var attachment: CinemaShelfAttachment? = null
    private var focusAllowed = false
    private var awaitingCards = false
    private var focusedKey: String? = null
    private val edgeKeys = TvEdgeKeys()

    var onFocusLayoutChanged: (() -> Unit)? = null
    var moveUp: (() -> Boolean)? = null
    var moveDown: (() -> Boolean)? = null
    var moveStart: (() -> Boolean)? = null
    var onCardFocus: (String, Boolean) -> Unit = { _, _ -> }
    var onCardClick: (String) -> Unit = {}
    var onCardOptions: (String, Int) -> Boolean = { _, _ -> false }
    var onCardDetails: (String, Boolean) -> Boolean = { _, _ -> false }
    var artwork: suspend (CinemaShelfCard) -> MediaArtwork? = { null }
    var focusFallback: FocusRequester? = null

    init {
        windowAlignment = BaseGridView.WINDOW_ALIGN_BOTH_EDGE
        // At the end, clamp the row to its trailing padding instead of scrolling to the keyline.
        setWindowAlignmentPreferKeyLineOverHighEdge(false)
        windowAlignmentOffsetPercent = BaseGridView.WINDOW_ALIGN_OFFSET_PERCENT_DISABLED
        itemAlignmentOffset = 0
        itemAlignmentOffsetPercent = 0f
        focusScrollStrategy = BaseGridView.FOCUS_SCROLL_ALIGNED
        setNumRows(1)
        setInitialPrefetchItemCount(6)
        setHasFixedSize(true)
        setItemViewCacheSize(6)
        setRecycledViewPool(shelfPool(context))
        itemAnimator = null
        isSaveEnabled = false
        clipChildren = false
        clipToPadding = false
        isFocusable = false
        descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        // BaseGridView calls this before dispatching to children or starting native focus search.
        setOnKeyInterceptListener { interceptShelfKey(it) }
        addOnChildViewHolderSelectedListener(object : OnChildViewHolderSelectedListener() {
            override fun onChildViewHolderSelected(
                parent: RecyclerView, child: RecyclerView.ViewHolder?, position: Int, subposition: Int,
            ) {
                val holder = child as? CinemaCardHolder ?: return
                if (holder.itemView.hasFocus()) onHolderFocus(holder, true)
            }
        })
        addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                selection?.let {
                    it.lastHorizontalActivity = SystemClock.uptimeMillis()
                    it.isScrollInProgress = newState != RecyclerView.SCROLL_STATE_IDLE
                }
            }
        })
        adapter = cardsAdapter
    }

    fun bind(shelf: CinemaShelfAttachment) {
        if (attachment === shelf) return
        unbind()
        attachment = shelf
        shelf.grid = this
    }

    private fun unbind() {
        attachment?.let { if (it.grid === this) it.grid = null }
        attachment = null
    }

    fun updateFocusAvailability(enabled: Boolean, cards: List<CinemaShelfCard>) {
        val allowFocus = enabled && cards.isNotEmpty()
        val key = focusedKey
        if (!allowFocus || (key != null && submitted !== cards && cards.none { it.key == key })) {
            disarmFocus()
        }
        focusAllowed = allowFocus
    }

    fun update(
        cards: List<CinemaShelfCard>, state: CinemaShelfSelection,
        inset: Dp, gutter: Dp, spacing: Dp, artworkHeight: Dp, cardHeight: Dp,
    ) {
        // Use the Activity-backed resources of this actual view, after TV density adaptation.
        val horizontalPaddingPx = pixels(inset.value)
        val verticalPixels = pixels(gutter.value)
        val spacePixels = pixels(spacing.value)
        if (windowAlignmentOffset != horizontalPaddingPx) windowAlignmentOffset = horizontalPaddingPx
        if (paddingStart != horizontalPaddingPx || paddingEnd != horizontalPaddingPx || paddingTop != verticalPixels) {
            setPaddingRelative(horizontalPaddingPx, verticalPixels, horizontalPaddingPx, verticalPixels)
        }
        if (horizontalSpacing != spacePixels) horizontalSpacing = spacePixels
        val heightPixels = pixels(cardHeight.value)
        cardsAdapter.artworkHeight = pixels(artworkHeight.value)
        if (cardsAdapter.cardHeight != heightPixels) {
            cardsAdapter.cardHeight = heightPixels
            setRowHeight(heightPixels)
            if (cardsAdapter.itemCount > 0) cardsAdapter.notifyItemRangeChanged(0, cardsAdapter.itemCount)
        }
        val selectionChanged = selection !== state
        if (selectionChanged) selection?.detach(this)
        selection = state
        if (submitted === cards && !selectionChanged) {
            publishFocusTarget()
            return
        }
        state.detach(this)
        submitted = cards
        awaitingCards = true
        cardsAdapter.submitList(cards) {
            if (submitted !== cards || selection !== state) return@submitList
            awaitingCards = false
            if (cards.isEmpty()) return@submitList
            val saved = cards.indexOfFirst { it.key == state.key }
            val index = if (saved >= 0) saved else state.position.coerceIn(cards.indices)
            if (selectedPosition != index) selectedPosition = index
            if (!hasPendingAdapterUpdates()) publishFocusTarget()
            onFocusLayoutChanged?.invoke()
        }
    }

    private fun publishFocusTarget() {
        val state = selection ?: return
        val item = layoutManager?.findViewByPosition(selectedPosition)
        if (focusAllowed && !awaitingCards && isAttachedToWindow && item?.isLaidOut == true) {
            descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
            isFocusable = true
            state.attach(this)
        } else state.detach(this)
    }

    fun firstCardHasFocus(): Boolean = layoutManager?.findViewByPosition(0)?.hasFocus() == true

    fun restoreSelectedCardFocus(firstCard: Boolean = false): Boolean =
        focusCard(firstCard) == CinemaFocusAttempt.Focused

    fun focusCard(firstCard: Boolean): CinemaFocusAttempt {
        val state = selection ?: return CinemaFocusAttempt.WaitingForLayout
        if (!focusAllowed) return CinemaFocusAttempt.Unavailable
        if (!isAttachedToWindow || awaitingCards || hasPendingAdapterUpdates()) return CinemaFocusAttempt.WaitingForLayout
        if (!hasWindowFocus()) return CinemaFocusAttempt.Unavailable
        val cards = cardsAdapter.currentList
        if (cards.isEmpty()) return CinemaFocusAttempt.Unavailable
        val saved = cards.indexOfFirst { it.key == state.key }
        val index = if (firstCard) 0 else if (saved >= 0) saved else state.position.coerceIn(cards.indices)
        val item = layoutManager?.findViewByPosition(index)
        if (item?.isLaidOut == true && !item.isLayoutRequested) descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        val attempt = item.focusCinemaItem()
        if (attempt == CinemaFocusAttempt.WaitingForLayout && selectedPosition != index) selectedPosition = index
        return attempt
    }

    fun onHolderFocus(holder: CinemaCardHolder, gained: Boolean) {
        val key = holder.card?.key ?: return
        if (gained) {
            val position = holder.bindingAdapterPosition
            if (position != RecyclerView.NO_POSITION) selection?.let {
                it.key = key
                it.position = position
            }
            if (focusedKey != key) {
                focusedKey?.let { onCardFocus(it, false) }
                focusedKey = key
                onCardFocus(key, true)
            }
        } else if (focusedKey == key) {
            focusedKey = null
            onCardFocus(key, false)
        }
    }

    fun interceptShelfKey(event: KeyEvent?): Boolean = edgeKeys.intercept(event) handle@{ direction ->
        val focused = findFocus() ?: return@handle false
        if (!direction.horizontal) {
            if (!ownsVerticalNavigation) return@handle false
            val up = direction == TvEdgeDirection.Up
            val handoff = if (up) moveUp else moveDown
            return@handle handoff?.invoke()
                ?: handleCinemaEdge(if (up) CinemaGridEdge.Top else CinemaGridEdge.Bottom, direction)
        }
        selection?.lastHorizontalActivity = SystemClock.uptimeMillis()
        val holder = findContainingViewHolder(focused)
        val position = holder?.bindingAdapterPosition ?: selectedPosition
        val edge = cinemaShelfEdge(position, cardsAdapter.itemCount, direction, layoutDirection == LAYOUT_DIRECTION_RTL)
        handleCinemaEdge(edge, direction, if (edge == CinemaGridEdge.Start) moveStart else null)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        publishFocusTarget()
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        publishFocusTarget()
        onFocusLayoutChanged?.invoke()
    }

    override fun onDetachedFromWindow() {
        edgeKeys.reset()
        forgetFocusTarget()
        super.onDetachedFromWindow()
    }

    private fun forgetFocusTarget() {
        focusedKey?.let { onCardFocus(it, false) }
        focusedKey = null
        selection?.detach(this)
        selection?.isScrollInProgress = false
    }

    override fun disarmFocus(restoreFocus: Boolean) {
        focusAllowed = false
        descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        val hadFocus = hasFocus()
        val root = rootView as? ViewGroup
        clearCinemaFocus()
        val fallback = focusFallback
        if (hadFocus && restoreFocus && fallback != null && root != null) root.post {
            val focused = root.findFocus()
            if (root.hasWindowFocus() && (focused == null || focused === root)) fallback.tryCinemaFocus()
        }
        forgetFocusTarget()
    }

    fun reset() {
        disarmFocus()
        unbind()
        submitted = null
        selection = null
        awaitingCards = false
        edgeKeys.reset()
        stopScroll()
        cardsAdapter.submitList(null)
    }

    fun release() {
        reset()
        scope.cancel()
        adapter = null
    }

    fun pixels(dp: Float): Int = (dp * resources.displayMetrics.density).roundToInt()
}

private val artworkCache = object : LruCache<String, MediaArtwork>(8 * 1024 * 1024) {
    override fun sizeOf(key: String, value: MediaArtwork) = value.bitmap.allocationByteCount
}
private val artworkDecoders = Semaphore(3)

private class CinemaCardAdapter(
    private val scope: CoroutineScope,
    private val grid: CinemaGridView,
) : ListAdapter<CinemaShelfCard, CinemaCardHolder>(object : DiffUtil.ItemCallback<CinemaShelfCard>() {
    override fun areItemsTheSame(old: CinemaShelfCard, new: CinemaShelfCard) = old.key == new.key
    override fun areContentsTheSame(old: CinemaShelfCard, new: CinemaShelfCard) = old == new
}) {
    private val ids = mutableMapOf<String, Long>()
    private var nextId = 0L
    var artworkHeight = 0
    var cardHeight = 0

    init {
        setHasStableIds(true)
    }

    override fun getItemId(position: Int) = ids.getOrPut(getItem(position).key) { nextId++ }
    override fun getItemViewType(position: Int) = if (getItem(position).device == null) 0 else 1

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CinemaCardHolder {
        val view = if (viewType == 0) CinemaCoverView(parent.context) else CinemaDeviceView(parent.context)
        // Leanback casts each direct child to its own LayoutParams subclass.
        view.layoutParams = parent.cinemaChildParams(0, 0)
        return CinemaCardHolder(view)
    }

    override fun onBindViewHolder(holder: CinemaCardHolder, position: Int) {
        val card = getItem(position)
        val previous = holder.card
        if (previous?.key != card.key && holder.itemView.hasFocus()) grid.onHolderFocus(holder, false)
        holder.card = card
        holder.render(card, grid.pixels(card.width.value), artworkHeight, cardHeight)
        holder.itemView.setOnClickListener { holder.card?.let { grid.onCardClick(it.key) } }
        holder.itemView.setOnLongClickListener {
            val index = holder.bindingAdapterPosition
            index != RecyclerView.NO_POSITION && holder.card?.let { grid.onCardOptions(it.key, index) } == true
        }
        holder.itemView.setOnGenericMotionListener { _, event ->
            val index = holder.bindingAdapterPosition
            event.actionMasked == MotionEvent.ACTION_BUTTON_PRESS && event.actionButton == MotionEvent.BUTTON_SECONDARY &&
                index != RecyclerView.NO_POSITION && holder.card?.let { grid.onCardOptions(it.key, index) } == true
        }
        holder.itemView.setOnKeyListener { _, code, event ->
            (code == KeyEvent.KEYCODE_BUTTON_Y || code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) &&
                holder.card?.let { grid.onCardDetails(it.key, event.action == KeyEvent.ACTION_UP) } == true
        }
        holder.itemView.onFocusChangeListener = View.OnFocusChangeListener { _, focused ->
            holder.applyFocus(focused, animate = true)
            grid.onHolderFocus(holder, focused)
        }
        if (holder.itemView.hasFocus()) grid.onHolderFocus(holder, true)
        holder.bindArtwork(previous, card, scope, grid.artwork)
    }

    override fun onViewRecycled(holder: CinemaCardHolder) {
        grid.onHolderFocus(holder, false)
        holder.recycle()
    }
}

internal class CinemaCardHolder(private val view: CinemaShelfCardView) : RecyclerView.ViewHolder(view) {
    var card: CinemaShelfCard? = null
    private val artwork = CinemaCardArtwork(::showArtwork)

    fun render(card: CinemaShelfCard, width: Int, artworkHeight: Int, height: Int) {
        val params = view.layoutParams
        if (params.width != width || params.height != height) {
            params.width = width
            params.height = height
            view.requestLayout()
        }
        view.bind(card, artworkHeight)
        applyFocus(view.hasFocus(), animate = false)
    }

    fun bindArtwork(
        previous: CinemaShelfCard?,
        next: CinemaShelfCard,
        scope: CoroutineScope,
        load: suspend (CinemaShelfCard) -> MediaArtwork?,
    ) = artwork.bind(previous, next, scope, load)

    fun showArtwork(bitmap: Bitmap?, tint: Int) = view.showArtwork(bitmap, tint)

    fun applyFocus(focused: Boolean, animate: Boolean) = view.applyFocus(focused, animate)

    fun recycle() {
        TvEdgeBump.clear(view)
        artwork.clear()
        card = null
        view.onFocusChangeListener = null
        view.setOnClickListener(null)
        view.setOnLongClickListener(null)
        view.setOnGenericMotionListener(null)
        view.setOnKeyListener(null)
        view.clearArtwork()
        view.applyFocus(false, animate = false)
    }
}


/** Shared artwork cache and cancellation for both shelf cards and native rows. */
internal class CinemaCardArtwork(private val showArtwork: (Bitmap?, Int) -> Unit) {
    private var artworkJob: Job? = null
    private var card: CinemaShelfCard? = null

    fun bind(
        previous: CinemaShelfCard?,
        next: CinemaShelfCard,
        scope: CoroutineScope,
        load: suspend (CinemaShelfCard) -> MediaArtwork?,
    ) {
        val key = next.artKey
        if (previous?.key == next.key && previous.artKey == key && previous.image === next.image &&
            previous.tint == next.tint
        ) return
        card = next
        artworkJob?.cancel()
        val cached = key?.let(artworkCache::get)
        showArtwork(next.image ?: cached?.bitmap, cached?.ambientColor ?: next.tint)
        if (key == null || cached != null || next.image != null) return
        artworkJob = scope.launch {
            val image = withContext(Dispatchers.IO) {
                artworkDecoders.withPermit {
                    artworkCache.get(key) ?: load(next)?.also {
                        it.bitmap.prepareToDraw()
                        artworkCache.put(key, it)
                    }
                }
            } ?: return@launch
            val bound = card
            if (bound?.key == next.key && bound.artKey == key) showArtwork(image.bitmap, image.ambientColor)
        }
    }

    fun clear() {
        artworkJob?.cancel()
        artworkJob = null
        card = null
    }
}
