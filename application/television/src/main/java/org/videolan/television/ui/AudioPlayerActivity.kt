/*
 * ************************************************************************
 *  AudioPlayerActivity.kt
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

import org.videolan.vlc.BuildConfig
import org.videolan.television.showcase.TvShowcaseCatalogProvider
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.interfaces.IMedia
import org.videolan.medialibrary.MLServiceLocator
import org.videolan.medialibrary.interfaces.media.Bookmark
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.medialibrary.media.MediaLibraryItem
import org.videolan.resources.AndroidDevices
import org.videolan.resources.util.parcelable
import org.videolan.resources.util.parcelableList
import org.videolan.television.ui.compose.composable.screens.ShowcaseAudioPlayer
import org.videolan.television.ui.compose.composable.screens.TVAudioPlayer
import org.videolan.television.ui.compose.theme.VlcTVTheme
import org.videolan.television.viewmodel.MainActivityViewModel
import org.videolan.vlc.PlaybackService
import org.videolan.vlc.R
import org.videolan.vlc.gui.dialogs.CONFIRM_BOOKMARK_RENAME_DIALOG_RESULT
import org.videolan.vlc.gui.dialogs.EqualizerFragmentDialog
import org.videolan.vlc.gui.dialogs.RENAME_DIALOG_MEDIA
import org.videolan.vlc.gui.dialogs.RENAME_DIALOG_NEW_NAME
import org.videolan.vlc.gui.helpers.KeycodeListener
import org.videolan.vlc.gui.helpers.PlayerKeyListenerDelegate
import org.videolan.vlc.gui.helpers.PlayerOptionsDelegateCallback
import org.videolan.vlc.gui.helpers.UiTools
import org.videolan.vlc.gui.video.VideoPlayerActivity
import org.videolan.vlc.media.MediaUtils
import org.videolan.vlc.media.PlaylistManager
import org.videolan.vlc.media.PlaylistManager.Companion.hasMedia
import org.videolan.vlc.repository.EqualizerRepository
import org.videolan.vlc.viewmodels.BookmarkModel
import org.videolan.vlc.viewmodels.EqualizerViewModel
import org.videolan.vlc.viewmodels.EqualizerViewModelFactory
import org.videolan.vlc.viewmodels.PlaylistModel
import kotlin.math.absoluteValue

@AndroidEntryPoint
class AudioPlayerActivity : DefaultTvActivity(), KeycodeListener, PlaybackService.Callback, PlayerOptionsDelegateCallback {
    override val limitDpadRepeats = false

    private var lastMove = 0L
    private val model: PlaylistModel by viewModels()
    private val mainActivityViewModel: MainActivityViewModel by viewModels()
    private val equalizerViewModel: EqualizerViewModel by viewModels {
        EqualizerViewModelFactory(this, EqualizerRepository.getInstance(application))
    }
    private val bookmarkModel by lazy(LazyThreadSafetyMode.NONE) { BookmarkModel.get(this) }
    private val playerKeyListenerDelegate by lazy(LazyThreadSafetyMode.NONE) { PlayerKeyListenerDelegate(this) }
    private var playbackStarted = false
    private var service: PlaybackService? = null
    private var showcaseId by mutableStateOf<String?>(null)
    private var observesPlayback = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = false

        applyPlaybackIntent(intent, startRequestedMedia = savedInstanceState == null)
        setContent {
            VlcTVTheme(cinema = true) {
                val demo = showcaseId
                if (demo != null) {
                    ShowcaseAudioPlayer(demo, onBack = ::finish, onPlayFile = ::openDemoFile)
                } else TVAudioPlayer(
                    mainActivityViewModel, model, bookmarkModel, equalizerViewModel, onBack = ::finish,
                    onFinalQueueRemoval = { playbackStarted = false },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        applyPlaybackIntent(intent, startRequestedMedia = true)
    }

    private fun applyPlaybackIntent(intent: Intent, startRequestedMedia: Boolean) {
        setIntent(intent)
        val demo = if (BuildConfig.DEBUG && TvShowcaseCatalogProvider.create != null) {
            intent.getStringExtra(EXTRA_SHOWCASE_AUDIO)
        } else null
        if (demo != null || showcaseId != null) playbackStarted = false
        showcaseId = demo
        if (demo != null) return

        observePlayback()
        if (!startRequestedMedia) return
        val position = intent.getIntExtra(MEDIA_POSITION, 0)
        if (intent.hasExtra(MEDIA_PLAYLIST)) {
            val playlist = intent.getLongExtra(MEDIA_PLAYLIST, -1L)
            if (playlist >= 0) MediaUtils.openPlaylist(this, playlist, position)
        } else {
            intent.parcelableList<MediaWrapper>(MEDIA_LIST)?.let { MediaUtils.openList(this, it, position) }
        }
    }

    private fun observePlayback() {
        if (observesPlayback) return
        observesPlayback = true
        supportFragmentManager.setFragmentResultListener(CONFIRM_BOOKMARK_RENAME_DIALOG_RESULT, this) { _, bundle ->
            val bookmark = bundle.parcelable<MediaLibraryItem>(RENAME_DIALOG_MEDIA) as? Bookmark ?: return@setFragmentResultListener
            val name = bundle.getString(RENAME_DIALOG_NEW_NAME) ?: return@setFragmentResultListener
            bookmarkModel.rename(bookmark, name)
            bookmarkModel.refresh()
        }
        PlaybackService.serviceFlow.onEach {
            if (it !== service) {
                service?.removeCallback(this)
                service = it
                it?.addCallback(this)
            }
        }.launchIn(lifecycleScope)
        PlaylistManager.showAudioPlayer.observe(this) { showPlayer ->
            if (showcaseId == null && !showPlayer && playbackStarted) finish()
        }
    }

    private fun openDemoFile(uri: Uri) {
        val track = MLServiceLocator.getAbstractMediaWrapper(uri).apply {
            type = MediaWrapper.TYPE_AUDIO
        }
        applyPlaybackIntent(
            Intent(this, AudioPlayerActivity::class.java).putParcelableArrayListExtra(MEDIA_LIST, arrayListOf(track)),
            startRequestedMedia = true,
        )
    }

    override fun onDestroy() {
        service?.removeCallback(this)
        super.onDestroy()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (showcaseId == null && playerKeyListenerDelegate.onKeyDown(keyCode, event)) return true
        return super.onKeyDown(keyCode, event)
    }

    override fun stop() {
        model.stop()
        finish()
    }

    override fun seek(delta: Int) {
        val time = model.getTime() + delta
        if (time in 0L..model.length) model.setTime(time)
    }

    override fun isReady() = showcaseId == null
    override fun isReadyForDirectional() = showcaseId == null

    override fun showAdvancedOptions() { mainActivityViewModel.setShowAudioOptions(true) }
    override fun previous() { model.previous(false) }
    override fun next() { model.next() }
    override fun togglePlayPause() { model.togglePlayPause() }
    override fun increaseRate() { model.service?.increaseRate() }
    override fun decreaseRate() { model.service?.decreaseRate() }
    override fun resetRate() { model.service?.resetRate() }

    override fun showEqualizer() {
        if (supportFragmentManager.findFragmentByTag("equalizer") == null)
            EqualizerFragmentDialog.newInstance().show(supportFragmentManager, "equalizer")
    }

    override fun bookmark() {
        bookmarkModel.addBookmark(this)
        UiTools.snackerConfirm(this, getString(R.string.bookmark_added), confirmMessage = R.string.show) {
            model.showBookmarks.value = true
        }
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (showcaseId != null || event.source and InputDevice.SOURCE_JOYSTICK != InputDevice.SOURCE_JOYSTICK ||
            event.action != MotionEvent.ACTION_MOVE
        ) return super.dispatchGenericMotionEvent(event)
        val input = event.device ?: return super.dispatchGenericMotionEvent(event)
        val dpadX = event.getAxisValue(MotionEvent.AXIS_HAT_X).absoluteValue
        val dpadY = event.getAxisValue(MotionEvent.AXIS_HAT_Y).absoluteValue
        if (dpadX == 1f || dpadY == 1f) return super.dispatchGenericMotionEvent(event)
        val x = AndroidDevices.getCenteredAxis(event, input, MotionEvent.AXIS_X)
        if (x.absoluteValue > .3f && System.currentTimeMillis() - lastMove > JOYSTICK_INPUT_DELAY) {
            seek(if (x > 0f) 10_000 else -10_000)
            lastMove = System.currentTimeMillis()
        }
        return true
    }

    override fun update() {}
    override fun onMediaEvent(event: IMedia.Event) {}
    override fun onMediaPlayerEvent(event: MediaPlayer.Event) {
        if (showcaseId == null && event.type == MediaPlayer.Event.Playing) playbackStarted = true
    }

    override fun onResumeToVideoClick() {
        model.currentMediaWrapper?.let {
            if (PlaybackService.hasRenderer()) VideoPlayerActivity.startOpened(this, it.uri, model.currentMediaPosition)
            else if (hasMedia()) {
                it.removeFlags(MediaWrapper.MEDIA_FORCE_AUDIO)
                lifecycleScope.launch(start = CoroutineStart.UNDISPATCHED) { model.switchToVideo() }
                finish()
            }
        }
    }

    companion object {
        const val MEDIA_LIST = "media_list"
        const val MEDIA_PLAYLIST = "media_playlist"
        const val MEDIA_POSITION = "media_position"
        private const val EXTRA_SHOWCASE_AUDIO = "showcase_audio_id"
        private const val JOYSTICK_INPUT_DELAY = 300

        internal fun startShowcase(context: Context, id: String) {
            context.startActivity(Intent(context, AudioPlayerActivity::class.java).putExtra(EXTRA_SHOWCASE_AUDIO, id))
        }
    }
}
