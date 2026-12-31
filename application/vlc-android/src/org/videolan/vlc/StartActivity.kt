/*
 * *************************************************************************
 *  StartActivity.java
 * **************************************************************************
 *  Copyright © 2015 VLC authors and VideoLAN
 *  Author: Geoffrey Métais
 *
 *  This program is free software; you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation; either version 2 of the License, or
 *  (at your option) any later version.
 *
 *  This program is distributed in the hope that it will be useful,
 *  but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *  GNU General Public License for more details.
 *
 *  You should have received a copy of the GNU General Public License
 *  along with this program; if not, write to the Free Software
 *  Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston MA 02110-1301, USA.
 *  ***************************************************************************
 */

package org.videolan.vlc

import android.app.SearchManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.BadParcelableException
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.util.Log
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.videolan.libvlc.util.AndroidUtil
import org.videolan.medialibrary.MLServiceLocator
import org.videolan.resources.ACTION_PLAY_FROM_SEARCH
import org.videolan.resources.ACTION_SEARCH_GMS
import org.videolan.resources.ACTION_VIEW_ARC
import org.videolan.resources.AndroidDevices
import org.videolan.resources.AppContextProvider
import org.videolan.resources.CONTENT_EPISODE
import org.videolan.resources.CONTENT_RESUME
import org.videolan.resources.EXTRA_FIRST_RUN
import org.videolan.resources.EXTRA_PATH
import org.videolan.resources.EXTRA_SEARCH_BUNDLE
import org.videolan.resources.EXTRA_TARGET
import org.videolan.resources.EXTRA_UPGRADE
import org.videolan.resources.MOBILE_MAIN_ACTIVITY
import org.videolan.resources.MOBILE_SEARCH_ACTIVITY
import org.videolan.resources.PLAY_EXTRA_ITEM_LOCATION
import org.videolan.resources.PREF_FIRST_RUN
import org.videolan.resources.TV_MAIN_ACTIVITY
import org.videolan.resources.TV_SEARCH_ACTIVITY
import org.videolan.resources.util.getFromMl
import org.videolan.resources.util.hasRemoteAccessWebApp
import org.videolan.resources.util.launchForeground
import org.videolan.resources.util.parcelable
import org.videolan.resources.util.startMedialibrary
import org.videolan.tools.AppScope
import org.videolan.tools.BETA_WELCOME
import org.videolan.tools.KEY_CURRENT_SETTINGS_VERSION
import org.videolan.tools.KEY_FRAGMENT_ID
import org.videolan.tools.KEY_NAVIGATOR_SCREEN_UNSTABLE
import org.videolan.tools.PREF_SHOW_VIDEO_SETTINGS_DISCLAIMER
import org.videolan.tools.PREF_TV_UI
import org.videolan.tools.Settings
import org.videolan.tools.awaitAppIsForegroung
import org.videolan.tools.getContextWithLocale
import org.videolan.tools.putSingle
import org.videolan.vlc.gui.BetaWelcomeActivity
import org.videolan.vlc.gui.helpers.hf.StoragePermissionsDelegate.Companion.getStoragePermission
import org.videolan.vlc.gui.onboarding.ONBOARDING_DONE_KEY
import org.videolan.vlc.gui.onboarding.startOnboarding
import org.videolan.vlc.gui.video.VideoPlayerActivity
import org.videolan.vlc.media.MediaUtils
import org.videolan.vlc.util.FileUtils
import org.videolan.vlc.util.Permissions
import org.videolan.vlc.util.Util
import org.videolan.vlc.util.checkWatchNextId
import videolan.org.commontools.TV_CHANNEL_PATH_APP
import videolan.org.commontools.TV_CHANNEL_PATH_VIDEO
import videolan.org.commontools.TV_CHANNEL_QUERY_VIDEO_ID
import videolan.org.commontools.TV_CHANNEL_SCHEME

private const val SEND_CRASH_RESULT = 0
private const val PROPAGATE_RESULT = 1
private const val TAG = "VLC/StartActivity"

internal fun String?.positiveMediaId(): Long? =
    this?.takeIf { it.all { ch -> ch in '0'..'9' } }?.toLongOrNull()?.takeIf { it > 0 }

internal fun parseMediaShortcut(action: String): Pair<String, Long>? {
    val parts = action.split(':', limit = 4)
    if (parts.size != 3 || parts[0] != "vlc.mediashortcut") return null
    val type = parts[1]
    if (type !in setOf("album", "artist", "genre", "playlist", "media")) return null
    return type to (parts[2].positiveMediaId() ?: return null)
}

internal fun Uri.tvChannelVideoId(appId: String): Long? {
    if (!isHierarchical || scheme != TV_CHANNEL_SCHEME || authority != appId || path != "/$TV_CHANNEL_PATH_VIDEO") return null
    return getQueryParameters(TV_CHANNEL_QUERY_VIDEO_ID).singleOrNull().positiveMediaId()
}

internal fun Uri.isTvSearchResult(): Boolean {
    val segments = pathSegments
    if (segments.size != 2 || segments[0] != "media_database") return false
    val id = segments[1]
    return when {
        id.startsWith(CONTENT_EPISODE) -> id.removePrefix(CONTENT_EPISODE).isNotBlank()
        id.startsWith(CONTENT_RESUME) -> id.removePrefix(CONTENT_RESUME).isNotBlank()
        else -> id.substringBefore('_') in setOf("album", "artist", "media") &&
            id.substringAfter('_').positiveMediaId() != null
    }
}

internal fun String?.isAbsoluteMediaPath(): Boolean =
    !isNullOrBlank() && startsWith('/') && length > 1 && none { it.isISOControl() } &&
        split('/').none { it == ".." || it == "." }

internal fun Uri?.isExternalMediaUri(): Boolean {
    if (this == null || !isHierarchical || toString().any { it.isISOControl() } ||
        path?.any { it.isISOControl() } == true) return false
    return when (scheme?.lowercase()) {
        null, "file" -> authority.isNullOrEmpty() && path.isAbsoluteMediaPath()
        "content" -> !authority.isNullOrBlank() && !lastPathSegment.isNullOrBlank()
        "udp", "rtp" -> !host.isNullOrBlank() || port in 1..65535
        "http", "https", "ftp", "ftps", "ftpes", "sftp", "smb", "nfs", "ssh", "upnp",
        "rtmp", "rtmpe", "rtmps", "rtsp", "rtsps", "mms", "mmsh", "icyx", "httplive", "vlc" ->
            !host.isNullOrBlank() && host.orEmpty().none { it.isWhitespace() || it.isISOControl() }
        else -> false
    }
}

internal fun Intent.requestsTestLibrary(debug: Boolean): Boolean =
    debug && getBooleanExtra(MLServiceLocator.EXTRA_TEST_STUBS, false)

class StartActivity : FragmentActivity() {

    private val idFromShortcut: Int
        get() {
            if (!AndroidUtil.isNougatMR1OrLater) return 0
            val intent = intent
            val action = intent?.action
            if (!action.isNullOrEmpty()) {
                return when (action) {
                    "vlc.shortcut.video" -> R.id.nav_video
                    "vlc.shortcut.audio" -> R.id.nav_audio
                    "vlc.shortcut.browser" -> R.id.nav_directories
                    "vlc.shortcut.resume" -> R.id.ml_menu_last_playlist
                    else -> 0
                }
            }
            return 0
        }

    override fun attachBaseContext(newBase: Context?) {
        super.attachBaseContext(newBase?.getContextWithLocale(AppContextProvider.locale))
    }

    override fun getApplicationContext(): Context {
        return super.getApplicationContext().getContextWithLocale(AppContextProvider.locale)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        try {
            if (!AndroidDevices.isAndroidTv && !Settings.showTvUi && BuildConfig.BETA && !Settings.getInstance(this).getBoolean(BETA_WELCOME, false)) {
                val intent = Intent(this, BetaWelcomeActivity::class.java)
                intent.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
                startActivityForResult(intent, SEND_CRASH_RESULT)
                Settings.getInstance(this).putSingle(BETA_WELCOME, true)
                return
            }
        } catch (ignored: Exception) {}
        resume()
    }

    private fun resume() {
        // A malformed Parcelable can throw as soon as any extra is read on older Android versions.
        try {
            routeIntent()
        } catch (_: BadParcelableException) {
            finish()
        } catch (_: ClassCastException) {
            finish()
        }
    }

    private fun routeIntent() {
        // if browse screen is unstable, revert back to the video screen

        val preferences = Settings.getInstance(this)
        if (preferences.getBoolean(KEY_NAVIGATOR_SCREEN_UNSTABLE, false)) {
            Log.w(TAG, "Crash found in the browser!!!")
            if (!BuildConfig.DEBUG) {
                Log.w(TAG, "Reverting to the default screen")
                preferences.edit(true) {
                    remove(KEY_FRAGMENT_ID)
                    remove(KEY_NAVIGATOR_SCREEN_UNSTABLE)
                }
            }
        }

        val intent = intent ?: return finish()
        val action = intent.action
        if (intent.hasExtra(EXTRA_PATH) && !intent.getStringExtra(EXTRA_PATH).isAbsoluteMediaPath()) return finish()

        if ((Intent.ACTION_VIEW == action || ACTION_VIEW_ARC == action)
                && TV_CHANNEL_SCHEME != intent.data?.scheme) {
            if (!intent.data.isExternalMediaUri()) return finish()
            // A VIEW request must not replace its validated data with a private player extra.
            intent.removeExtra(PLAY_EXTRA_ITEM_LOCATION)
            startPlaybackFromApp(intent)
            return
        } else if (Intent.ACTION_SEND == action) {
            val cd = intent.clipData
            val item = if (cd != null && cd.itemCount > 0) cd.getItemAt(0) else null
            val rawUri: Uri? = item?.uri ?: intent.parcelable<Uri>(Intent.EXTRA_STREAM)
            if (rawUri != null) {
                if (!rawUri.isExternalMediaUri()) return finish()
                // try to get a mime type, amaze doesn't seem to share a video with it
                val mimeType: String? = intent.type
                    ?.takeIf { it.startsWith("video") || it.startsWith("audio") }
                    ?: runCatching { contentResolver.getType(rawUri) }.getOrNull()
                // If we have a video mime, we can force the video player
                if (mimeType?.startsWith("video") == true) {
                    startPlaybackFromApp(Intent(Intent.ACTION_VIEW, rawUri).apply {
                        setDataAndType(rawUri, mimeType)
                    })
                } else {
                    lifecycleScope.launch {
                        val uri = withContext(Dispatchers.IO) { FileUtils.getUri(rawUri) } ?: rawUri
                        var media = getFromMl { getMedia(uri) }
                        if (media == null)
                            media = MLServiceLocator.getAbstractMediaWrapper(uri)
                        MediaUtils.openMediaNoUi(this@StartActivity, media)
                        finish()
                    }
                }
                return
            } else {
                val text = item?.text ?: intent.getCharSequenceExtra(Intent.EXTRA_TEXT) ?: return finish()
                val textUri = text.toString().trim().toUri()
                if (!textUri.isExternalMediaUri()) return finish()
                lifecycleScope.launch {
                    var media = getFromMl { getMedia(textUri) }
                    if (media == null)
                        media = MLServiceLocator.getAbstractMediaWrapper(textUri)
                    MediaUtils.openMediaNoUi(this@StartActivity, media)
                    finish()
                }
                return
            }
        }

        if (intent.requestsTestLibrary(BuildConfig.DEBUG)) {
            MLServiceLocator.setLocatorMode(MLServiceLocator.LocatorMode.TESTS)
            Log.i(TAG, "onCreate: Setting test mode")
        }

        // Start application
        /* Get the current version from package */
        val settings = Settings.getInstance(this)
        val currentVersionNumber = BuildConfig.VLC_VERSION_CODE
        val savedVersionNumber = settings.getInt(PREF_FIRST_RUN, -1)
        /* Check if it's the first run */
        val firstRun = savedVersionNumber == -1
        Settings.firstRun = firstRun
        if (firstRun && AndroidDevices.hasToForceTV()) {
            settings.putSingle(PREF_TV_UI, true)
        }
        val upgrade = firstRun || savedVersionNumber != currentVersionNumber
        val tv = (AndroidDevices.isAndroidTv && action == Intent.ACTION_MAIN) || showTvUi()
        if (!tv && upgrade && !firstRun) settings.putSingle(PREF_FIRST_RUN, currentVersionNumber)
        val removeOldDevices = savedVersionNumber in 3028201..3028399
        if (!tv) settings.putSingle(PREF_SHOW_VIDEO_SETTINGS_DISCLAIMER, savedVersionNumber < 3060330 && !firstRun)
        // Route search query
        if (Intent.ACTION_SEARCH == action || ACTION_SEARCH_GMS == action) {
            val query = intent.getStringExtra(SearchManager.QUERY)
            startActivity(Intent(action).setClassName(applicationContext, if (tv) TV_SEARCH_ACTIVITY else MOBILE_SEARCH_ACTIVITY)
                .putExtra(SearchManager.QUERY, query))
            finish()
            return
        } else if (MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH == action) {
            val query = intent.getStringExtra(SearchManager.QUERY) ?: return finish()
            val search = Bundle().apply {
                putString(SearchManager.QUERY, query)
                for (key in listOf(MediaStore.EXTRA_MEDIA_FOCUS, MediaStore.EXTRA_MEDIA_TITLE, MediaStore.EXTRA_MEDIA_ARTIST,
                    MediaStore.EXTRA_MEDIA_ALBUM, MediaStore.EXTRA_MEDIA_GENRE, MediaStore.EXTRA_MEDIA_PLAYLIST)) {
                    intent.getStringExtra(key)?.let { putString(key, it) }
                }
                val focusKey = when (getString(MediaStore.EXTRA_MEDIA_FOCUS)) {
                    MediaStore.Audio.Media.ENTRY_CONTENT_TYPE -> MediaStore.EXTRA_MEDIA_TITLE
                    MediaStore.Audio.Albums.ENTRY_CONTENT_TYPE -> MediaStore.EXTRA_MEDIA_ALBUM
                    MediaStore.Audio.Artists.ENTRY_CONTENT_TYPE -> MediaStore.EXTRA_MEDIA_ARTIST
                    MediaStore.Audio.Playlists.ENTRY_CONTENT_TYPE -> MediaStore.EXTRA_MEDIA_PLAYLIST
                    else -> null
                }
                if (focusKey != null && getString(focusKey).isNullOrBlank()) putString(focusKey, query)
            }
            launchForeground(Intent(ACTION_PLAY_FROM_SEARCH, null, this, PlaybackService::class.java)
                .putExtra(EXTRA_SEARCH_BUNDLE, search))
        } else if (Intent.ACTION_VIEW == action || ACTION_VIEW_ARC == action) {
            val data = intent.data ?: return finish()
            if (!data.isHierarchical || data.authority != packageName) return finish()
            if (data.path == "/$TV_CHANNEL_PATH_APP") {
                startApplication(tv, firstRun, upgrade, 0, removeOldDevices)
            } else {
                val id = data.tvChannelVideoId(packageName) ?: return finish()
                lifecycleScope.launch {
                    val resolvedId = withContext(Dispatchers.IO) { checkWatchNextId(this@StartActivity, id) }
                    if (resolvedId > 0) MediaUtils.openMediaNoUi(this@StartActivity, resolvedId)
                    finish()
                }
                return
            }
        } else {
            if (action?.startsWith("vlc.mediashortcut:") == true) {
                val (type, id) = parseMediaShortcut(action) ?: return finish()
                lifecycleScope.launch {
                    val item = getFromMl {
                        when (type) {
                            "album" -> getAlbum(id)
                            "artist" -> getArtist(id)
                            "genre" -> getGenre(id)
                            "playlist" -> getPlaylist(id, false, false)
                            else -> getMedia(id)
                        }
                    }
                    if (item != null) MediaUtils.playTracks(this@StartActivity, item, 0)
                    finish()
                }
                return
            } else if (action == "vlc.remoteaccess.share") {
                if (!hasRemoteAccessWebApp()) return finish()
                startActivity(Intent().apply { component = ComponentName(this@StartActivity, "org.videolan.vlc.remoteaccessserver.gui.remoteaccess.RemoteAccessShareActivity") })
            } else {
                val target = idFromShortcut
                val service = PlaybackService.instance
                if (target == R.id.ml_menu_last_playlist) {
                    PlaybackService.loadLastAudio(this, true)
                    startApplication(tv, firstRun, upgrade, R.id.nav_audio, removeOldDevices)
                } else if (service != null && service.isInPiPMode.value == true) {
                    service.isInPiPMode.value = false
                    val startIntent = Intent(this, VideoPlayerActivity::class.java)
                    startIntent.flags = Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                    startActivity(startIntent)
                }
                else
                    startApplication(tv, firstRun, upgrade, target, removeOldDevices)
            }
        }
        if (tv && isFinishing) return
        FileUtils.copyLua(applicationContext, upgrade)
        FileUtils.copyHrtfs(applicationContext, upgrade)
        if (AndroidDevices.watchDevices) this.enableStorageMonitoring()
        finish()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == SEND_CRASH_RESULT) {
            resume()
        }
        if (requestCode == PROPAGATE_RESULT) {
            setResult(resultCode, data)
            finish()
        }
    }

    private fun startApplication(tv: Boolean, firstRun: Boolean, upgrade: Boolean, target: Int, removeDevices:Boolean = false) {
        if (tv) {
            val action = if (intent.action == Intent.ACTION_MAIN) Intent.ACTION_MAIN else Intent.ACTION_VIEW
            val homeIntent = Intent(action)
                .setClassName(applicationContext, TV_MAIN_ACTIVITY)
                .addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
            if (intent.hasExtra(EXTRA_PATH)) homeIntent.putExtra(EXTRA_PATH, intent.getStringExtra(EXTRA_PATH))
            if (target != 0) homeIntent.putExtra(EXTRA_TARGET, target)
            startActivity(homeIntent)
            finish()
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
            return
        }

        val settings = Settings.getInstance(this@StartActivity)
        val onboarding = !settings.getBoolean(ONBOARDING_DONE_KEY, false)
        // Start Medialibrary from background to workaround Dispatchers.Main causing ANR
        // cf https://github.com/Kotlin/kotlinx.coroutines/issues/878
        if (!onboarding || !firstRun) {
            Thread {
                AppScope.launch {
                    // workaround for a Android 9 bug
                    // https://issuetracker.google.com/issues/113122354
                    if (Build.VERSION.SDK_INT == Build.VERSION_CODES.P && !awaitAppIsForegroung()) {
                        return@launch
                    }
                    this@StartActivity.startMedialibrary(firstRun, upgrade, true, removeDevices)
                    if (onboarding) settings.putSingle(ONBOARDING_DONE_KEY, true)
                }
            }.start()
            val mainIntent = Intent(Intent.ACTION_VIEW)
                    .setClassName(applicationContext, MOBILE_MAIN_ACTIVITY)
                    .putExtra(EXTRA_FIRST_RUN, firstRun)
                    .putExtra(EXTRA_UPGRADE, upgrade)
            if (target != 0) mainIntent.putExtra(EXTRA_TARGET, target)
            startActivity(mainIntent)
        } else {
            startOnboarding()
        }
    }

    private fun startPlaybackFromApp(intent: Intent) = lifecycleScope.launch(start = CoroutineStart.UNDISPATCHED) {
        // workaround for a Android 9 bug
        // https://issuetracker.google.com/issues/113122354
        if (Build.VERSION.SDK_INT == Build.VERSION_CODES.P && !awaitAppIsForegroung()) {
            finish()
            return@launch
        }
        // Remove FLAG_ACTIVITY_FORWARD_RESULT that is incompatible with startActivityForResult
        intent.flags = Intent.FLAG_ACTIVITY_FORWARD_RESULT.inv() and intent.flags

        // If data shared with content scheme then it should be from a provider and might
        // be read without permissions.
        // If not should check for permission, and ask them if we don't have them
        val data = intent.data ?: return@launch finish()
        val tvContent = data.scheme == "content" && data.authority == getString(R.string.tv_provider_authority)
        if (tvContent && !data.isTvSearchResult()) return@launch finish()
        if ((!tvContent && data.scheme == "content" && withContext(Dispatchers.IO) { FileUtils.getUri(data) } != null)
            || Permissions.canReadStorage(applicationContext) || getStoragePermission()) when {
            tvContent -> MediaUtils.openMediaNoUiFromTvContent(this@StartActivity, data)
            data.scheme == "vlc" && data.authority == "skip_to" -> {
                val index = intent.getIntExtra("index", -1)
                PlaybackService.instance?.takeIf { it.isValidIndex(index) }?.playIndex(index)
            }
            intent.type?.startsWith("video") == true -> try {
                startActivityForResult(intent.setClass(this@StartActivity, VideoPlayerActivity::class.java).apply { putExtra(VideoPlayerActivity.FROM_EXTERNAL, true) }, PROPAGATE_RESULT, Util.getFullScreenBundle())
                return@launch
            } catch (ex: SecurityException) {
                intent.data?.let { MediaUtils.openMediaNoUi(this@StartActivity, it) }
            }
            else -> withContext(Dispatchers.IO) { FileUtils.getUri(data) }?.let {
                // Some media might not be properly labeled
                // As the last option, it is safer to reset the player before playing any media
                if (PlaybackService.instance?.isPlaying == true)
                    PlaybackService.instance?.playlistManager?.player?.stop()
                MediaUtils.openMediaNoUi(this@StartActivity, it)
            }
        }
        finish()
    }

    private fun showTvUi(): Boolean {
        val settings = Settings.getInstance(this)
        //because the [VersionMigration] is done after the first call to this method, we have to keep the old implementation for people coming from an older version of the app
        if (settings.getInt(KEY_CURRENT_SETTINGS_VERSION, 0) < 5) return AndroidDevices.isAndroidTv || !AndroidDevices.isChromeBook && !AndroidDevices.hasTsp ||
                settings.getBoolean("tv_ui", false)
        return  settings.getBoolean("tv_ui", false)
    }
}
