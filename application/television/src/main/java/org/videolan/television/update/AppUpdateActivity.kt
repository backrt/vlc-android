package org.videolan.television.update

import org.videolan.television.ui.nativeview.installCinemaAmbient
import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.videolan.television.R
import org.videolan.television.ui.TvAutoSizeActivity

class AppUpdateActivity : TvAutoSizeActivity() {
    private lateinit var session: AppUpdateSession
    private lateinit var panel: AppUpdatePanel
    private var state = UpdateScreenState()
        set(value) {
            field = value
            if (::panel.isInitialized) render()
        }
    private var transfer: UpdateCancel? = null
    private var resumePermissionKey: String? = null

    private val authorize = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val pending = state.permissionKey ?: return@registerForActivityResult
        state = state.copy(permissionKey = null)
        if (!AppInstaller.authorized(this)) {
            state = state.copy(message = R.string.tv_update_permission)
            return@registerForActivityResult
        }
        val verified = state.ready
        if (verified != null && AppInstaller.resumeAfterPermission(pending, verified.key, true)) install(verified)
        else restore(installKey = pending)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppUpdater.configureDebugIntent(this, intent)
        session = AppUpdater.session(this)
        state = state.copy(permissionKey = savedInstanceState?.getString(STATE_PERMISSION_KEY))
        panel = AppUpdatePanel(this, session.mirrorEnabled, ::goBack, ::refresh, ::runPrimaryAction)
        setContentView(panel)
        installCinemaAmbient()
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = goBack()
        })

        restore()
        if (savedInstanceState == null) refresh() else lifecycleScope.launch {
            try {
                session.initialize()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                state = state.copy(checkError = error.messageResource(check = true))
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                session.status.collect { state = state.copy(status = it) }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(STATE_PERMISSION_KEY, state.permissionKey)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        transfer?.cancel()
        super.onDestroy()
    }

    private fun runPrimaryAction() {
        val model = state.presentation(authorized = AppInstaller.authorized(this))
        if (!model.primaryEnabled) return
        val release = model.release
        when {
            release == null -> refresh()
            model.downloaded -> install(release)
            else -> download(release)
        }
    }

    private fun render() {
        panel.render(state.status, state.presentation(authorized = state.ready != null && AppInstaller.authorized(this)))
    }

    private fun refresh() {
        if (state.checking) return
        state = state.copy(checking = true, checkError = null, message = state.message.takeUnless { state.operation == UpdateOperation.Idle })
        lifecycleScope.launch {
            try {
                session.refresh()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                state = state.copy(checkError = error.messageResource(check = true))
            } finally {
                state = state.copy(checking = false)
            }
        }
    }

    private fun restore(installKey: String? = null) {
        if (state.operation != UpdateOperation.Idle) {
            if (installKey != null) resumePermissionKey = installKey
            return
        }
        runOperation(UpdateOperation.Restore, onComplete = { restored ->
            state = state.copy(ready = restored)
            val pending = installKey ?: resumePermissionKey
            resumePermissionKey = null
            if (pending != null && restored != null &&
                AppInstaller.resumeAfterPermission(pending, restored.key, AppInstaller.authorized(this))
            ) install(restored)
        }, onError = { resumePermissionKey = null }) { session.restore(it) }
    }

    private fun download(release: AppUpdateManifest) {
        state = state.copy(retryKey = release.key, progress = 0)
        runOperation(UpdateOperation.Download, onComplete = {
            state = state.copy(ready = it, retryKey = null)
        }) { token ->
            session.download(release, token, object : DownloadProgress {
                override fun transferred(percent: Int) = updateProgress(token, percent)
                override fun verifying() = updateProgress(token, null)
            })
        }
    }

    private fun updateProgress(token: UpdateCancel, percent: Int?) {
        runOnUiThread {
            if (transfer === token && state.message != R.string.tv_update_cancelling) {
                state = state.copy(progress = percent)
            }
        }
    }

    private fun install(release: AppUpdateManifest) {
        if (!AppInstaller.authorized(this)) {
            try {
                state = state.copy(permissionKey = release.key)
                authorize.launch(AppInstaller.permissionIntent(packageName).androidIntent())
            } catch (_: RuntimeException) {
                state = state.copy(permissionKey = null, message = R.string.tv_update_install_failed)
            }
            return
        }
        runOperation(UpdateOperation.Install, onComplete = {
            try {
                AppInstaller.launch(this, session.channel, release.key)
            } catch (_: RuntimeException) {
                state = state.copy(message = R.string.tv_update_install_failed)
            }
        }, onError = {
            state = state.copy(ready = null, retryKey = release.key)
        }) { token -> session.verifyInstaller(release, token) }
    }

    private fun <T> runOperation(
        next: UpdateOperation,
        onComplete: (T) -> Unit,
        onError: () -> Unit = {},
        work: suspend (UpdateCancel) -> T,
    ) {
        if (state.operation != UpdateOperation.Idle) return
        val token = UpdateCancel()
        transfer = token
        state = state.copy(operation = next, message = null)
        lifecycleScope.launch {
            val result = try {
                Result.success(work(token))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Result.failure(error)
            } finally {
                transfer = null
                state = state.copy(operation = UpdateOperation.Idle)
            }
            result.fold(onComplete) {
                onError()
                state = state.copy(message = it.messageResource())
            }
        }
    }

    private fun goBack() {
        if (state.operation == UpdateOperation.Download) {
            state = state.copy(message = R.string.tv_update_cancelling)
            transfer?.cancel()
        } else finish()
    }

    private fun Throwable.messageResource(check: Boolean = false): Int = when (updateError()) {
        UpdateError.CANCELLED -> R.string.tv_update_cancelled
        UpdateError.INCOMPATIBLE -> R.string.tv_update_incompatible
        UpdateError.INTEGRITY -> R.string.tv_update_integrity
        UpdateError.STORAGE -> R.string.tv_update_storage
        UpdateError.NETWORK -> if (check) R.string.tv_update_check_failed else R.string.tv_update_download_failed
    }

    private companion object { const val STATE_PERMISSION_KEY = "update_permission_key" }
}

internal enum class UpdateOperation { Idle, Restore, Download, Install }

internal data class UpdateScreenState(
    val status: UpdateStatus = UpdateStatus(),
    val operation: UpdateOperation = UpdateOperation.Idle,
    val checking: Boolean = false,
    val progress: Int? = null,
    val ready: AppUpdateManifest? = null,
    val retryKey: String? = null,
    val permissionKey: String? = null,
    val message: Int? = null,
    val checkError: Int? = null,
) {
    fun presentation(authorized: Boolean): UpdatePresentation {
        val candidate = status.offer
        val verified = ready?.takeIf { candidate == null || candidate.artifact.versionCode <= it.artifact.versionCode }
        val release = verified ?: candidate
        val busy = operation != UpdateOperation.Idle
        val requiresPermission = verified != null && !authorized
        val downloading = operation == UpdateOperation.Download
        val percent = progress.takeIf { downloading && message != R.string.tv_update_cancelling }
        val primary = when {
            requiresPermission -> R.string.tv_update_authorize
            verified != null -> R.string.tv_update_install
            candidate != null && candidate.key == retryKey -> R.string.tv_update_retry
            candidate != null -> R.string.tv_update_download
            else -> R.string.tv_update_check
        }
        val feedback = message ?: when {
            percent != null -> R.string.tv_update_downloading
            busy -> R.string.tv_update_verifying
            requiresPermission -> R.string.tv_update_permission
            verified != null -> R.string.tv_update_ready
            checking -> R.string.tv_update_checking
            checkError != null -> checkError
            release?.required == true -> R.string.tv_update_recommended
            release != null -> null
            status.checkedAt > 0 -> R.string.tv_update_latest
            else -> null
        }
        return UpdatePresentation(
            release, verified != null, primary, feedback, percent, downloading, busy,
            primaryEnabled = !busy && permissionKey == null && (!checking || release != null),
            showRefresh = !busy && release != null,
            refreshEnabled = !checking && permissionKey == null,
        )
    }
}

internal data class UpdatePresentation(
    val release: AppUpdateManifest?,
    val downloaded: Boolean,
    val primaryLabel: Int,
    val feedback: Int?,
    val percent: Int?,
    val downloading: Boolean,
    val busy: Boolean,
    val primaryEnabled: Boolean,
    val showRefresh: Boolean,
    val refreshEnabled: Boolean,
)
