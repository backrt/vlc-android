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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.videolan.medialibrary.interfaces.Medialibrary
import org.videolan.medialibrary.interfaces.media.Album
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.resources.util.getFromMl
import org.videolan.television.metadata.ArtworkRole
import org.videolan.television.metadata.MediaArtwork
import org.videolan.television.metadata.MediaMetadataProvider
import org.videolan.television.metadata.MediaPresentation
import org.videolan.television.ui.compose.utils.homeMediaKey
import org.videolan.tools.PLAYBACK_HISTORY
import org.videolan.tools.Settings
import org.videolan.vlc.util.Permissions

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val app: Application,
    private val metadata: MediaMetadataProvider,
) : AndroidViewModel(app) {
    private val library = Medialibrary.getInstance()
    private val refreshes = Channel<Unit>(Channel.CONFLATED)
    private var refreshJob: Job? = null
    private var revision = 0L
    private var lastFingerprint: List<List<HomeItemFingerprint>>? = null

    private val _libraryState = MutableStateFlow(HomeLibraryState())
    val libraryState = _libraryState.asStateFlow()

    private val _hero = MutableStateFlow<HomeHeroState?>(null)
    val hero = _hero.asStateFlow()
    val heroDetails = hero.map { it?.details }.distinctUntilChanged()
    val heroArtwork = hero.map { it?.artwork?.bitmap }.distinctUntilChanged()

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
            var resumed = true
            for (signal in refreshes) {
                refreshLibrary(resumed)
                resumed = false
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

    private suspend fun refreshLibrary(resumed: Boolean) {
        val updated = withContext(Dispatchers.IO) {
            val historyEnabled = Settings.getInstance(app).getBoolean(PLAYBACK_HISTORY, true)
            if (!Permissions.canReadStorage(app)) return@withContext HomeLibraryState(loading = false)
            app.getFromMl {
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
                    loading = false,
                )
            }
        }
        val fingerprint = withContext(Dispatchers.Default) {
            listOf(updated.continueWatching, updated.videos, updated.albums).map { lane ->
                lane.map { item ->
                    val video = item as? MediaWrapper
                    HomeItemFingerprint(
                        item.homeMediaKey(), item.title, item.artworkMrl,
                        video?.displayTime, video?.length, video?.isThumbnailGenerated,
                        video?.width, video?.height, video?.releaseYear,
                    )
                }
            }
        }
        if (resumed || fingerprint != lastFingerprint) {
            lastFingerprint = fingerprint
            _libraryState.value = updated.copy(revision = ++revision)
        }
    }

    suspend fun loadCardArtwork(item: MediaLibraryItem, pixels: Int): MediaArtwork? =
        metadata.loadArtwork(item, ArtworkRole.Thumbnail, pixels)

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
        val isFirstArtwork = _hero.value?.artwork == null
        val preview = if (isFirstArtwork) metadata.loadArtwork(media, ArtworkRole.Backdrop, 320) else null
        if (preview != null && isFirstArtwork) {
            awaitIdle()
            _hero.value = HomeHeroState(details, preview)
        }
        val fullArtwork = if (!isFirstArtwork || preview != null) {
            metadata.loadArtwork(media, ArtworkRole.Backdrop, targetPixels)
        } else null
        awaitIdle()
        _hero.value = HomeHeroState(details, fullArtwork ?: preview)
    }

    private companion object {
        const val LANE_LIMIT = 18
    }
}

private data class HomeItemFingerprint(
    val key: String,
    val title: String?,
    val artwork: String?,
    val position: Long?,
    val duration: Long?,
    val generatedThumbnail: Boolean?,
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
