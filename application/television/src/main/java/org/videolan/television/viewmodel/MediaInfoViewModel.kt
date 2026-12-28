/*
 * ************************************************************************
 *  MediaInfoViewModel.kt
 * *************************************************************************
 * Copyright © 2026 VLC authors and VideoLAN
 * Author: Nicolas POMEPUY
 * This program is free software; you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston MA 02110-1301, USA.
 * **************************************************************************
 *
 *
 */

package org.videolan.television.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.videolan.libvlc.FactoryManager
import org.videolan.libvlc.interfaces.IMedia
import org.videolan.libvlc.interfaces.IMediaFactory
import org.videolan.medialibrary.interfaces.Medialibrary
import org.videolan.medialibrary.interfaces.media.Artist
import org.videolan.medialibrary.interfaces.media.Folder
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.resources.VLCInstance
import org.videolan.television.metadata.ArtworkRole
import org.videolan.television.metadata.MediaMetadataProvider
import org.videolan.television.metadata.MediaPresentation
import org.videolan.television.metadata.PosterMetadataRepository
import org.videolan.television.ui.nativeview.cardMetadata
import org.videolan.television.ui.nativeview.posterInput
import org.videolan.vlc.getAllTracks
import org.videolan.vlc.util.ThumbnailsProvider
import java.io.File
import javax.inject.Inject

@HiltViewModel
class MediaInfoViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val metadata: MediaMetadataProvider,
    private val posters: PosterMetadataRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow<MediaInfoUiState>(MediaInfoUiState.Loading)
    val uiState: StateFlow<MediaInfoUiState> = _uiState.asStateFlow()
    private data class ItemKey(val id: Long, val type: Int, val uri: Uri?)
    private var currentItem: ItemKey? = null
    private var loadJob: Job? = null
    private var favoriteJob: Job? = null

    fun setup(id: Long, type: Int, directMedia: MediaWrapper? = null) {
        val key = ItemKey(id, type, directMedia?.uri)
        if (key == currentItem && _uiState.value !is MediaInfoUiState.Error) return
        currentItem = key
        loadJob?.cancel()
        _uiState.value = MediaInfoUiState.Loading
        loadJob = viewModelScope.launch {
            val initial = withContext(Dispatchers.IO) { tryRead { loadItem(id, type, directMedia) } }
            if (initial == null) {
                _uiState.value = MediaInfoUiState.Error
                return@launch
            }
            _uiState.value = initial

            coroutineScope {
                launch {
                    val input = initial.item.posterInput()
                    if (input == null) {
                        val cover = loadArtwork(initial.item)
                        updateItem(key) { it.copy(cover = cover) }
                    } else {
                        posters.enqueueIfNeeded(input)
                        posters.metadataVersionFlow.map { posters.cardMetadata(input) }.distinctUntilChanged()
                            .collectLatest {
                                val presentation = metadata.describe(initial.item)
                                updateItem(key) { state ->
                                    state.copy(
                                        presentation = presentation.copy(
                                            durationMs = presentation.durationMs ?: state.presentation.durationMs,
                                            synopsis = presentation.synopsis ?: state.technicalSynopsis,
                                        ),
                                        originalTitle = (presentation.originalTitle ?: state.technicalTitle)
                                            ?.takeUnless { title -> title.equals(presentation.title, ignoreCase = true) },
                                        poster = state.poster.takeIf { state.presentation.poster == presentation.poster },
                                        cover = state.cover.takeIf { state.presentation.backdrop == presentation.backdrop },
                                    )
                                }
                                val cover = loadArtwork(initial.item)?.takeIf { it.width > it.height }
                                val poster = if (presentation.hasValidPoster) {
                                    tryRead { metadata.loadArtwork(initial.item, ArtworkRole.Poster, 540)?.bitmap }
                                        ?.takeIf { it.width < it.height }
                                } else null
                                updateItem(key) { it.copy(cover = cover, poster = poster) }
                            }
                    }
                }

                val media = initial.item as? MediaWrapper ?: return@coroutineScope
                launch {
                    val related = withContext(Dispatchers.IO) { tryRead { sameFolder(media) }.orEmpty() }
                    updateItem(key) { it.copy(related = related) }
                }
                launch {
                    val (parsed, subtitles) = withContext(Dispatchers.IO) {
                        tryRead { parseMedia(media) } to
                            tryRead { media.slaves.orEmpty().asIterable().subtitleFormats() }.orEmpty()
                    }
                    updateItem(key) { state ->
                        state.copy(
                            presentation = state.presentation.copy(
                                durationMs = state.presentation.durationMs ?: parsed?.duration,
                                synopsis = state.presentation.synopsis ?: parsed?.description,
                            ),
                            originalTitle = (state.presentation.originalTitle ?: parsed?.title)
                                ?.takeUnless { it.equals(state.presentation.title, ignoreCase = true) },
                            technicalTitle = parsed?.title,
                            technicalSynopsis = parsed?.description,
                            tracks = parsed?.tracks.orEmpty(),
                            externalSubtitles = (subtitles + parsed?.subtitles.orEmpty()).distinct(),
                            loadingTracks = false,
                        )
                    }
                }
            }
        }
    }

    fun toggleFavorite() {
        val state = _uiState.value as? MediaInfoUiState.Success ?: return
        val key = currentItem ?: return
        if (favoriteJob?.isActive == true) return
        favoriteJob = viewModelScope.launch {
            val target = !state.favorite
            val updated = withContext(Dispatchers.IO) { tryRead { state.item.setFavorite(target) } }
            if (updated == true) updateItem(key) { it.copy(favorite = target) }
        }
    }

    private inline fun updateItem(key: ItemKey, transform: (MediaInfoUiState.Success) -> MediaInfoUiState.Success) {
        val current = _uiState.value as? MediaInfoUiState.Success ?: return
        if (currentItem == key) _uiState.value = transform(current)
    }

    private suspend fun loadItem(id: Long, type: Int, directMedia: MediaWrapper?): MediaInfoUiState.Success? {
        val library = Medialibrary.getInstance()
        val item = directMedia ?: when (type) {
            MediaLibraryItem.TYPE_MEDIA -> library.getMedia(id)
            MediaLibraryItem.TYPE_ARTIST -> library.getArtist(id)
            MediaLibraryItem.TYPE_ALBUM -> library.getAlbum(id)
            MediaLibraryItem.TYPE_GENRE -> library.getGenre(id)
            MediaLibraryItem.TYPE_PLAYLIST -> library.getPlaylist(id, true, false)
            else -> null
        } ?: return null
        val media = item as? MediaWrapper
        val presentation = metadata.describe(item)
        val uri = media?.uri
        return MediaInfoUiState.Success(
            item = item,
            presentation = presentation.copy(
                durationMs = presentation.durationMs ?: if (media == null)
                    tryRead { item.tracks.orEmpty().sumOf { it.length } }?.takeIf { it > 0 } else null,
                synopsis = presentation.synopsis ?: (item as? Artist)?.shortBio?.takeIf { it.isNotBlank() },
            ),
            source = uri?.displayLocation(),
            fileSize = tryRead { uri?.fileSize() } ?: 0,
            favorite = item.isFavorite,
            trackCount = if (media == null) tryRead { item.tracksCount } else null,
            albumCount = (item as? Artist)?.let { tryRead { it.albumsCount } },
            loadingTracks = media != null,
        )
    }

    suspend fun loadArtwork(item: MediaLibraryItem, pixels: Int = 1440, allowFallback: Boolean = true): Bitmap? =
        withContext(Dispatchers.IO) {
            val role = if (pixels > 500) ArtworkRole.Backdrop else ArtworkRole.Thumbnail
            tryRead { metadata.loadArtwork(item, role, pixels)?.bitmap }
                ?: if (allowFallback) tryRead { ThumbnailsProvider.obtainBitmap(item, minOf(pixels, 512)) } else null
        }

    private fun sameFolder(media: MediaWrapper): List<MediaWrapper> {
        if (media.type != MediaWrapper.TYPE_VIDEO) return emptyList()
        val uri = media.uri ?: return emptyList()
        val path = uri.path?.substringBeforeLast('/')?.trimEnd('/')?.takeIf { it.isNotEmpty() } ?: return emptyList()
        val name = path.substringAfterLast('/')
        if (name.isBlank()) return emptyList()
        val library = Medialibrary.getInstance()
        val folder = library.searchFolders(name, Medialibrary.SORT_ALPHA, false, false, false, 32, 0)
            .filterNotNull().firstOrNull { candidate ->
                val other = candidate.mMrl.toUri()
                val scheme = other.scheme ?: "file"
                scheme.equals(uri.scheme, ignoreCase = true) &&
                    other.host.orEmpty().equals(uri.host.orEmpty(), ignoreCase = true) &&
                    other.port == uri.port && other.path?.trimEnd('/') == path
            } ?: return emptyList()
        return folder.media(Folder.TYPE_FOLDER_VIDEO, Medialibrary.SORT_ALPHA, false, false, false, 25, 0)
            .filterNotNull().filter { it.id != media.id && it.uri != uri }.take(24)
    }

    private fun parseMedia(wrapper: MediaWrapper): ParsedMedia {
        val factory = FactoryManager.getFactory(IMediaFactory.factoryId) as IMediaFactory
        val media = factory.getFromUri(VLCInstance.getInstance(context), wrapper.uri)
        try {
            media.parse()
            return ParsedMedia(
                title = media.getMeta(IMedia.Meta.Title)?.takeIf { it.isNotBlank() },
                description = media.getMeta(IMedia.Meta.Description)?.takeIf { it.isNotBlank() },
                duration = media.duration.takeIf { it > 0 },
                subtitles = media.slaves.orEmpty().asIterable().subtitleFormats(),
                tracks = media.getAllTracks().map { track ->
                    val video = track as? IMedia.VideoTrack
                    val audio = track as? IMedia.AudioTrack
                    TrackData(track.type, track.codec.orEmpty(), track.bitrate, track.language, track.description,
                        video?.width ?: 0, video?.height ?: 0, video?.frameRateNum ?: 0, video?.frameRateDen ?: 0,
                        audio?.channels ?: 0, audio?.rate ?: 0)
                },
            )
        } finally {
            media.release()
        }
    }

    private fun Iterable<IMedia.Slave>.subtitleFormats() = filter { it.type == IMedia.Slave.Type.Subtitle }
        .mapNotNull { it.uri.toUri().lastPathSegment?.substringAfterLast('.', "")?.uppercase(java.util.Locale.ROOT) }
        .filter { it in setOf("ASS", "SSA", "SRT", "VTT", "SUB", "IDX", "SUP", "TTML") }.distinct()

    private fun Uri.fileSize(): Long = when (scheme) {
        "file" -> path?.let { File(it).length() } ?: 0
        "content" -> context.contentResolver.query(this, arrayOf(OpenableColumns.SIZE), null, null, null)
            ?.use { if (it.moveToFirst()) it.getLong(0) else 0 } ?: 0
        else -> 0
    }

    private fun Uri.displayLocation(): String? {
        if (scheme == "file") return path
        val protocol = scheme ?: return null
        val server = host ?: return lastPathSegment
        val endpoint = if (port > 0) "$server:$port" else server
        return "$protocol://$endpoint${path.orEmpty()}"
    }

    private inline fun <T> tryRead(block: () -> T): T? = try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    private data class ParsedMedia(
        val title: String?,
        val description: String?,
        val duration: Long?,
        val tracks: List<TrackData>,
        val subtitles: List<String>,
    )
}

sealed interface MediaInfoUiState {
    data object Loading : MediaInfoUiState
    data object Error : MediaInfoUiState
    data class Success(
        val item: MediaLibraryItem,
        val presentation: MediaPresentation,
        val source: String?,
        val fileSize: Long,
        val favorite: Boolean,
        val loadingTracks: Boolean,
        val trackCount: Int? = null,
        val albumCount: Int? = null,
        val cover: Bitmap? = null,
        val poster: Bitmap? = null,
        val technicalTitle: String? = null,
        val technicalSynopsis: String? = null,
        val originalTitle: String? = null,
        val tracks: List<TrackData> = emptyList(),
        val externalSubtitles: List<String> = emptyList(),
        val related: List<MediaWrapper> = emptyList(),
    ) : MediaInfoUiState
}

data class TrackData(
    val type: Int,
    val codec: String,
    val bitrate: Int,
    val language: String?,
    val description: String?,
    val width: Int = 0,
    val height: Int = 0,
    val frameRateNum: Int = 0,
    val frameRateDen: Int = 0,
    val channels: Int = 0,
    val rate: Int = 0,
)
