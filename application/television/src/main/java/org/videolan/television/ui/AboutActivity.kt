package org.videolan.television.ui

import org.videolan.television.ui.compose.composable.components.cinemaEdgeBoundary
import org.videolan.television.ui.compose.composable.components.cinemaRowEdge
import org.videolan.television.ui.compose.composable.components.CineVaultMark
import android.content.Intent
import org.videolan.television.update.AppUpdateActivity
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Feedback
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.videolan.television.R as TvR
import org.videolan.television.ui.compose.composable.components.CinemaAction
import org.videolan.television.ui.compose.composable.components.CinemaButton
import org.videolan.television.ui.compose.composable.components.CinemaSubpageBar
import org.videolan.television.ui.compose.composable.components.CinemaSubpageInset
import org.videolan.television.ui.compose.composable.components.GlassSurface
import org.videolan.television.ui.compose.composable.components.cinemaAtmosphere
import org.videolan.television.ui.compose.theme.CinemaControlFocusStroke
import org.videolan.television.ui.compose.theme.CinemaFocusRim
import org.videolan.television.ui.compose.theme.CinemaTextMuted
import org.videolan.television.ui.compose.theme.CinemaTextPrimary
import org.videolan.television.ui.compose.theme.VlcTVTheme
import org.videolan.vlc.BuildConfig
import org.videolan.vlc.R
import org.videolan.vlc.gui.AuthorsActivity
import org.videolan.vlc.gui.FeedbackActivity
import org.videolan.vlc.gui.LibrariesActivity
import org.videolan.vlc.util.WhatsNewManager
import org.videolan.vlc.util.openLinkIfPossible

class AboutActivity : TvAutoSizeActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            VlcTVTheme(cinema = true) {
                AboutScreen()
            }
        }
    }

    @Composable
    private fun AboutScreen() {
        var dialog by rememberSaveable { mutableStateOf<AboutDocument?>(null) }
        var dismissed by remember { mutableStateOf<AboutDocument?>(null) }
        val version = remember { FocusRequester() }
        val license = remember { FocusRequester() }
        CompositionLocalProvider(LocalContentColor provides CinemaTextPrimary) {
            Column(Modifier.fillMaxSize().cinemaAtmosphere().padding(top = VlcTVTheme.dimens.overscanVertical)) {
                CinemaSubpageBar(onBack = ::finish, backDown = version) {
                    Text(stringResource(TvR.string.tv_brand_about_title), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                }
                Column(
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                        .padding(horizontal = CinemaSubpageInset, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    GlassSurface(radius = 22.dp, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            Modifier.fillMaxWidth().padding(20.dp),
                            horizontalArrangement = Arrangement.spacedBy(18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CineVaultMark(Modifier.size(64.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall)
                                Text(stringResource(R.string.welcome_subtitle), style = MaterialTheme.typography.titleSmall)
                                Text("${BuildConfig.VLC_VERSION_NAME} · ${stringResource(R.string.build_time)}", color = CinemaTextMuted)
                                Text(stringResource(R.string.about_vlc_text), style = MaterialTheme.typography.bodyMedium)
                                Text(stringResource(R.string.about_copyright), color = CinemaTextMuted, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AboutAction(TvR.string.tv_about_version, Icons.Default.Info,
                            Modifier.weight(1f).focusRequester(version), lastIndex = 1) { dialog = AboutDocument.Version }
                        AboutAction(TvR.string.tv_update_check, Icons.Default.SystemUpdate, Modifier.weight(1f),
                            index = 1, lastIndex = 1) { startActivity(Intent(this@AboutActivity, AppUpdateActivity::class.java)) }
                    }
                    AboutAction(R.string.about_license, Icons.Default.Shield, Modifier.focusRequester(license)) { dialog = AboutDocument.License }
                    AboutAction(R.string.authors, Icons.Default.People) { startActivity(Intent(this@AboutActivity, AuthorsActivity::class.java)) }
                    AboutAction(R.string.libraries, Icons.Default.Code) { startActivity(Intent(this@AboutActivity, LibrariesActivity::class.java)) }
                    AboutAction(R.string.send_feedback, Icons.Default.Feedback) { startActivity(Intent(this@AboutActivity, FeedbackActivity::class.java)) }
                    AboutAction(TvR.string.tv_brand_source, Icons.Default.Code) { openLinkIfPossible("https://code.videolan.org/videolan/vlc-android") }
                    AboutAction(TvR.string.tv_brand_project, Icons.AutoMirrored.Filled.OpenInNew) { openLinkIfPossible("https://www.videolan.org/vlc/") }
                }
            }
            dialog?.let { document ->
                fun dismiss() {
                    dismissed = document
                    dialog = null
                }
                AboutDialog(document, ::dismiss) {
                    dismiss()
                    if (document == AboutDocument.Version) WhatsNewManager.show(this@AboutActivity)
                    else openLinkIfPossible("https://www.gnu.org/licenses/old-licenses/gpl-2.0.txt")
                }
            }
            LaunchedEffect(dialog) {
                if (dialog == null) {
                    when (dismissed) {
                        AboutDocument.Version -> version.requestFocus()
                        AboutDocument.License -> license.requestFocus()
                        null -> Unit
                    }
                }
            }
        }
    }


    @Composable
    private fun AboutDialog(document: AboutDocument, onDismiss: () -> Unit, onMore: () -> Unit) {
        val release = document == AboutDocument.Version
        val body = if (release) {
            listOf(
                "${BuildConfig.VLC_VERSION_NAME} · ${stringResource(R.string.build_time)}",
                stringResource(R.string.changelog).replace("*", "•")
                    .replace(Regex("(?i)\\b(?:lib)?vlc\\b"), stringResource(TvR.string.tv_brand_engine)),
                "${stringResource(R.string.revision)} · ${stringResource(R.string.build_revision)}",
                "${stringResource(TvR.string.tv_brand_engine_build)} · ${stringResource(R.string.build_vlc_revision)}",
                "${stringResource(TvR.string.tv_brand_engine)} ${BuildConfig.LIBVLC_VERSION} · ${stringResource(R.string.build_libvlc_revision)}",
                "${stringResource(R.string.is_compiled_by)} ${stringResource(R.string.build_host)}",
            ).joinToString("\n\n")
        } else {
            var license by remember { mutableStateOf("") }
            LaunchedEffect(Unit) {
                license = withContext(Dispatchers.IO) {
                    resources.openRawResource(R.raw.vlc_license).bufferedReader().use { it.readText() }
                }
            }
            license
        }

        val page = remember { FocusRequester() }
        val close = remember { FocusRequester() }
        val scroll = rememberScrollState()
        val scope = rememberCoroutineScope()
        var reading by remember { mutableStateOf(false) }
        Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            BoxWithConstraints(Modifier.padding(horizontal = 48.dp, vertical = 24.dp)) {
                val readingHeight = (maxHeight - 120.dp).coerceIn(80.dp, 310.dp)
                GlassSurface(radius = 22.dp, modifier = Modifier.widthIn(max = 600.dp)) {
                    Column(
                        Modifier.fillMaxWidth().padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            stringResource(if (release) TvR.string.tv_about_version else R.string.about_license),
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(
                            body,
                            Modifier.fillMaxWidth().heightIn(max = readingHeight)
                                .focusRequester(page)
                                .onFocusChanged { reading = it.isFocused }
                                .cinemaEdgeBoundary().focusProperties { down = close }
                                .onPreviewKeyEvent { event ->
                                    val delta = when (event.key) {
                                        Key.DirectionUp -> -1
                                        Key.DirectionDown -> 1
                                        else -> return@onPreviewKeyEvent false
                                    }
                                    val canScroll = if (delta > 0) scroll.canScrollForward else scroll.canScrollBackward
                                    if (canScroll && event.type == KeyEventType.KeyDown) {
                                        scope.launch { scroll.animateScrollTo((scroll.value + scroll.viewportSize * delta * 3 / 4).coerceIn(0, scroll.maxValue)) }
                                        true
                                    } else false
                                }
                                .border(CinemaControlFocusStroke, if (reading) CinemaFocusRim else Color.Transparent, RoundedCornerShape(12.dp))
                                .focusable().verticalScroll(scroll).padding(12.dp),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                            CinemaAction(
                                if (release) R.string.more else R.string.official_website, null,
                                Modifier.cinemaRowEdge(0, 1, blockDown = true).focusProperties { up = page }, onClick = onMore,
                            )
                            CinemaAction(R.string.close, null, Modifier.focusRequester(close).cinemaRowEdge(1, 1, blockDown = true)
                                .focusProperties { up = page }, onClick = onDismiss)
                        }
                    }
                }
            }
            LaunchedEffect(Unit) { page.requestFocus() }
        }
    }

    private enum class AboutDocument { Version, License }
}

@Composable
private fun AboutAction(
    label: Int, icon: ImageVector, modifier: Modifier = Modifier, index: Int = 0, lastIndex: Int = 0, onClick: () -> Unit,
) {
    CinemaButton(onClick, modifier.cinemaRowEdge(index, lastIndex).fillMaxWidth().heightIn(min = 42.dp),
        radius = 14.dp, contentAlignment = Alignment.CenterStart) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, null, Modifier.size(20.dp))
            Text(stringResource(label))
        }
    }
}
