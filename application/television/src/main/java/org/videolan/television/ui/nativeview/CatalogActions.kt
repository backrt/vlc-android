package org.videolan.television.ui.nativeview

import android.view.View
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.videolan.medialibrary.interfaces.media.Album
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.medialibrary.interfaces.media.VideoGroup
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.television.ui.MediaInfoActivity
import org.videolan.television.ui.TvUtil
import org.videolan.television.util.showParent
import org.videolan.television.viewmodel.CtxMenuContext
import org.videolan.television.viewmodel.MainActivityViewModel
import org.videolan.television.viewmodel.SnackbarContent
import org.videolan.vlc.R
import org.videolan.vlc.gui.dialogs.CONFIRM_DELETE_DIALOG_RESULT_BAN_FOLDER
import org.videolan.vlc.gui.dialogs.ConfirmDeleteDialog
import org.videolan.vlc.gui.dialogs.CtxMenuItem
import org.videolan.vlc.gui.dialogs.RenameDialog
import org.videolan.vlc.gui.dialogs.SavePlaylistDialog
import org.videolan.vlc.gui.helpers.UiTools.addToGroup
import org.videolan.vlc.gui.helpers.UiTools.addToPlaylist
import org.videolan.vlc.gui.helpers.UiTools.showPinIfNeeded
import org.videolan.vlc.media.MediaUtils
import org.videolan.vlc.providers.medialibrary.MedialibraryProvider
import org.videolan.vlc.util.ContextOption.*
import org.videolan.vlc.util.MediaListEntry
import org.videolan.vlc.util.share
import org.videolan.vlc.viewmodels.mobile.VideosViewModel

internal fun showCinemaItemOptions(
    activity: FragmentActivity,
    model: MainActivityViewModel,
    entry: MediaListEntry,
    item: MediaLibraryItem,
    position: Int,
    context: CtxMenuContext,
    origin: View?,
    onRestore: () -> Boolean,
    onAction: (CtxMenuItem) -> Unit,
): Boolean {
    val options = model.getFlags(activity, entry, item, context)?.takeIf { it.isNotEmpty() } ?: return false
    ItemOptions.show(activity, origin, item.title.orEmpty(), options, {
        onRestore() || origin?.takeIf { it.isShown }?.requestCinemaNativeFocus() == true
    }, media = item, onAction = onAction)
    return true
}

internal fun runCommonCinemaAction(
    activity: FragmentActivity,
    model: MainActivityViewModel,
    entry: MediaListEntry,
    item: MediaLibraryItem,
    option: CtxMenuItem,
) {
    val media = item as? MediaWrapper
    val notify: (String) -> Unit = { model.showSnackbar(SnackbarContent(it)) }
    when (option.id) {
        CTX_PLAY -> if (entry == MediaListEntry.BROWSER || entry == MediaListEntry.HISTORY) {
            media?.let { MediaUtils.openMedia(activity, it) }
        } else MediaUtils.playTracks(activity, item, 0)
        CTX_PLAY_SHUFFLE -> TvUtil.playShuffled(activity, item)
        CTX_PLAY_AS_AUDIO -> activity.lifecycleScope.launch {
            val tracks = withContext(Dispatchers.IO) {
                item.tracks.orEmpty().onEach { it.addFlags(MediaWrapper.MEDIA_FORCE_AUDIO) }.toList()
            }
            MediaUtils.openList(activity, tracks, 0)
        }
        CTX_APPEND, CTX_PLAY_NEXT, CTX_ADD_TO_PLAYLIST -> activity.lifecycleScope.launch {
            val tracks = withContext(Dispatchers.IO) { item.tracks }
            when (option.id) {
                CTX_APPEND -> MediaUtils.appendMedia(activity, tracks, notify)
                CTX_PLAY_NEXT -> MediaUtils.insertNext(activity, tracks, notify)
                else -> activity.addToPlaylist(tracks, SavePlaylistDialog.KEY_NEW_TRACKS)
            }
        }
        CTX_INFORMATION -> openCinemaDetails(activity, item, released = true)
        CTX_FAV_ADD, CTX_FAV_REMOVE -> activity.lifecycleScope.launch(Dispatchers.IO) { item.isFavorite = option.id == CTX_FAV_ADD }
        CTX_GO_TO_ALBUM, CTX_GO_TO_ARTIST, CTX_GO_TO_ALBUM_ARTIST -> activity.lifecycleScope.launch {
            val target = withContext(Dispatchers.IO) {
                when (option.id) {
                    CTX_GO_TO_ALBUM -> media?.album
                    else -> ((item as? Album) ?: media?.album)?.retrieveAlbumArtist()
                }
            }
            target?.let { TvUtil.openAudioCategory(activity, it) }
        }
        CTX_GO_TO_FOLDER -> media?.let { activity.showParent(it) }
        CTX_RENAME -> RenameDialog.newInstance(item).show(activity.supportFragmentManager, RenameDialog::class.simpleName)
        CTX_DELETE -> ConfirmDeleteDialog.newInstance(arrayListOf(item)).show(activity.supportFragmentManager, ConfirmDeleteDialog::class.simpleName)
        CTX_SHARE -> if (activity is androidx.appcompat.app.AppCompatActivity && media != null) {
            activity.lifecycleScope.launch { activity.share(media) }
        }
        else -> model.onCtxClick(entry, item, 0, option)
    }
}

internal fun runVideoCinemaAction(
    activity: FragmentActivity,
    model: MainActivityViewModel,
    videos: VideosViewModel,
    entry: MediaListEntry,
    item: MediaLibraryItem,
    position: Int,
    castAsAudio: Boolean,
    option: CtxMenuItem,
) {
    val media = item as? MediaWrapper
    when (option.id) {
        CTX_PLAY, CTX_PLAY_ALL, CTX_PLAY_FROM_START, CTX_PLAY_AS_AUDIO -> {
            if (media == null) videos.play(item)
            else videos.playVideo(
                activity, media, position, forceAll = option.id == CTX_PLAY_ALL,
                fromStart = option.id == CTX_PLAY_FROM_START, forceAudio = castAsAudio || option.id == CTX_PLAY_AS_AUDIO,
            )
        }
        CTX_APPEND -> videos.append(item)
        CTX_DOWNLOAD_SUBTITLES -> media?.let { MediaUtils.getSubs(activity, it) }
        CTX_ADD_TO_PLAYLIST -> if (media == null) videos.addItemToPlaylist(activity, item)
            else activity.addToPlaylist(arrayOf(media), SavePlaylistDialog.KEY_NEW_TRACKS)
        CTX_ADD_GROUP -> media?.let { activity.addToGroup(listOf(it), true) }
        CTX_REMOVE_GROUP -> media?.let(videos::removeFromGroup)
        CTX_GROUP_SIMILAR -> if (media != null) activity.lifecycleScope.launch {
            if (!activity.showPinIfNeeded()) videos.groupSimilar(media)
        }
        CTX_MARK_AS_PLAYED, CTX_MARK_ALL_AS_PLAYED -> activity.lifecycleScope.launch { videos.markAsPlayed(item) }
        CTX_MARK_AS_UNPLAYED, CTX_MARK_ALL_AS_UNPLAYED -> activity.lifecycleScope.launch { videos.markAsUnplayed(item) }
        CTX_UNGROUP -> (item as? VideoGroup)?.let(videos::ungroup)
        CTX_RENAME_GROUP -> RenameDialog.newInstance(item).show(activity.supportFragmentManager, RenameDialog::class.simpleName)
        CTX_BAN_FOLDER -> ConfirmDeleteDialog.newInstance(
            medias = arrayListOf(item),
            title = activity.getString(R.string.group_ban_folder),
            description = activity.getString(R.string.ban_folder_explanation, activity.getString(R.string.medialibrary_directories)),
            buttonText = activity.getString(R.string.ban_folder),
            resultType = CONFIRM_DELETE_DIALOG_RESULT_BAN_FOLDER,
        ).show(activity.supportFragmentManager, ConfirmDeleteDialog::class.simpleName)
        else -> runCommonCinemaAction(activity, model, entry, item, option)
    }
}

@Suppress("UNCHECKED_CAST")
internal fun playCinemaTracks(activity: FragmentActivity, provider: MedialibraryProvider<out MediaLibraryItem>, position: Int) {
    MediaUtils.playAll(activity, provider as MedialibraryProvider<MediaWrapper>, position, false)
}
