package org.videolan.television.ui.preferences

import org.videolan.television.R
import org.videolan.television.metadata.PosterScraperSettings
import org.videolan.television.metadata.posterHttpsBase

internal object PosterSettingKey {
    const val Sidecars = "poster_local_sidecars"
    const val Online = "poster_online_automatic"
    const val WifiOnly = "poster_wifi_only"
    const val Credentials = "poster_tmdb_credentials_editor"
    const val ApiMirror = "poster_tmdb_api_base"
    const val ImageMirror = "poster_tmdb_image_base"
    const val Rescrape = "poster_action_rescrape"
    const val ClearCache = "poster_action_clear_cache"
}

internal fun posterSettingsItems(): List<SettingItem> = listOf(
    SettingItem.Header(R.string.tv_poster_group),
    SettingItem.Toggle(PosterSettingKey.Sidecars, R.string.tv_poster_sidecars, R.string.tv_poster_sidecars_summary),
    SettingItem.Toggle(PosterSettingKey.Online, R.string.tv_poster_online, R.string.tv_poster_online_summary),
    SettingItem.Toggle(PosterSettingKey.WifiOnly, R.string.tv_poster_wifi, R.string.tv_poster_wifi_summary,
        dependencyKey = PosterSettingKey.Online),
    SettingItem.Input(PosterSettingKey.Credentials, R.string.tv_poster_tmdb_credentials,
        R.string.tv_poster_tmdb_credentials_summary, inputKind = InputKind.PASSWORD),
    SettingItem.Input(PosterSettingKey.ApiMirror, R.string.tv_poster_tmdb_api, inputKind = InputKind.URL),
    SettingItem.Input(PosterSettingKey.ImageMirror, R.string.tv_poster_tmdb_images, inputKind = InputKind.URL),
    SettingItem.Action(PosterSettingKey.Rescrape, R.string.tv_poster_rescrape, R.string.tv_poster_rescrape_summary),
    SettingItem.Action(PosterSettingKey.ClearCache, R.string.tv_poster_clear_cache, R.string.tv_poster_clear_cache_summary),
)

internal fun PosterScraperSettings.posterToggle(key: String): Boolean? = when (key) {
    PosterSettingKey.Sidecars -> localSidecars
    PosterSettingKey.Online -> onlineAutomatic
    PosterSettingKey.WifiOnly -> wifiOnly
    else -> null
}

internal fun PosterScraperSettings.withPosterToggle(key: String, checked: Boolean): PosterScraperSettings = when (key) {
    PosterSettingKey.Sidecars -> copy(localSidecars = checked)
    PosterSettingKey.Online -> copy(onlineAutomatic = checked)
    PosterSettingKey.WifiOnly -> copy(wifiOnly = checked)
    else -> this
}

internal fun PosterScraperSettings.posterInputValue(key: String): String? = when (key) {
    PosterSettingKey.Credentials -> ""
    PosterSettingKey.ApiMirror -> tmdbApiBase
    PosterSettingKey.ImageMirror -> tmdbImageBase
    else -> null
}

internal fun PosterScraperSettings.withPosterMirror(key: String, value: String): PosterScraperSettings = when (key) {
    PosterSettingKey.ApiMirror -> copy(tmdbApiBase = value.trim().ifEmpty { PosterScraperSettings.DEFAULT_TMDB_API })
    PosterSettingKey.ImageMirror -> copy(tmdbImageBase = value.trim().ifEmpty { PosterScraperSettings.DEFAULT_TMDB_IMAGES })
    else -> this
}

internal fun PosterScraperSettings.posterCredentialsLabel(): Int =
    if (hasTmdbCredentials) R.string.tv_poster_tmdb_configured else R.string.tv_poster_tmdb_unconfigured

internal fun isPosterBearer(value: String) =
    value.startsWith("Bearer ", ignoreCase = true) || value.startsWith("eyJ") && value.count { it == '.' } == 2

internal fun validatePosterInput(key: String, value: String): Int? {
    val trimmed = value.trim()
    if (trimmed.isEmpty()) return null
    return when (key) {
        PosterSettingKey.ApiMirror, PosterSettingKey.ImageMirror ->
            R.string.tv_poster_https_required.takeIf { posterHttpsBase(trimmed) == null }
        PosterSettingKey.Credentials -> {
            val token = if (trimmed.startsWith("Bearer ", ignoreCase = true)) trimmed.substring(7).trim() else trimmed
            R.string.tv_poster_invalid_credentials.takeUnless {
                token.isNotEmpty() && token.length <= 2048 && token.all { it.code in 33..126 }
            }
        }
        else -> null
    }
}
