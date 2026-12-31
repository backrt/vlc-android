package org.videolan.television.ui.nativeview

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.paging.LoadState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.videolan.medialibrary.Tools
import org.videolan.medialibrary.interfaces.media.Album
import org.videolan.medialibrary.interfaces.media.Artist
import org.videolan.medialibrary.interfaces.media.Genre
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.medialibrary.interfaces.media.Playlist
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.television.R
import org.videolan.television.ui.AudioCategoryActivity
import org.videolan.television.ui.TvUtil
import org.videolan.television.util.homeMediaKey
import org.videolan.television.util.tvAudioTitle
import org.videolan.vlc.gui.dialogs.ConfirmDeleteDialog
import org.videolan.vlc.gui.dialogs.SavePlaylistDialog
import org.videolan.vlc.gui.helpers.AudioUtil
import org.videolan.vlc.gui.helpers.UiTools.addToPlaylist
import org.videolan.vlc.media.MediaUtils
import org.videolan.vlc.media.PlaylistManager
import org.videolan.vlc.util.ModelsHelper.getDiscNumberString
import org.videolan.vlc.util.ThumbnailsProvider
import org.videolan.vlc.viewmodels.PlaylistModel
import org.videolan.vlc.viewmodels.mobile.AlbumSongsViewModel

internal class AudioCategoryHeader(
    context: Context, cover: ImageView, title: CharSequence, summary: TextView,
) : LinearLayout(context) {
    val controls = context.audioControlStrip()

    init {
        gravity = Gravity.CENTER_VERTICAL
        allowCinemaFocusOverflow()
        addView(cover, LayoutParams(context.dp(104), context.dp(104)))
        addView(LinearLayout(context).apply {
            orientation = VERTICAL
            allowCinemaFocusOverflow()
            addView(context.cinemaText(title, 29f).apply { maxLines = 1 }, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(summary, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = context.dp(4) })
            addView(controls, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }, LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = context.dp(20) })
    }
}

internal class AudioCategoryPage(
    private val activity: AudioCategoryActivity,
    private val item: MediaLibraryItem,
    private val model: AlbumSongsViewModel,
    saved: Bundle?,
) {
    private val hasAlbums = item is Artist || item is Genre
    private var showAlbums = hasAlbums && (saved?.getBoolean("category_albums", true) ?: true)
    private val trackFocus = CinemaVerticalSelection(CinemaGridMemory(saved?.getString("category_track"), saved?.getInt("category_track_index") ?: 0))
    private val albumFocus = CinemaVerticalSelection(CinemaGridMemory(saved?.getString("category_album"), saved?.getInt("category_album_index") ?: 0))
    private var tracks = emptyList<MediaWrapper>()
    private var trackKeys = emptyList<AudioQueueKey>()
    private val occurrences = AudioQueueKeys()
    private var albums = emptyMap<String, Album>()
    private var loadTracks: Job? = null
    private var tracksLoading = true
    private var albumsLoading: LoadState = LoadState.Loading
    private val playlist = PlaylistModel.get(activity)
    val view = CinemaToolPage(activity, item.title.orEmpty(), clock = true).apply { background = null }
    private val cover = activity.mediaArtwork(when (item) {
        is Artist -> R.drawable.ic_artist_big
        is Genre -> R.drawable.ic_genre_big
        is Playlist -> R.drawable.ic_playlist_big
        else -> R.drawable.ic_album_big
    })
    private val summary = activity.cinemaText(size = 16f, color = CinemaStyle.Muted).apply { maxLines = 2 }
    private val play = activity.mediaPrimaryButton(activity.getString(R.string.play)) { MediaUtils.playTracks(activity, item, 0) }
    private val tabs = CinemaTabRail(
        activity, listOf(activity.getString(R.string.albums), activity.getString(R.string.tracks)), CinemaTabLevel.Secondary, infuse = true,
    )
    private val trackRows = CinemaNativeRowsView(activity)
    private val albumGrid = CinemaCatalogGridView(activity)
    private val state = activity.cinemaText(size = 16f, color = CinemaStyle.Muted)
    private val retry = activity.infuseButton(activity.getString(R.string.retry), onClick = albumGrid::retryPaging)
    private val dock = TvMiniPlayerView(activity, playlist, ::enterOrHeader, {})
    private val activeSelection get() = if (showAlbums) albumFocus else trackFocus

    init {
        val header = AudioCategoryHeader(activity, cover, item.title.orEmpty(), summary)
        header.controls.apply {
            addMediaControl(play)
            addMediaControl(activity.mediaCircleButton(R.drawable.ic_shuffle, R.string.shuffle_play) {
                MediaUtils.playTracks(activity, item, 0, shuffle = true)
            })
            addMediaControl(activity.mediaCircleButton(R.drawable.ic_tv_list_append, R.string.insert_next) {
                if (tracks.isNotEmpty()) MediaUtils.insertNext(activity, tracks.toTypedArray())
            })
            addMediaControl(activity.mediaCircleButton(R.drawable.ic_tv_list_playnext, R.string.append) {
                if (tracks.isNotEmpty()) MediaUtils.appendMedia(activity, tracks)
            })
            addMediaControl(activity.mediaCircleButton(R.drawable.ic_addtoplaylist, R.string.add_to_playlist) {
                if (tracks.isNotEmpty()) activity.addToPlaylist(tracks.toTypedArray(), SavePlaylistDialog.KEY_NEW_TRACKS)
            })
            if (item is Playlist) addMediaControl(activity.mediaCircleButton(R.drawable.ic_delete, R.string.delete) {
                ConfirmDeleteDialog.newInstance(arrayListOf(item)).apply { setListener(this@AudioCategoryPage.activity::finish) }
                    .show(activity.supportFragmentManager, "category_delete")
            })
            for (index in 0 until childCount) getChildAt(index).mediaVerticalFocus(
                up = view.back::requestCinemaNativeFocus, down = { if (hasAlbums) tabs.focusSelected() else enterList() },
            )
        }
        view.back.mediaVerticalFocus(down = play::requestCinemaNativeFocus)
        view.addView(header, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        if (hasAlbums) {
            view.addView(CinemaTabHeader(activity, tabs, showTrack = false), LinearLayout.LayoutParams(MATCH_PARENT, activity.dp(CinemaTabHeaderStyle.HeightDp)).apply {
                marginStart = activity.dp(4)
                marginEnd = activity.dp(4)
                topMargin = activity.dp(8)
            })
        }
        tabs.onActivate = { index ->
            showAlbums = index == 0
            renderStatus()
        }
        for (index in 0 until tabs.childCount) {
            tabs.getChildAt(index).mediaVerticalFocus(play::requestCinemaNativeFocus, ::enterList)
        }
        trackRows.apply {
            onTop = ::focusAboveList
            onBottom = dock::focusEntry
            fallback = ::focusAboveList
            onClick = { key -> trackIndex(key)?.let(::playTrack) }
            onOptions = { key ->
                val index = trackIndex(key)
                if (index == null) false
                else {
                    showOptions(tracks[index], key, index)
                    true
                }
            }
            onEnd = {
                val key = trackFocus.memory.key
                val index = key?.let(::trackIndex)
                if (index == null) false
                else {
                    showOptions(tracks[index], key, index)
                    true
                }
            }
            loadArtwork = { key -> trackIndex(key)?.let { tracks.getOrNull(it) }?.catalogArtwork(false) }
        }
        albumGrid.apply {
            onTop = ::focusAboveList
            onBottom = dock::focusEntry
            fallback = ::focusAboveList
            menuKeysEnabled = true
            onClick = { albums[it.card.key]?.let { album -> TvUtil.openAudioCategory(activity, album) } }
            onOptions = { cell ->
                val album = albums[cell.card.key]
                if (album == null) false
                else {
                    showOptions(album, cell.card.key, null)
                    true
                }
            }
            onDetails = { cell, released -> albums[cell.card.key]?.let { openCinemaDetails(activity, it, released) } == true }
            loadArtwork = { albums[it.key]?.catalogArtwork(false) }
        }
        view.addView(FrameLayout(activity).apply {
            allowCinemaFocusOverflow()
            addView(trackRows, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(albumGrid, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                allowCinemaFocusOverflow(8)
                addView(state, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
                addView(retry, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
            }, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER))
            addOnLayoutChangeListener { _, l, _, r, _, oldL, _, oldR, _ ->
                if (r - l != oldR - oldL) {
                    trackRows.sizeAudioRows(r - l, heightDp = 54, gapDp = 5, topDp = 10)
                    albumGrid.sizeMediaPage(r - l, cards = true, wide = false)
                }
            }
        }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f).apply {
            topMargin = activity.dp(if (hasAlbums) CinemaTabHeaderStyle.ContentGapDp - 7 else 8)
        })
        view.addView(dock, LinearLayout.LayoutParams(WRAP_CONTENT, activity.dp(44)).apply { gravity = Gravity.END })
        renderStatus()
    }

    fun start() {
        view.doOnLayout { play.requestFocus() }
        model.tracksProvider.pagedList.observe(activity) {
            loadTracks?.cancel()
            loadTracks = activity.lifecycleScope.launch {
                val snapshot = withContext(Dispatchers.IO) { model.tracksProvider.loadAll() }
                tracksLoading = false
                updateTracks(snapshot)
            }
        }
        PlaylistManager.currentPlayedMedia.observe(activity) { renderTracks() }
        playlist.playerState.observe(activity) { renderTracks() }
        if (hasAlbums) activity.lifecycleScope.launch {
            albumGrid.collectPaging(model.albumsProvider.pager, albumFocus, MediaPageDiff<Album>(), {
                it.catalogCard(activity, wide = false)
            }, onLoadState = {
                albumsLoading = it.refresh
                renderStatus()
            }, onSnapshot = {
                albums = it.items.associateBy(Album::homeMediaKey)
                renderStatus()
            })
        }
        activity.lifecycleScope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                when (item) {
                    is Playlist, is Genre -> ThumbnailsProvider.getPlaylistOrGenreImage(
                        "${item.itemType}:${item.id}_500", item.tracks.toList(), 500,
                    )
                    else -> item.artworkMrl?.let { AudioUtil.readCoverBitmap(Uri.decode(it), 500) }
                }
            }
            if (bitmap != null) {
                cover.scaleType = ImageView.ScaleType.CENTER_CROP
                cover.setImageBitmap(bitmap)
                view.cinemaAmbient()?.setFallback(bitmap)
            }
        }
    }

    fun returnToHeader() = (activeSelection.hasFocus || dock.hasFocus()) && play.requestCinemaNativeFocus()

    fun saveFocus(state: Bundle) {
        state.putBoolean("category_albums", showAlbums)
        state.putString("category_track", trackFocus.memory.key)
        state.putInt("category_track_index", trackFocus.memory.position)
        state.putString("category_album", albumFocus.memory.key)
        state.putInt("category_album_index", albumFocus.memory.position)
    }

    private fun focusAboveList() = if (hasAlbums) tabs.focusSelected() else play.requestCinemaNativeFocus()
    private fun enterList() = activeSelection.enter() || (retry.isShown && retry.requestCinemaNativeFocus()) || dock.focusEntry()
    private fun enterOrHeader() = activeSelection.enter() || focusAboveList()
    private fun trackIndex(key: String) = trackKeys.indexOfFirst { it.key == key }.takeIf { it >= 0 }

    private fun updateTracks(snapshot: List<MediaWrapper>, edit: AudioQueueEdit? = null) {
        tracks = snapshot
        trackKeys = occurrences.update(snapshot.map { it.uri.toString() }, edit)
        val artist = (item as? Album)?.albumArtist
        val length = snapshot.sumOf { it.length.coerceAtLeast(0L) }
        summary.text = listOfNotNull(artist?.takeIf(String::isNotBlank), length.takeIf { it > 0 }?.let(Tools::millisToString))
            .joinToString("  ·  ")
        renderTracks()
        renderStatus()
    }

    private fun renderTracks() {
        val current = PlaylistManager.currentPlayedMedia.value
        val queuedIndex = playlist.currentMediaPosition
        val playingIndex = if (current != null && tracks.getOrNull(queuedIndex)?.uri == current.uri) queuedIndex
            else tracks.indexOfFirst { it.uri == current?.uri }
        val splitDiscs = item is Album && tracks.any { it.discNumber > 1 }
        val rows = buildList {
            tracks.forEachIndexed { index, track ->
                val previous = tracks.getOrNull(index - 1)
                val key = trackKeys[index].key
                val section = when {
                    hasAlbums && (index == 0 || track.albumId != previous?.albumId) ->
                        track.albumName ?: activity.getString(R.string.unknown_album)
                    splitDiscs && track.discNumber != previous?.discNumber -> track.getDiscNumberString()
                    else -> null
                }
                if (section != null) add(CinemaNativeRow("section:$key", section, heading = true))
                add(CinemaNativeRow(key, tvAudioTitle(track.uri.encodedPath, track.title), track.artistName,
                    value = track.length.takeIf { it > 0 }?.let(::audioTime), icon = R.drawable.ic_song_big,
                    artKey = track.artworkMrl, highlighted = index == playingIndex,
                    badges = if (index == playingIndex) listOf(R.drawable.ic_play_tv) else emptyList()))
            }
        }
        trackRows.update(rows, trackFocus)
    }

    private fun renderStatus() {
        tabs.select(if (showAlbums) 0 else 1)
        trackRows.isVisible = !showAlbums
        albumGrid.isVisible = showAlbums
        val empty = if (showAlbums) albums.isEmpty() else tracks.isEmpty()
        val canRetry = showAlbums && (albumsLoading is LoadState.Error)
        if (!canRetry && retry.hasFocus()) focusAboveList()
        state.isVisible = empty
        retry.isVisible = canRetry
        if (empty) state.setText(when {
            canRetry -> R.string.tv_catalog_load_error
            if (showAlbums) albumsLoading is LoadState.Loading else tracksLoading -> R.string.loading
            showAlbums -> R.string.tv_category_no_albums
            else -> R.string.tv_category_no_tracks
        })
    }

    private fun playTrack(index: Int) {
        if (item is Playlist || item is Album) tracks.getOrNull(index)?.let { TvUtil.openMedia(activity, it) }
        else MediaUtils.playAll(activity, model.tracksProvider, index, shuffle = false)
    }

    private fun showOptions(media: MediaLibraryItem, key: String, index: Int?) {
        CinemaOptionsDialog.show(activity, media.title.orEmpty(), {
            activeSelection.enter() || focusAboveList()
        }) { dialog, column ->
            fun action(label: Int, icon: Int, run: () -> Unit) {
                column.addCinemaOption(activity.cinemaOption(activity.getString(label), icon) { dialog.dismiss(); run() })
            }
            action(R.string.play, R.drawable.ic_play_tv) {
                if (index == null) MediaUtils.playTracks(activity, media, 0) else trackIndex(key)?.let(::playTrack)
            }
            action(R.string.insert_next, R.drawable.ic_tv_list_append) { MediaUtils.insertNext(activity, media.tracks) }
            action(R.string.append, R.drawable.ic_tv_list_playnext) { MediaUtils.appendMedia(activity, media.tracks.toList()) }
            action(R.string.add_to_playlist, R.drawable.ic_addtoplaylist) {
                activity.addToPlaylist(media.tracks, SavePlaylistDialog.KEY_NEW_TRACKS)
            }
            if (media.hasCinemaDetails()) action(R.string.info, R.drawable.ic_information) { openCinemaDetails(activity, media, true) }
            if (item is Playlist && index != null) {
                if (index > 0) action(R.string.move_up, R.drawable.ic_playlist_moveup) { editTrack(key, -1) }
                if (index < tracks.lastIndex) action(R.string.move_down, R.drawable.ic_playlist_movedown) { editTrack(key, 1) }
                action(R.string.remove, R.drawable.ic_remove_from_playlist) { editTrack(key, null) }
            }
            column.getChildAt(0)?.requestFocus()
        }
    }

    private fun editTrack(key: String, direction: Int?) {
        val index = trackIndex(key) ?: return
        val destination = direction?.let { (index + it).takeIf(tracks.indices::contains) ?: return }
        val edit = AudioQueueEdit(key, index, destination)
        val snapshot = tracks.toMutableList()
        val track = snapshot.removeAt(index)
        if (destination != null) snapshot.add(destination, track)
        loadTracks?.cancel()
        updateTracks(snapshot, edit)
        val target = edit.target(trackKeys)
        if (target == null) focusAboveList()
        else {
            trackFocus.select(target, trackFocus.memory.position)
            trackFocus.enter()
        }
        if (destination == null) model.removePlaylistItem(index) else model.movePlaylistItem(index, destination)
    }

}
