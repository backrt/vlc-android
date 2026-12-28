package org.videolan.television.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.videolan.medialibrary.interfaces.Medialibrary
import org.videolan.medialibrary.interfaces.media.Album
import org.videolan.medialibrary.interfaces.media.Artist
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.resources.util.getFromMl
import org.videolan.television.metadata.ArtworkRole
import org.videolan.television.metadata.MediaArtwork
import org.videolan.television.metadata.MediaMetadataProvider
import org.videolan.television.metadata.MediaPresentation
import org.videolan.television.metadata.PosterMetadataRepository
import org.videolan.television.ui.nativeview.CinemaShelfCard
import org.videolan.television.ui.nativeview.cardMetadata
import org.videolan.television.ui.nativeview.catalogArtwork
import org.videolan.television.ui.nativeview.loadVideoCardArtwork
import org.videolan.television.ui.nativeview.posterInput
import org.videolan.television.util.homeMediaKey
import org.videolan.tools.PLAYBACK_HISTORY
import org.videolan.tools.Settings
import org.videolan.vlc.util.Permissions

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val app: Application,
    private val metadata: MediaMetadataProvider,
    private val posters: PosterMetadataRepository,
) : AndroidViewModel(app) {
    private val library = Medialibrary.getInstance()
    private val refreshes = Channel<Unit>(Channel.CONFLATED)
    private var refreshJob: Job? = null
    private val snapshots = HomeSnapshots<HomeLibraryFingerprint>()

    private val _libraryState = MutableStateFlow(HomeLibraryState())
    val libraryState = _libraryState.asStateFlow()

    private val _hero = MutableStateFlow<HomeHeroState?>(null)
    val hero = _hero.asStateFlow()

    private val libraryListener = object : Medialibrary.MediaCb, Medialibrary.AlbumsCb, Medialibrary.HistoryCb {
        override fun onMediaAdded() = requestRefresh()
        override fun onMediaModified() = requestRefresh()
        override fun onMediaDeleted(id: LongArray) = requestRefresh()
        override fun onMediaConvertedToExternal(id: LongArray) = requestRefresh()
        override fun onAlbumsAdded() = requestRefresh()
        override fun onAlbumsModified() = requestRefresh()
        override fun onAlbumsDeleted() = requestRefresh()
        override fun onHistoryModified() = requestRefresh()
    }

    fun start() {
        if (refreshJob != null) return
        library.addMediaCb(libraryListener)
        library.addAlbumsCb(libraryListener)
        library.addHistoryCb(libraryListener)
        requestRefresh()
        refreshJob = viewModelScope.launch {
            for (signal in refreshes) {
                refreshLibrary()
                delay(200L)
            }
        }
    }

    fun stop() {
        val job = refreshJob ?: return
        refreshJob = null
        job.cancel()
        library.removeMediaCb(libraryListener)
        library.removeAlbumsCb(libraryListener)
        library.removeHistoryCb(libraryListener)
    }

    override fun onCleared() {
        stop()
        refreshes.close()
        super.onCleared()
    }

    private fun requestRefresh() {
        refreshes.trySend(Unit)
    }

    private suspend fun refreshLibrary() {
        val updated = withContext(Dispatchers.IO) {
            val historyEnabled = Settings.getInstance(app).getBoolean(PLAYBACK_HISTORY, true)
            if (!Permissions.canReadStorage(app)) return@withContext HomeLibraryState(loading = false)
            val readyLibrary = app.getFromMl { this }
            readyLibrary.run {
                HomeLibraryState(
                    continueWatching = if (historyEnabled) localPlaybackHistory().asSequence()
                        .filter { it.isPresent && it.type == MediaWrapper.TYPE_VIDEO && it.resumeProgress != null }
                        .distinctBy { it.homeMediaKey() }
                        .take(LANE_LIMIT)
                        .toList() else emptyList(),
                    videos = getPagedVideos(Medialibrary.SORT_INSERTIONDATE, true, false, false, LANE_LIMIT, 0)
                        .filterNotNull(),
                    albums = getPagedAlbums(Medialibrary.SORT_DEFAULT, false, false, false, LANE_LIMIT, 0)
                        .filterNotNull(),
                    artists = getPagedArtists(false, Medialibrary.SORT_DEFAULT, false, false, false, LANE_LIMIT, 0)
                        .filterNotNull(),
                    songs = getPagedAudio(Medialibrary.SORT_DEFAULT, false, false, false, LANE_LIMIT, 0)
                        .filterNotNull(),
                    loading = false,
                )
            }
        }
        val fingerprint = withContext(Dispatchers.Default) { updated.fingerprint() }
        snapshots.update(fingerprint) { updated.copy(revision = it) }?.let { _libraryState.value = it }
    }

    internal val metadataVersion = posters.metadataVersionFlow

    internal fun posterCardMetadata(item: MediaLibraryItem) = item.posterInput()?.let(posters::cardMetadata)

    internal fun enqueuePosters(state: HomeLibraryState) {
        (state.continueWatching + state.videos).mapNotNull { it.posterInput() }.forEach(posters::enqueueIfNeeded)
    }

    internal suspend fun loadCardArtwork(item: MediaLibraryItem, card: CinemaShelfCard, pixels: Int): MediaArtwork? =
        if (card.artworkRole == null) metadata.loadArtwork(item, ArtworkRole.Thumbnail, pixels)
        else metadata.loadVideoCardArtwork(item, card, pixels)

    suspend fun selectHero(
        media: MediaWrapper?,
        allowResume: Boolean,
        targetPixels: Int,
        awaitIdle: suspend () -> Unit,
    ) {
        if (media == null) {
            _hero.value = null
            return
        }

        val details = HomeHeroDetails(media, metadata.describe(media), allowResume)
        val previous = _hero.value
        val sameSelection = previous?.details?.media?.homeMediaKey() == media.homeMediaKey()
        if (sameSelection) _hero.value = HomeHeroState(details, previous?.artwork)
        val isFirstArtwork = previous?.artwork == null
        val preview = if (isFirstArtwork) metadata.loadArtwork(media, ArtworkRole.Backdrop, 320) else null
        if (preview != null && isFirstArtwork) {
            awaitIdle()
            _hero.value = HomeHeroState(details, preview)
        }
        val fullArtwork = metadata.loadArtwork(media, ArtworkRole.Backdrop, targetPixels)
            ?: media.catalogArtwork(wide = true)?.takeIf { it.bitmap.width > it.bitmap.height }
        awaitIdle()
        _hero.value = HomeHeroState(details, fullArtwork ?: preview)
    }

    private companion object {
        const val LANE_LIMIT = 18
    }
}

internal class HomeSnapshots<F> {
    private var lastFingerprint: F? = null
    private var revision = 0L

    fun <T> update(fingerprint: F, build: (Long) -> T): T? {
        if (revision != 0L && fingerprint == lastFingerprint) return null
        lastFingerprint = fingerprint
        return build(++revision)
    }
}

private fun HomeLibraryState.fingerprint() = HomeLibraryFingerprint(
    loading,
    listOf(continueWatching, videos, albums, artists, songs).map { lane ->
        lane.map { item ->
            val video = item as? MediaWrapper
            HomeItemFingerprint(
                item.homeMediaKey(), item.title, item.artworkMrl, item.description, item.isFavorite,
                video?.displayTime, video?.length, video?.isThumbnailGenerated, video?.seen,
                video?.width, video?.height, video?.releaseYear,
            )
        }
    },
)

private data class HomeLibraryFingerprint(val loading: Boolean, val lanes: List<List<HomeItemFingerprint>>)

private data class HomeItemFingerprint(
    val key: String,
    val title: String?,
    val artwork: String?,
    val description: String?,
    val favorite: Boolean,
    val position: Long?,
    val duration: Long?,
    val generatedThumbnail: Boolean?,
    val seen: Long?,
    val width: Int?,
    val height: Int?,
    val releaseYear: Int?,
)

data class HomeLibraryState(
    val continueWatching: List<MediaWrapper> = emptyList(),
    val videos: List<MediaWrapper> = emptyList(),
    val albums: List<Album> = emptyList(),
    val loading: Boolean = true,
    val revision: Long = 0,
    val artists: List<Artist> = emptyList(),
    val songs: List<MediaWrapper> = emptyList(),
)

data class HomeHeroState(
    val details: HomeHeroDetails,
    val artwork: MediaArtwork?,
)

data class HomeHeroDetails(
    val media: MediaWrapper,
    val metadata: MediaPresentation,
    val allowResume: Boolean,
) {
    val remainingMs get() = if (allowResume && media.resumeProgress != null) media.length - media.displayTime else null
}

val MediaWrapper.resumeProgress: Float?
    get() = if (displayTime > 0 && displayTime < length) (displayTime.toDouble() / length).toFloat() else null
