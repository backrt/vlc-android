package org.videolan.television.ui.nativeview

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import androidx.core.view.isVisible
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.videolan.medialibrary.Tools
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.resources.util.getYear
import org.videolan.television.R
import org.videolan.television.metadata.ArtworkRole
import org.videolan.television.showcase.ShowcaseMedia
import org.videolan.television.showcase.TvShowcaseCatalog
import org.videolan.television.showcase.openMedia
import org.videolan.television.showcase.playDemoOrShowSelection
import org.videolan.television.showcase.shelfCard
import org.videolan.television.ui.AudioDestination
import org.videolan.television.ui.MainActivity
import org.videolan.television.ui.MainDestination
import org.videolan.television.ui.TvRoute
import org.videolan.television.ui.TvSection
import org.videolan.television.ui.TvUtil
import org.videolan.television.util.homeMediaKey
import org.videolan.television.viewmodel.HomeLibraryState
import org.videolan.television.viewmodel.HomeViewModel
import org.videolan.television.viewmodel.resumeProgress
import org.videolan.vlc.R as VlcR
import org.videolan.vlc.gui.tv.infuse.InfuseTokens

private const val UpNextWidth = 316f
private const val WideCoverWidth = 177f
private const val ViewAllCard = "view-all"

internal enum class HomeLibraryCategory(val destination: MainDestination, val icon: Int) {
    Movies(MainDestination.Video(), R.drawable.ic_infuse_tile_movies),
    Albums(MainDestination.Audio(AudioDestination.Albums), R.drawable.ic_infuse_tile_music),
    Artists(MainDestination.Audio(AudioDestination.Artists), R.drawable.ic_infuse_tile_music),
    Songs(MainDestination.Audio(AudioDestination.Tracks), R.drawable.ic_infuse_tile_music),
}

internal fun TvRoute.homeLibraryCategory(shelf: String): HomeLibraryCategory? {
    if (this != TvRoute.AllLibrary) return null
    return when (shelf) {
        "video" -> HomeLibraryCategory.Movies
        "music" -> HomeLibraryCategory.Albums
        "artists" -> HomeLibraryCategory.Artists
        "songs" -> HomeLibraryCategory.Songs
        else -> null
    }
}

internal fun HomeLibraryCategory.viewAllCard(title: String, adjacent: CinemaShelfCard) = CinemaShelfCard(
    ViewAllCard, title, adjacent.width, icon,
    wideArtwork = adjacent.wideArtwork,
    artworkRole = adjacent.artworkRole,
    tilePreset = InfuseTokens.TilePreset.LIBRARY,
    tileCover = CinemaTileCover(hasSubtitle = !adjacent.detail.isNullOrBlank()),
)

internal class HomePaneView(
    private val activity: MainActivity,
    private val model: HomeViewModel,
    private val showcase: StateFlow<TvShowcaseCatalog>,
    onUp: () -> Boolean,
    onBottom: () -> Boolean,
    private val route: TvRoute,
    private val onOpenSection: (TvSection) -> Unit,
    private val onOpenCategory: (MainDestination) -> Unit,
    private val onFocusedArtwork: (Bitmap?) -> Unit,
) : CinemaPane(activity), DefaultLifecycleObserver {
    private val libraryOnly = route == TvRoute.AllLibrary
    private val scope = activity.lifecycleScope
    private val memory = CinemaShelvesMemory()
    private val grid = HomeGridView(context, memory, onUp, onBottom, libraryOnly)
    private val emptyLibrary = if (libraryOnly) context.cinemaText(activity.getString(R.string.tv_home_empty_hint), 15f,
        InfuseTokens.TEXT_SECONDARY).apply { isVisible = false } else null
    private var focusJob: Job? = null
    private var focusedVideo: String? = null
    private var active = false
    private var rowsJob: Job? = null
    private var appliedVersion: Long? = null
    private var appliedLibrary: HomeLibraryState? = null
    private var appliedCatalog: TvShowcaseCatalog? = null

    val artworkIdle get() = !memory.scrolling && !memory.horizontalScrolling

    init {
        addView(grid, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        emptyLibrary?.let { hint ->
            addView(hint, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                topMargin = context.dp(10)
                marginStart = context.dp(InfuseTokens.SCREEN_MARGIN_H)
                marginEnd = marginStart
            })
        }
        activity.lifecycle.addObserver(this)
    }

    fun enter() {
        active = true
        startRows()
    }

    private fun startRows() {
        if (!active || rowsJob != null || !activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return
        model.start()
        rowsJob = scope.launch {
            combine(model.libraryState, showcase, model.metadataVersion, ::Triple).collectLatest { (snapshot, catalog, version) ->
                val libraryChanged = snapshot !== appliedLibrary
                if (!libraryChanged && catalog === appliedCatalog && version == appliedVersion) return@collectLatest
                if (!libraryChanged && version != appliedVersion) awaitShelfIdle()
                val rows = withContext(Dispatchers.Default) { buildRows(snapshot, catalog) }
                // A new snapshot supersedes this wait through collectLatest. Recheck
                // after buildRows since a D-pad scroll may have started on the worker.
                while (grid.scrollState != RecyclerView.SCROLL_STATE_IDLE || grid.isComputingLayout) {
                    delay(16L)
                }
                appliedVersion = version
                appliedLibrary = snapshot
                appliedCatalog = catalog
                if (libraryChanged) model.enqueuePosters(snapshot)
                grid.submit(rows, ready = !snapshot.loading)
                emptyLibrary?.isVisible = !snapshot.loading && rows.isEmpty()
            }
        }
    }

    private fun stopRows() {
        rowsJob?.let {
            it.cancel()
            rowsJob = null
            model.stop()
        }
    }

    override fun onResume(owner: LifecycleOwner) = startRows()
    override fun onPause(owner: LifecycleOwner) {
        stopRows()
        focusJob?.cancel()
        focusedVideo = null
    }

    override fun focusEntry() = if (libraryOnly) grid.restoreShelf() else grid.focusFirst()
    override fun focusContent() = restoreShelf()
    fun restoreShelf() = grid.restoreShelf()
    fun restoreShortcut(section: TvSection) = grid.restoreTile(section.name)
    fun onFocusWindowReady() = grid.onFocusWindowReady()
    fun onUserNavigated() = grid.onUserNavigated()

    override fun leave() {
        active = false
        stopRows()
        grid.cancelFocusRequest()
        focusJob?.cancel()
        focusedVideo = null
    }

    override fun release() {
        activity.lifecycle.removeObserver(this)
        leave()
        grid.release()
    }

    private suspend fun buildRows(snapshot: HomeLibraryState, catalog: TvShowcaseCatalog): List<HomeShelf> {
        val resume = snapshot.continueWatching.mapTo(HashSet(), MediaWrapper::homeMediaKey)
        val realVideo = snapshot.videos.isNotEmpty() || resume.isNotEmpty()
        val demoResume = catalog.continueWatching.mapTo(HashSet(), ShowcaseMedia::id)
        val upNext = if (libraryOnly) null else if (realVideo) {
            mediaShelf(
                HomeUpNext, R.string.tv_home_up_next,
                mergeUpNext(snapshot.continueWatching, snapshot.videos, 8) {
                    it.uri?.normalizeScheme()?.toString() ?: it.homeMediaKey()
                },
                video = true, resume = resume,
            )
        } else {
            showcaseShelf(HomeUpNext, activity.getString(R.string.tv_home_up_next),
                mergeUpNext(catalog.continueWatching, catalog.featured, 8, ShowcaseMedia::id), catalog, video = true, resume = demoResume)
        }
        val library = listOfNotNull(
            mediaShelf(HomeRecent, R.string.tv_home_recent, snapshot.videos.take(12), video = true)
                ?: showcaseShelf(HomeRecent, activity.getString(R.string.tv_home_recent), catalog.featured, catalog, video = true),
            mediaShelf("video", R.string.tv_cinema_video_library, snapshot.videos, video = true)
                ?: showcaseShelf("video", activity.getString(R.string.tv_cinema_video_library), catalog.featured, catalog, video = true),
            mediaShelf("music", R.string.tv_home_music_albums, snapshot.albums)
                ?: showcaseShelf("music", activity.getString(R.string.tv_home_music_albums), catalog.albums, catalog),
            if (!libraryOnly) null else mediaShelf("artists", R.string.artists, snapshot.artists)
                ?: showcaseShelf("artists", activity.getString(R.string.artists), catalog.artists, catalog),
            if (!libraryOnly) null else mediaShelf("songs", R.string.songs, snapshot.songs)
                ?: showcaseShelf("songs", activity.getString(R.string.songs), catalog.music, catalog),
        )
        val favorites = if (libraryOnly) null else favorites(
            if (realVideo) snapshot.videoCount else (catalog.featured + catalog.continueWatching).distinctBy(ShowcaseMedia::id).size,
            if (snapshot.albums.isNotEmpty()) snapshot.albumCount else catalog.albums.size,
            empty = !snapshot.loading && upNext == null && library.isEmpty() && snapshot.songs.isEmpty(),
        )
        return route.homeShelves(upNext, favorites, library)
    }

    private fun favorites(videos: Int, albums: Int, empty: Boolean): HomeShelf {
        val cards = homeFavoriteTiles.map { (section, preset, title, icon) ->
            val detail = when (section) {
                TvSection.ALL_LIBRARY -> activity.getString(R.string.tv_home_library_detail)
                TvSection.MOVIES -> activity.resources.getQuantityString(VlcR.plurals.movies_quantity, videos, videos)
                TvSection.SOURCES -> activity.getString(R.string.tv_home_sources_detail)
                TvSection.MUSIC -> activity.resources.getQuantityString(VlcR.plurals.albums_quantity, albums, albums)
                TvSection.STREAM -> activity.getString(R.string.tv_home_streams_detail)
            }
            CinemaShelfCard(section.name, activity.getString(title), 214f, icon, detail, tilePreset = preset)
        }
        return HomeShelf(CinemaNativeShelf(HomeFavorites, activity.getString(R.string.tv_home_favorites), cards, 0f,
            onFocus = { _, focused ->
                if (focused) {
                    focusJob?.cancel()
                    focusedVideo = null
                }
            },
        ) { key ->
            onOpenSection(TvSection.valueOf(key))
        }, hint = activity.getString(R.string.tv_home_empty_hint).takeIf { empty })
    }

    private suspend fun mediaShelf(
        key: String, label: Int, entries: List<MediaLibraryItem>, video: Boolean = false, resume: Set<String> = emptySet(),
    ): HomeShelf? {
        if (entries.isEmpty()) return null
        val items = entries.associateBy { it.homeMediaKey() }
        val headers = mutableMapOf<String, HomeFocusInfo>()
        val cards = items.map { (id, item) ->
            val media = item as? MediaWrapper
            val card = item.catalogCard(activity, video)
            val metadata = if (video) model.posterCardMetadata(item) else null
            val enriched = metadata?.let { card.withVideoMetadata(it, allowPortrait = key != HomeUpNext) } ?: card
            val isResume = id in resume
            val resolution = media?.let { videoResolutionBadge(it.width, it.height) }
            val length = media?.length?.takeIf { it > 0 }?.let(Tools::millisToString)
            if (key == HomeUpNext && media != null) headers[id] = HomeFocusInfo(
                enriched.title,
                metadata?.snapshot?.metadata?.year ?: media.getYear().toIntOrNull()?.takeIf { it > 0 },
                (media.length - media.displayTime).takeIf { isResume && media.resumeProgress != null },
                listOfNotNull(resolution),
            )
            enriched.copy(
                width = when {
                    key == HomeUpNext -> UpNextWidth
                    enriched.artworkRole == ArtworkRole.Poster -> 146f
                    video -> WideCoverWidth
                    else -> 120f
                },
                badge = if (key == HomeUpNext) resolution else enriched.badge,
                upNext = key == HomeUpNext,
                progress = card.progress.takeIf { isResume },
                detail = if (key != HomeUpNext) enriched.detail else when {
                    isResume && media != null && length != null ->
                        activity.getString(R.string.tv_home_resume_status, Tools.millisToString(media.displayTime), length)
                    length != null -> activity.getString(R.string.tv_home_recent_status, length)
                    else -> activity.getString(R.string.tv_home_recent)
                },
            )
        }
        val category = route.homeLibraryCategory(key)
        val actions = category?.let {
            listOf(it.viewAllCard(activity.getString(VlcR.string.show_all), cards.first()))
        }.orEmpty()
        val shelf = CinemaNativeShelf(
            key, activity.getString(label), actions + cards, if (video) 0f else 120f,
            loadArtwork = { card -> items[card.key]?.let { model.loadCardArtwork(it, card, context.dp(card.width * 2)) } },
            onFocus = { id, focused ->
                if (focused) {
                    val media = (items[id] as? MediaWrapper)?.takeIf { video }
                    if (media == null) focusArtwork(null) else focusMedia(id, media, headers[id])
                }
            },
            onOptions = if (!video) null else options@{ id, position ->
                val item = items[id] ?: return@options false
                if (item.posterInput() == null) return@options false
                ItemOptions.show(activity, grid.findFocus(), item.title.orEmpty(), emptyList(), {
                    val lane = memory.lane(key)
                    lane.key = id
                    lane.position = position
                    lane.requestFocus() || grid.restoreShelf()
                }, media = item) {}
                true
            },
            onDetails = { id, released -> items[id]?.let { openCinemaDetails(activity, it, released) } == true },
        ) { id ->
            if (id == ViewAllCard && category != null) onOpenCategory(category.destination)
            items[id]?.let {
                if (key != HomeUpNext || !openCinemaDetails(activity, it, released = true)) TvUtil.openMedia(activity, it)
            }
        }
        return HomeShelf(shelf, headers, onPlay = if (!video) null else { id ->
            (items[id] as? MediaWrapper)?.let { TvUtil.playMedia(activity, it) }
        })
    }

    private fun showcaseShelf(
        key: String, label: String, entries: List<ShowcaseMedia>, catalog: TvShowcaseCatalog,
        video: Boolean = false, resume: Set<String> = emptySet(),
    ): HomeShelf? {
        if (entries.isEmpty()) return null
        val index = entries.associateBy(ShowcaseMedia::id)
        val cards = index.values.map {
            it.shelfCard(catalog, if (key == HomeUpNext) UpNextWidth else if (video) WideCoverWidth else 120f,
                showProgress = it.id in resume, showBadge = video).copy(
                upNext = key == HomeUpNext,
                wideArtwork = video,
                detail = if (key != HomeUpNext) it.detail else {
                    val duration = it.durationMs?.let(Tools::millisToString)
                    val played = it.resumeMs?.takeIf { _ -> it.id in resume }?.let(Tools::millisToString)
                    when {
                        played != null && duration != null -> activity.getString(R.string.tv_home_resume_status, played, duration)
                        duration != null -> activity.getString(R.string.tv_home_recent_status, duration)
                        else -> it.detail
                    }
                },
                timestamp = it.durationMs?.let(Tools::millisToString).takeIf { key == HomeUpNext },
            )
        }
        val shelf = CinemaNativeShelf(key, label, cards, if (video) 0f else 120f, onFocus = { id, focused ->
            if (focused) {
                val art = index[id]?.takeIf { video }?.let { catalog.artwork(it.art, hero = true)?.bitmap }
                focusArtwork(art)
            }
        }) { id -> index[id]?.let { catalog.openMedia(activity, it) } }
        val headers = if (key != HomeUpNext) emptyMap() else index.mapValues { (_, item) ->
            HomeFocusInfo(item.title, item.year, item.resumeMs?.takeIf { item.id in resume }?.let {
                item.durationMs?.minus(it)
            }, item.badge.orEmpty().split("·").map(String::trim).filter(String::isNotBlank))
        }
        return HomeShelf(shelf, headers, onPlay = if (!video) null else { id ->
            index[id]?.let { item -> scope.launch { catalog.playDemoOrShowSelection(activity, item.title) } }
        })
    }

    private fun focusMedia(id: String, media: MediaWrapper, header: HomeFocusInfo?) {
        val request = "${if (header == null) "cover" else "next"}:$id"
        if (focusedVideo == request) return
        focusedVideo = request
        focusJob?.cancel()
        focusJob = scope.launch {
            val focusedAt = SystemClock.uptimeMillis()
            awaitShelfIdle(focusedAt)
            val artwork = model.loadFocusedArtwork(media)
            awaitShelfIdle(focusedAt)
            if (!isShown || !hasFocus()) return@launch
            onFocusedArtwork(artwork?.bitmap)
            if (header != null) {
                val track = model.focusedVideoTrack(media) ?: return@launch
                awaitShelfIdle(focusedAt)
                if (isShown && hasFocus()) grid.setFocusedBadges(id,
                    listOfNotNull(videoResolutionBadge(track.width, track.height) ?: header.badges.firstOrNull(),
                        videoCodecBadge(track.codec)),
                )
            }
        }
    }

    private fun focusArtwork(bitmap: Bitmap?) {
        focusedVideo = null
        focusJob?.cancel()
        focusJob = scope.launch {
            awaitShelfIdle()
            if (isShown && hasFocus()) onFocusedArtwork(bitmap)
        }
    }

    private suspend fun awaitShelfIdle(focusedAt: Long = SystemClock.uptimeMillis()) {
        while (true) {
            val quietFor = SystemClock.uptimeMillis() - maxOf(focusedAt, memory.lastMotion, memory.lastHorizontalMotion)
            if (artworkIdle && quietFor >= 180L) return
            delay(if (artworkIdle) (180L - quietFor).coerceAtLeast(1L) else 40L)
        }
    }
}

internal fun Context.homeRemainingTime(ms: Long): String =
    if (ms < 60_000) getString(R.string.tv_home_seconds_left, ((ms + 999) / 1_000).toInt())
    else getString(R.string.tv_home_time_left, Tools.millisToString(ms))
