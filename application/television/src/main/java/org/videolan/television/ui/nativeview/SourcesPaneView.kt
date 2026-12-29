package org.videolan.television.ui.nativeview

import org.videolan.vlc.gui.tv.infuse.InfuseSurfaceDrawables
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.asFlow
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.videolan.television.R
import org.videolan.television.showcase.ShowcaseProtocol
import org.videolan.television.showcase.TvShowcaseCatalog
import org.videolan.television.showcase.shelfCard
import org.videolan.television.showcase.showSelection
import org.videolan.television.showcase.showcaseFallbackDevices
import org.videolan.television.ui.MainActivity
import org.videolan.television.ui.TvUtil
import org.videolan.television.viewmodel.CtxMenuContext
import org.videolan.television.viewmodel.MainActivityViewModel
import org.videolan.vlc.gui.dialogs.NetworkServerDialog
import org.videolan.vlc.util.MediaListEntry
import org.videolan.vlc.viewmodels.browser.BrowserFavoritesModel
import org.videolan.vlc.viewmodels.browser.BrowserModel
import org.videolan.vlc.viewmodels.browser.NetworkModel
import org.videolan.vlc.viewmodels.browser.TYPE_STORAGE

private const val SourceContentInsetDp = 28

internal data class CinemaSourceCard(val source: CinemaSource, val card: CinemaShelfCard)

internal data class CinemaSourceSnapshot(val all: List<CinemaSourceCard> = emptyList()) {
    private val filters = all.groupBy { it.source.showcaseProtocol() }
    fun forFilter(index: Int) = when (index) {
        1 -> filters[ShowcaseProtocol.Smb].orEmpty()
        2 -> filters[ShowcaseProtocol.Local].orEmpty()
        3 -> filters[ShowcaseProtocol.Upnp].orEmpty()
        else -> all
    }
}

internal fun MainActivity.watchCinemaSources(): StateFlow<CinemaSourceSnapshot> {
    val favorites = ViewModelProvider(this, BrowserFavoritesModel.Factory)[BrowserFavoritesModel::class.java]
    val storage = ViewModelProvider(this, BrowserModel.Factory(this, null, TYPE_STORAGE, false))[BrowserModel::class.java]
    val network = ViewModelProvider(this, NetworkModel.Factory(this, null))[NetworkModel::class.java]
    network.dataset.convertToFlow()
    val discovered = getString(R.string.tv_cinema_device_discovered)
    return combine(
        favorites.favorites.asFlow().map { it?.toList() }.onStart { emit(null) },
        storage.dataset.asFlow().map { it.toList() }.onStart { emit(emptyList()) },
        network.dataset.datasetFlow,
        favorites.provider.descriptionUpdate.asFlow().onStart { emit(null) },
        storage.provider.descriptionUpdate.asFlow().onStart { emit(null) },
    ) { fav, local, devices, favoriteDescription, storageDescription ->
        val sources = BrowseSources(fav, local, devices, favoriteDescription, storageDescription).asCinemaSources()
        CinemaSourceSnapshot(sources.map { CinemaSourceCard(it, it.shelfCard(246f, discovered)) })
    }.flowOn(Dispatchers.Default).stateIn(lifecycleScope, SharingStarted.Lazily, CinemaSourceSnapshot())
}

internal class SourcesPaneView(
    private val activity: MainActivity,
    private val shellModel: MainActivityViewModel,
    sources: StateFlow<CinemaSourceSnapshot>,
    private val showcase: StateFlow<TvShowcaseCatalog>,
    onUp: () -> Boolean,
    private val onBottom: () -> Boolean,
) : FilterPaneView(activity, listOf(
    activity.getString(R.string.tv_cinema_all_devices), "SMB",
    activity.getString(R.string.tv_cinema_local_storage), "UPnP",
), 0, onUp, SourceContentInsetDp, infuse = true) {
    private var snapshot = sources.value

    private val addSource = activity.infuseButton("+ ${activity.getString(R.string.tv_cinema_add_source)}") {
        val manager = activity.supportFragmentManager
        if (!manager.isStateSaved && manager.findFragmentByTag(AddSourceTag) == null) {
            NetworkServerDialog().show(manager, AddSourceTag)
        }
    }

    init {
        addHeaderAction(addSource)
        showInitialFilter()
        activity.lifecycleScope.launch {
            sources.combine(showcase, ::Pair).collect { (update, catalog) ->
                snapshot = update
                visitedFilters().forEach { (it as SourceShelves).render(update, catalog) }
            }
        }
    }

    override fun focusContent() = super.focusContent() || addSource.requestCinemaNativeFocus()

    override fun createPage(index: Int): CinemaPane = SourceShelves(index).apply { render(snapshot, showcase.value) }

    private inner class SourceShelves(private val index: Int) : CinemaPane(activity) {
        private val memory = CinemaShelvesMemory()
        private var sections = emptyList<CinemaNativeShelf>()
        private val list = CinemaShelvesView(context).apply {
            onTop = this@SourcesPaneView::focusEntry
            fallback = onTop
            onBottom = this@SourcesPaneView.onBottom
        }
        private val empty = activity.cinemaText(activity.getString(R.string.tv_cinema_no_sources), color = CinemaStyle.Muted).apply {
            background = InfuseSurfaceDrawables(context).groupedPanel()
            setPaddingRelative(context.dp(18), context.dp(12), context.dp(18), context.dp(12))
        }

        init {
            addView(list, LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(empty, LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.TOP or Gravity.START).apply {
                marginStart = context.dp(SourceContentInsetDp)
            })
        }

        override fun focusEntry() = memory.enter()
        override fun release() = list.release()

        fun render(data: CinemaSourceSnapshot, catalog: TvShowcaseCatalog) {
            val filter = data.forFilter(index).groupBy { it.source.kind }
            val demo = showcaseFallbackDevices(data.all.map { it.source }, catalog.devices).filter {
                when (index) {
                    1 -> it.protocol == ShowcaseProtocol.Smb
                    2 -> it.protocol == ShowcaseProtocol.Local
                    3 -> it.protocol == ShowcaseProtocol.Upnp
                    else -> true
                }
            }
            sections = SourceKind.entries.mapNotNull { kind ->
                val devices = filter[kind].orEmpty().associateBy { it.card.key }
                val demos = demo.filter { if (it.protocol == ShowcaseProtocol.Local) kind == SourceKind.Storage else kind == SourceKind.Network }
                    .associateBy { "showcase:${it.id}" }
                if (devices.isEmpty() && demos.isEmpty()) return@mapNotNull null
                val label = when (kind) {
                    SourceKind.Storage -> R.string.tv_cinema_local_storage
                    SourceKind.Network -> R.string.network_browsing
                    SourceKind.Favorite -> R.string.favorites
                }
                CinemaNativeShelf(
                    kind.name, activity.getString(label), demos.values.map { it.shelfCard(246f) } + devices.values.map { it.card }, 0f,
                    onOptions = { key, position ->
                        val media = devices[key]?.source?.item
                        media != null && showCinemaItemOptions(
                            activity, shellModel, MediaListEntry.BROWSER, media, position, CtxMenuContext(isRoot = true),
                            findFocus(), ::focusEntry,
                        ) { action -> runCommonCinemaAction(activity, shellModel, MediaListEntry.BROWSER, media, action) }
                    },
                    onDetails = { key, released ->
                        devices[key]?.let { openCinemaDetails(activity, it.source.item, released) } == true
                    },
                ) { key ->
                    devices[key]?.let { TvUtil.openMedia(activity, it.source.item) }
                        ?: demos[key]?.let { catalog.showSelection(activity, it.title) }
                }
            }
            val showEmpty = sections.isEmpty()
            if (showEmpty && list.hasFocus()) this@SourcesPaneView.focusEntry()
            empty.visibility = if (showEmpty) VISIBLE else GONE
            list.visibility = if (showEmpty) INVISIBLE else VISIBLE
            submit()
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            submit(w)
        }

        private fun submit(w: Int = width) {
            if (w > 0) list.submitShelves(sections, memory, w / resources.displayMetrics.density, SourceContentInsetDp.toFloat())
        }
    }

    private companion object {
        const val AddSourceTag = "tv_add_network_source"
    }
}
