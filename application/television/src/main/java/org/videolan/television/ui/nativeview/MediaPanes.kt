package org.videolan.television.ui.nativeview

import androidx.lifecycle.ViewModelProvider
import kotlinx.coroutines.flow.StateFlow
import org.videolan.television.showcase.TvShowcaseCatalog
import org.videolan.medialibrary.interfaces.media.Folder
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.medialibrary.interfaces.media.Playlist
import org.videolan.medialibrary.interfaces.media.VideoGroup
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.resources.PLAYLIST_TYPE_AUDIO
import org.videolan.resources.PLAYLIST_TYPE_VIDEO
import org.videolan.television.R
import org.videolan.television.ui.MainActivity
import org.videolan.television.ui.TvUtil
import org.videolan.television.ui.AudioDestination
import org.videolan.television.ui.VideoDestination
import org.videolan.television.ui.openVideoGroupFolder
import org.videolan.television.util.KEY_AUDIO_TAB
import org.videolan.television.util.KEY_VIDEO_TAB
import org.videolan.television.viewmodel.MainActivityViewModel
import org.videolan.television.viewmodel.SnackbarContent
import org.videolan.tools.KEY_CASTING_AUDIO_ONLY
import org.videolan.tools.Settings
import org.videolan.tools.putSingle
import org.videolan.vlc.PlaybackService
import org.videolan.vlc.gui.helpers.DefaultPlaybackAction
import org.videolan.vlc.gui.tv.infuse.styleInfuseControl
import org.videolan.vlc.gui.helpers.DefaultPlaybackActionMediaType
import org.videolan.vlc.media.MediaUtils
import org.videolan.vlc.media.PlaylistManager
import org.videolan.vlc.util.ContextOption
import org.videolan.vlc.util.MediaListEntry
import org.videolan.vlc.viewmodels.mobile.AudioBrowserViewModel
import org.videolan.vlc.viewmodels.mobile.PlaylistsViewModel
import org.videolan.vlc.viewmodels.mobile.VideoGroupingType
import org.videolan.vlc.viewmodels.mobile.VideosViewModel

internal abstract class MediaFilterPane(
    private val activity: MainActivity,
    labels: List<CharSequence>,
    initial: Int,
    onUp: () -> Boolean,
) : FilterPaneView(activity, labels, initial, onUp, CinemaCatalogInsetDp, CinemaCatalogTopInsetDp, infuse = true) {
    protected val settings = Settings.getInstance(activity)

    protected fun addMediaTools(resumeType: Int?) {
        val options = activity.cinemaHeaderAction(activity.getString(R.string.display_settings), R.drawable.ic_display_settings) {}
        options.styleInfuseControl()
        options.setOnClickListener { catalog()?.showSettings(options) }
        addHeaderAction(options)
        val sort = activity.cinemaHeaderIconAction(R.drawable.ic_sort, R.string.sortby) {}
        sort.styleInfuseControl()
        sort.setOnClickListener { catalog()?.showSort(sort) }
        addHeaderAction(sort, activity.dp(CinemaTabHeaderStyle.ActionHeightDp))
        val more = activity.cinemaHeaderIconAction(R.drawable.ic_nav_more, R.string.more) {}
        more.styleInfuseControl()
        more.setOnClickListener {
            CinemaOptionsDialog.show(activity, activity.getString(R.string.more), more::requestCinemaNativeFocus) { dialog, column ->
                if (resumeType != null) column.addCinemaOption(activity.cinemaButton(activity.getString(R.string.tv_cinema_continue_playing)) {
                    dialog.dismiss()
                    MediaUtils.loadlastPlaylist(activity, resumeType)
                })
                column.addCinemaOption(activity.cinemaButton(activity.getString(R.string.scroll_to_top)) {
                    dialog.dismiss()
                    catalog()?.scrollToTop()
                })
                column.addCinemaOption(activity.cinemaButton(activity.getString(R.string.medialibrary_directories)) {
                    dialog.dismiss()
                    catalog()?.manageLibrary()
                })
                column.getChildAt(0)?.requestFocus()
            }
        }
        addHeaderAction(more, activity.dp(CinemaTabHeaderStyle.ActionHeightDp))
    }

    private fun catalog() = currentFilterPane() as? CatalogPaneView
}

internal class MoviesPaneView(
    private val activity: MainActivity,
    private val shellModel: MainActivityViewModel,
    private val showcase: StateFlow<TvShowcaseCatalog>,
    initial: VideoDestination,
    onUp: () -> Boolean,
    private val onBottom: () -> Boolean,
    private val onBrowse: () -> Unit,
) : MediaFilterPane(activity, VideoDestination.entries.map { activity.getString(it.titleRes) }, initial.ordinal, onUp) {
    private val videos by lazy { ViewModelProvider(activity, VideosViewModel.Factory)[VideosViewModel::class.java] }

    init {
        addMediaTools(PLAYLIST_TYPE_VIDEO)
        showInitialFilter()
    }

    override fun onFilterChanged(index: Int) = settings.putSingle(KEY_VIDEO_TAB, index)

    override fun createPage(index: Int): CinemaPane {
        if (index == VideoDestination.Playlists.ordinal) return createPlaylistsPane(
            activity, shellModel, Playlist.Type.Video, MediaListEntry.VIDEO_PLAYLISTS, ::focusEntry, onBottom, onBrowse,
        )
        return CatalogPaneView(
            activity, shellModel, videos.groupingType.catalogEntry(), videos.provider, true, ::focusEntry, onBottom, onBrowse,
            onOpen = ::openVideo,
            onAction = { item, position, option ->
                runVideoCinemaAction(activity, shellModel, videos, videos.groupingType.catalogEntry(), item, position, castAsAudio(), option)
            },
            videoModel = videos,
            showcase = showcase,
            demoList = { it.videos },
        )
    }

    private fun castAsAudio() =
        PlaybackService.renderer.value != null && settings.getBoolean(KEY_CASTING_AUDIO_ONLY, false)

    private fun openVideo(item: MediaLibraryItem, position: Int) {
        if (item is Folder || item is VideoGroup) {
            activity.openVideoGroupFolder(item)
            return
        }
        val media = item as? MediaWrapper ?: return
        val cast = castAsAudio()
        if (cast) {
            media.addFlags(MediaWrapper.MEDIA_FORCE_AUDIO)
            PlaylistManager.playingAsAudio = true
        }
        val notify: (String) -> Unit = { shellModel.showSnackbar(SnackbarContent(it)) }
        when (DefaultPlaybackActionMediaType.VIDEO.getCurrentPlaybackAction(settings)) {
            DefaultPlaybackAction.ADD_TO_QUEUE -> MediaUtils.appendMedia(activity, media, showSnackbar = notify)
            DefaultPlaybackAction.INSERT_NEXT -> MediaUtils.insertNext(activity, media, showSnackbar = notify)
            DefaultPlaybackAction.PLAY_ALL -> videos.playVideo(activity, media, position, forceAll = true, forceAudio = cast)
            else -> videos.playVideo(activity, media, position, forceAudio = cast)
        }
    }
}

internal class MusicPaneView(
    private val activity: MainActivity,
    private val shellModel: MainActivityViewModel,
    private val showcase: StateFlow<TvShowcaseCatalog>,
    initial: AudioDestination,
    onUp: () -> Boolean,
    private val onBottom: () -> Boolean,
    private val onBrowse: () -> Unit,
) : MediaFilterPane(activity, AudioDestination.entries.map { activity.getString(it.titleRes) }, initial.ordinal, onUp) {
    private val music by lazy { ViewModelProvider(activity, AudioBrowserViewModel.Factory)[AudioBrowserViewModel::class.java] }

    init {
        addMediaTools(PLAYLIST_TYPE_AUDIO)
        showInitialFilter()
    }

    override fun onFilterChanged(index: Int) {
        settings.putSingle(KEY_AUDIO_TAB, index)
        music.currentTab = index
    }

    override fun createPage(index: Int): CinemaPane {
        val type = AudioDestination.entries[index]
        val entry = when (type) {
            AudioDestination.Artists -> MediaListEntry.ARTISTS
            AudioDestination.Albums -> MediaListEntry.ALBUMS
            AudioDestination.Tracks -> MediaListEntry.TRACKS
            AudioDestination.Genres -> MediaListEntry.GENRES
            AudioDestination.Playlists -> return createPlaylistsPane(
                activity, shellModel, Playlist.Type.Audio, MediaListEntry.AUDIO_PLAYLISTS, ::focusEntry, onBottom, onBrowse,
            )
        }
        val provider = music.getProvider(entry)
        val notify: (String) -> Unit = { shellModel.showSnackbar(SnackbarContent(it)) }
        return CatalogPaneView(
            activity, shellModel, entry, provider, false, ::focusEntry, onBottom, onBrowse,
            onOpen = { item, position ->
                if (item !is MediaWrapper) TvUtil.openAudioCategory(activity, item)
                else when (DefaultPlaybackActionMediaType.TRACK.getCurrentPlaybackAction(settings)) {
                    DefaultPlaybackAction.ADD_TO_QUEUE -> MediaUtils.appendMedia(activity, item, showSnackbar = notify)
                    DefaultPlaybackAction.INSERT_NEXT -> MediaUtils.insertNext(activity, item, showSnackbar = notify)
                    DefaultPlaybackAction.PLAY_ALL -> playCinemaTracks(activity, provider, position)
                    else -> TvUtil.openMedia(activity, item)
                }
            },
            onAction = { item, position, option ->
                if (option.id == ContextOption.CTX_PLAY_ALL && item is MediaWrapper) playCinemaTracks(activity, provider, position)
                else runCommonCinemaAction(activity, shellModel, entry, item, option)
            },
            showcase = showcase,
            demoList = { catalog -> when (type) {
                AudioDestination.Artists -> catalog.artists
                AudioDestination.Albums -> catalog.music
                else -> emptyList()
            } },
        )
    }
}

internal fun createPlaylistsPane(
    activity: MainActivity,
    shellModel: MainActivityViewModel,
    type: Playlist.Type,
    entry: MediaListEntry,
    onUp: () -> Boolean,
    onBottom: () -> Boolean,
    onBrowse: () -> Unit,
): CatalogPaneView {
    val playlist = ViewModelProvider(activity, PlaylistsViewModel.Factory(activity, type))
        .get("PlaylistsViewModel_${entry.name}", PlaylistsViewModel::class.java)
    return CatalogPaneView(
        activity, shellModel, entry, playlist.provider, false, onUp, onBottom, onBrowse,
        onOpen = { item, _ -> TvUtil.openAudioCategory(activity, item) },
        onAction = { item, _, option -> runCommonCinemaAction(activity, shellModel, entry, item, option) },
    )
}

internal fun VideoGroupingType.catalogEntry() = when (this) {
    VideoGroupingType.NAME -> MediaListEntry.VIDEO_GROUPS
    VideoGroupingType.FOLDER -> MediaListEntry.VIDEO_FOLDER
    VideoGroupingType.NONE -> MediaListEntry.VIDEO
}
