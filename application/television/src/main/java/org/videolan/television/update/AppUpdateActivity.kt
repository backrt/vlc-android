package org.videolan.television.update

import android.os.Bundle
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.videolan.television.R
import org.videolan.television.ui.TvAutoSizeActivity
import org.videolan.television.ui.compose.composable.components.CineVaultMark
import org.videolan.television.ui.compose.composable.components.CinemaButton
import org.videolan.television.ui.compose.composable.components.cinemaEdgeBoundary
import org.videolan.television.ui.compose.composable.lists.tryCinemaFocus
import org.videolan.television.ui.compose.theme.CinemaCopper
import org.videolan.television.ui.compose.theme.CinemaCopperEnd
import org.videolan.television.ui.compose.theme.CinemaCopperStart
import org.videolan.television.ui.compose.theme.CinemaFocusRim
import org.videolan.television.ui.compose.theme.CinemaTextMuted
import org.videolan.television.ui.compose.theme.CinemaTextPrimary
import org.videolan.television.ui.compose.theme.VlcTVTheme
import java.text.DateFormat
import java.util.Date

class AppUpdateActivity : TvAutoSizeActivity() {
    private enum class Operation { IDLE, RESTORE, DOWNLOAD, INSTALL }

    private lateinit var session: AppUpdateSession
    private var operation by mutableStateOf(Operation.IDLE)
    private var checking by mutableStateOf(false)
    private var progress by mutableStateOf<Int?>(null)
    private var ready by mutableStateOf<AppUpdateManifest?>(null)
    private var retryKey by mutableStateOf<String?>(null)
    private var permissionKey by mutableStateOf<String?>(null)
    private var message by mutableStateOf<Int?>(null)
    private var checkError by mutableStateOf<Int?>(null)
    private var transfer: UpdateCancel? = null
    private var resumePermissionKey: String? = null

    private val authorize = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val pending = permissionKey ?: return@registerForActivityResult
        permissionKey = null
        if (!AppInstaller.authorized(this)) {
            message = R.string.tv_update_permission
            return@registerForActivityResult
        }
        val verified = ready
        if (verified != null && AppInstaller.resumeAfterPermission(pending, verified.key, true)) install(verified)
        else restore(installKey = pending)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppUpdater.configureDebugIntent(this, intent)
        session = AppUpdater.session(this)
        permissionKey = savedInstanceState?.getString(STATE_PERMISSION_KEY)
        restore()
        if (savedInstanceState == null) refresh() else lifecycleScope.launch {
            try {
                session.initialize()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                message = error.messageResource(check = true)
            }
        }
        setContent {
            VlcTVTheme(cinema = true) { UpdatePanel() }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(STATE_PERMISSION_KEY, permissionKey)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        transfer?.cancel()
        super.onDestroy()
    }

    private fun refresh() {
        if (checking) return
        checking = true
        checkError = null
        if (operation == Operation.IDLE) message = null
        lifecycleScope.launch {
            try {
                session.refresh()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                checkError = error.messageResource(check = true)
            } finally {
                checking = false
            }
        }
    }

    private fun restore(installKey: String? = null) {
        if (operation != Operation.IDLE) {
            // Activity Result may come back before the onCreate restore has finished.
            if (installKey != null) resumePermissionKey = installKey
            return
        }
        runOperation(Operation.RESTORE, onComplete = { restored ->
            ready = restored
            val pending = installKey ?: resumePermissionKey
            resumePermissionKey = null
            if (pending != null) {
                if (restored != null && AppInstaller.resumeAfterPermission(pending, restored.key, AppInstaller.authorized(this)))
                    install(restored)
            }
        }, onError = { resumePermissionKey = null }) { session.restore(it) }
    }

    private fun download(release: AppUpdateManifest) {
        retryKey = release.key
        progress = 0
        runOperation(Operation.DOWNLOAD, onComplete = {
            ready = it
            retryKey = null
        }) { token ->
            session.download(release, token, object : DownloadProgress {
                override fun transferred(percent: Int) = updateProgress(token, percent)
                override fun verifying() = updateProgress(token, null)
            })
        }
    }

    private fun updateProgress(token: UpdateCancel, percent: Int?) {
        runOnUiThread {
            if (transfer === token && message != R.string.tv_update_cancelling) progress = percent
        }
    }

    private fun install(release: AppUpdateManifest) {
        if (!AppInstaller.authorized(this)) {
            try {
                permissionKey = release.key
                authorize.launch(AppInstaller.permissionIntent(packageName).androidIntent())
            } catch (_: RuntimeException) {
                permissionKey = null
                message = R.string.tv_update_install_failed
            }
            return
        }
        runOperation(Operation.INSTALL, onComplete = {
            try {
                AppInstaller.launch(this, session.channel, release.key)
            } catch (_: RuntimeException) {
                message = R.string.tv_update_install_failed
            }
        }, onError = {
            ready = null
            retryKey = release.key
        }) { token -> session.verifyInstaller(release, token) }
    }

    private fun <T> runOperation(
        next: Operation,
        onComplete: (T) -> Unit,
        onError: () -> Unit = {},
        work: suspend (UpdateCancel) -> T,
    ) {
        if (operation != Operation.IDLE) return
        val token = UpdateCancel()
        operation = next
        transfer = token
        message = null
        lifecycleScope.launch {
            val result = try {
                Result.success(work(token))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Result.failure(error)
            } finally {
                transfer = null
                operation = Operation.IDLE
            }
            result.fold(onComplete) {
                onError()
                message = it.messageResource()
            }
        }
    }

    private fun goBack() {
        if (operation == Operation.DOWNLOAD) {
            message = R.string.tv_update_cancelling
            transfer?.cancel()
        } else finish()
    }

    @Composable
    private fun UpdatePanel() {
        val status by session.status.collectAsStateWithLifecycle()
        val candidate = status.offer
        val downloaded = ready?.takeIf { candidate == null || candidate.artifact.versionCode <= it.artifact.versionCode }
        val release = downloaded ?: candidate
        val busy = operation != Operation.IDLE
        val primaryEnabled = !busy && permissionKey == null && (!checking || release != null)
        val showRefresh = !busy && release != null
        val requiresPermission = downloaded != null && !AppInstaller.authorized(this)
        val primary = when {
            requiresPermission -> R.string.tv_update_authorize
            downloaded != null -> R.string.tv_update_install
            candidate != null && candidate.key == retryKey -> R.string.tv_update_retry
            candidate != null -> R.string.tv_update_download
            else -> R.string.tv_update_check
        }
        val feedback = message ?: when {
            operation == Operation.DOWNLOAD && progress != null -> R.string.tv_update_downloading
            busy -> R.string.tv_update_verifying
            downloaded != null && requiresPermission -> R.string.tv_update_permission
            downloaded != null -> R.string.tv_update_ready
            checking -> R.string.tv_update_checking
            checkError != null -> checkError
            release?.required == true -> R.string.tv_update_recommended
            release != null -> null
            status.checkedAt > 0L -> R.string.tv_update_latest
            else -> null
        }
        val notes = release?.notes?.takeIf(String::isNotBlank)
        val noteScroll = remember(notes) { ScrollState(0) }
        val notesCanFocus = notes != null && (noteScroll.canScrollForward || noteScroll.canScrollBackward)
        val back = remember { FocusRequester() }
        val action = remember { FocusRequester() }
        BackHandler { goBack() }
        CompositionLocalProvider(LocalContentColor provides CinemaTextPrimary) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .68f)), contentAlignment = Alignment.Center) {
                Column(
                    Modifier.padding(horizontal = 28.dp, vertical = 16.dp).widthIn(max = 574.dp).fillMaxWidth()
                        .updateGlass().padding(horizontal = 24.dp, vertical = 19.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        CineVaultMark(Modifier.size(42.dp))
                        Column {
                            Text(stringResource(R.string.app_name), color = CinemaCopper,
                                style = MaterialTheme.typography.labelMedium, letterSpacing = 1.5.sp)
                            Text(stringResource(if (release == null) R.string.tv_update_title else R.string.tv_update_found),
                                style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        VersionPill(stringResource(R.string.tv_update_current, status.installedVersion.ifBlank {
                            org.videolan.vlc.BuildConfig.VLC_VERSION_NAME
                        }), Modifier.weight(1f, fill = false))
                        if (release != null) {
                            Text("→", color = CinemaTextMuted)
                            VersionPill(stringResource(R.string.tv_update_target, release.versionName),
                                Modifier.weight(1f, fill = false), highlighted = true)
                            Text(Formatter.formatFileSize(this@AppUpdateActivity, release.artifact.size),
                                style = MaterialTheme.typography.labelMedium, color = CinemaTextMuted, maxLines = 1)
                        }
                    }
                    if (status.checkedAt > 0 || session.mirrorEnabled) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (status.checkedAt > 0) {
                                val time = remember(status.checkedAt) {
                                    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(status.checkedAt))
                                }
                                Text(stringResource(R.string.tv_update_checked, time), color = CinemaTextMuted,
                                    style = MaterialTheme.typography.bodySmall)
                            }
                            if (session.mirrorEnabled) VersionPill(stringResource(R.string.tv_update_mirror), highlighted = true)
                        }
                    }
                    notes?.let { ReleaseNotes(it, noteScroll) }
                    val percent = progress.takeIf { operation == Operation.DOWNLOAD && message != R.string.tv_update_cancelling }
                    if (feedback != null || percent != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            feedback?.let { Text(stringResource(it), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium) }
                            percent?.let { Text(stringResource(R.string.tv_update_percent, it), style = MaterialTheme.typography.labelLarge) }
                        }
                    }
                    if (percent != null) {
                        UpdateProgress(percent)
                        Text(stringResource(R.string.tv_update_resume), color = CinemaTextMuted,
                            style = MaterialTheme.typography.bodySmall)
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        UpdateButton(
                            if (operation == Operation.DOWNLOAD) R.string.tv_update_cancel else R.string.tv_update_back,
                            Modifier.weight(1f).focusRequester(back).cinemaEdgeBoundary(blockLeft = true,
                                blockRight = !primaryEnabled && !(showRefresh && !checking && permissionKey == null),
                                blockUp = !notesCanFocus, blockDown = true),
                            onClick = ::goBack,
                        )
                        if (showRefresh) UpdateButton(R.string.tv_update_refresh,
                            Modifier.weight(1f).cinemaEdgeBoundary(blockRight = !primaryEnabled,
                                blockUp = !notesCanFocus, blockDown = true),
                            enabled = !checking && permissionKey == null, onClick = ::refresh)
                        UpdateButton(primary, Modifier.weight(1f).focusRequester(action)
                            .cinemaEdgeBoundary(blockRight = true, blockUp = !notesCanFocus, blockDown = true), enabled = primaryEnabled, primary = true) {
                            when {
                                downloaded != null -> install(downloaded)
                                candidate != null -> download(candidate)
                                else -> refresh()
                            }
                        }
                    }
                }
            }
        }
        LaunchedEffect(primaryEnabled, busy) {
            withFrameNanos { }
            if (primaryEnabled) action.tryCinemaFocus() else back.tryCinemaFocus()
        }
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

private fun Modifier.updateGlass(): Modifier {
    val shape = RoundedCornerShape(23.dp)
    return clip(shape).background(Color(0xEE140F11)).border(1.dp, CinemaFocusRim.copy(alpha = .23f), shape).drawWithCache {
        val glow = Brush.radialGradient(
            listOf(CinemaCopperStart.copy(alpha = .17f), Color.Transparent),
            center = Offset(size.width * .91f, 0f), radius = size.width * .53f,
        )
        onDrawBehind { drawRect(glow) }
    }
}

@Composable
private fun VersionPill(value: String, modifier: Modifier = Modifier, highlighted: Boolean = false) {
    val ink = if (highlighted) CinemaCopperEnd else CinemaTextPrimary
    val shape = RoundedCornerShape(50)
    Text(value, modifier.background(ink.copy(alpha = if (highlighted) .12f else .06f), shape)
        .border(1.dp, ink.copy(alpha = .20f), shape).padding(horizontal = 10.dp, vertical = 4.dp),
        color = ink, style = MaterialTheme.typography.labelMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun ReleaseNotes(text: String, scroll: ScrollState) {
    val scope = rememberCoroutineScope()
    var focused by remember { mutableStateOf(false) }
    val canScroll = scroll.canScrollBackward || scroll.canScrollForward
    val shape = RoundedCornerShape(10.dp)
    Box(Modifier.fillMaxWidth().heightIn(max = 106.dp)
        .border(1.dp, CinemaFocusRim.copy(alpha = if (focused) .75f else .12f), shape)
        .onFocusChanged { focused = it.isFocused }
        .onPreviewKeyEvent {
            if (it.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            val pixels = when {
                it.key == Key.DirectionDown && scroll.canScrollForward -> 50
                it.key == Key.DirectionUp && scroll.canScrollBackward -> -50
                else -> return@onPreviewKeyEvent false
            }
            scope.launch { scroll.animateScrollTo((scroll.value + pixels).coerceIn(0, scroll.maxValue)) }
            true
        }
        .focusable(canScroll).verticalScroll(scroll).padding(horizontal = 10.dp, vertical = 7.dp)) {
        Text(text, color = CinemaTextPrimary, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun UpdateProgress(percent: Int) {
    val shape = RoundedCornerShape(50)
    Box(Modifier.fillMaxWidth().height(6.dp).clip(shape).background(CinemaFocusRim.copy(alpha = .12f))) {
        Box(Modifier.fillMaxWidth(percent / 100f).height(6.dp).background(
            Brush.horizontalGradient(listOf(CinemaCopperStart, CinemaCopperEnd)), shape))
    }
}

@Composable
private fun UpdateButton(
    @StringRes label: Int, modifier: Modifier, enabled: Boolean = true, primary: Boolean = false, onClick: () -> Unit,
) {
    CinemaButton(onClick, modifier.heightIn(min = 40.dp), enabled = enabled, primary = primary,
        radius = 14.dp, focusStroke = 2.5.dp, solidFocus = true) {
        Text(stringResource(label), Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
