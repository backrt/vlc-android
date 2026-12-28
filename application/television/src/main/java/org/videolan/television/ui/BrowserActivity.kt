/*
 * ************************************************************************
 *  BrowserActivity.kt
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

import org.videolan.television.ui.nativeview.installCinemaAmbient
import android.app.Dialog as OptionsDialog
import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.activity.OnBackPressedCallback
import androidx.activity.viewModels
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.videolan.libvlc.Dialog
import org.videolan.medialibrary.interfaces.Medialibrary
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.resources.util.parcelable
import org.videolan.television.ui.nativeview.BrowserPaneView
import org.videolan.television.ui.nativeview.DisplaySettings
import org.videolan.television.ui.nativeview.ItemOptions
import org.videolan.television.ui.nativeview.browserUri
import org.videolan.television.ui.nativeview.canOpenBrowserFile
import org.videolan.television.ui.nativeview.isBrowserFolder
import org.videolan.television.ui.nativeview.isBrowserPlayable
import org.videolan.television.ui.nativeview.openCinemaDetails
import org.videolan.television.util.EXTRA_ITEM
import org.videolan.television.viewmodel.CtxMenuContext
import org.videolan.television.viewmodel.FileBrowserViewModel
import org.videolan.television.viewmodel.MainActivityViewModel
import org.videolan.tools.BROWSER_SHOW_HIDDEN_FILES
import org.videolan.tools.BROWSER_SHOW_ONLY_MULTIMEDIA
import org.videolan.tools.Settings
import org.videolan.tools.putSingle
import org.videolan.vlc.R
import org.videolan.vlc.gui.dialogs.CONFIRM_DELETE_DIALOG_RESULT_BAN_FOLDER
import org.videolan.vlc.gui.dialogs.ConfirmDeleteDialog
import org.videolan.vlc.gui.dialogs.SavePlaylistDialog
import org.videolan.vlc.gui.helpers.DefaultPlaybackAction
import org.videolan.vlc.gui.helpers.DefaultPlaybackActionMediaType
import org.videolan.vlc.gui.helpers.MedialibraryUtils
import org.videolan.vlc.gui.helpers.UiTools
import org.videolan.vlc.gui.helpers.UiTools.addToPlaylist
import org.videolan.vlc.gui.helpers.UiTools.addToPlaylistAsync
import org.videolan.vlc.gui.helpers.hf.StoragePermissionsDelegate.Companion.askStoragePermission
import org.videolan.vlc.gui.view.EmptyLoadingState
import org.videolan.vlc.media.MediaUtils
import org.videolan.vlc.media.PlaylistManager
import org.videolan.vlc.repository.BrowserFavRepository
import org.videolan.vlc.util.ContextOption
import org.videolan.vlc.util.ContextOption.*
import org.videolan.vlc.util.MediaListEntry
import org.videolan.vlc.util.Permissions
import org.videolan.vlc.viewmodels.DisplaySettingsEventManager
import org.videolan.vlc.viewmodels.browser.BrowserModel
import org.videolan.vlc.viewmodels.browser.TYPE_FILE

@AndroidEntryPoint
class BrowserActivity : DefaultTvActivity() {
    private val viewModel: FileBrowserViewModel by viewModels()
    private val mainModel: MainActivityViewModel by viewModels()
    private val favorites by lazy { BrowserFavRepository.getInstance(this) }
    private val settings by lazy { Settings.getInstance(this) }
    private var model: BrowserModel? = null
    private lateinit var pane: BrowserPaneView
    private var favoriteJob: Job? = null
    private var favorite = false
    private var dialog: OptionsDialog? = null
    private var savedFocus: Pair<String, String>? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val storage = intent?.parcelable<MediaLibraryItem>(EXTRA_ITEM)
        if (storage?.isBrowserFolder() != true) {
            finish()
            return
        }
        if (viewModel.currentPathEntry.value == null) viewModel.setCurrentPathEntry(storage)
        val savedPath = savedInstanceState?.getString(SavedPath)
        val savedKey = savedInstanceState?.getString(SavedKey)
        if (savedPath != null && savedKey != null) savedFocus = savedPath to savedKey
        pane = BrowserPaneView(this, lifecycleScope).apply {
            onBack = ::goBack
            onBreadcrumb = { if (it < 0) finish() else viewModel.backToBreadcrumb(it) }
            onPlayAll = { playAll() }
            onSettings = ::openSettings
            onFavorite = ::toggleFavorite
            onAudioPlayer = { startActivity(Intent(this@BrowserActivity, AudioPlayerActivity::class.java)) }
            onRefresh = { model?.refresh() }
            onRequestPermission = { askStoragePermission(false, Runnable { model?.refresh() }) }
            onOpen = ::openItem
            onOptions = ::showOptions
        }
        setContentView(pane)
        installCinemaAmbient(followMedia = true)
        PlaylistManager.showAudioPlayer.observe(this) { pane.showAudioPlayer(it) }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = goBack()
        })
        lifecycleScope.launch { viewModel.currentPathEntry.filterNotNull().collect(::openFolder) }
        lifecycleScope.launch {
            mainModel.invalidateMediaListEntry.collect { entry ->
                if (entry == MediaListEntry.BROWSER && model != null) {
                    model?.refresh()
                    mainModel.invalidationDone()
                }
            }
        }
        lifecycleScope.launch {
            mainModel.snackBarFlow.collect { snackbar ->
                snackbar?.let {
                    UiTools.snacker(this@BrowserActivity, it.message)
                    mainModel.showSnackbar(null)
                }
            }
        }
    }

    private fun openFolder(folder: MediaLibraryItem) {
        val path = folder.browserUri()?.toString() ?: return
        dialog?.dismiss()
        model?.let {
            it.dataset.removeObservers(this)
            it.loading.removeObservers(this)
            it.provider.descriptionUpdate.removeObservers(this)
        }
        val current = ViewModelProvider(
            this, BrowserModel.Factory(this, path, TYPE_FILE, showDummyCategory = false),
        )[path, BrowserModel::class.java]
        model = current
        val focusKey = savedFocus?.takeIf { it.first == path }?.second ?: viewModel.focusToRestore.value
        savedFocus = null
        pane.openFolder(viewModel.breadcrumbTrail(), focusKey)
        pane.previewFolder = current.provider::folderPreview
        pane.loadMetadata = { current.getMediaWithMeta(this, it) }
        fun render() {
            val items = current.dataset.getList()
            val state = when {
                items.isNotEmpty() -> EmptyLoadingState.NONE
                current.loading.value == true -> EmptyLoadingState.LOADING
                path.startsWith("file:") && !Permissions.canReadStorage(this) -> EmptyLoadingState.MISSING_PERMISSION
                else -> EmptyLoadingState.EMPTY
            }
            pane.render(items, state)
        }
        current.dataset.observe(this) { render() }
        current.loading.observe(this) { render() }
        val descriptions = linkedSetOf<Int>()
        current.provider.descriptionUpdate.observe(this) { (position) ->
            val schedule = descriptions.isEmpty()
            descriptions.add(position)
            if (schedule) pane.postOnAnimation {
                if (model === current) pane.updateDescriptions(descriptions.mapNotNull { index ->
                    if (index in 0 until current.dataset.size) current.dataset.get(index) else null
                })
                descriptions.clear()
            }
        }
        favoriteJob?.cancel()
        favorite = false
        pane.showFavorite(canFavorite(folder), false)
        favoriteJob = lifecycleScope.launch {
            val media = folder as? MediaWrapper ?: return@launch
            if (canFavorite(media)) {
                favorite = favorites.browserFavExists(media.uri)
                pane.showFavorite(true, favorite)
            }
        }
    }

    private fun canFavorite(item: MediaLibraryItem?): Boolean =
        (item as? MediaWrapper)?.uri?.scheme?.let { it != "content" && it != "otg" } == true

    private fun toggleFavorite() {
        val folder = (viewModel.currentPathEntry.value as? MediaWrapper)?.takeIf(::canFavorite) ?: return
        if (favoriteJob?.isActive == true) return
        favoriteJob = lifecycleScope.launch {
            if (favorite) favorites.deleteBrowserFav(folder.uri)
            else favorites.addLocalFavItem(folder.uri, folder.title, folder.artworkURL)
            favorite = favorites.browserFavExists(folder.uri)
            pane.showFavorite(true, favorite)
        }
    }

    private fun openSettings(origin: View, sortOnly: Boolean) {
        val current = model ?: return
        val entry = MediaListEntry.BROWSER
        val toggles = if (sortOnly) emptyList() else listOf(
            DisplaySettings.Toggle(R.string.browser_show_all_title, settings.getBoolean(BROWSER_SHOW_ONLY_MULTIMEDIA, false)) {
                settings.putSingle(BROWSER_SHOW_ONLY_MULTIMEDIA, it)
                lifecycleScope.launch { DisplaySettingsEventManager.onOnlyMultimediaChanged(entry, it) }
            },
            DisplaySettings.Toggle(R.string.tv_show_hidden_files, settings.getBoolean(BROWSER_SHOW_HIDDEN_FILES, !Settings.tvUI)) {
                settings.putSingle(BROWSER_SHOW_HIDDEN_FILES, it)
                lifecycleScope.launch { DisplaySettingsEventManager.onShowHiddenFilesChanged(entry, it) }
            },
        )
        val playback = DefaultPlaybackActionMediaType.FILE
        val actions = DefaultPlaybackAction.entries
        val choices = if (sortOnly) emptyList() else listOf(
            DisplaySettings.Choice(R.string.default_playback_action, actions.map { it.title },
                playback.getCurrentPlaybackAction(settings).ordinal) { index ->
                playback.saveCurrentPlaybackAction(settings, actions[index])
            },
        )
        dialog = DisplaySettings.show(
            this, origin, listOf(Medialibrary.SORT_ALPHA, Medialibrary.SORT_FILENAME),
            current.provider.sort, current.provider.desc, toggles,
            title = if (sortOnly) R.string.sortby else R.string.display_settings,
            choices = choices,
        ) { sort, descending ->
            lifecycleScope.launch { DisplaySettingsEventManager.onSortChanged(entry, sort, descending) }
        }
    }

    private fun openItem(item: MediaLibraryItem, key: String) {
        if (item.isBrowserFolder()) {
            viewModel.setCurrentPathEntry(item, key)
            return
        }
        val media = item as? MediaWrapper ?: return
        if (!media.type.canOpenBrowserFile()) {
            showOptions(item, key)
            return
        }
        when (DefaultPlaybackActionMediaType.FILE.getCurrentPlaybackAction(settings)) {
            DefaultPlaybackAction.PLAY -> TvUtil.openMedia(this, media)
            DefaultPlaybackAction.PLAY_ALL -> if (media.type.isBrowserPlayable()) playAll(media) else TvUtil.openMedia(this, media)
            DefaultPlaybackAction.ADD_TO_QUEUE -> MediaUtils.appendMedia(this, media.tracks, ::showMessage)
            DefaultPlaybackAction.INSERT_NEXT -> MediaUtils.insertNext(this, media.tracks, ::showMessage)
        }
    }

    private fun playAll(from: MediaWrapper? = null, shuffle: Boolean = false) {
        val current = model ?: return
        val snapshot = current.dataset.getList()
        lifecycleScope.launch {
            val media = withContext(Dispatchers.IO) {
                snapshot.filterIsInstance<MediaWrapper>().filter { it.type.isBrowserPlayable() }.map {
                    current.getMediaWithMeta(this@BrowserActivity, it)
                }
            }
            if (media.isNotEmpty()) {
                val start = media.indexOfFirst { it.uri == from?.uri }.coerceAtLeast(0)
                MediaUtils.openList(this@BrowserActivity, media, start, shuffle = shuffle)
            }
        }
    }

    private fun showOptions(item: MediaLibraryItem, key: String): Boolean {
        val current = model ?: return false
        val options = mainModel.getFlags(this, MediaListEntry.BROWSER, item, CtxMenuContext(browserProvider = current.provider))
            ?: return false
        dialog = ItemOptions.show(this, currentFocus, item.title.orEmpty(), options, { pane.restoreRow(key) }, media = item) {
            handleOption(item, it.id, current)
        }
        return true
    }

    private fun handleOption(item: MediaLibraryItem, option: ContextOption, current: BrowserModel) {
        val media = item as? MediaWrapper ?: return
        when (option) {
            CTX_PLAY -> if (media.isBrowserFolder()) {
                lifecycleScope.launch {
                    val tracks = withContext(Dispatchers.IO) { current.provider.browseUrl(media.location) }
                    val children = tracks.filterIsInstance<MediaWrapper>().filter { it.type.isBrowserPlayable() }
                    if (children.isNotEmpty()) MediaUtils.openList(this@BrowserActivity, children, 0)
                }
            } else MediaUtils.openMedia(this, media)
            CTX_PLAY_FROM_START -> {
                media.addFlags(MediaWrapper.MEDIA_FROM_START)
                MediaUtils.openMedia(this, media)
            }
            CTX_PLAY_ALL -> playAll(media, PlaylistManager.shuffling.value)
            CTX_PLAY_SHUFFLE -> TvUtil.playShuffled(this, item)
            CTX_PLAY_AS_AUDIO -> {
                media.addFlags(MediaWrapper.MEDIA_FORCE_AUDIO)
                MediaUtils.openMedia(this, media)
            }
            CTX_APPEND -> MediaUtils.appendMedia(this, media.tracks, ::showMessage)
            CTX_PLAY_NEXT -> MediaUtils.insertNext(this, media.tracks, ::showMessage)
            CTX_ADD_TO_PLAYLIST -> addToPlaylist(media.tracks, SavePlaylistDialog.KEY_NEW_TRACKS)
            CTX_ADD_FOLDER_PLAYLIST, CTX_ADD_FOLDER_AND_SUB_PLAYLIST ->
                addToPlaylistAsync(media.uri.toString(), option == CTX_ADD_FOLDER_AND_SUB_PLAYLIST, media.title)
            CTX_ADD_SCANNED -> MedialibraryUtils.addDir(media.uri.toString(), applicationContext)
            CTX_DOWNLOAD_SUBTITLES -> MediaUtils.getSubs(this, media)
            CTX_INFORMATION -> openCinemaDetails(this, media, released = true)
            CTX_DELETE -> ConfirmDeleteDialog.newInstance(arrayListOf(item), resultType = CONFIRM_DELETE_DIALOG_RESULT_BROWSER)
                .show(supportFragmentManager, ConfirmDeleteDialog::class.simpleName)
            CTX_BAN_FOLDER -> ConfirmDeleteDialog.newInstance(
                medias = arrayListOf(item),
                title = getString(R.string.group_ban_folder),
                description = getString(R.string.ban_folder_explanation, getString(R.string.medialibrary_directories)),
                buttonText = getString(R.string.ban_folder),
                resultType = CONFIRM_DELETE_DIALOG_RESULT_BAN_FOLDER,
            ).show(supportFragmentManager, ConfirmDeleteDialog::class.simpleName)
            CTX_FAV_ADD, CTX_FAV_REMOVE -> lifecycleScope.launch(Dispatchers.IO) {
                media.isFavorite = option == CTX_FAV_ADD
                current.refresh()
            }
            CTX_MARK_AS_PLAYED, CTX_MARK_AS_UNPLAYED -> lifecycleScope.launch(Dispatchers.IO) {
                val count = if (option == CTX_MARK_AS_PLAYED) media.seen + 1L else 0L
                media.playCount = count
                media.seen = count
                current.refresh()
            }
            else -> Unit
        }
    }

    private fun showMessage(message: String) = UiTools.snacker(this, message)

    override fun dialogCanceled(dialog: Dialog?) {
        super.dialogCanceled(dialog)
        if (dialog is Dialog.LoginDialog || dialog is Dialog.ErrorMessage) goBack()
    }

    private fun goBack() {
        if (!viewModel.popBackStack()) finish()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(SavedPath, model?.url)
        if (::pane.isInitialized) outState.putString(SavedKey, pane.focusedItemKey())
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        dialog?.dismiss()
        super.onDestroy()
    }

    private companion object {
        const val SavedPath = "browser_path"
        const val SavedKey = "browser_focus_key"
    }
}
