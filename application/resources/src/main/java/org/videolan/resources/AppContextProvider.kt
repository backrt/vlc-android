/*
 * ************************************************************************
 *  AppInstance.kt
 * *************************************************************************
 * Copyright © 2020 VLC authors and VideoLAN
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

package org.videolan.resources

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.res.Resources
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.videolan.tools.LocaleUtils
import org.videolan.tools.getContextWithLocale
import java.util.Locale

object AppContextProvider {
    private data class LocalizedApplication(
        val baseApplication: Application,
        val locale: String,
        val effectiveLocale: Locale,
        val context: Context,
    )

    @Volatile private var current: LocalizedApplication? = null
    private val versions = MutableStateFlow(0L)
    val localeVersions = versions.asStateFlow()
    val localeVersion get() = localeVersions.value
    val locale get() = current?.locale.orEmpty()
    val effectiveLocale: Locale get() = current?.effectiveLocale ?: Locale.getDefault()
    var currentActivity: Activity? = null

    val appContext: Context get() = current?.context ?: attachedApplication()

    // Some library hosts do not use VLCApplication. Keep the original lazy fallback for them.
    @Synchronized
    private fun attachedApplication(): Context {
        current?.let { return it.context }
        val application = Class.forName("android.app.ActivityThread")
            .getDeclaredMethod("currentApplication").invoke(null) as Application
        init(application)
        return application
    }

    val appResources: Resources get() = appContext.resources

    // Called before ContentProviders are installed, including in secondary processes.
    fun init(application: Application) {
        current = LocalizedApplication(application, "", LocaleUtils.systemLocale(), application)
    }

    @Synchronized
    fun setLocale(newLocale: String?) {
        val previous = checkNotNull(current)
        val language = newLocale.orEmpty().trim()
        val effective = LocaleUtils.getLocaleFromString(language)
        val base = previous.baseApplication
        current = LocalizedApplication(base, language, effective, base.getContextWithLocale(language))
        LocaleUtils.syncProcessLocale(effective, language.isEmpty())
        // Following the device and pinning its current language have different fallback semantics.
        if (previous.effectiveLocale != effective || previous.locale.isEmpty() != language.isEmpty()) {
            versions.value++
        }
    }

    @Synchronized
    fun updateContext() = setLocale(locale)
}
