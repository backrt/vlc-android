package org.videolan.television.ui.nativeview

import org.videolan.vlc.gui.tv.infuse.tvPalette
import org.videolan.vlc.gui.view.InfuseListDecoration
import org.videolan.vlc.gui.tv.infuse.InfuseSurfaceDrawables
import org.videolan.vlc.gui.tv.infuse.styleInfusePanel
import org.videolan.vlc.gui.tv.infuse.InfuseTokens
import org.videolan.vlc.gui.tv.infuse.styleInfuseControl
import android.content.Context
import android.content.res.ColorStateList
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextClock
import android.widget.TextView
import kotlinx.coroutines.CoroutineScope
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.resources.AndroidDevices
import org.videolan.television.R
import org.videolan.television.viewmodel.resumeProgress
import org.videolan.vlc.gui.helpers.getTvIconRes
import org.videolan.vlc.gui.view.EmptyLoadingState
import org.videolan.vlc.gui.view.TvEdgeBump
import org.videolan.vlc.gui.view.TvEdgeDirection
import org.videolan.vlc.gui.view.TvEdgeKeys
import org.videolan.vlc.gui.view.clipTvScrollViewport
import org.videolan.vlc.providers.BrowserProvider.FolderPreviewEntry
import org.videolan.vlc.R as SharedR

internal class BrowserPaneView(context: Context, scope: CoroutineScope) : LinearLayout(context) {
    var onBack: () -> Unit = {}
    var onBreadcrumb: (Int) -> Unit = {}
    var onPlayAll: () -> Unit = {}
    var onSettings: (View, Boolean) -> Unit = { _, _ -> }
    var onFavorite: () -> Unit = {}
    var onAudioPlayer: () -> Unit = {}
    var onRefresh: () -> Unit = {}
    var onRequestPermission: () -> Unit = {}
    var onOpen: (MediaLibraryItem, String) -> Unit = { _, _ -> }
    var onOptions: (MediaLibraryItem, String) -> Boolean = { _, _ -> false }
    var previewFolder: (MediaLibraryItem) -> List<FolderPreviewEntry> = { emptyList() }
    var loadMetadata: suspend (MediaWrapper) -> MediaWrapper = { it }

    private val grid = CinemaCatalogGridView(context).apply { addItemDecoration(InfuseListDecoration()) }
    private val inspector = BrowserInspectorView(context, scope)
    private val toolbar = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
    private val crumbs = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
    private val crumbScroll = HorizontalScrollView(context).apply {
        isFocusable = false
        isHorizontalScrollBarEnabled = false
        clipTvScrollViewport()
        setPaddingRelative(context.dp(6), context.dp(8), context.dp(6), context.dp(8))
        addView(crumbs)
    }
    private val count = context.cinemaText(size = 12f, color = CinemaStyle.Muted).apply { maxLines = 1 }
    private val back = toolbarButton("←") { onBack() }.apply { contentDescription = context.getString(R.string.tv_detail_back) }
    private val playAll = toolbarButton(context.getString(SharedR.string.play_all)) { onPlayAll() }
    private val sort = toolbarButton(context.getString(R.string.tv_browser_sort))
    private val favorite = toolbarButton(context.getString(SharedR.string.favorite)) { onFavorite() }
    private val display = toolbarButton(context.getString(SharedR.string.display_settings))
    private val audioPlayer = toolbarButton("♪") { onAudioPlayer() }.apply {
        contentDescription = context.getString(SharedR.string.open_audio_player)
        visibility = GONE
    }
    private val status = context.cinemaText(size = 19f, color = CinemaStyle.Muted).apply {
        gravity = Gravity.CENTER
        maxLines = 3
    }
    private val spinner = ProgressBar(context).apply {
        indeterminateTintList = ColorStateList.valueOf(context.tvPalette.ink(CinemaStyle.Accent))
    }
    private val parentButton = context.infuseButton(context.getString(R.string.tv_browser_parent_folder)) { onBack() }
    private val refresh = context.infuseButton(context.getString(SharedR.string.refresh)) {
        if (state == EmptyLoadingState.MISSING_PERMISSION) onRequestPermission() else onRefresh()
    }
    private val emptyActions = LinearLayout(context).apply {
        gravity = Gravity.CENTER
        allowCinemaFocusOverflow(8)
        addView(parentButton)
        addView(refresh, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginStart = context.dp(8) })
    }
    private val empty = LinearLayout(context).apply {
        orientation = VERTICAL
        gravity = Gravity.CENTER
        allowCinemaFocusOverflow()
        styleInfusePanel()
        addView(spinner, LayoutParams(context.dp(34), context.dp(34)))
        addView(status, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = context.dp(12) })
        addView(emptyActions, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { topMargin = context.dp(6) })
    }

    private var selection = CinemaVerticalSelection()
    @Volatile private var rows: Map<String, Pair<MediaLibraryItem, CinemaGridItem>> = emptyMap()
    private var focusedKey: String? = null
    private var restoredKey = ""
    private var currentCrumb: View = back
    private var lastToolbarFocus: View? = null
    private var enteringFolder = true
    private var state = EmptyLoadingState.LOADING
    private val navigationKeys = TvEdgeKeys()
    private var previewOrigin: View? = null

    init {
        orientation = VERTICAL
        allowCinemaFocusOverflow()
        background = InfuseSurfaceDrawables(context).canvas()
        setPaddingRelative(context.dp(48), context.dp(28), context.dp(48), context.dp(24))
        toolbar.allowCinemaFocusOverflow()
        crumbs.allowCinemaFocusOverflow()
        toolbar.addView(back, LayoutParams(context.dp(42), context.dp(40)))
        toolbar.addView(crumbScroll, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = context.dp(8) })
        toolbar.addView(count, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginStart = context.dp(6) })
        val actions = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            allowCinemaFocusOverflow(8)
        }
        listOf(playAll, sort, favorite, display, audioPlayer).forEach { action ->
            actions.addView(action, LayoutParams(LayoutParams.WRAP_CONTENT, context.dp(38)).apply { marginStart = context.dp(3) })
        }
        sort.setOnClickListener { onSettings(sort, true) }
        display.setOnClickListener { onSettings(display, false) }
        toolbar.addView(actions, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginStart = context.dp(10) })
        toolbar.addView(TextClock(context).apply {
            textSize = 16f
            setTextColor(context.tvPalette.ink(CinemaStyle.Muted))
            isFocusable = false
        }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginStart = context.dp(10) })
        addView(toolbar, LayoutParams(LayoutParams.MATCH_PARENT, context.dp(54)))

        val listPane = FrameLayout(context).apply { clipChildren = false; clipToPadding = false }
        listPane.addView(grid, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        listPane.addView(empty, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        val body = LinearLayout(context).apply { clipChildren = false; clipToPadding = false }
        body.addView(listPane, LayoutParams(0, LayoutParams.MATCH_PARENT, BrowserListWeight))
        body.addView(inspector, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f - BrowserListWeight).apply {
            marginStart = context.dp(18)
            topMargin = context.dp(BrowserListInset)
        })
        addView(body, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = context.dp(12) })

        listPane.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) {
                val inset = context.dp(BrowserListInset)
                val width = (right - left - 2 * inset).coerceAtLeast(1)
                val height = context.dp(browserRowHeight((bottom - top) / resources.displayMetrics.density))
                grid.configure(1, width, 0, context.dp(BrowserRowGap), inset, inset)
                grid.sizeCells(width, 0, height, rows = true, browserRows = true)
                post(::tryInitialFocus)
            }
        }
        grid.onTop = ::focusToolbarAction
        grid.onStart = ::focusToolbar
        grid.fallback = ::focusToolbar
        grid.onClick = { cell ->
            rows[cell.card.key]?.first?.let { onOpen(it, cell.card.key) }
        }
        grid.menuKeysEnabled = true
        grid.onOptions = { cell ->
            rows[cell.card.key]?.first?.let { onOptions(it, cell.card.key) } == true
        }
        grid.onDetails = { cell, released ->
            rows[cell.card.key]?.first?.let { openCinemaDetails(context, it, released) } == true
        }
        grid.onItemFocus = { cell ->
            focusedKey = cell.card.key
            updateInspector()
        }
        grid.loadArtwork = { card ->
            (rows[card.key]?.first as? MediaWrapper)
                ?.takeIf { it.type.isBrowserPlayable() }?.catalogArtwork(card.wideArtwork)
        }
        listOf(parentButton, refresh).forEach { action ->
            val keys = TvEdgeKeys()
            action.setOnKeyListener { _, _, event ->
                keys.intercept(event) { direction -> direction == TvEdgeDirection.Up && focusToolbar() }
            }
        }
    }

    fun openFolder(trail: List<MediaLibraryItem>, focusKey: String) {
        rows = emptyMap()
        focusedKey = null
        previewOrigin = null
        restoredKey = focusKey
        enteringFolder = true
        selection = CinemaVerticalSelection(CinemaGridMemory(focusKey.ifEmpty { null }))
        render(emptyList(), EmptyLoadingState.LOADING)
        crumbs.removeAllViews()
        listOf<MediaLibraryItem?>(null).plus(trail).forEachIndexed { index, folder ->
            val title = breadcrumbLabel(folder)
            val chip = toolbarButton(if (index == 0) title else "›  $title", normalColor = 0) {
                if (index == trail.size) enterContent() else onBreadcrumb(index - 1)
            }.apply {
                maxWidth = context.dp(174)
                isActivated = index == trail.size
            }
            crumbs.addView(chip, LayoutParams(LayoutParams.WRAP_CONTENT, context.dp(36)).apply {
                if (index > 0) marginStart = context.dp(4)
            })
            currentCrumb = chip
        }
        lastToolbarFocus = currentCrumb
        crumbScroll.post {
            crumbScroll.smoothScrollTo(if (layoutDirection == LAYOUT_DIRECTION_RTL) 0 else crumbs.width + crumbScroll.paddingRight, 0)
        }
    }

    fun showAudioPlayer(show: Boolean) {
        audioPlayer.visibility = if (show) VISIBLE else GONE
    }

    fun showFavorite(canFavorite: Boolean, isFavorite: Boolean) {
        favorite.visibility = if (canFavorite) VISIBLE else GONE
        favorite.isSelected = isFavorite
    }

    fun render(items: List<MediaLibraryItem>, state: EmptyLoadingState) {
        this.state = state
        rows = buildMap {
            items.forEachIndexed { index, item ->
                val key = item.browserUri()?.toString() ?: item.id.toString()
                if (!containsKey(key)) {
                    put(key, item to CinemaGridItem(browserCard(key, item, item.description), index))
                }
            }
        }
        count.text = resources.getQuantityString(R.plurals.tv_browser_item_count, items.size, items.size)
        count.visibility = if (state == EmptyLoadingState.LOADING) GONE else VISIBLE
        playAll.visibility = if (items.any { (it as? MediaWrapper)?.type?.isBrowserPlayable() == true }) VISIBLE else GONE
        grid.visibility = if (rows.isEmpty()) GONE else VISIBLE
        grid.update(rows.values.map { it.second }, selection)
        empty.visibility = if (rows.isEmpty()) VISIBLE else GONE
        spinner.visibility = if (state == EmptyLoadingState.LOADING) VISIBLE else GONE
        emptyActions.visibility = if (state == EmptyLoadingState.LOADING) GONE else VISIBLE
        val label = when (state) {
            EmptyLoadingState.LOADING -> SharedR.string.loading
            EmptyLoadingState.MISSING_PERMISSION -> SharedR.string.permission_no_access
            else -> R.string.tv_browser_empty_folder
        }
        status.setText(label)
        refresh.setText(if (state == EmptyLoadingState.MISSING_PERMISSION) SharedR.string.permission_ask_again else SharedR.string.refresh)
        if (rows.isEmpty()) inspector.showState(label) else updateInspector()
        post(::tryInitialFocus)
    }

    fun updateDescriptions(items: List<MediaLibraryItem>) {
        if (rows.isEmpty()) return
        val updated = rows.toMutableMap()
        items.forEach { item ->
            val key = item.browserUri()?.toString() ?: item.id.toString()
            val current = updated[key]?.second ?: return@forEach
            updated[key] = item to current.copy(card = browserCard(key, item, item.description))
        }
        if (rows != updated) {
            rows = updated
            grid.update(updated.values.map { it.second }, selection)
        }
        updateInspector()
    }

    fun focusedItemKey(): String? = focusedKey ?: restoredKey.takeIf(String::isNotEmpty)

    fun restoreRow(key: String): Boolean {
        if (key in rows && selection.memory.key != key) selection.select(key, selection.memory.position)
        return if (rows.isEmpty()) enterContent() || focusToolbar() else grid.enterRemembered()
    }

    fun leavePreview(): Boolean {
        if (!inspector.hasFocus()) return false
        val origin = previewOrigin
        previewOrigin = null
        val holder = origin?.let { grid.findContainingViewHolder(it) as? CinemaCardHolder }
        val key = focusedKey
        if (key != null && holder?.card?.key == key && key in rows && origin?.requestCinemaNativeFocus() == true) return true
        if (!enterContent()) focusToolbar()
        return true
    }

    private fun enterPreview(): Boolean {
        if (inspector.hasFocus()) return true
        val origin = grid.findFocus() ?: return false
        if (!inspector.requestCinemaNativeFocus()) return false
        previewOrigin = origin
        return true
    }

    // Pair key-down and key-up on the common parent, even when the down moves focus.
    override fun dispatchKeyEvent(event: KeyEvent): Boolean = navigationKeys.intercept(event) { direction ->
        when (direction) {
            TvEdgeDirection.Right -> enterPreview()
            TvEdgeDirection.Left -> leavePreview()
            TvEdgeDirection.Up, TvEdgeDirection.Down -> when {
                inspector.hasFocus() -> {
                    if (direction == TvEdgeDirection.Up) {
                        inspector.smoothScrollTo(0, 0)
                        focusToolbarAction()
                    } else {
                        inspector.pageDown()
                        true
                    }
                }
                toolbar.hasFocus() -> {
                    if (direction == TvEdgeDirection.Up || !enterContent()) {
                        toolbar.findFocus()?.let { TvEdgeBump.play(it, direction) }
                    }
                    true
                }
                else -> false
            }
        }
    } || super.dispatchKeyEvent(event)

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (hasWindowFocus) post(::tryInitialFocus)
    }

    override fun onDetachedFromWindow() {
        navigationKeys.reset()
        previewOrigin = null
        grid.reset()
        super.onDetachedFromWindow()
    }

    private fun updateInspector() {
        val (item, cell) = resolveBrowserInspection(rows, focusedKey, restoredKey, rows.values.firstOrNull()) ?: return
        val children = if (item.isBrowserFolder()) previewFolder(item) else emptyList()
        inspector.show(item, cell.card, children, loadMetadata)
    }

    private fun tryInitialFocus() {
        if (enteringFolder && state != EmptyLoadingState.LOADING && enterContent()) enteringFolder = false
    }

    private fun enterContent(): Boolean = when {
        state == EmptyLoadingState.MISSING_PERMISSION -> refresh.requestCinemaNativeFocus()
        rows.isEmpty() -> parentButton.requestCinemaNativeFocus()
        else -> grid.enterRemembered()
    }

    private fun focusToolbar(): Boolean =
        lastToolbarFocus?.requestCinemaNativeFocus() == true || currentCrumb.requestCinemaNativeFocus() || back.requestCinemaNativeFocus()

    private fun focusToolbarAction(): Boolean {
        val moved = display.requestCinemaNativeFocus() || sort.requestCinemaNativeFocus() ||
            playAll.requestCinemaNativeFocus() || back.requestCinemaNativeFocus()
        if (moved) previewOrigin = null
        return moved
    }

    private fun toolbarButton(label: CharSequence, normalColor: Int = InfuseTokens.GHOST_SURFACE, action: () -> Unit = {}): TextView =
        context.cinemaButton(label, onClick = action).apply {
            onFocusChangeListener = View.OnFocusChangeListener { _, focused -> if (focused) lastToolbarFocus = this }
            styleInfuseControl(normalColor)
        }

    private fun breadcrumbLabel(item: MediaLibraryItem?): String {
        if (item == null) return context.getString(R.string.tv_cinema_sources)
        val uri = item.browserUri()
        if (uri?.scheme == "file" && uri.path?.trimEnd('/') == AndroidDevices.EXTERNAL_PUBLIC_DIRECTORY.trimEnd('/'))
            return context.getString(SharedR.string.internal_memory)
        return item.title?.takeIf(String::isNotBlank) ?: uri?.lastPathSegment ?: uri?.host.orEmpty()
    }

    private fun browserCard(key: String, item: MediaLibraryItem, description: String?): CinemaShelfCard {
        val folder = item.isBrowserFolder()
        val media = item as? MediaWrapper
        val wide = media?.type == MediaWrapper.TYPE_VIDEO
        val icon = when {
            folder -> R.drawable.ic_folder
            wide -> R.drawable.ic_video
            media?.type == MediaWrapper.TYPE_SUBTITLE -> R.drawable.ic_subtitles_file
            media?.type == MediaWrapper.TYPE_AUDIO || media?.type == MediaWrapper.TYPE_PLAYLIST -> getTvIconRes(item)
            else -> R.drawable.ic_unknown
        }
        return CinemaShelfCard(
            key, media?.fileName?.takeIf { !folder && it.isNotBlank() } ?: item.title.orEmpty(), 0f, icon,
            detail = if (folder) description else browserMediaFacts(media?.length ?: 0L, media?.width ?: 0, media?.height ?: 0, description).joinToString(" · "),
            artKey = media?.takeIf { it.type.isBrowserPlayable() }?.let { "catalog:$key:${it.artworkMrl}:${it.isThumbnailGenerated}:${if (wide) 480 else 320}" },
            progress = media?.resumeProgress,
            badge = browserFileFormat(media?.fileName),
            device = if (folder) CinemaShelfDevice() else null,
            wideArtwork = wide,
        )
    }
}
