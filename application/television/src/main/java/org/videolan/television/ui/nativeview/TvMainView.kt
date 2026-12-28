package org.videolan.television.ui.nativeview

import org.videolan.vlc.gui.tv.glass.TvGlassLevel
import org.videolan.vlc.gui.tv.glass.TvFrostedGlass
import org.videolan.vlc.gui.tv.glass.TvAmbientBackdropView
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextClock
import androidx.core.os.ConfigurationCompat
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.videolan.television.R
import org.videolan.television.showcase.EmptyShowcaseCatalog
import org.videolan.television.showcase.TvShowcaseCatalog
import org.videolan.television.showcase.TvShowcaseCatalogProvider
import org.videolan.television.showcase.showSelection
import kotlinx.coroutines.flow.StateFlow
import org.videolan.television.ui.MainActivity
import org.videolan.television.ui.SearchActivity
import org.videolan.television.ui.MainDestination
import org.videolan.television.ui.TvRoute
import org.videolan.television.ui.route
import org.videolan.television.util.TvSettings
import org.videolan.television.viewmodel.HomeViewModel
import org.videolan.television.viewmodel.MainActivityViewModel
import org.videolan.television.viewmodel.MoreViewModel
import org.videolan.tools.Settings
import org.videolan.vlc.util.FileUtils
import org.videolan.vlc.gui.view.TvEdgeBump
import org.videolan.vlc.gui.view.TvEdgeDirection
import org.videolan.vlc.viewmodels.PlaylistModel
import org.videolan.vlc.viewmodels.StreamsModel

internal const val MainTabContentGapDp = 34
private const val OtherPaneContentGapDp = 6

internal fun TvRoute.contentTopGapDp() = if (this in TvRoute.topLevel) MainTabContentGapDp else OtherPaneContentGapDp

internal class TvMainView(
    private val activity: MainActivity,
    private val model: MainActivityViewModel,
    startOnHome: Boolean,
    saved: Bundle?,
    private val openPreferences: () -> Unit,
) : FrameLayout(activity) {
    private val backdrop = TvAmbientBackdropView(context)
    private val ambient = CinemaAmbientFocus(backdrop)
    private val settings = Settings.getInstance(activity)
    private val provider = ViewModelProvider(activity)
    private val showcase = MutableStateFlow<TvShowcaseCatalog>(EmptyShowcaseCatalog)
    private val sources by lazy { activity.watchCinemaSources() }
    private val pageHost = FrameLayout(context)
    private val pages = mutableMapOf<TvRoute, CinemaPane>()
    private val backStack = mutableListOf<TvRoute>()
    private val rail = CinemaTabRail(context, TvRoute.topLevel.map { activity.getString(it.titleRes) }, CinemaTabLevel.Primary)
    private val search = activity.cinemaIconButton(R.drawable.ic_search, R.string.search) {
        activity.startActivity(Intent(activity, SearchActivity::class.java))
    }
    private val settingsButton = activity.cinemaIconButton(R.drawable.ic_settings, R.string.preferences, openPreferences)
    private val updateDot = View(context).apply {
        visibility = GONE
        background = CinemaStyle.solid(context, CinemaStyle.Accent, 12f)
    }
    private val settingsArea = FrameLayout(context).apply {
        addView(settingsButton, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        addView(updateDot, LayoutParams(context.dp(6), context.dp(6), Gravity.TOP or Gravity.END).apply {
            topMargin = context.dp(4)
            marginEnd = context.dp(4)
        })
    }
    private val clock = TextClock(context).apply {
        textSize = 13f
        setTextColor(CinemaStyle.Muted)
        gravity = Gravity.CENTER
        isFocusable = false
    }
    private val extras = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(search, LinearLayout.LayoutParams(context.dp(34), context.dp(34)))
        addView(settingsArea, LinearLayout.LayoutParams(context.dp(34), context.dp(34)).apply { marginStart = context.dp(5) })
        addView(clock, LinearLayout.LayoutParams(WRAP_CONTENT, MATCH_PARENT).apply { marginStart = context.dp(8) })
    }
    private val extrasEndInset = context.dp(20)
    private val nav = object : FrameLayout(context) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val width = MeasureSpec.getSize(widthMeasureSpec)
            extras.measure(MeasureSpec.makeMeasureSpec((width - extrasEndInset).coerceAtLeast(0), MeasureSpec.AT_MOST), heightMeasureSpec)
            val sideSpace = extras.measuredWidth + extrasEndInset + context.dp(16)
            rail.fitWidth(availableWidth = width - sideSpace * 2, minItemWidth = context.dp(64))
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        }
    }
    private val scan = TvScanProgressView(activity)
    private val mini = TvMiniPlayerView(
        activity, provider[PlaylistModel::class.java], onUp = { active?.focusContent() == true || focusRail() },
        onVisibility = ::positionOverlays,
    )
    private var currentRoute: TvRoute? = null
    private val active get() = pages[currentRoute]
    private val tabSelection = TopTabSelection(activity.lifecycleScope, { currentRoute ?: TvRoute.Home }, ::selectTop)
    private val navKeys = mutableSetOf<Int>()
    private var initialFocus = true
    private var storageDialog: android.app.Dialog? = null
    private var streamState = saved?.getBundle(StreamState)
    private var snack: Snackbar? = null
    private val railFocusWatcher = ViewTreeObserver.OnGlobalFocusChangeListener { _, _ ->
        if (!rail.hasFocus()) tabSelection.leaveRail()
    }

    init {
        addView(backdrop, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        rail.background = CinemaStyle.trough(context)
        rail.setPaddingRelative(context.dp(8), context.dp(6), context.dp(8), context.dp(6))
        rail.onActivate = { enterTab(TvRoute.topLevel[it]) }
        nav.addView(rail, LayoutParams(WRAP_CONTENT, MATCH_PARENT, Gravity.CENTER))
        nav.addView(extras, LayoutParams(WRAP_CONTENT, MATCH_PARENT, Gravity.END).apply { marginEnd = extrasEndInset })
        val navTop = context.dp(11)
        val navHeight = context.dp(46)
        addView(pageHost, LayoutParams(MATCH_PARENT, MATCH_PARENT).apply {
            topMargin = navTop + navHeight
            bottomMargin = context.dp(8)
        })
        addView(nav, LayoutParams(MATCH_PARENT, navHeight, Gravity.TOP).apply { topMargin = navTop })
        addView(scan, LayoutParams(context.dp(244), context.dp(36), Gravity.BOTTOM or Gravity.END).apply {
            marginEnd = context.dp(20)
            bottomMargin = context.dp(8)
        })
        addView(mini, LayoutParams(WRAP_CONTENT, context.dp(42), Gravity.BOTTOM or Gravity.END).apply {
            marginEnd = context.dp(20)
            bottomMargin = context.dp(8)
        })

        val restored = saved?.getString(RouteKey)?.let(::routeFromKey)
        val initial = restored ?: if (startOnHome) TvRoute.Home else TvSettings.initialRoute(settings)
        backStack += saved?.getStringArrayList(BackStackKey).orEmpty().mapNotNull(::routeFromKey)
        if (initial !in TvRoute.topLevel && backStack.isEmpty()) backStack += TvRoute.Home
        show(initial)
        TvShowcaseCatalogProvider.create?.let { create ->
            val language = ConfigurationCompat.getLocales(resources.configuration)[0]?.language.orEmpty()
            activity.lifecycleScope.launch { showcase.value = create(language) }
        }
        model.progress.observe(activity) { scan.render(it); positionOverlays() }
        activity.lifecycleScope.launch {
            activity.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { model.navigationFlow.collect(::navigate) }
                launch { model.newStorageDetected.collect(::showStorage) }
                launch {
                    model.snackBarFlow.collect { message ->
                        snack?.dismiss()
                        snack = message?.let { Snackbar.make(this@TvMainView, it.message, Snackbar.LENGTH_SHORT).apply {
                            view.background = TvFrostedGlass.drawable(context, TvGlassLevel.MODAL, 16f)
                        }.also(Snackbar::show) }
                    }
                }
            }
        }
    }

    fun updateAvailable(available: Boolean) {
        updateDot.visibility = if (available) VISIBLE else GONE
        settingsButton.contentDescription = activity.getString(
            if (available) R.string.tv_update_found else R.string.preferences,
        )
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        viewTreeObserver.addOnGlobalFocusChangeListener(railFocusWatcher)
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnGlobalFocusChangeListener(railFocusWatcher)
        tabSelection.leaveRail()
        navKeys.clear()
        super.onDetachedFromWindow()
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (!hasWindowFocus) {
            tabSelection.leaveRail()
            navKeys.clear()
        } else if (initialFocus) {
            initialFocus = false
            if (currentRoute == TvRoute.Home) active?.focusEntry()
            else focusRail()
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val key = event.keyCode
        if (event.action == KeyEvent.ACTION_UP && navKeys.remove(key)) return true
        if (event.action != KeyEvent.ACTION_DOWN) return super.dispatchKeyEvent(event)
        val index = rail.focusedIndex
        val direction = key.cinemaDirection()
        if (event.repeatCount > 0 && key in navKeys && (key.isCinemaConfirm() || direction?.horizontal == false)) return true
        val handled = when {
            index >= 0 && direction?.horizontal == true -> rail.move(direction, { next ->
                tabSelection.move(TvRoute.topLevel[next], event.eventTime, event.repeatCount > 0)
            }) {
                val atEnd = direction.sign == if (layoutDirection == LAYOUT_DIRECTION_RTL) -1 else 1
                atEnd && event.repeatCount == 0 && currentRoute == TvRoute.topLevel[index] && search.requestCinemaNativeFocus()
            }
            index >= 0 && (direction == TvEdgeDirection.Down || key.isCinemaConfirm()) -> {
                if (event.repeatCount == 0) enterTab(TvRoute.topLevel[index])
                true
            }
            index >= 0 && direction == TvEdgeDirection.Up -> {
                findFocus()?.let { TvEdgeBump.play(it, direction) }
                true
            }
            (search.hasFocus() || settingsButton.hasFocus()) && direction != null -> moveFromAction(direction)
            else -> false
        }
        if (handled) {
            navKeys += key
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    fun handleBack(): Boolean {
        tabSelection.leaveRail()
        if (active?.back() == true) return true
        if (backStack.isNotEmpty()) {
            val previous = backStack.removeAt(backStack.lastIndex)
            show(previous)
            val restored = (active as? HomePaneView)?.restoreShelf() ?: (active?.focusEntry() == true)
            if (!restored) focusRail()
            return true
        }
        if (currentRoute != TvRoute.Home) {
            selectTop(TvRoute.Home)
            active?.focusEntry()
            return true
        }
        return !rail.hasFocus() && focusRail()
    }

    fun saveState(out: Bundle) {
        out.putString(RouteKey, currentRoute?.preferenceKey)
        out.putStringArrayList(BackStackKey, ArrayList(backStack.map(TvRoute::preferenceKey)))
        ((pages[TvRoute.Streams] as? EmbeddedStreamPane)?.saveState() ?: streamState)?.let { out.putBundle(StreamState, it) }
    }

    fun release() {
        tabSelection.leaveRail()
        storageDialog?.dismiss()
        snack?.dismiss()
        pages.values.forEach(CinemaPane::release)
    }

    private fun moveFromAction(direction: TvEdgeDirection): Boolean {
        val moved = when (direction) {
            TvEdgeDirection.Down -> active?.focusEntry() == true
            TvEdgeDirection.Up -> false
            else -> {
                val end = direction.sign == if (layoutDirection == LAYOUT_DIRECTION_RTL) -1 else 1
                if (search.hasFocus()) {
                    if (end) settingsButton.requestCinemaNativeFocus() else focusRail()
                } else !end && search.requestCinemaNativeFocus()
            }
        }
        if (!moved) findFocus()?.let { TvEdgeBump.play(it, direction) }
        return true
    }

    private fun enterTab(route: TvRoute) {
        tabSelection.commit(route)
        if (active?.focusEntry() != true) focusRail()
    }

    private fun selectTop(route: TvRoute) {
        backStack.clear()
        show(route)
        TvSettings.saveRoute(settings, route)
    }

    private fun navigate(target: MainDestination) {
        navigateTo(target.route, transferFocus = false)
        when (target) {
            is MainDestination.Video -> (active as? MoviesPaneView)?.selectFilter(target.subDestination.ordinal)
            is MainDestination.Audio -> (active as? MusicPaneView)?.selectFilter(target.subDestination.ordinal)
            else -> Unit
        }
        if (active?.focusEntry() != true) focusRail()
    }

    private fun navigate(route: TvRoute) = navigateTo(route, transferFocus = true)

    private fun navigateTo(route: TvRoute, transferFocus: Boolean) {
        tabSelection.leaveRail()
        if (route == currentRoute) return
        if (route in TvRoute.topLevel) selectTop(route)
        else {
            currentRoute?.let(backStack::add)
            show(route)
        }
        if (transferFocus && active?.focusEntry() != true) focusRail()
    }

    private fun show(route: TvRoute) {
        if (route == currentRoute) return
        val old = active
        val next = pages.getOrPut(route) {
            createPane(route).also {
                it.setCinemaPageActive(false)
                pageHost.addView(it, LayoutParams(MATCH_PARENT, MATCH_PARENT).apply {
                    topMargin = context.dp(route.contentTopGapDp())
                })
            }
        }
        old?.setCinemaPageActive(false)
        old?.leave()
        currentRoute = route
        ambient.setRoute(
            followMedia = route == TvRoute.Home || route == TvRoute.Video || route == TvRoute.Audio || route == TvRoute.Playlists,
            artwork = (next as? HomePaneView)?.heroArtwork,
        )
        next.setCinemaPageActive(true)
        rail.select(TvRoute.topLevel.indexOf(route))
    }

    private fun createPane(route: TvRoute): CinemaPane {
        val up = ::focusRail
        val down = mini::focusEntry
        val browse = { navigate(TvRoute.Browse) }
        return when (route) {
            TvRoute.Home -> HomePaneView(activity, provider[HomeViewModel::class.java], sources, showcase, up, down, ::navigate) { bitmap ->
                if (currentRoute == TvRoute.Home) ambient.setFallback(bitmap)
            }
            TvRoute.Video -> MoviesPaneView(activity, model, showcase, (TvSettings.destination(settings, route) as MainDestination.Video).subDestination, up, down, browse)
            TvRoute.Audio -> MusicPaneView(activity, model, showcase, (TvSettings.destination(settings, route) as MainDestination.Audio).subDestination, up, down, browse)
            TvRoute.Browse -> SourcesPaneView(activity, model, sources, showcase, up, down)
            TvRoute.Streams -> EmbeddedStreamPane(activity, up, down, showcase, streamState).also { streamState = null }
            TvRoute.Playlists -> createPlaylistsPane(activity, model, org.videolan.medialibrary.interfaces.media.Playlist.Type.All,
                org.videolan.vlc.util.MediaListEntry.ALL_PLAYLISTS, up, down, browse)
            TvRoute.More -> MorePaneView(activity, provider[MoreViewModel::class.java], model, up, down, openPreferences) { navigate(TvRoute.Streams) }
        }
    }

    private fun focusRail() = rail.focusSelected()

    private fun positionOverlays() {
        if (scan.layoutParams == null || mini.layoutParams == null) return
        val scans = scan.visibility == VISIBLE
        val audio = mini.visibility == VISIBLE
        val miniBottom = context.dp(if (scans) 46 else 8)
        val reserve = context.dp(if (audio && scans) 92 else if (audio) 54 else if (scans) 48 else 8)
        if ((mini.layoutParams as LayoutParams).bottomMargin != miniBottom) {
            mini.updateLayoutParams<LayoutParams> { bottomMargin = miniBottom }
        }
        if ((pageHost.layoutParams as LayoutParams).bottomMargin != reserve) {
            pageHost.updateLayoutParams<LayoutParams> { bottomMargin = reserve }
        }
    }

    private fun showStorage(path: String?) {
        if (path == null || storageDialog?.isShowing == true || activity.isFinishing) return
        val uuid = FileUtils.getFileNameFromPath(path)
        val device = FileUtils.getStorageTag(uuid) ?: uuid
        val restore = findFocus()
        storageDialog = CinemaOptionsDialog.show(
            activity, activity.getString(R.string.ml_external_storage_title),
            { restore?.requestCinemaNativeFocus() == true || focusRail() },
        ) { dialog, column ->
            dialog.setOnCancelListener { model.declineStorage() }
            column.addCinemaOption(activity.cinemaText(activity.getString(R.string.ml_external_storage_msg, device)).apply { maxLines = 3 })
            val no = activity.cinemaButton(activity.getString(R.string.no)) { model.declineStorage(); dialog.dismiss() }
            column.addCinemaOption(no)
            column.addCinemaOption(activity.cinemaButton(activity.getString(R.string.yes)) { model.acceptStorage(path); dialog.dismiss() })
            no.requestFocus()
        }
    }

    private fun routeFromKey(key: String) = TvRoute.entries.firstOrNull { it.preferenceKey == key }

    private companion object {
        const val RouteKey = "tv_main_route"
        const val BackStackKey = "tv_main_back_stack"
        const val StreamState = "tv_main_stream_state"
    }
}

private class EmbeddedStreamPane(
    activity: MainActivity,
    onUp: () -> Boolean,
    onDown: () -> Boolean,
    showcase: StateFlow<TvShowcaseCatalog>,
    saved: Bundle?,
) : CinemaPane(activity) {
    private val stream = StreamPaneView(context).apply {
        setPaddingRelative(context.dp(35), 0, context.dp(35), context.dp(12))
        onExitUp = onUp
        onExitDown = onDown
    }
    init {
        addView(stream, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        saved?.let(stream::restoreState)
        stream.bind(activity, activity, ViewModelProvider(activity, StreamsModel.Factory(activity))[StreamsModel::class.java])
        activity.lifecycleScope.launch {
            showcase.collect { catalog ->
                val index = catalog.streams.associateBy { "showcase:${it.id}" }
                val cards = index.map { (key, item) ->
                    CinemaShelfCard(key, item.title, 0f, R.drawable.ic_stream_big, item.detail, device = CinemaShelfDevice())
                }
                stream.setPreviewHistory(cards) { key -> index[key]?.let { catalog.showSelection(activity, it.title) } }
            }
        }
    }
    override fun focusEntry() = stream.focusEntry()
    override fun focusContent() = stream.restoreHistoryFocus()
    override fun back() = stream.dismissEditor()
    override fun leave() = stream.suspendInput()
    override fun release() = stream.unbind()
    fun saveState() = stream.saveState()
}
