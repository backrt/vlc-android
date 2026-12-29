/*
 * ************************************************************************
 *  MediaInfoActivity.kt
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

package org.videolan.television.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.format.Formatter
import android.view.View
import androidx.activity.viewModels
import androidx.core.os.ConfigurationCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.videolan.libvlc.interfaces.IMedia
import org.videolan.medialibrary.Tools
import org.videolan.medialibrary.interfaces.media.Album
import org.videolan.medialibrary.interfaces.media.Artist
import org.videolan.medialibrary.interfaces.media.Genre
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.medialibrary.interfaces.media.Playlist
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.television.R
import org.videolan.television.showcase.TvShowcaseCatalogProvider
import org.videolan.television.showcase.playDemoOrShowSelection
import org.videolan.television.showcase.shelfCard
import org.videolan.television.showcase.showSelection
import org.videolan.television.ui.nativeview.CinemaShelfCard
import org.videolan.television.ui.nativeview.ItemOptions
import org.videolan.television.ui.nativeview.MediaDetailContent
import org.videolan.television.ui.nativeview.MediaDetailPage
import org.videolan.television.ui.nativeview.MediaDetailSpecs
import org.videolan.television.ui.nativeview.mediaDetailSpecs
import org.videolan.television.ui.nativeview.normalizeCodecLabel
import org.videolan.television.ui.nativeview.posterRating
import org.videolan.television.ui.nativeview.audioTime
import org.videolan.television.ui.nativeview.catalogCard
import org.videolan.resources.util.parcelable
import org.videolan.television.ui.nativeview.runCommonCinemaAction
import org.videolan.television.ui.nativeview.requestCinemaNativeFocus
import org.videolan.television.ui.nativeview.showMediaTrackPanel
import org.videolan.television.metadata.ArtworkPalette
import org.videolan.television.metadata.MediaArtwork
import org.videolan.television.viewmodel.CtxMenuContext
import org.videolan.television.viewmodel.MainActivityViewModel
import org.videolan.television.viewmodel.MediaInfoUiState
import org.videolan.television.viewmodel.MediaInfoViewModel
import org.videolan.television.viewmodel.resumeProgress
import org.videolan.vlc.PlaybackService
import org.videolan.vlc.gui.helpers.UiTools
import org.videolan.vlc.media.MediaUtils
import org.videolan.vlc.util.ContextOption
import org.videolan.vlc.util.LocaleUtil
import org.videolan.vlc.util.MediaListEntry
import org.videolan.vlc.gui.dialogs.Simple

@AndroidEntryPoint
class MediaInfoActivity : DefaultTvActivity() {
    private val model: MediaInfoViewModel by viewModels()
    private val shell: MainActivityViewModel by viewModels()
    private lateinit var page: MediaDetailPage
    private val trackWrites = Mutex()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).hide(WindowInsetsCompat.Type.systemBars())
        page = MediaDetailPage(this)
        setContentView(page.view)
        page.status(loading = true)
        val showcase = intent.getStringExtra(EXTRA_SHOWCASE_ID)
        val directMedia = intent.parcelable<MediaWrapper>(EXTRA_DIRECT_MEDIA)
        val id = intent.getLongExtra(EXTRA_ITEM_ID, -1)
        val type = intent.getIntExtra(EXTRA_ITEM_TYPE, -1)
        when {
            showcase != null -> lifecycleScope.launch { showShowcase(showcase) }
            id < 0 || type < 0 -> page.status(loading = false)
            else -> {
                model.setup(id, type, directMedia, resources.displayMetrics.widthPixels.coerceIn(960, 1920))
                lifecycleScope.launch {
                    repeatOnLifecycle(Lifecycle.State.RESUMED) {
                        model.uiState.combine(PlaybackService.serviceFlow) { state, service -> state to service }
                            .collect { (state, service) ->
                                when (state) {
                                    MediaInfoUiState.Loading -> page.status(loading = true)
                                    MediaInfoUiState.Error -> page.status(loading = false)
                                    is MediaInfoUiState.Success -> showMedia(state, service)
                                }
                            }
                    }
                }
                lifecycleScope.launch {
                    shell.snackBarFlow.collect { notice ->
                        if (notice != null) {
                            UiTools.snacker(this@MediaInfoActivity, notice.message)
                            shell.showSnackbar(null)
                        }
                    }
                }
            }
        }
    }

    private fun showMedia(state: MediaInfoUiState.Success, service: PlaybackService?) {
        val item = state.item
        val media = item as? MediaWrapper
        val video = media?.takeIf { it.type == MediaWrapper.TYPE_VIDEO }
        val playing = service?.takeIf { media != null && it.currentMediaWrapper?.uri == media.uri }
        val related = state.related.associateBy { "related:${it.id}" }
        val entry = when (item) {
            is Artist -> MediaListEntry.ARTISTS
            is Album -> MediaListEntry.ALBUMS
            is Genre -> MediaListEntry.GENRES
            is Playlist -> MediaListEntry.ALL_PLAYLISTS
            else -> if (video != null) MediaListEntry.VIDEO else MediaListEntry.TRACKS
        }
        val section = when (entry) {
            MediaListEntry.ARTISTS -> R.string.artists
            MediaListEntry.ALBUMS -> R.string.albums
            MediaListEntry.GENRES -> R.string.genres
            MediaListEntry.ALL_PLAYLISTS -> R.string.playlists
            MediaListEntry.VIDEO -> R.string.tv_detail_video_library
            else -> R.string.audio
        }
        val subtitleLabel = state.tracks.firstOrNull { it.type == IMedia.Track.Type.Text }?.let { track ->
            val language = track.language?.takeUnless { it.isBlank() || it == "und" }
            if (language == null) getString(R.string.track_text)
            else getString(R.string.tv_detail_subtitle_badge, LocaleUtil.getLocaleName(language))
        } ?: state.externalSubtitles.firstOrNull()?.let { getString(R.string.tv_detail_subtitle_badge, it) }
        val content = MediaDetailContent(
            title = state.presentation.title,
            year = state.presentation.year?.takeIf { it > 0 },
            section = listOfNotNull(getString(section), media?.genre?.takeIf(String::isNotBlank)).joinToString("  ·  "),
            originalTitle = state.originalTitle,
            rating = state.presentation.rating?.let(::posterRating),
            duration = state.presentation.durationMs?.let(Tools::millisToString),
            fileSize = state.fileSize.takeIf { it > 0 }?.let { Formatter.formatShortFileSize(this, it) },
            specs = mediaDetailSpecs(state.tracks, video?.width ?: 0, video?.height ?: 0, subtitleLabel),
            synopsis = state.presentation.synopsis,
            backdrop = state.cover ?: state.poster,
            source = state.source,
            resumeMs = media?.displayTime?.takeIf { media.resumeProgress != null },
            favorite = state.favorite,
        )

        fun play(fromStart: Boolean = false) {
            if (media == null) MediaUtils.playTracks(this, item, 0)
            else {
                if (fromStart) media.addFlags(MediaWrapper.MEDIA_FROM_START)
                MediaUtils.openMedia(this, media)
            }
        }
        val download: (() -> Unit)? = video?.let { { MediaUtils.getSubs(this, it) } }
        fun showInfo(origin: View, tracks: Boolean) {
            // Indexed videos use the same saved track IDs that the video player reads on startup.
            val trackMedia = video?.takeIf { tracks && playing == null && it.id > 0 }
            lifecycleScope.launch {
                val preferences = if (trackMedia == null) emptyMap() else withContext(Dispatchers.IO) {
                    detailTrackPreferences.mapValues { (_, key) -> trackMedia.getMetaString(key).orEmpty() }
                }
                if (isFinishing || isDestroyed) return@launch
                showMediaTrackPanel(
                    this@MediaInfoActivity, origin, content, state.tracks, state.loadingTracks, tracks, playing,
                    listOfNotNull(state.albumCount?.let { "${getString(R.string.albums)}  $it" },
                        state.trackCount?.let { "${getString(R.string.tracks)}  $it" }),
                    download, if (video != null && playing == null) ({ play() }) else null,
                    preferences = preferences,
                    saveTrack = trackMedia?.let {
                        { type, id, saved ->
                            val key = detailTrackPreferences.getValue(type)
                            lifecycleScope.launch {
                                trackWrites.withLock {
                                    if (withContext(Dispatchers.IO) { it.setStringMeta(key, id.toString()) }) saved()
                                }
                            }
                        }
                    },
                )
            }
        }
        fun showOptions(origin: View, target: MediaLibraryItem = item): Boolean {
            val targetEntry = if (target === item) entry else MediaListEntry.VIDEO
            val flags = shell.getFlags(this, targetEntry, target, CtxMenuContext()).orEmpty()
            val actions = buildList {
                addAll(flags.filter { it.id in detailActions })
                if (target === item) {
                    if (none { it.id == ContextOption.CTX_ADD_TO_PLAYLIST }) add(
                        Simple(ContextOption.CTX_ADD_TO_PLAYLIST, getString(R.string.add_to_playlist), R.drawable.ic_addtoplaylist),
                    )
                    if (none { it.id == ContextOption.CTX_INFORMATION }) add(
                        Simple(ContextOption.CTX_INFORMATION, getString(R.string.info), R.drawable.ic_information),
                    )
                }
            }
            if (actions.isEmpty()) return false
            ItemOptions.show(this, origin, target.title.orEmpty(), actions, {
                origin.requestCinemaNativeFocus() || page.focusPlay()
            }, media = target) { action ->
                val targetMedia = target as? MediaWrapper
                fun playTarget(fromStart: Boolean = false) {
                    if (target === item) play(fromStart)
                    else if (targetMedia != null) {
                        if (fromStart) targetMedia.addFlags(MediaWrapper.MEDIA_FROM_START)
                        MediaUtils.openMedia(this, targetMedia)
                    }
                }
                when (action.id) {
                    ContextOption.CTX_PLAY -> playTarget()
                    ContextOption.CTX_PLAY_FROM_START -> playTarget(true)
                    ContextOption.CTX_INFORMATION -> if (target === item) showInfo(origin, false) else start(this, target.id, target.itemType)
                    ContextOption.CTX_DOWNLOAD_SUBTITLES -> targetMedia?.let { MediaUtils.getSubs(this, it) }
                    ContextOption.CTX_MARK_AS_PLAYED, ContextOption.CTX_MARK_AS_UNPLAYED -> lifecycleScope.launch(Dispatchers.IO) {
                        targetMedia?.setPlayCount(if (action.id == ContextOption.CTX_MARK_AS_PLAYED) 1L else 0L)
                    }
                    ContextOption.CTX_FAV_ADD, ContextOption.CTX_FAV_REMOVE -> {
                        if (target === item) model.toggleFavorite()
                        else runCommonCinemaAction(this, shell, targetEntry, target, action)
                    }
                    else -> runCommonCinemaAction(this, shell, targetEntry, target, action)
                }
            }
            return true
        }
        page.render(
            content,
            chapters = playing?.getChapters(-1).orEmpty().mapIndexed { index, chapter ->
                CinemaShelfCard("chapter:$index", chapter.name?.takeIf(String::isNotBlank)
                    ?: getString(R.string.tv_detail_chapter_number, index + 1), 154f, R.drawable.ic_video,
                    timestamp = audioTime(chapter.timeOffset), image = state.cover)
            },
            related = related.map { (key, media) -> media.catalogCard(this, true, key).copy(width = 168f) },
            onPlay = { play() },
            onStart = if (media != null) ({ play(true) }) else null,
            onTracks = media?.let { { origin -> showInfo(origin, true) } },
            onMore = { if (!showOptions(it)) showInfo(it, false) },
            onFavorite = model::toggleFavorite,
            onTile = { key ->
                val sibling = related[key]
                if (sibling != null) start(this, sibling.id, sibling.itemType)
                else if (playing?.currentMediaWrapper?.uri == media?.uri && playing != null) {
                    key.substringAfter("chapter:").toIntOrNull()?.let { playing.chapterIdx = it }
                }
            },
            onRelatedOptions = { key, origin -> related[key]?.let { showOptions(origin, it) } == true },
            loadArtwork = { card ->
                related[card.key]?.let { model.loadArtwork(it, 480, allowFallback = false) }
                    ?.let { MediaArtwork(it, ArtworkPalette.fallback) }
            },
        )
    }

    private suspend fun showShowcase(id: String) {
        val language = ConfigurationCompat.getLocales(resources.configuration)[0]?.language.orEmpty()
        val catalog = TvShowcaseCatalogProvider.create?.invoke(language)
        val detail = catalog?.detail(id)
        if (catalog == null || detail == null) {
            page.status(loading = false)
            return
        }
        val movie = detail.movie
        val content = MediaDetailContent(
            movie.title, year = movie.year, section = detail.genre, originalTitle = movie.originalTitle,
            duration = movie.durationMs?.let(Tools::millisToString), fileSize = detail.size,
            specs = MediaDetailSpecs(detail.specifications.split('·').drop(2).map(::normalizeCodecLabel), null, null),
            synopsis = movie.synopsis, source = detail.location,
            backdrop = catalog.artwork(movie.art, hero = true)?.bitmap, resumeMs = movie.resumeMs, favorite = false,
        )
        var favorite = false
        page.render(
            content,
            chapters = detail.chapters.mapIndexed { index, chapter ->
                CinemaShelfCard("chapter:$index", chapter.title, 154f, R.drawable.ic_video,
                    image = catalog.artwork(chapter.art)?.bitmap, timestamp = audioTime(chapter.timeMs))
            },
            related = detail.related.map { it.shelfCard(catalog, 168f) },
            onPlay = { lifecycleScope.launch { catalog.playDemoOrShowSelection(this@MediaInfoActivity, movie.title) } },
            onStart = { lifecycleScope.launch { catalog.playDemoOrShowSelection(this@MediaInfoActivity, movie.title, true) } },
            onTracks = { origin -> showMediaTrackPanel(this, origin, content, emptyList(), tracksOnly = true) },
            onMore = { origin -> showMediaTrackPanel(this, origin, content, emptyList()) },
            onFavorite = { favorite = !favorite; page.setFavorite(favorite) },
            onTile = { key ->
                if (key.startsWith("chapter:")) key.substringAfter(':').toIntOrNull()?.let { index ->
                    detail.chapters.getOrNull(index)?.let { catalog.showSelection(this, it.title) }
                } else startShowcase(this, key)
            },
        )
    }

    companion object {
        const val EXTRA_ITEM_ID = "item_id"
        const val EXTRA_ITEM_TYPE = "item_type"
        private const val EXTRA_DIRECT_MEDIA = "media_info_direct_item"
        private const val EXTRA_SHOWCASE_ID = "showcase_item_id"
        private val detailTrackPreferences = mapOf(
            IMedia.Track.Type.Audio to MediaWrapper.META_AUDIOTRACK,
            IMedia.Track.Type.Text to MediaWrapper.META_SUBTITLE_TRACK,
        )
        private val detailActions = setOf(
            ContextOption.CTX_PLAY, ContextOption.CTX_PLAY_FROM_START, ContextOption.CTX_PLAY_AS_AUDIO,
            ContextOption.CTX_PLAY_SHUFFLE, ContextOption.CTX_PLAY_NEXT, ContextOption.CTX_APPEND,
            ContextOption.CTX_ADD_TO_PLAYLIST, ContextOption.CTX_INFORMATION, ContextOption.CTX_DOWNLOAD_SUBTITLES,
            ContextOption.CTX_FAV_ADD, ContextOption.CTX_FAV_REMOVE, ContextOption.CTX_MARK_AS_PLAYED,
            ContextOption.CTX_MARK_AS_UNPLAYED, ContextOption.CTX_GO_TO_FOLDER, ContextOption.CTX_GO_TO_ARTIST,
            ContextOption.CTX_GO_TO_ALBUM, ContextOption.CTX_GO_TO_ALBUM_ARTIST, ContextOption.CTX_RENAME, ContextOption.CTX_DELETE,
            ContextOption.CTX_MATCH_POSTER, ContextOption.CTX_REFRESH_METADATA,
        )

        fun start(context: Context, itemId: Long, itemType: Int) {
            context.startActivity(Intent(context, MediaInfoActivity::class.java)
                .putExtra(EXTRA_ITEM_ID, itemId)
                .putExtra(EXTRA_ITEM_TYPE, itemType))
        }

        internal fun start(context: Context, media: MediaWrapper) {
            context.startActivity(Intent(context, MediaInfoActivity::class.java)
                .putExtra(EXTRA_ITEM_ID, media.id)
                .putExtra(EXTRA_ITEM_TYPE, media.itemType)
                .putExtra(EXTRA_DIRECT_MEDIA, media))
        }

        internal fun startShowcase(context: Context, itemId: String) {
            context.startActivity(Intent(context, MediaInfoActivity::class.java)
                .putExtra(EXTRA_SHOWCASE_ID, itemId))
        }
    }
}
