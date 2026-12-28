package org.videolan.television.ui.nativeview

import android.graphics.Bitmap
import android.os.SystemClock
import android.text.format.DateUtils
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.television.R
import org.videolan.television.metadata.ArtworkRole
import org.videolan.television.showcase.ShowcaseMedia
import org.videolan.television.showcase.TvShowcaseCatalog
import org.videolan.television.showcase.openMedia
import org.videolan.television.showcase.playDemoOrShowSelection
import org.videolan.television.showcase.shelfCard
import org.videolan.television.showcase.showSelection
import org.videolan.television.showcase.showcaseFallbackDevices
import org.videolan.television.ui.MainActivity
import org.videolan.television.ui.MediaInfoActivity
import org.videolan.television.ui.TvUtil
import org.videolan.television.ui.TvRoute
import org.videolan.television.util.homeMediaKey
import org.videolan.television.viewmodel.HomeHeroDetails
import org.videolan.television.viewmodel.HomeHeroState
import org.videolan.television.viewmodel.HomeLibraryState
import org.videolan.television.viewmodel.HomeViewModel
import org.videolan.vlc.gui.helpers.UiTools.addToPlaylist

private const val HomeWideCardWidth = 177f

internal class HomePaneView(
    private val activity: MainActivity,
    private val model: HomeViewModel,
    sourceData: StateFlow<CinemaSourceSnapshot>,
    private val showcase: StateFlow<TvShowcaseCatalog>,
    onUp: () -> Boolean,
    onBottom: () -> Boolean,
    private val onNavigate: (TvRoute) -> Unit,
    private val onHeroArtwork: (Bitmap?) -> Unit,
) : CinemaPane(activity), DefaultLifecycleObserver {
    private val scope = activity.lifecycleScope
    private val memory = CinemaShelvesMemory()
    private val grid = HomeGridView(context, memory, onUp, onBottom, ::onHeroAction)
    private lateinit var header: HomeHeroHeader
    val heroArtwork get() = header.artwork
    private var hero: HomeHeroDetails? = null
    private var demoHero: ShowcaseMedia? = null
    private var demoDisplayed: ShowcaseMedia? = null
    private var contents = HomeLibraryState()
    private var libraryShelves = emptyList<CinemaNativeShelf>()
    private var sources = sourceShelf(emptyList(), showcase.value)
    private var targetedKey: Pair<Long, String?>? = null
    private var heroJob: Job? = null
    private var heroTarget: MediaWrapper? = null
    private var heroPosterMetadata: VideoCardMetadata? = null
    private var posterUpdates: Job? = null

    init {
        clipChildren = true
        // The header is committed immediately, before any asynchronous library data arrives.
        renderHero(model.hero.value)
        addView(grid, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        activity.lifecycle.addObserver(this)
        scope.launch {
            model.libraryState.combine(showcase, ::Pair).collectLatest { (snapshot, catalog) ->
                val metadataVersion = model.metadataVersion.value
                val lanes = withContext(Dispatchers.Default) { mediaShelves(snapshot, catalog) }
                contents = snapshot
                model.enqueuePosters(snapshot)
                // A metadata update may have landed while the background projection was building.
                libraryShelves = if (model.metadataVersion.value == metadataVersion) lanes else mediaShelves(snapshot, catalog)
                updateGrid()
                if (snapshot.videos.isEmpty() && snapshot.continueWatching.isEmpty() && catalog.continueWatching.isNotEmpty()) {
                    selectShowcaseHero(catalog.continueWatching.first())
                    return@collectLatest
                }
                demoHero = null
                selectHero(hero?.media?.let { old ->
                    (snapshot.continueWatching + snapshot.videos).firstOrNull { it.homeMediaKey() == old.homeMediaKey() }
                })
            }
        }
        posterUpdates = scope.launch {
            activity.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                model.metadataVersion.collectLatest {
                    if (contents.videos.isEmpty() && contents.continueWatching.isEmpty()) return@collectLatest
                    awaitShelfIdle(0L)
                    libraryShelves = mediaShelves(contents, showcase.value)
                    updateGrid()
                    val target = heroTarget
                    if (demoHero == null && target != null && model.posterCardMetadata(target) != heroPosterMetadata) {
                        selectHero(target, refreshMetadata = true)
                    }
                }
            }
        }
        scope.launch { model.hero.collect(::renderHero) }
        scope.launch {
            sourceData.combine(showcase, ::Pair).collect { (data, catalog) ->
                sources = sourceShelf(data.all, catalog)
                updateGrid()
            }
        }
    }

    override fun onResume(owner: LifecycleOwner) = model.start()
    override fun onPause(owner: LifecycleOwner) = model.stop()

    override fun focusEntry() = grid.focusHero()
    fun restoreShelf() = grid.restoreShelf()

    override fun release() {
        posterUpdates?.cancel()
        heroJob?.cancel()
        grid.release()
    }

    private fun onHeroAction(action: HomeHeroAction) {
        val demo = demoDisplayed
        val media = hero?.media
        when (action) {
            HomeHeroAction.Primary -> when {
                demo != null -> scope.launch { showcase.value.playDemoOrShowSelection(activity, demo.title) }
                media != null -> TvUtil.playMedia(activity, media)
                else -> onNavigate(TvRoute.Browse)
            }
            HomeHeroAction.Info -> {
                if (demo != null) MediaInfoActivity.startShowcase(activity, demo.id)
                else if (media != null) openCinemaDetails(activity, media, released = true)
            }
            HomeHeroAction.Add -> {
                if (demo != null) showcase.value.showSelection(activity, demo.title)
                else if (media != null) activity.addToPlaylist(listOf(media))
            }
            HomeHeroAction.Stream -> onNavigate(TvRoute.Streams)
        }
    }

    private fun updateGrid() = grid.submit(header, libraryShelves + sources)

    private fun mediaShelves(snapshot: HomeLibraryState, catalog: TvShowcaseCatalog) = listOfNotNull(
        mediaShelf("continue", R.string.tv_cinema_continue_watching, snapshot.continueWatching, HomeWideCardWidth, true)
            ?: showcaseShelf(catalog, "continue", activity.getString(R.string.tv_cinema_continue_watching), catalog.continueWatching, HomeWideCardWidth, true),
        mediaShelf("video", R.string.tv_cinema_video_library, snapshot.videos, 117f, true)
            ?: showcaseShelf(catalog, "video", catalog.labels?.featured ?: activity.getString(R.string.tv_cinema_video_library), catalog.featured, HomeWideCardWidth, true),
        mediaShelf("music", R.string.albums, snapshot.albums, 120f, false)
            ?: showcaseShelf(catalog, "music", catalog.labels?.albums ?: activity.getString(R.string.albums), catalog.albums, 120f, false),
        mediaShelf("artists", R.string.artists, snapshot.artists, 120f, false)
            ?: showcaseShelf(catalog, "artists", activity.getString(R.string.artists), catalog.artists, 120f, false),
        mediaShelf("songs", R.string.songs, snapshot.songs, 120f, false)
            ?: showcaseShelf(catalog, "songs", activity.getString(R.string.songs), catalog.music, 120f, false),
    )

    private fun showcaseShelf(
        catalog: TvShowcaseCatalog, key: String, label: String, list: List<ShowcaseMedia>,
        width: Float, video: Boolean,
    ): CinemaNativeShelf? {
        val index = list.associateBy { it.id }
        if (index.isEmpty()) return null
        val cards = index.values.map {
            it.shelfCard(catalog, width, showProgress = key == "continue", showBadge = video).copy(wideArtwork = video)
        }
        return CinemaNativeShelf(
            key, label, cards, if (video) 0f else width,
            onFocus = { id, focused ->
                if (video && focused) index[id]?.let { selectShowcaseHero(it, fromCard = true) }
            },
        ) { id -> index[id]?.let { catalog.openMedia(activity, it) } }
    }

    private fun mediaShelf(
        key: String, label: Int, entries: List<MediaLibraryItem>, width: Float, video: Boolean,
    ): CinemaNativeShelf? {
        if (entries.isEmpty()) return null
        val items = entries.associateBy { it.homeMediaKey() }
        val cards = items.values.map {
            val card = it.catalogCard(activity, video)
            val enriched = if (video) model.posterCardMetadata(it)?.let { metadata ->
                card.withVideoMetadata(metadata, allowPortrait = key == "video")
            } ?: card else card
            enriched.copy(
                width = if (video && enriched.artworkRole != ArtworkRole.Poster) HomeWideCardWidth else width,
                progress = card.progress.takeIf { key == "continue" },
            )
        }
        return CinemaNativeShelf(
            key, activity.getString(label), cards, if (video) 0f else width,
            loadArtwork = { card -> items[card.key]?.let { model.loadCardArtwork(it, card, context.dp(card.width * 2)) } },
            onFocus = { id, focused -> if (video && focused) selectHero(items[id] as? MediaWrapper, fromCard = true) },
            onOptions = options@{ id, position ->
                val item = items[id] ?: return@options false
                if (item.posterInput() == null) return@options false
                ItemOptions.show(activity, grid.findFocus(), item.title.orEmpty(), emptyList(),
                    {
                        val lane = memory.lane(key)
                        lane.key = id
                        lane.position = position
                        lane.requestFocus() || grid.restoreShelf()
                    }, media = item) {}
                true
            },
            onDetails = { id, released -> items[id]?.let { openCinemaDetails(activity, it, released) } == true },
        ) { id -> items[id]?.let { TvUtil.openMedia(activity, it) } }
    }

    private fun sourceShelf(devices: List<CinemaSourceCard>, catalog: TvShowcaseCatalog): CinemaNativeShelf {
        val shortcuts = listOf(
            Triple(TvRoute.Browse, R.string.tv_cinema_browse_nas, R.drawable.ic_folder),
            Triple(TvRoute.Streams, R.string.tv_cinema_add_stream, R.drawable.ic_stream_add),
            Triple(TvRoute.Playlists, R.string.playlists, R.drawable.ic_playlist),
            Triple(TvRoute.More, R.string.tv_cinema_more_tools, R.drawable.ic_nav_more),
        ).associateBy { "shortcut:${it.first.preferenceKey}" }
        val index = devices.associateBy { it.card.key }
        val demo = showcaseFallbackDevices(devices.map { it.source }, catalog.devices).associateBy { "showcase:${it.id}" }
        val cards = demo.values.map { it.shelfCard(246f) } + index.values.map { it.card } + shortcuts.map { (key, action) ->
            CinemaShelfCard(key, activity.getString(action.second), 214f, action.third, device = CinemaShelfDevice())
        }
        return CinemaNativeShelf("sources", activity.getString(R.string.tv_cinema_sources_shortcuts), cards, 0f) { key ->
            index[key]?.let { TvUtil.openMedia(activity, it.source.item) }
                ?: demo[key]?.let { catalog.showSelection(activity, it.title) }
                ?: shortcuts[key]?.let { onNavigate(it.first) }
        }
    }

    private fun selectHero(candidate: MediaWrapper?, fromCard: Boolean = false, refreshMetadata: Boolean = false) {
        val wasDemo = demoHero != null || demoDisplayed != null
        demoHero = null
        val target = candidate ?: contents.continueWatching.firstOrNull() ?: contents.videos.firstOrNull()
        val key = target?.homeMediaKey()
        val selection = contents.revision to key
        if (!wasDemo && !refreshMetadata && selection == targetedKey) return
        targetedKey = selection
        heroTarget = target
        heroPosterMetadata = target?.let(model::posterCardMetadata)
        heroJob?.cancel()
        val allowResume = key != null && contents.continueWatching.any { it.homeMediaKey() == key }
        val focusedAt = if (fromCard) SystemClock.uptimeMillis() else 0L
        val targetPixels = (resources.displayMetrics.widthPixels * .75f).toInt().coerceIn(480, 1440)
        heroJob = scope.launch {
            val awaitIdle: suspend () -> Unit = { awaitShelfIdle(focusedAt) }
            if (fromCard) awaitIdle()
            model.selectHero(target, allowResume, targetPixels, awaitIdle)
        }
    }

    private fun selectShowcaseHero(media: ShowcaseMedia, fromCard: Boolean = false) {
        if (demoHero == media) return
        heroJob?.cancel()
        val at = if (fromCard) SystemClock.uptimeMillis() else 0L
        heroJob = scope.launch {
            if (fromCard) awaitShelfIdle(at)
            demoHero = media
            renderHero(null)
        }
    }

    private suspend fun awaitShelfIdle(focusedAt: Long) {
        while (true) {
            val quietFor = SystemClock.uptimeMillis() - maxOf(focusedAt, memory.lastMotion, memory.lastHorizontalMotion)
            if (!memory.scrolling && !memory.horizontalScrolling && quietFor >= 220L) return
            delay(if (memory.scrolling || memory.horizontalScrolling) 40L else (220L - quietFor).coerceAtLeast(1L))
        }
    }

    private fun renderHero(state: HomeHeroState?) {
        val demo = demoHero
        val details = if (demo == null) state?.details else null
        val bitmap = if (demo == null) state?.artwork?.bitmap else showcase.value.artwork(demo.art, hero = true)?.bitmap
        hero = details
        demoDisplayed = demo
        val empty = demo == null && details == null
        val remaining = details?.remainingMs
        val badge = when {
            demo?.resumeLabel != null -> demo.resumeLabel
            remaining != null -> {
                val mins = ((remaining - 1) / 60_000 + 1).toInt()
                activity.getString(R.string.tv_cinema_continue_watching) + " · " +
                    resources.getQuantityString(R.plurals.tv_cinema_remaining_minutes, mins, mins)
            }
            empty -> activity.getString(R.string.tv_cinema_welcome)
            else -> null
        }
        val presentation = details?.metadata
        val chips = demo?.detail?.split('·')?.map(String::trim) ?: listOfNotNull(
            presentation?.year?.toString(),
            presentation?.rating?.let { activity.posterRating(it) },
            presentation?.resolution,
            presentation?.durationMs?.let { DateUtils.formatElapsedTime(it / 1000) },
        )
        val copy = HomeHeroCopy(
            title = demo?.title ?: presentation?.title ?: activity.getString(R.string.tv_cinema_empty_title),
            badge = badge,
            chips = chips,
            synopsis = if (empty) activity.getString(R.string.tv_cinema_empty_body) else demo?.synopsis ?: presentation?.synopsis.orEmpty(),
            primaryLabel = when {
                empty -> R.string.tv_cinema_browse_nas
                remaining != null || demo?.progress != null -> R.string.tv_cinema_continue_playing
                else -> R.string.play
            },
            actions = when {
                empty -> HomeHeroActions.Empty
                demo != null || details?.media?.hasCinemaDetails() == true -> HomeHeroActions.WithDetails
                else -> HomeHeroActions.Playable
            },
        )
        header = HomeHeroHeader(copy, bitmap)
        onHeroArtwork(bitmap)
        updateGrid()
    }
}
