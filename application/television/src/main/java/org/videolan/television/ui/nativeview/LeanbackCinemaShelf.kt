package org.videolan.television.ui.nativeview

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.SystemClock
import android.util.LruCache
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import androidx.annotation.DrawableRes
import org.videolan.vlc.gui.tv.infuse.InfuseTokens
import org.videolan.vlc.gui.view.TvEdgeBump
import org.videolan.vlc.gui.view.TvEdgeDirection
import org.videolan.vlc.gui.view.TvEdgeKeys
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
import org.videolan.television.metadata.ArtworkRole

internal data class CinemaShelfCard(
    val key: String,
    val title: String,
    val width: Float,
    @DrawableRes val icon: Int,
    val detail: String? = null,
    val image: Bitmap? = null,
    val artKey: String? = null,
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
    val upNext: Boolean = false,
    val wideArtwork: Boolean = false,
    val artworkRole: ArtworkRole? = null,
    val tilePreset: InfuseTokens.TilePreset? = null,
    val tileCover: CinemaTileCover? = null,
)

internal data class CinemaShelfDevice(
    val status: String? = null,
    val usage: Float? = null,
    val usageLabel: String? = null,
)

internal open class CinemaShelfSelection(var key: String = "", var position: Int = 0) {
    open var isScrollInProgress = false
    open var lastHorizontalActivity = 0L
    protected open var grid: CinemaGridView? = null

    fun columnIn(cards: List<CinemaShelfCard>): Int =
        cards.indexOfFirst { it.key == key }.takeIf { it >= 0 } ?: position.coerceIn(cards.indices)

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

internal fun View.focusedCinemaGrid(): CinemaGridView? =
    generateSequence(findFocus()) { it.parent as? View }.filterIsInstance<CinemaGridView>().firstOrNull()

private val recycledPools = WeakHashMap<Context, WeakReference<RecyclerView.RecycledViewPool>>()

private fun shelfPool(context: Context): RecyclerView.RecycledViewPool =
    recycledPools[context]?.get() ?: RecyclerView.RecycledViewPool().also {
        it.setMaxRecycledViews(0, 12)
        it.setMaxRecycledViews(1, 8)
        it.setMaxRecycledViews(2, 8)
        it.setMaxRecycledViews(3, 10)
        recycledPools[context] = WeakReference(it)
    }

internal class CinemaGridView(
    context: Context,
    private val ownsVerticalNavigation: Boolean = true,
    private val infuseCards: Boolean = false,
) : HorizontalGridView(context), CinemaNativeFocus {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val cardsAdapter = CinemaCardAdapter(scope, this, infuseCards)
    private var submitted: List<CinemaShelfCard>? = null
    private var selection: CinemaShelfSelection? = null
    private var focusAllowed = false
    private var awaitingCards = false
    private var focusedKey: String? = null
    private var rowHeight = ViewGroup.LayoutParams.WRAP_CONTENT
    private val edgeKeys = TvEdgeKeys()

    var entryColumn: (() -> Int?)? = null
    var onFocusLayoutChanged: (() -> Unit)? = null
    var moveUp: (() -> Boolean)? = null
    var moveDown: (() -> Boolean)? = null
    var moveStart: (() -> Boolean)? = null
    var onCardFocus: (String, Boolean) -> Unit = { _, _ -> }
    var onCardClick: (String) -> Unit = {}
    var onCardOptions: ((String, Int) -> Boolean)? = null
    var onCardPlay: ((String) -> Unit)? = null
    var onCardDetails: (String, Boolean) -> Boolean = { _, _ -> false }
    var artwork: suspend (CinemaShelfCard) -> MediaArtwork? = { null }
    var focusFallback: (() -> Boolean)? = null

    init {
        configureCinemaHorizontalAlignment()
        setNumRows(1)
        // Align the last visible label in cards with different artwork heights or subtitle counts.
        setGravity(Gravity.BOTTOM or Gravity.START)
        setInitialPrefetchItemCount(6)
        setHasFixedSize(false)
        setItemViewCacheSize(6)
        setRecycledViewPool(shelfPool(context))
        itemAnimator = null
        isSaveEnabled = false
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
            override fun onChildViewHolderSelectedAndPositioned(
                parent: RecyclerView, child: RecyclerView.ViewHolder?, position: Int, subposition: Int,
            ) {
                onFocusLayoutChanged?.invoke()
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

    private fun updateFocusAvailability(enabled: Boolean, cards: List<CinemaShelfCard>) {
        val allowFocus = enabled && cards.isNotEmpty()
        val key = focusedKey
        if (!allowFocus || (key != null && submitted !== cards && cards.none { it.key == key })) {
            disarmFocus()
        }
        focusAllowed = allowFocus
    }

    fun update(
        cards: List<CinemaShelfCard>, state: CinemaShelfSelection,
        inset: Float, spacing: Float, fallbackArtworkHeight: Float,
        enabled: Boolean = true,
    ) {
        updateFocusAvailability(enabled, cards)
        // Use the Activity-backed resources of this actual view, after TV density adaptation.
        val horizontalPaddingPx = pixels(inset)
        val topPadding = pixels(CinemaShelfFocusGutter)
        val bottomPadding = if (infuseCards) 0 else cinemaShelfBottomPadding(::pixels)
        val spacePixels = pixels(spacing)
        if (paddingStart != horizontalPaddingPx || paddingEnd != horizontalPaddingPx ||
            paddingTop != topPadding || paddingBottom != bottomPadding
        ) {
            setPaddingRelative(horizontalPaddingPx, topPadding, horizontalPaddingPx, bottomPadding)
        }
        if (horizontalSpacing != spacePixels) horizontalSpacing = spacePixels
        cardsAdapter.updateFallbackArtworkHeight(pixels(fallbackArtworkHeight))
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
            val index = entryColumn?.invoke()?.coerceIn(cards.indices) ?: state.columnIn(cards)
            if (selectedPosition != index) selectedPosition = index
            if (!hasPendingAdapterUpdates()) publishFocusTarget()
            onFocusLayoutChanged?.invoke()
        }
    }

    fun sizeRow(cards: List<CinemaShelfCard>, fallbackArtworkHeight: Int) {
        // Include offscreen cards and keep the height in sync with the committed adapter list.
        val height = cinemaShelfRowHeight(cards, fallbackArtworkHeight, ::pixels)
            .takeIf { it > 0 } ?: ViewGroup.LayoutParams.WRAP_CONTENT
        if (rowHeight == height) return
        rowHeight = height
        setRowHeight(height)
    }

    // Reattaching a cached shelf clears isLaidOut on its descendants. Leanback can reuse
    // their bounds without another child layout, so waiting for that flag can wait forever.
    private fun attachedCard(position: Int): View? =
        findViewHolderForAdapterPosition(position)?.itemView?.takeIf {
            it.isAttachedToWindow && it.width > 0 && it.height > 0
        }

    private fun publishFocusTarget() {
        val state = selection ?: return
        if (focusAllowed && !awaitingCards && attachedCard(selectedPosition) != null) {
            descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
            isFocusable = true
            state.attach(this)
        } else state.detach(this)
    }

    fun restoreSelectedCardFocus(firstCard: Boolean = false): Boolean =
        focusCard(firstCard) == CinemaFocusAttempt.Focused

    // A parent smooth scroller can request focus as soon as this shelf attaches.
    // Never let Leanback focus a stale saved column before the requested card.
    override fun onRequestFocusInDescendants(direction: Int, previouslyFocusedRect: Rect?): Boolean {
        val column = entryColumn?.invoke() ?: return super.onRequestFocusInDescendants(direction, previouslyFocusedRect)
        return attachedCard(column)?.requestFocus(direction, previouslyFocusedRect) == true
    }

    fun focusCard(firstCard: Boolean, column: Int? = null, smooth: Boolean = false): CinemaFocusAttempt {
        val state = selection ?: return CinemaFocusAttempt.WaitingForLayout
        if (!focusAllowed) return CinemaFocusAttempt.Unavailable
        if (!isAttachedToWindow || awaitingCards || hasPendingAdapterUpdates()) return CinemaFocusAttempt.WaitingForLayout
        if (!hasWindowFocus() || !isShown) return CinemaFocusAttempt.Unavailable
        val cards = cardsAdapter.currentList
        if (cards.isEmpty()) return CinemaFocusAttempt.Unavailable
        val index = column?.coerceIn(cards.indices) ?: if (firstCard) 0 else state.columnIn(cards)
        val item = attachedCard(index)
        if (item == null) {
            if (selectedPosition != index) {
                if (smooth) setSelectedPositionSmooth(index) else selectedPosition = index
            }
            return CinemaFocusAttempt.WaitingForLayout
        }
        descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        return if (item.hasFocus() || (item.requestCinemaNativeFocus() && item.hasFocus())) CinemaFocusAttempt.Focused
        else CinemaFocusAttempt.Unavailable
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
            if (root.hasWindowFocus() && (focused == null || focused === root)) fallback()
        }
        forgetFocusTarget()
    }

    fun reset() {
        disarmFocus()
        submitted = null
        entryColumn = null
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

internal fun CinemaShelfCard.isSameArtworkRequest(other: CinemaShelfCard): Boolean =
    key == other.key && artKey == other.artKey

private val artworkCache = object : LruCache<String, MediaArtwork>(8 * 1024 * 1024) {
    override fun sizeOf(key: String, value: MediaArtwork) = value.bitmap.allocationByteCount
}
private val artworkDecoders = Semaphore(3)

private class CinemaCardAdapter(
    private val scope: CoroutineScope,
    private val grid: CinemaGridView,
    private val infuseCards: Boolean,
) : ListAdapter<CinemaShelfCard, CinemaCardHolder>(object : DiffUtil.ItemCallback<CinemaShelfCard>() {
    override fun areItemsTheSame(old: CinemaShelfCard, new: CinemaShelfCard) = old.key == new.key
    override fun areContentsTheSame(old: CinemaShelfCard, new: CinemaShelfCard) = old == new
}) {
    private val ids = mutableMapOf<String, Long>()
    private var nextId = 0L
    private var fallbackArtworkHeight = 0

    init {
        setHasStableIds(true)
    }

    fun updateFallbackArtworkHeight(height: Int) {
        if (fallbackArtworkHeight == height) return
        fallbackArtworkHeight = height
        grid.sizeRow(currentList, height)
        if (itemCount > 0) notifyItemRangeChanged(0, itemCount)
    }

    override fun onCurrentListChanged(previousList: List<CinemaShelfCard>, currentList: List<CinemaShelfCard>) {
        grid.sizeRow(currentList, fallbackArtworkHeight)
    }

    override fun getItemId(position: Int) = ids.getOrPut(getItem(position).key) { nextId++ }
    override fun getItemViewType(position: Int): Int {
        val item = getItem(position)
        return when {
            item.tilePreset != null -> 2
            item.device != null -> 1
            infuseCards -> 3
            else -> 0
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CinemaCardHolder {
        val view = when (viewType) {
            1 -> CinemaDeviceView(parent.context)
            2 -> InfuseFavoriteTileView(parent.context)
            3 -> CinemaCoverView(parent.context, infuse = true)
            else -> CinemaCoverView(parent.context)
        }
        // Leanback casts each direct child to its own LayoutParams subclass.
        view.layoutParams = parent.cinemaChildParams(0, 0)
        return CinemaCardHolder(view)
    }

    override fun onBindViewHolder(holder: CinemaCardHolder, position: Int) {
        val card = getItem(position)
        val previous = holder.card
        if (previous?.key != card.key && holder.itemView.hasFocus()) grid.onHolderFocus(holder, false)
        holder.card = card
        val size = card.shelfSize(fallbackArtworkHeight, grid::pixels)
        holder.render(card, size.width, size.artwork, size.height, size.bottomMargin)
        holder.itemView.setOnClickListener { holder.card?.let { grid.onCardClick(it.key) } }
        fun openOptions(): Boolean {
            val index = holder.bindingAdapterPosition
            return index != RecyclerView.NO_POSITION && holder.card?.let { grid.onCardOptions?.invoke(it.key, index) } == true
        }
        holder.itemView.setOnLongClickListener { openOptions() }
        holder.itemView.setOnGenericMotionListener { _, event ->
            event.isCinemaOptionsClick() && openOptions()
        }
        holder.itemView.setOnKeyListener { _, code, event ->
            when {
                code.isCinemaOptionsKey() && grid.onCardOptions != null -> {
                    if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) openOptions()
                    true
                }
                (code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || code == KeyEvent.KEYCODE_MEDIA_PLAY) && grid.onCardPlay != null -> {
                    if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) {
                        holder.card?.let { grid.onCardPlay?.invoke(it.key) }
                    }
                    true
                }
                code == KeyEvent.KEYCODE_BUTTON_Y || code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE ->
                    holder.card?.let { grid.onCardDetails(it.key, event.action == KeyEvent.ACTION_UP) } == true
                else -> false
            }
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

    fun render(card: CinemaShelfCard, width: Int, artworkHeight: Int, height: Int, bottomMargin: Int = 0) {
        val params = view.layoutParams as ViewGroup.MarginLayoutParams
        if (params.width != width || params.height != height || params.bottomMargin != bottomMargin) {
            params.width = width
            params.height = height
            params.bottomMargin = bottomMargin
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

    fun showArtwork(bitmap: Bitmap?) = view.showArtwork(bitmap)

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
internal class CinemaCardArtwork(private val showArtwork: (Bitmap?) -> Unit) {
    private var artworkJob: Job? = null
    private var card: CinemaShelfCard? = null
    private var delivered = false

    fun bind(
        previous: CinemaShelfCard?,
        next: CinemaShelfCard,
        scope: CoroutineScope,
        load: suspend (CinemaShelfCard) -> MediaArtwork?,
    ) {
        val key = next.artKey
        if (previous?.key == next.key && previous.artKey == key && previous.image === next.image &&
            (artworkJob?.isActive == true || delivered)
        ) return
        card = next
        artworkJob?.cancel()
        val cacheable = next.artworkRole == null
        val cached = key?.takeIf { cacheable }?.let(artworkCache::get)
        val ready = next.image ?: cached?.bitmap
        delivered = ready != null
        showArtwork(ready)
        if (key == null || ready != null) return
        artworkJob = scope.launch {
            val image = withContext(Dispatchers.IO) {
                artworkDecoders.withPermit {
                    (if (cacheable) artworkCache.get(key) else null) ?: load(next)?.also {
                        it.bitmap.prepareToDraw()
                        if (cacheable) artworkCache.put(key, it)
                    }
                }
            } ?: return@launch
            val bound = card
            if (bound?.isSameArtworkRequest(next) == true) {
                delivered = true
                showArtwork(image.bitmap)
            }
        }
    }

    fun clear() {
        artworkJob?.cancel()
        artworkJob = null
        delivered = false
        card = null
    }
}
