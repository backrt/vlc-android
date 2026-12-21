/*
 * ************************************************************************
 *  OnboardingScreen.kt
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

package org.videolan.television.ui.compose.composable.screens

import org.videolan.television.ui.compose.theme.CinemaIdleStroke
import org.videolan.television.ui.compose.theme.CinemaControlFocusStroke
import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.launch
import org.videolan.resources.SCHEME_PACKAGE
import org.videolan.resources.util.canReadStorage
import org.videolan.television.ui.compose.composable.components.VLCButton
import org.videolan.television.ui.compose.theme.VlcTVTheme
import org.videolan.television.ui.compose.composable.components.cinemaAtmosphere
import org.videolan.television.ui.compose.theme.CinemaCopper
import org.videolan.television.ui.compose.theme.CinemaCopperLight
import org.videolan.television.ui.compose.theme.CinemaFocusRim
import org.videolan.television.ui.compose.utils.VlcPreview
import org.videolan.tools.isCallable
import org.videolan.vlc.R as vlcR

private enum class PermissionLevel(val icon: Int, val label: Int, val description: Int) {
    NONE(vlcR.drawable.ic_perm_none, vlcR.string.permission_no_access, vlcR.string.permission_onboarding_no_perm),
    MEDIA(vlcR.drawable.ic_perm_media, vlcR.string.permission_media_title, vlcR.string.permission_onboarding_perm_media),
    ALL(vlcR.drawable.ic_perm_all, vlcR.string.permission_all_title, vlcR.string.permission_onboarding_perm_all),
}

@Composable
fun OnboardingScreen(onFinish: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(pageCount = { 3 })

    var permissionGranted by remember { mutableStateOf(canReadStorage(context)) }
    var selectedLevel by rememberSaveable { mutableStateOf(PermissionLevel.ALL) }
    var hasDeniedPermission by rememberSaveable { mutableStateOf(false) }
    var waitingForSettings by rememberSaveable { mutableStateOf(false) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        permissionGranted = canReadStorage(context)
        if (waitingForSettings && !permissionGranted) hasDeniedPermission = true
        waitingForSettings = false
    }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        permissionGranted = canReadStorage(context)
        hasDeniedPermission = !permissionGranted
    }

    LaunchedEffect(pagerState.settledPage, permissionGranted) {
        if (pagerState.settledPage == 1 && permissionGranted) {
            pagerState.animateScrollToPage(2)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .cinemaAtmosphere()
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            userScrollEnabled = false
        ) { page ->
            when (page) {
                0 -> WelcomePage(isVisible = pagerState.settledPage == 0, onNext = {
                    scope.launch {
                        val targetPage = if (permissionGranted) 2 else 1
                        pagerState.animateScrollToPage(targetPage)
                    }
                })
                1 -> PermissionsPage(
                    isVisible = pagerState.settledPage == 1,
                    permissionGranted = permissionGranted,
                    hasDeniedPermission = hasDeniedPermission,
                    selectedLevel = selectedLevel,
                    onLevelFocused = { selectedLevel = it },
                    onResetDenial = { hasDeniedPermission = false },
                    onNext = { scope.launch { pagerState.animateScrollToPage(2) } },
                    onRequestPermission = { level ->
                        val mediaPermissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            arrayOf(Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.READ_MEDIA_VIDEO)
                        } else {
                            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
                        }
                        when (level) {
                            PermissionLevel.NONE -> {
                                hasDeniedPermission = true
                            }
                            PermissionLevel.MEDIA -> launcher.launch(mediaPermissions)
                            PermissionLevel.ALL -> {
                                val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
                                    Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.fromParts(SCHEME_PACKAGE, context.packageName, null))
                                else null
                                // Many TV devices don't provide the all files access settings screen
                                if (intent?.isCallable(context) == true) {
                                    waitingForSettings = true
                                    context.startActivity(intent)
                                } else launcher.launch(mediaPermissions)
                            }
                        }
                    }
                )
                2 -> AllSetPage(pagerState.settledPage == 2, permissionGranted, onFinish)
            }
        }
    }
}

@Composable
private fun WelcomePage(isVisible: Boolean, onNext: () -> Unit) {
    OnboardingPage(
        buttonText = vlcR.string.next,
        onButtonClick = onNext,
        autofocusButton = isVisible,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Image(
                painter = painterResource(id = vlcR.drawable.ic_launcher_foreground),
                contentDescription = null,
                modifier = Modifier.size(152.dp)
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = stringResource(id = vlcR.string.welcome_title),
                style = MaterialTheme.typography.headlineLarge,
                color = Color.White
            )
            Text(
                text = stringResource(id = vlcR.string.welcome_subtitle),
                style = MaterialTheme.typography.bodyLarge,
                color = Color.White.copy(alpha = 0.7f),
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun PermissionsPage(
    isVisible: Boolean,
    permissionGranted: Boolean,
    hasDeniedPermission: Boolean,
    selectedLevel: PermissionLevel,
    onLevelFocused: (PermissionLevel) -> Unit,
    onResetDenial: () -> Unit,
    onNext: () -> Unit,
    onRequestPermission: (PermissionLevel) -> Unit,
) {
    if (hasDeniedPermission && !permissionGranted) {
        NoPermissionView(isVisible, onResetDenial, onNext)
    } else {
        PermissionSelectionView(isVisible, selectedLevel, onLevelFocused, onRequestPermission)
    }
}

@Composable
private fun PermissionSelectionView(
    isVisible: Boolean,
    selectedLevel: PermissionLevel,
    onLevelFocused: (PermissionLevel) -> Unit,
    onRequestPermission: (PermissionLevel) -> Unit,
) {
    val options = PermissionLevel.entries
    val optionFocus = remember { options.associateWith { FocusRequester() } }
    val nextFocus = remember { FocusRequester() }

    LaunchedEffect(isVisible) {
        if (isVisible) optionFocus.getValue(selectedLevel).requestFocus()
    }

    OnboardingPage(
        buttonText = vlcR.string.next,
        onButtonClick = { onRequestPermission(selectedLevel) },
        buttonModifier = Modifier.focusRequester(nextFocus).focusProperties {
            up = optionFocus.getValue(selectedLevel)
            down = FocusRequester.Cancel
        },
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = stringResource(id = vlcR.string.permission),
                style = MaterialTheme.typography.headlineLarge,
                color = Color.White
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(id = vlcR.string.permission_media),
                style = MaterialTheme.typography.bodyLarge,
                color = Color.White.copy(alpha = 0.7f),
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(20.dp))

            Row(
                modifier = Modifier.selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                options.forEachIndexed { index, level ->
                    PermissionOption(
                        level = level,
                        isSelected = selectedLevel == level,
                        onFocused = { onLevelFocused(level) },
                        onClick = { onRequestPermission(level) },
                        modifier = Modifier.focusRequester(optionFocus.getValue(level)).focusProperties {
                            start = options.getOrNull(index - 1)?.let(optionFocus::getValue) ?: FocusRequester.Cancel
                            end = options.getOrNull(index + 1)?.let(optionFocus::getValue) ?: FocusRequester.Cancel
                            up = FocusRequester.Cancel
                            down = nextFocus
                        },
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Text(
                text = stringResource(selectedLevel.description),
                style = MaterialTheme.typography.bodyMedium,
                color = CinemaCopperLight,
                textAlign = TextAlign.Center,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.heightIn(min = 44.dp),
            )
        }
    }
}

@Composable
private fun PermissionOption(
    modifier: Modifier = Modifier,
    level: PermissionLevel,
    isSelected: Boolean,
    onFocused: () -> Unit,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (isFocused || isSelected) 1.1f else 0.8f, label = "scale")
    val tint by animateColorAsState(if (isFocused || isSelected) CinemaCopperLight else Color.White, label = "tint")

    Box(
        modifier = modifier
            .scale(scale)
            .onFocusChanged {
                isFocused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .selectable(
                selected = isSelected,
                role = Role.RadioButton,
                interactionSource = null,
                indication = null,
                onClick = onClick
            )
            .padding(12.dp)
            .then(
                if (isFocused || isSelected) {
                    Modifier.border(if (isFocused) CinemaControlFocusStroke else CinemaIdleStroke,
                        if (isFocused) CinemaFocusRim else CinemaCopper, RoundedCornerShape(8.dp))
                } else Modifier
            ),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(level.icon),
            contentDescription = stringResource(level.label),
            modifier = Modifier.size(56.dp),
            colorFilter = ColorFilter.tint(tint)
        )
    }
}

@Composable
private fun NoPermissionView(isVisible: Boolean, onBackToSelection: () -> Unit, onNext: () -> Unit) {
    val askAgainFocusRequester = remember { FocusRequester() }
    val nextFocusRequester = remember { FocusRequester() }

    LaunchedEffect(isVisible) {
        if (isVisible) askAgainFocusRequester.requestFocus()
    }

    OnboardingPage(
        buttonText = vlcR.string.next,
        onButtonClick = onNext,
        buttonModifier = Modifier.focusRequester(nextFocusRequester).focusProperties {
            up = askAgainFocusRequester
            down = FocusRequester.Cancel
        },
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Image(
                painter = painterResource(id = vlcR.drawable.ic_onboarding_no_permission),
                contentDescription = null,
                modifier = Modifier.size(88.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = stringResource(id = vlcR.string.permission_not_granted),
                style = MaterialTheme.typography.headlineLarge,
                color = Color.White
            )
            Spacer(modifier = Modifier.height(16.dp))
            VLCButton(
                icon = null,
                text = vlcR.string.permission_ask_again,
                onClick = onBackToSelection,
                modifier = Modifier.focusRequester(askAgainFocusRequester).focusProperties {
                    down = nextFocusRequester
                },
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = stringResource(id = vlcR.string.permission_expanation_no_allow),
                style = MaterialTheme.typography.bodyLarge,
                color = Color.White.copy(alpha = 0.7f),
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(id = vlcR.string.permission_expanation_allow),
                style = MaterialTheme.typography.bodyLarge,
                color = Color.White.copy(alpha = 0.7f),
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun AllSetPage(isVisible: Boolean, permissionGranted: Boolean, onFinish: () -> Unit) {
    OnboardingPage(
        buttonText = vlcR.string.start_vlc,
        onButtonClick = onFinish,
        autofocusButton = isVisible,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = stringResource(id = vlcR.string.onboarding_all_set),
                style = MaterialTheme.typography.headlineLarge,
                color = Color.White
            )
            Spacer(modifier = Modifier.height(16.dp))
            val description = if (permissionGranted) {
                stringResource(id = vlcR.string.onboarding_permission_given)
            } else {
                "${stringResource(id = vlcR.string.permission_expanation_no_allow)}\n${stringResource(id = vlcR.string.permission_expanation_allow)}"
            }
            Text(
                text = description,
                style = MaterialTheme.typography.bodyLarge,
                color = Color.White.copy(alpha = 0.7f),
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * Common layout wrapper for onboarding pages to ensure consistent button placement.
 */
@Composable
private fun OnboardingPage(
    buttonText: Int,
    onButtonClick: () -> Unit,
    buttonModifier: Modifier = Modifier,
    autofocusButton: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    val dimens = VlcTVTheme.dimens
    val initialFocus = remember { FocusRequester() }
    LaunchedEffect(autofocusButton) {
        if (autofocusButton) initialFocus.requestFocus()
    }

    Column(
        Modifier.fillMaxSize().padding(
            horizontal = dimens.overscanHorizontal,
            vertical = dimens.overscanVertical,
        ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.verticalScroll(rememberScrollState()), contentAlignment = Alignment.Center, content = content)
        }
        VLCButton(
            icon = null,
            text = buttonText,
            onClick = onButtonClick,
            modifier = if (autofocusButton) buttonModifier.focusRequester(initialFocus) else buttonModifier,
        )
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun OnboardingScreenPreview() {
    VlcPreview {
        OnboardingScreen(onFinish = {})
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun WelcomePagePreview() {
    VlcPreview {
        WelcomePage(isVisible = false, onNext = {})
    }
}

@Preview(device = "id:tv_1080p")
@Composable
private fun AllSetPagePreview() {
    VlcPreview {
        AllSetPage(isVisible = true, permissionGranted = true, onFinish = {})
    }
}
