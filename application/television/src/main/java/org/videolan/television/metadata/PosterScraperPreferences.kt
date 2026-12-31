package org.videolan.television.metadata

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.videolan.tools.Settings
import java.util.UUID

data class PosterScraperSettings(
    val localSidecars: Boolean = true,
    val onlineAutomatic: Boolean = true,
    val wifiOnly: Boolean = true,
    val tmdbApiBase: String = DEFAULT_TMDB_API,
    val tmdbImageBase: String = DEFAULT_TMDB_IMAGES,
    val hasTmdbCredentials: Boolean = false,
) {
    companion object {
        const val DEFAULT_TMDB_API = "https://api.themoviedb.org"
        const val DEFAULT_TMDB_IMAGES = "https://image.tmdb.org/t/p"
    }
}

@Serializable
internal class TmdbCredentials(
    val apiKey: String? = null,
    val bearer: String? = null,
    val revision: String = "",
    val origin: String = PosterScraperSettings.DEFAULT_TMDB_API,
) {
    fun authorizedFor(api: HttpUrl?) = configured && api?.posterOrigin() == origin
    val configured: Boolean get() = !apiKey.isNullOrBlank() || !bearer.isNullOrBlank()
    override fun toString() = "TmdbCredentials(configured=$configured)"
}

internal data class PosterScraperConfig(
    val settings: PosterScraperSettings = PosterScraperSettings(),
    val credentials: TmdbCredentials = TmdbCredentials(),
) {
    // The revision is random and changes when a secret is replaced. No credential is stored with a match.
    val profile: String get() = posterHash("${settings.tmdbApiBase}\n${settings.tmdbImageBase}\n${credentials.revision}")
}

@Singleton
class PosterScraperPreferences @Inject constructor(@ApplicationContext private val context: Context) {
    private val mutex = Mutex()
    private val preferences by lazy { Settings.getInstance(context) }
    private val secret by lazy { AndroidPosterAtomicFile(File(context.noBackupFilesDir, "poster_tmdb_credentials.json")) }
    private var loadedCredentials: TmdbCredentials? = null

    suspend fun read(): PosterScraperSettings = config().settings

    suspend fun update(settings: PosterScraperSettings) {
        change { settings }
    }

    internal suspend fun change(transform: (PosterScraperSettings) -> PosterScraperSettings): PosterScraperSettings =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val current = readLocked()
                val next = transform(current.settings)
                val api = requireNotNull(posterHttpsBase(next.tmdbApiBase)).toString().trimEnd('/')
                val images = requireNotNull(posterHttpsBase(next.tmdbImageBase)).toString().trimEnd('/')
                // A mirror edit can overlap a switch click on the UI thread. Never write back
                // unchanged booleans from the earlier snapshot over the user's newer choices.
                val editor = preferences.edit()
                if (next.localSidecars != current.settings.localSidecars) editor.putBoolean("poster_local_sidecars", next.localSidecars)
                if (next.onlineAutomatic != current.settings.onlineAutomatic) editor.putBoolean("poster_online_automatic", next.onlineAutomatic)
                if (next.wifiOnly != current.settings.wifiOnly) editor.putBoolean("poster_wifi_only", next.wifiOnly)
                editor.putString("poster_tmdb_api_base", api).putString("poster_tmdb_image_base", images).apply()
                next.copy(tmdbApiBase = api, tmdbImageBase = images, hasTmdbCredentials = current.credentials.authorizedFor(posterHttpsBase(api)))
            }
        }

    suspend fun setTmdbCredentials(apiKey: String? = null, bearerToken: String? = null): Unit =
        withContext(Dispatchers.IO) {
            val token = bearerToken?.trim()?.let {
                if (it.startsWith("Bearer ", ignoreCase = true)) it.substring(7) else it
            }
            mutex.withLock {
                val origin = requireNotNull(posterHttpsBase(apiBase())).posterOrigin()
                val credentials = TmdbCredentials(credential(apiKey), credential(token), UUID.randomUUID().toString(), origin)
                secret.write(Json.encodeToString(credentials).encodeToByteArray())
                loadedCredentials = credentials
            }
        }

    internal suspend fun config(): PosterScraperConfig = withContext(Dispatchers.IO) {
        mutex.withLock { readLocked() }
    }

    private fun readLocked(): PosterScraperConfig {
        val credentials = loadedCredentials ?: (try {
            Json.decodeFromString<TmdbCredentials>(secret.read().decodeToString())
        } catch (_: java.io.IOException) {
            TmdbCredentials()
        } catch (_: SerializationException) {
            TmdbCredentials()
        }).also { loadedCredentials = it }
        return PosterScraperConfig(PosterScraperSettings(
            localSidecars = preferences.getBoolean("poster_local_sidecars", true),
            onlineAutomatic = preferences.getBoolean("poster_online_automatic", true),
            wifiOnly = preferences.getBoolean("poster_wifi_only", true),
            tmdbApiBase = apiBase(),
            tmdbImageBase = preferences.getString("poster_tmdb_image_base", null) ?: PosterScraperSettings.DEFAULT_TMDB_IMAGES,
            hasTmdbCredentials = credentials.authorizedFor(posterHttpsBase(apiBase())),
        ), credentials)
    }

    private fun apiBase() =
        preferences.getString("poster_tmdb_api_base", null) ?: PosterScraperSettings.DEFAULT_TMDB_API

    private fun credential(value: String?) = value?.trim()?.takeIf(String::isNotEmpty)?.also {
        require(it.length <= 2048 && it.all { character -> character.code in 33..126 })
    }
}

internal fun posterHttpsBase(value: String): HttpUrl? = value.trim().toHttpUrlOrNull()?.takeIf {
    it.isHttps && it.username.isEmpty() && it.password.isEmpty() && it.query == null && it.fragment == null
}

internal fun HttpUrl.posterPath(vararg segments: String): HttpUrl = newBuilder().apply {
    if (pathSegments.lastOrNull().isNullOrEmpty()) removePathSegment(pathSegments.lastIndex)
    segments.forEach { addPathSegment(it) }
}.build()

internal fun HttpUrl.posterOrigin(): String =
    newBuilder().encodedPath("/").query(null).fragment(null).build().toString().removeSuffix("/")
