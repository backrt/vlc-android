package org.videolan.television.ui.nativeview

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.StateListDrawable
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import androidx.annotation.DrawableRes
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
import org.videolan.television.ui.TvSection
import org.videolan.television.ui.initialTvRoute
import org.videolan.television.ui.route
import org.videolan.television.util.TvSettings
import org.videolan.television.viewmodel.HomeViewModel
import org.videolan.television.viewmodel.MainActivityViewModel
import org.videolan.television.viewmodel.MoreViewModel
import org.videolan.tools.Settings
import org.videolan.vlc.util.FileUtils
import org.videolan.vlc.gui.tv.glass.TvAmbientBackdropView
import org.videolan.vlc.gui.tv.glass.TvFrostedGlass
import org.videolan.vlc.gui.tv.glass.TvGlassLevel
import org.videolan.vlc.gui.tv.infuse.InfuseFocusAnimator
import org.videolan.vlc.gui.tv.infuse.InfuseSurfaceDrawables
import org.videolan.vlc.gui.tv.infuse.InfuseTokens
import org.videolan.vlc.gui.view.TvEdgeBump
import org.videolan.vlc.gui.view.TvEdgeDirection
import org.videolan.vlc.viewmodels.PlaylistModel
import org.videolan.vlc.viewmodels.StreamsModel

internal const val MainTabContentGapDp = 34
private const val OtherPaneContentGapDp = 6

internal fun TvRoute.contentTopGapDp() =
    when {
        this == TvRoute.Home -> 24
        this == TvRoute.AllLibrary || this in TvRoute.topLevel -> MainTabContentGapDp
        else -> OtherPaneContentGapDp
    }

internal val TvRoute.showsHomeButton: Boolean get() = this != TvRoute.Home

internal inline fun TvRoute.handleSectionBack(
    paneHandledBack: Boolean, libraryCategory: TvRoute?, navigate: (TvRoute) -> Unit,
): Boolean {
    if (paneHandledBack) return true
    if (!showsHomeButton) return false
    navigate(if (this == libraryCategory) TvRoute.AllLibrary else TvRoute.Home)
    return true
}

internal class LibraryBackKey {
    private var pressed = false

    fun down(route: TvRoute?, repeatCount: Int): Boolean {
        if (repeatCount == 0) pressed = route == TvRoute.AllLibrary
        return pressed
    }

    fun up(route: TvRoute?, cancelled: Boolean, goBack: () -> Unit): Boolean {
        if (!pressed) return false
        pressed = false
        if (!cancelled && route == TvRoute.AllLibrary) goBack()
        return true
    }
}

internal inline fun restoreTvHomeFocus(
    restoreShortcut: () -> Boolean,
    restorePane: () -> Boolean,
) = restoreShortcut() || restorePane()

internal class TvMainView(
    private val activity: MainActivity,
    private val model: MainActivityViewModel,
    saved: Bundle?,
    intentRoute: TvRoute?,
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
    private val surfaces = InfuseSurfaceDrawables(context)
    private val focusedState = intArrayOf(android.R.attr.state_focused)
    private val tint = ColorStateList(
        arrayOf(focusedState, intArrayOf()),
        intArrayOf(InfuseTokens.INK_DARK, InfuseTokens.TEXT_SECONDARY),
    )
    private val mark = ImageView(context).apply {
        setImageResource(R.drawable.cinevault_mark)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private val heading = TextView(context).apply {
        setTypeface(typeface, Typeface.BOLD)
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
    }
    private val homeButton = TextView(context).apply {
        val arrow = resources.getDrawable(R.drawable.ic_arrow_back, context.theme).mutate().apply {
            isAutoMirrored = true
            setBounds(0, 0, context.dp(16), context.dp(16))
        }
        setCompoundDrawablesRelative(arrow, null, null, null)
        compoundDrawableTintList = tint
        compoundDrawablePadding = context.dp(6)
        setText(R.string.tv_section_back_home)
        setTextColor(tint)
        textSize = 14f
        setSingleLine(true)
        gravity = Gravity.CENTER
        setPaddingRelative(context.dp(12), 0, context.dp(12), 0)
        configureAction(focusSurface(surfaces.whiteFocusBar(999f), surfaces.ghostPill())) { returnToHome() }
    }
    private val search = toolbarIcon(R.drawable.ic_search, R.string.search) {
        activity.startActivity(Intent(activity, SearchActivity::class.java))
    }
    private val settingsButton = toolbarIcon(R.drawable.ic_settings, R.string.preferences, openPreferences)
    private val updateDot = View(context).apply {
        visibility = GONE
        background = surfaces.ghostCircle(InfuseTokens.ACCENT_BLUE)
    }
    private val settingsArea = FrameLayout(context).apply {
        clipChildren = false
        clipToPadding = false
        addView(settingsButton, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        addView(updateDot, LayoutParams(context.dp(6), context.dp(6), Gravity.TOP or Gravity.END))
    }
    private val clock = TextClock(context).apply {
        textSize = 14f
        setTextColor(InfuseTokens.TEXT_SECONDARY)
        gravity = Gravity.CENTER
        isFocusable = false
    }
    private val nav = LinearLayout(context).apply {
        val actionSize = context.dp(38)
        val gap = context.dp(14)
        gravity = Gravity.CENTER_VERTICAL
        clipChildren = false
        clipToPadding = false
        setPaddingRelative(context.dp(InfuseTokens.SCREEN_MARGIN_H), 0, context.dp(InfuseTokens.SCREEN_MARGIN_H), 0)
        addView(mark, LinearLayout.LayoutParams(context.dp(24), context.dp(24)))
        addView(homeButton, LinearLayout.LayoutParams(WRAP_CONTENT, actionSize))
        addView(heading, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = gap })
        addView(search, LinearLayout.LayoutParams(actionSize, actionSize).apply { marginStart = gap })
        addView(settingsArea, LinearLayout.LayoutParams(actionSize, actionSize).apply { marginStart = gap })
        addView(clock, LinearLayout.LayoutParams(WRAP_CONTENT, MATCH_PARENT).apply { marginStart = gap })
    }
    private val scan = TvScanProgressView(activity)
    private val mini = TvMiniPlayerView(
        activity, provider[PlaylistModel::class.java], onUp = { active?.focusContent() == true || focusToolbar() },
        onVisibility = ::positionOverlays,
    )
    private var currentRoute: TvRoute? = null
    private val active get() = pages[currentRoute]
    private var libraryCategory: TvRoute? = null
    private var restoreHomeShortcut = saved?.getString(HomeShortcutKey)?.let { name ->
        TvSection.entries.firstOrNull { it.name == name }
    }
    private val libraryBackKey = LibraryBackKey()
    private var preferredTool: View = search
    private val navKeys = mutableSetOf<Int>()
    private var deferredFocus: (() -> Unit)? = ::focusPaneEntry
    private var storageDialog: android.app.Dialog? = null
    private var streamState = saved?.getBundle(StreamState)
    private var snack: Snackbar? = null

    init {
        clipChildren = false
        clipToPadding = false
        addView(backdrop, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        val navTop = context.dp(14)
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

        show(initialTvRoute(saved?.getString(RouteKey), intentRoute))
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

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (!hasWindowFocus) {
            navKeys.clear()
        } else {
            val focus = deferredFocus
            deferredFocus = null
            focus?.invoke()
            (active as? HomePaneView)?.onFocusWindowReady()
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val key = event.keyCode
        if (event.action == KeyEvent.ACTION_UP && navKeys.remove(key)) return true
        val direction = key.cinemaDirection()
        if (event.action == KeyEvent.ACTION_DOWN && direction != null) {
            (active as? HomePaneView)?.onUserNavigated()
            if (nav.hasFocus()) {
                if (event.repeatCount == 0 || direction.horizontal) moveFromToolbar(direction)
                navKeys += key
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    fun dispatchLibraryBackKey(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_BACK) return false
        return when (event.action) {
            KeyEvent.ACTION_DOWN -> libraryBackKey.down(currentRoute, event.repeatCount)
            KeyEvent.ACTION_UP -> libraryBackKey.up(currentRoute, event.isCanceled) { handleBack() }
            else -> false
        }
    }

    fun handleBack(): Boolean {
        val paneHandled = active?.back() == true
        if (currentRoute?.handleSectionBack(paneHandled, libraryCategory, ::navigate) == true) return true
        return paneHandled || (!nav.hasFocus() && focusToolbar())
    }

    fun saveState(out: Bundle) {
        out.putString(RouteKey, currentRoute?.preferenceKey)
        out.putString(HomeShortcutKey, restoreHomeShortcut?.name)
        ((pages[TvRoute.Streams] as? EmbeddedStreamPane)?.saveState() ?: streamState)?.let { out.putBundle(StreamState, it) }
    }

    fun release() {
        storageDialog?.dismiss()
        snack?.dismiss()
        pages.values.forEach(CinemaPane::release)
    }

    private fun openSection(section: TvSection) {
        if (currentRoute == TvRoute.Home) restoreHomeShortcut = section
        navigate(section.route)
    }

    fun returnToHome() {
        if (currentRoute == TvRoute.Home) return
        val restoreShortcut = restoreHomeShortcut ?: TvSection.ALL_LIBRARY.takeIf { currentRoute == TvRoute.AllLibrary }
        show(TvRoute.Home)
        restoreHomeShortcut = null
        focusWhenReady {
            val pane = active as? HomePaneView
            val restored = restoreTvHomeFocus(
                { restoreShortcut != null && pane?.restoreShortcut(restoreShortcut) == true },
                { pane?.restoreShelf() == true || active?.focusEntry() == true },
            )
            if (!restored) focusToolbar()
        }
    }

    fun navigate(route: TvRoute) {
        if (route == TvRoute.Home) returnToHome()
        else {
            show(route)
            focusWhenReady(::focusPaneEntry)
        }
    }

    private fun openLibraryCategory(target: MainDestination) {
        navigate(target)
        libraryCategory = target.route
    }

    private fun navigate(target: MainDestination) {
        if (target.route == TvRoute.Home) returnToHome()
        else {
            show(target.route)
            when (target) {
                is MainDestination.Video -> (active as? MoviesPaneView)?.selectFilter(target.subDestination.ordinal)
                is MainDestination.Audio -> (active as? MusicPaneView)?.selectFilter(target.subDestination.ordinal)
                else -> Unit
            }
            focusWhenReady(::focusPaneEntry)
        }
    }

    private fun focusToolbar(): Boolean {
        return if (homeButton.isShown) homeButton.requestCinemaNativeFocus()
        else preferredTool.requestCinemaNativeFocus()
    }

    private fun focusWhenReady(action: () -> Unit) {
        if (hasWindowFocus()) {
            deferredFocus = null
            action()
        } else deferredFocus = action
    }

    private fun focusPaneEntry() {
        if (active?.focusEntry() != true) focusToolbar()
    }

    private fun moveFromToolbar(direction: TvEdgeDirection) {
        val focused = nav.findFocus()
        val moved = when (direction) {
            TvEdgeDirection.Down -> active?.focusEntry() == true
            TvEdgeDirection.Up -> false
            else -> {
                val end = direction.sign == if (layoutDirection == LAYOUT_DIRECTION_RTL) -1 else 1
                val next = when (focused) {
                    homeButton -> search.takeIf { end }
                    search -> if (end) settingsButton else homeButton.takeIf(View::isShown)
                    settingsButton -> search.takeUnless { end }
                    else -> null
                }
                next?.requestCinemaNativeFocus() == true
            }
        }
        if (!moved && focused != null) TvEdgeBump.play(focused, direction)
    }

    private fun focusSurface(focused: Drawable, normal: Drawable) = StateListDrawable().apply {
        addState(focusedState, focused)
        addState(intArrayOf(), normal)
    }

    private fun View.configureAction(surface: Drawable, rememberTool: Boolean = false, action: () -> Unit) {
        background = surface
        isFocusable = true
        isClickable = true
        setOnClickListener { action() }
        setOnFocusChangeListener { view, focused ->
            InfuseFocusAnimator.applyPillLift(view, focused, scale = 1.06f)
            if (focused && rememberTool) preferredTool = view
        }
    }

    private fun toolbarIcon(@DrawableRes icon: Int, description: Int, action: () -> Unit) = ImageView(context).apply {
        setImageResource(icon)
        imageTintList = tint
        contentDescription = activity.getString(description)
        scaleType = ImageView.ScaleType.FIT_CENTER
        val inset = context.dp(10)
        setPadding(inset, inset, inset, inset)
        configureAction(
            focusSurface(surfaces.whiteCircle(), surfaces.ghostCircle(InfuseTokens.TOOL_SURFACE)),
            rememberTool = true, action = action,
        )
    }

    private fun show(route: TvRoute) {
        if (route == currentRoute) return
        libraryCategory = null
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
            followMedia = route == TvRoute.Video || route == TvRoute.Audio || route == TvRoute.Playlists,
            artwork = null,
        )
        backdrop.isArtworkIdle = when (next) {
            is HomePaneView -> { { next.artworkIdle } }
            else -> ambient::isIdle
        }
        val home = !route.showsHomeButton
        mark.visibility = if (home) VISIBLE else GONE
        homeButton.visibility = if (home) GONE else VISIBLE
        heading.setText(if (home) R.string.app_name else route.titleRes)
        heading.textSize = if (home) 20f else 24f
        heading.setTextColor(if (home) 0xE6FFFFFF.toInt() else InfuseTokens.TEXT_PRIMARY)
        next.setCinemaPageActive(true)
        (next as? HomePaneView)?.enter()
    }

    private fun createPane(route: TvRoute): CinemaPane {
        val up = ::focusToolbar
        val down = mini::focusEntry
        val browse = { navigate(TvRoute.Browse) }
        return when (route) {
            TvRoute.Home, TvRoute.AllLibrary -> HomePaneView(
                activity, provider[HomeViewModel::class.java], showcase, up, down,
                route = route, onOpenSection = ::openSection,
                onOpenCategory = ::openLibraryCategory,
            ) { bitmap ->
                if (currentRoute == route) ambient.setFallback(bitmap)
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
            { restore?.requestCinemaNativeFocus() == true || focusToolbar() },
        ) { dialog, column ->
            dialog.setOnCancelListener { model.declineStorage() }
            column.addCinemaOption(activity.cinemaText(activity.getString(R.string.ml_external_storage_msg, device)).apply { maxLines = 3 })
            val no = activity.cinemaButton(activity.getString(R.string.no)) { model.declineStorage(); dialog.dismiss() }
            column.addCinemaOption(no)
            column.addCinemaOption(activity.cinemaButton(activity.getString(R.string.yes)) { model.acceptStorage(path); dialog.dismiss() })
            no.requestFocus()
        }
    }

    private companion object {
        const val RouteKey = "tv_main_route"
        const val HomeShortcutKey = "tv_main_home_shortcut"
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
