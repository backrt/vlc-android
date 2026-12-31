package org.videolan.television.ui.nativeview

import org.videolan.vlc.gui.tv.infuse.InfuseTokens
import org.videolan.vlc.gui.tv.infuse.styleInfuseControl
import android.app.Dialog
import android.net.Uri
import android.support.v4.media.session.PlaybackStateCompat
import android.view.View
import android.widget.Toast
import androidx.core.os.ConfigurationCompat
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.resources.VLCOptions
import org.videolan.television.R
import org.videolan.television.metadata.AudioTrackDetails
import org.videolan.television.metadata.MediaArtwork
import org.videolan.television.metadata.inspectAudioTrack
import org.videolan.television.showcase.ShowcaseAudio
import org.videolan.television.showcase.TvShowcaseCatalog
import org.videolan.television.showcase.TvShowcaseCatalogProvider
import org.videolan.television.ui.AudioPlayerActivity
import org.videolan.television.ui.TvUtil
import org.videolan.television.ui.preferences.SettingItem
import org.videolan.television.ui.preferences.SettingsFactory
import org.videolan.television.ui.preferences.SettingsProvider
import org.videolan.television.ui.preferences.activateSetting
import org.videolan.television.ui.preferences.editSettingsItem
import org.videolan.television.util.showParent
import org.videolan.television.util.tvAudioTitle
import org.videolan.tools.KEY_AOUT
import org.videolan.tools.KEY_AUDIO_SHOW_CHAPTER_BUTTONS
import org.videolan.tools.KEY_BLURRED_COVER_BACKGROUND
import org.videolan.tools.Settings
import org.videolan.vlc.gui.dialogs.EqualizerFragmentDialog
import org.videolan.vlc.gui.dialogs.JumpToTimeDialog
import org.videolan.vlc.gui.dialogs.PlaybackSpeedDialog
import org.videolan.vlc.gui.dialogs.SavePlaylistDialog
import org.videolan.vlc.gui.dialogs.SelectChapterDialog
import org.videolan.vlc.gui.dialogs.SleepTimerDialog
import org.videolan.vlc.gui.helpers.AudioUtil
import org.videolan.vlc.gui.helpers.UiTools.addToPlaylist
import org.videolan.vlc.media.PlaylistManager
import org.videolan.vlc.viewmodels.BookmarkModel
import org.videolan.vlc.viewmodels.PlaylistModel

internal class AudioPlaybackUi(
    private val activity: AudioPlayerActivity,
    private val model: PlaylistModel,
    bookmarks: BookmarkModel,
    private val settingsProvider: () -> SettingsProvider,
    private val onFinalQueueRemoval: () -> Unit,
    private val onDemoFile: (Uri) -> Unit,
) {
    private val page = AudioPlayerPage(activity)
    val view = page.host
    private val settings = Settings.getInstance(activity)
    private val rowKeys = AudioQueueKeys()
    private var queue = emptyList<MediaWrapper>()
    private var keys = emptyList<AudioQueueKey>()
    private var edit: AudioQueueEdit? = null
    private var editTimeout: Job? = null
    private var editing = false
    private var options: Dialog? = null
    private var demoJob: Job? = null
    private var demoId: String? = null
    private var artworkJob: Job? = null
    private var artworkKey: String? = null
    private var formatJob: Job? = null
    private var formatKey: Pair<Uri, String?>? = null
    private var metadata = AudioTrackDetails()
    private var coverArtwork: android.graphics.Bitmap? = null
    private var bookmarkOrigin: View = page.bookmark
    private val bookmarkDrawer = TvAudioBookmarkDrawer(activity, page.host, page.content, bookmarks, model) {
        model.showBookmarks.value = false
    }

    init {
        model.dataset.observe(activity) { if (demoId == null) updateQueue(it.orEmpty()) }
        model.playerState.observe(activity) { if (demoId == null) refreshTrack() }
        model.progress.observe(activity) { if (demoId == null) page.showProgress(it?.time ?: 0L, it?.length ?: 0L) }
        PlaylistManager.currentPlayedMedia.observe(activity) { if (demoId == null) refreshTrack() }
        model.showBookmarks.observe(activity) { open ->
            if (demoId == null && open == true) bookmarkDrawer.show(bookmarkOrigin)
            else bookmarkDrawer.hide()
        }
        Settings.audioShowTrackNumbers.observe(activity) { if (demoId == null) renderQueue() }
        activity.lifecycleScope.launch {
            model.itemInvalidation.collect { if (demoId == null) renderQueue() }
        }
        activity.lifecycleScope.launch {
            Settings.audioControlsChanges.collect { updateLighting() }
        }
    }

    fun show(id: String?) {
        if (demoJob?.isActive == true && id == demoId) return
        demoJob?.cancel()
        demoId = id
        if (id == null) {
            bindPlayback()
            return
        }
        artworkJob?.cancel()
        formatJob?.cancel()
        artworkKey = null
        formatKey = null
        coverArtwork = null
        updateLighting()
        bookmarkDrawer.hide()
        page.showCover(null)
        page.showTrack(activity.getString(R.string.loading), "")
        page.showProgress(0, 0)
        page.showQueue(emptyList())
        page.queue.onClick = null
        page.queue.onOptions = null
        page.queue.onEnd = { false }
        page.onPlay = {}
        page.onNext = {}
        page.onPrevious = {}
        page.onRepeat = {}
        page.onShuffle = {}
        page.onSeek = {}
        page.onBookmark = {}
        page.onMore = {}
        page.onEqualizer = {}
        page.onSpeed = {}
        page.onSleep = {}
        demoJob = activity.lifecycleScope.launch {
            val language = ConfigurationCompat.getLocales(activity.resources.configuration)[0]?.language.orEmpty()
            val catalog = TvShowcaseCatalogProvider.create?.invoke(language)
            val demo = catalog?.audio(id)
            if (catalog == null || demo == null || demo.tracks.isEmpty()) {
                page.showTrack(activity.getString(R.string.unknown_error), "")
                return@launch
            }
            // The intent can switch to real playback synchronously from this callback.
            val uri = catalog.audioDemoUri(activity)
            if (uri != null) {
                onDemoFile(uri)
                return@launch
            }
            bindShowcase(catalog, demo)
        }
    }

    private fun bindPlayback() {
        page.onPlay = { model.togglePlayPause() }
        page.onNext = { model.next(); renderTransport() }
        page.onPrevious = { model.previous(); renderTransport() }
        page.onShuffle = { model.shuffle(); renderTransport() }
        page.onRepeat = { model.repeatType = nextAudioRepeat(model.repeatType); renderTransport() }
        page.onSeek = { model.setTime(it) }
        page.onSpeed = { showDialog("playback_speed", PlaybackSpeedDialog::newInstance) }
        page.onSleep = { showDialog("sleep", SleepTimerDialog::newInstance) }
        page.onEqualizer = activity::showEqualizer
        page.onBookmark = { openBookmarks(page.bookmark) }
        page.onMore = ::showOptions
        page.queue.onClick = { key -> if (!editing) indexOf(key)?.let(model::play) }
        page.queue.onOptions = ::showQueueOptions
        page.queue.onEnd = { page.selection.memory.key?.let(::showQueueOptions) == true }
        page.queue.onAction = { key, action ->
            when (action) {
                "up" -> editQueue(key, -1)
                "down" -> editQueue(key, 1)
                "remove" -> editQueue(key, null)
            }
        }
        page.queue.loadArtwork = { key -> indexOf(key)?.let { queue.getOrNull(it) }?.catalogArtwork(false) }
        updateQueue(model.dataset.value.orEmpty())
        refreshTrack()
        model.progress.value?.let { page.showProgress(it.time, it.length) }
        if (model.showBookmarks.value == true) bookmarkDrawer.show(bookmarkOrigin)
    }

    private fun refreshTrack() {
        val track = PlaylistManager.currentPlayedMedia.value ?: model.currentMediaWrapper
        val service = model.service
        val liveTitle = model.playerState.value?.title
        val title = tvAudioTitle(track?.uri?.encodedPath, service?.title, liveTitle, track?.title)
            .ifBlank { activity.getString(R.string.tv_audio_queue_empty) }
        val subtitle = listOfNotNull(model.artist, model.album).filter(String::isNotBlank).distinct().joinToString("  ·  ")
        val key = track?.uri?.let { it to service?.audioTrack }
        if (key != formatKey) {
            formatKey = key
            formatJob?.cancel()
            metadata = AudioTrackDetails()
            if (key != null) formatJob = activity.lifecycleScope.launch {
                metadata = inspectAudioTrack(activity, service, key.first, key.second)
                if (demoId == null && formatKey == key) refreshTrack()
            }
        }
        page.showTrack(title, subtitle, metadata.format)
        val path = service?.coverArt ?: track?.artworkURL
        if (path != artworkKey) {
            artworkKey = path
            artworkJob?.cancel()
            coverArtwork = null
            page.showCover(null)
            updateLighting()
            if (path != null) artworkJob = activity.lifecycleScope.launch {
                val bitmap = withContext(Dispatchers.IO) { AudioUtil.readCoverBitmap(Uri.decode(path), 560) }
                page.showCover(bitmap)
                coverArtwork = bitmap
                updateLighting()
            }
        }
        renderTransport()
        renderQueue()
    }

    private fun updateLighting() {
        page.content.cinemaAmbient()?.setFallback(coverArtwork?.takeIf {
            settings.getBoolean(KEY_BLURRED_COVER_BACKGROUND, true)
        })
    }

    private fun renderTransport() = page.showTransport(model.playing, model.shuffling, model.repeatType)

    private fun updateQueue(snapshot: List<MediaWrapper>) {
        queue = snapshot.toList()
        keys = rowKeys.update(queue.map { it.tag ?: it.uri.toString() }, edit)
        val applied = edit?.takeIf { it.isApplied(keys) }
        if (applied != null) {
            edit = null
            editTimeout?.cancel()
        }
        if (page.selection.memory.key == null) {
            val index = model.currentMediaPosition
            keys.getOrNull(index)?.let { page.selection.select(it.key, index) }
        }
        renderQueue()
        if (applied != null) {
            val target = applied.target(keys)
            val index = target?.let(::indexOf)
            if (index == null) page.focusQueueEntry()
            else {
                page.selection.select(target, index)
                page.enterQueue()
            }
        }
    }

    private fun indexOf(key: String) = keys.indexOfFirst { it.key == key }.takeIf { it >= 0 }

    private fun renderQueue() {
        val numberTracks = Settings.audioShowTrackNumbers.value == true
        val current = model.currentMediaPosition
        val invalidation = model.itemInvalidation.value
        val stopAfter = model.service?.playlistManager?.stopAfter
        page.showQueue(queue.mapIndexed { index, track ->
            val prefix = if (numberTracks && track.trackNumber > 0) "${track.trackNumber}. " else ""
            CinemaNativeRow(keys[index].key, prefix + tvAudioTitle(track.uri.encodedPath, track.title), track.artistName,
                value = track.length.takeIf { !editing && it > 0 }?.let(::audioTime),
                icon = R.drawable.ic_song_big, highlighted = index == current,
                artKey = "${track.artworkMrl}:${track.uri}:${invalidation?.version?.takeIf { index in invalidation.positions }}",
                badges = listOfNotNull(
                    R.drawable.ic_play_tv.takeIf { index == current },
                    R.drawable.ic_favorite.takeIf { track.isFavorite },
                    R.drawable.ic_stop_after_this.takeIf { index == stopAfter },
                ),
                actions = if (!editing) emptyList() else listOfNotNull(
                    rowAction("up", R.string.move_up, R.drawable.ic_playlist_moveup).takeIf { index > 0 },
                    rowAction("down", R.string.move_down, R.drawable.ic_playlist_movedown).takeIf { index < queue.lastIndex },
                    rowAction("remove", R.string.remove, R.drawable.ic_delete),
                ),
            )
        })
    }

    private fun rowAction(key: String, label: Int, icon: Int) = CinemaRowAction(key, activity.getString(label), icon)

    private fun editQueue(key: String, direction: Int?) {
        val index = indexOf(key) ?: return
        if (model.service == null || edit != null) return
        val destination = direction?.let { (index + it).takeIf(queue.indices::contains) ?: return }
        val change = AudioQueueEdit(key, index, destination)
        edit = change
        if (destination == null && queue.size == 1) {
            onFinalQueueRemoval()
            page.focusQueueEntry()
        }
        editTimeout = activity.lifecycleScope.launch {
            delay(1_000L)
            if (edit == change) edit = null
        }
        if (destination == null) model.remove(index) else model.move(index, destination)
    }

    private fun showQueueOptions(key: String): Boolean {
        val index = indexOf(key) ?: return false
        val track = queue[index]
        showMenu(tvAudioTitle(track.uri.encodedPath, track.title), { page.enterQueue() || page.focusQueueEntry() }) {
            if (!editing) {
                action(R.string.play, R.drawable.ic_play_tv) { indexOf(key)?.let(model::play) }
                if (track.hasCinemaDetails()) action(R.string.info, R.drawable.ic_information) {
                    openCinemaDetails(activity, track, true)
                }
                if (track.albumId > 0L) {
                    action(R.string.go_to_album, R.drawable.ic_album) {
                        activity.lifecycleScope.launch {
                            withContext(Dispatchers.IO) { track.album }?.let { TvUtil.openAudioCategory(activity, it) }
                        }
                    }
                    action(R.string.go_to_artist, R.drawable.ic_no_artist) {
                        activity.lifecycleScope.launch {
                            withContext(Dispatchers.IO) { track.album?.retrieveAlbumArtist() }?.let { TvUtil.openAudioCategory(activity, it) }
                        }
                    }
                }
                action(R.string.add_to_playlist, R.drawable.ic_addtoplaylist) {
                    activity.addToPlaylist(track.tracks, SavePlaylistDialog.KEY_NEW_TRACKS)
                }
                action(if (track.isFavorite) R.string.favorites_remove else R.string.favorites_add, R.drawable.ic_favorite) {
                    activity.lifecycleScope.launch {
                        withContext(Dispatchers.IO) { track.isFavorite = !track.isFavorite }
                        indexOf(key)?.let(model::invalidateItem)
                    }
                }
                action(R.string.stop_after_this, R.drawable.ic_stop_after_this) {
                    indexOf(key)?.let {
                        model.stopAfter(if (model.service?.playlistManager?.stopAfter == it) -1 else it)
                    }
                }
                action(R.string.browse_folder, R.drawable.ic_browse_parent) { activity.showParent(track) }
            }
            if (index > 0) action(R.string.move_up, R.drawable.ic_playlist_moveup) { editQueue(key, -1) }
            if (index < queue.lastIndex) action(R.string.move_down, R.drawable.ic_playlist_movedown) { editQueue(key, 1) }
            action(R.string.remove, R.drawable.ic_remove_from_playlist) { editQueue(key, null) }
        }
        return true
    }

    fun openBookmarks(origin: View = page.bookmark) {
        bookmarkOrigin = origin
        model.showBookmarks.value = true
    }

    fun back(): Boolean {
        if (bookmarkDrawer.hide()) {
            model.showBookmarks.value = false
            return true
        }
        return page.queue.hasFocus() && page.focusPlay()
    }

    fun showOptions() {
        if (demoId != null) return
        showMenu(activity.getString(R.string.advanced_options), page.more::requestCinemaNativeFocus) {
            action(R.string.edit_play_queue, R.drawable.ic_playlist_audio) {
                editing = !editing
                renderQueue()
                page.revealQueue()
            }
            action(R.string.sleep_title, R.drawable.ic_sleep, page.onSleep)
            action(R.string.playback_speed, R.drawable.ic_speed, page.onSpeed)
            action(R.string.jump_to_time, R.drawable.ic_jumpto) { showDialog("time", JumpToTimeDialog::newInstance) }
            action(R.string.equalizer, R.drawable.ic_equalizer, page.onEqualizer)
            action(R.string.bookmarks, R.drawable.ic_bookmark) { openBookmarks(page.more) }
            action(R.string.playlist_save, R.drawable.ic_addtoplaylist) {
                model.service?.media?.takeIf(List<MediaWrapper>::isNotEmpty)?.let { activity.addToPlaylist(it) }
            }
            action(R.string.tv_audio_lyrics, R.drawable.ic_information) { showLyrics(metadata.lyrics) }
            val service = model.service
            val chapters = service?.getChapters(-1).orEmpty()
            if (service != null && chapters.size > 1) {
                if (settings.getBoolean(KEY_AUDIO_SHOW_CHAPTER_BUTTONS, true)) {
                    action(R.string.previous_chapter, R.drawable.ic_previous_chapter) {
                        val index = service.chapterIdx
                        chapters.getOrNull(index)?.let {
                            service.chapterIdx = if (it.timeOffset + 5_000 > service.getTime()) (index - 1).coerceAtLeast(0) else index
                        }
                    }
                    action(R.string.next_chapter, R.drawable.ic_next_chapter) {
                        if (service.chapterIdx < chapters.lastIndex) service.chapterIdx++
                    }
                }
                action(R.string.go_to_chapter, R.drawable.ic_chapter) { showDialog("select_chapter", SelectChapterDialog::newInstance) }
            }
            if (service?.playlistManager?.player?.canDoPassthrough() == true && settings.getString(KEY_AOUT, "0") != "2") {
                lateinit var passthrough: CinemaToggleRow
                passthrough = CinemaToggleRow(activity, activity.getText(R.string.audio_digital_title)) {
                    val enabled = VLCOptions.isAudioDigitalOutputEnabled(settings)
                    val updated = service.setAudioDigitalOutputEnabled(!enabled)
                    if (updated) VLCOptions.setAudioDigitalOutputEnabled(settings, !enabled)
                    passthrough.bind(VLCOptions.isAudioDigitalOutputEnabled(settings))
                    Toast.makeText(activity, when {
                        !updated -> R.string.audio_digital_failed
                        enabled -> R.string.audio_digital_output_disabled
                        else -> R.string.audio_digital_output_enabled
                    }, Toast.LENGTH_SHORT).show()
                }
                passthrough.bind(VLCOptions.isAudioDigitalOutputEnabled(settings))
                column.addCinemaOption(passthrough)
            }
            action(R.string.controls_setting, R.drawable.ic_audio_controls, ::showSettings)
        }
    }

    private fun showLyrics(lyrics: List<String>) {
        showMenu(activity.getString(R.string.tv_audio_lyrics), page.more::requestCinemaNativeFocus) {
            (lyrics.ifEmpty { listOf(activity.getString(R.string.tv_audio_lyrics_unavailable)) }).forEach {
                column.addCinemaOption(activity.cinemaText(it).apply {
                    useCinemaFocus()
                    styleInfuseControl(normalColor = 0, cornerDp = 14f, scale = InfuseTokens.ROW_SCALE)
                    setPadding(context.dp(8), context.dp(6), context.dp(8), context.dp(6))
                })
            }
            action(R.string.close, 0) {}
        }
    }

    private fun showSettings() {
        val provider = settingsProvider()
        showMenu(activity.getString(R.string.controls_setting), page.more::requestCinemaNativeFocus) {
            val controls = mutableMapOf<SettingItem, View>()
            fun refreshControls() {
                controls.forEach { (item, row) ->
                    row.isEnabled = provider.isEnabled(item)
                    row.isFocusable = row.isEnabled
                    if (item is SettingItem.Toggle && row is CinemaToggleRow) row.bind(provider.getBooleanValue(item))
                }
            }
            SettingsFactory.createAudioControlsCategory(activity).items.forEach { item ->
                if (item is SettingItem.Header) {
                    column.addCinemaOption(activity.cinemaText(activity.getString(item.title), color = CinemaStyle.AccentLight))
                    return@forEach
                }
                if (item.dependencyKey == null && !provider.isEnabled(item)) return@forEach
                val onClick = {
                    provider.activateSetting(activity, item) {
                        dialog.dismiss()
                        activity.editSettingsItem(item, provider, ::showSettings)
                    }
                    refreshControls()
                }
                val row = if (item is SettingItem.Toggle)
                    CinemaToggleRow(activity, activity.getText(item.title), onClick = onClick)
                else activity.cinemaOption(activity.getText(item.title), click = onClick)
                controls[item] = row
                column.addCinemaOption(row)
            }
            refreshControls()
            action(R.string.close, 0) {}
        }
    }

    private fun showDialog(tag: String, create: () -> DialogFragment) {
        val manager = activity.supportFragmentManager
        if (!manager.isStateSaved && manager.findFragmentByTag(tag) == null) create().show(manager, tag)
    }

    private fun showMenu(title: CharSequence, restore: () -> Boolean, fill: AudioMenu.() -> Unit) {
        if (options?.isShowing == true || activity.isFinishing || activity.isDestroyed) return
        options = CinemaOptionsDialog.show(activity, title, restore) { dialog, column ->
            AudioMenu(activity, dialog, column).fill()
            (0 until column.childCount).map(column::getChildAt).firstOrNull(View::isFocusable)?.requestFocus()
        }
    }

    private suspend fun bindShowcase(catalog: TvShowcaseCatalog, demo: ShowcaseAudio) {
        val tracks = demo.tracks
        var index = demo.initialIndex.coerceIn(tracks.indices)
        var position = if (index == 0) 138_000L.coerceAtMost(tracks[index].lengthMs) else 0L
        var playing = true
        var shuffle = false
        var repeat = PlaybackStateCompat.REPEAT_MODE_NONE
        fun render() {
            val track = tracks[index]
            page.showTrack(track.title, "${track.artist}  ·  ${track.album}")
            coverArtwork = catalog.artwork(track.art, hero = true)?.bitmap
            page.showCover(coverArtwork)
            updateLighting()
            page.showTransport(playing, shuffle, repeat)
            page.showProgress(position, track.lengthMs)
            page.showQueue(tracks.mapIndexed { i, entry ->
                CinemaNativeRow(entry.id, entry.title, entry.artist, value = audioTime(entry.lengthMs),
                    icon = R.drawable.ic_song_big, highlighted = i == index, artKey = entry.art)
            })
        }
        fun select(target: Int) {
            index = target
            position = 0
            playing = true
            render()
        }
        fun advance(delta: Int, manual: Boolean) {
            when {
                !manual && repeat == PlaybackStateCompat.REPEAT_MODE_ONE -> position = 0
                shuffle && tracks.size > 1 -> select((tracks.indices - index).random())
                index + delta in tracks.indices -> select(index + delta)
                manual || repeat == PlaybackStateCompat.REPEAT_MODE_ALL -> select(if (delta > 0) 0 else tracks.lastIndex)
                else -> playing = false
            }
            page.showTransport(playing, shuffle, repeat)
        }
        page.onPlay = {
            if (!playing && position >= tracks[index].lengthMs) position = 0
            playing = !playing
            page.showTransport(playing, shuffle, repeat)
        }
        page.onNext = { advance(1, true) }
        page.onPrevious = { advance(-1, true) }
        page.onShuffle = { shuffle = !shuffle; page.showTransport(playing, shuffle, repeat) }
        page.onRepeat = { repeat = nextAudioRepeat(repeat); page.showTransport(playing, shuffle, repeat) }
        page.onSeek = { position = it }
        page.onMore = { showLyrics(tracks[index].lyrics) }
        page.onEqualizer = activity::showEqualizer
        page.queue.onClick = { key -> tracks.indexOfFirst { it.id == key }.takeIf { it >= 0 }?.let(::select) }
        page.queue.loadArtwork = { key ->
            tracks.firstOrNull { it.id == key }?.let { catalog.artwork(it.art) }
                ?.let { MediaArtwork(it.bitmap, it.lighting.accent) }
        }
        page.selection.select(tracks[index].id, index)
        render()
        activity.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                delay(1_000)
                if (playing) {
                    position = (position + 1_000).coerceAtMost(tracks[index].lengthMs)
                    if (position >= tracks[index].lengthMs) advance(1, false)
                    page.showProgress(position, tracks[index].lengthMs)
                }
            }
        }
    }

    private class AudioMenu(
        val activity: AudioPlayerActivity, val dialog: Dialog, val column: android.widget.LinearLayout,
    ) {
        fun action(label: Int, icon: Int, run: () -> Unit) {
            val row = activity.cinemaOption(activity.getString(label), icon) { dialog.dismiss(); run() }
            column.addCinemaOption(row)
        }
    }
}

internal fun nextAudioRepeat(value: Int): Int = when (value) {
    PlaybackStateCompat.REPEAT_MODE_NONE -> PlaybackStateCompat.REPEAT_MODE_ALL
    PlaybackStateCompat.REPEAT_MODE_ALL -> PlaybackStateCompat.REPEAT_MODE_ONE
    else -> PlaybackStateCompat.REPEAT_MODE_NONE
}
