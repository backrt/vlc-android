package org.videolan.television.update

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.videolan.television.BuildConfig
import java.io.File
import java.net.URI
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

internal data class UpdateStatus(val installedVersion: String = "", val offer: AppUpdateManifest? = null, val checkedAt: Long = 0)

internal object AppUpdater {
    const val EXTRA_TEST_BASE = "org.videolan.television.update.TEST_BASE"
    private const val DEBUG_PREFERENCES = "tv_update_debug"
    private const val DEBUG_BASE = "base"
    private val sessions = mutableMapOf<String, AppUpdateSession>()

    fun configureDebugIntent(context: Context, intent: Intent) {
        if (!isDebugBuild(context) || !intent.hasExtra(EXTRA_TEST_BASE)) return
        val input = intent.getStringExtra(EXTRA_TEST_BASE) ?: return
        val base = loopbackBase(input)
        if (input.isEmpty() || base.isNotEmpty())
            context.getSharedPreferences(DEBUG_PREFERENCES, Context.MODE_PRIVATE).edit().putString(DEBUG_BASE, base).apply()
    }

    fun isDebugBuild(context: Context): Boolean =
        BuildConfig.DEBUG && context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

    fun session(context: Context): AppUpdateSession {
        val app = context.applicationContext
        val base = if (isDebugBuild(app)) {
            loopbackBase(app.getSharedPreferences(DEBUG_PREFERENCES, Context.MODE_PRIVATE)
                .getString(DEBUG_BASE, BuildConfig.APP_UPDATE_TEST_BASE))
        } else ""
        return synchronized(sessions) {
            sessions.getOrPut(base) { AppUpdateSession(app, base, mirrorBase(BuildConfig.APP_UPDATE_MIRROR_BASE)) }
        }
    }
}

internal class AppUpdateSession(
    private val context: Context,
    private val testBase: String,
    private val mirror: String,
) {
    val mirrorEnabled: Boolean get() = testBase.isEmpty()
    val channel = if (testBase.isEmpty()) "production" else "loopback-${URI.create(testBase).port}"
    private val preferences by lazy { context.getSharedPreferences("tv_update_$channel", Context.MODE_PRIVATE) }
    private val own by lazy { ApkIdentity.installed(context) }
    private val mutableStatus = MutableStateFlow(UpdateStatus())
    val status = mutableStatus.asStateFlow()
    private val stateLock = Mutex()
    private var loaded = false
    private var flight: Deferred<UpdateStatus>? = null
    private var lastAttempt: Long? = null

    suspend fun initialize(): UpdateStatus = withContext(Dispatchers.IO) {
        stateLock.withLock {
            if (!loaded) {
                val cached = parseCached(preferences.getString("manifest", null))
                publish(cached, preferences.getLong("checkedAt", 0L))
                loaded = true
            }
            mutableStatus.value
        }
    }

    suspend fun refresh(background: Boolean = false): UpdateStatus {
        val initial = initialize()
        val task = synchronized(this) {
            flight?.takeUnless { it.isCompleted } ?: run {
                val now = SystemClock.elapsedRealtime()
                val age = System.currentTimeMillis() - initial.checkedAt
                if (background && (age in 0 until CHECK_INTERVAL ||
                            lastAttempt?.let { now - it in 0 until RETRY_INTERVAL } == true)) return initial
                lastAttempt = now
                scope.async { check() }.also { flight = it }
            }
        }
        return task.await()
    }

    private fun check(): UpdateStatus {
        val trusted = parseCached(preferences.getString("trustedManifest", null))
        val match = query.check(manifestSources(testBase), own.versionCode, { source ->
            val body = preferences.getString("body_$source", null)
            body?.let { CachedManifest(it, preferences.getString("etag_$source", null)) }
        }) { _, body ->
            AppUpdateManifest.parse(body, own).also { candidate ->
                validateManifestContinuity(candidate, trusted)
            }
        }
        val checkedAt = System.currentTimeMillis()
        preferences.edit().putString("manifest", match.value.json).putLong("checkedAt", checkedAt)
            .putString("body_${match.source}", match.value.json).putString("etag_${match.source}", match.etag)
            .apply {
                if (trustedManifestSource(match.source)) putString("trustedManifest", match.value.json)
            }.apply()
        Log.i("VlcTvUpdate", "Checked app update via ${match.source.host}")
        return publish(match.value, checkedAt)
    }

    private fun parseCached(body: String?): AppUpdateManifest? =
        body?.let { runCatching { AppUpdateManifest.parse(it, own) }.getOrNull() }

    private fun publish(release: AppUpdateManifest?, checkedAt: Long): UpdateStatus =
        UpdateStatus(own.versionName, release?.takeIf { it.artifact.versionCode > own.versionCode }, checkedAt)
            .also { mutableStatus.value = it }

    suspend fun download(release: AppUpdateManifest, token: UpdateCancel, progress: DownloadProgress): AppUpdateManifest = apkOperation {
        token.check()
        requireNew(release)
        val file = updateApk(context, channel, release.key)
        prune(file)
        val downloaded = downloader(release).download(file, release.artifact,
            downloadRoutes(release.artifact, testBase, mirror, release.mirrorPrefixes), token, progress)
        try {
            token.check()
            if (!preferences.edit().putString("readyManifest", release.json).commit())
                throw UpdateFailure(UpdateError.STORAGE, "Cannot save verified APK state")
        } catch (error: Exception) {
            downloaded.delete()
            throw error
        }
        release
    }

    suspend fun restore(token: UpdateCancel): AppUpdateManifest? = apkOperation {
        val release = parseCached(preferences.getString("readyManifest", null))
            ?.takeIf { it.artifact.versionCode > own.versionCode } ?: return@apkOperation null
        val file = updateApk(context, channel, release.key)
        if (!file.isFile) return@apkOperation null
        verify(release, file, token)
        release
    }

    suspend fun verifyInstaller(release: AppUpdateManifest, token: UpdateCancel) = apkOperation {
        requireNew(release)
        verify(release, updateApk(context, channel, release.key), token)
    }

    private fun verify(release: AppUpdateManifest, file: File, token: UpdateCancel) {
        try {
            downloader(release).verify(file, release.artifact, token)
        } catch (error: Exception) {
            if (error.updateError() in listOf(UpdateError.INCOMPATIBLE, UpdateError.INTEGRITY)) {
                file.delete()
                if (parseCached(preferences.getString("readyManifest", null))?.key == release.key)
                    preferences.edit().remove("readyManifest").apply()
            }
            throw error
        }
    }

    private fun requireNew(release: AppUpdateManifest) {
        if (release.artifact.versionCode <= own.versionCode) {
            Log.w("VlcTvUpdate", "APK identity check failed field=versionCode actual=${release.artifact.versionCode} installed=${own.versionCode}")
            throw UpdateFailure(UpdateError.INCOMPATIBLE, "APK version is already installed")
        }
    }

    private fun downloader(release: AppUpdateManifest) = ArtifactDownload(
        UpdateHttp, warn = { Log.w("VlcTvUpdate", it) }, info = { Log.i("VlcTvUpdate", it) },
    ) {
        try {
            ApkIdentity.read(context.packageManager, it).verify(own, release)
        } catch (error: UpdateFailure) {
            Log.w("VlcTvUpdate", error.message.orEmpty())
            throw error
        }
    }

    private fun prune(target: File) {
        val active = target.parentFile ?: return
        val keep = parseCached(preferences.getString("readyManifest", null))
            ?.takeIf { it.artifact.versionCode > own.versionCode }?.key
        val cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(7)
        val candidates = active.parentFile?.listFiles().orEmpty()
        candidates.filter { it != active && it.name != keep && updateKey.matches(it.name) && it.lastModified() < cutoff }
            .forEach { it.deleteRecursively() }
        active.listFiles().orEmpty().filter {
            updatePartialName.matches(it.name) && it.lastModified() < cutoff
        }.forEach(File::delete)
    }

    private suspend fun <T> apkOperation(work: () -> T): T =
        withContext(Dispatchers.IO) { artifactLock.withLock { work() } }

    companion object {
        private val CHECK_INTERVAL = TimeUnit.HOURS.toMillis(6)
        private val RETRY_INTERVAL = TimeUnit.MINUTES.toMillis(15)
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val artifactLock = Mutex()
        private val sources = Executors.newFixedThreadPool(4) { task ->
            Thread(task, "VlcUpdate-Source").apply { isDaemon = true }
        }
        private val query = ManifestQuery(UpdateHttp, sources)
    }
}

private val updateKey = Regex("[1-9][0-9]{0,9}-[a-f0-9]{64}")
internal const val UPDATE_APK_NAME = "vlc-tv.apk"

internal fun updateApk(context: Context, channel: String, key: String): File {
    require(channel == "production" || channel.matches(Regex("loopback-[1-9][0-9]{0,4}")))
    require(updateKey.matches(key))
    return File(context.cacheDir, "tv-updates/$channel/$key/$UPDATE_APK_NAME")
}
