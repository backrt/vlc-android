package org.videolan.television.metadata

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.text.Normalizer
import java.util.Locale
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

enum class PosterSearchStatus { Success, Empty, RateLimited, Unauthorized, WifiRequired, Unavailable, InvalidConfiguration }

data class PosterSearchAttempt(
    val status: PosterSearchStatus,
    val httpCode: Int? = null,
    val retryAfterSeconds: Long? = null,
)

data class PosterSearchResult(
    val candidates: List<PosterCandidate>,
    val attempts: Map<PosterSource, PosterSearchAttempt>,
)

internal data class AutomaticPosterMatch(
    val tmdb: PosterMetadata = PosterMetadata(),
    val itunes: PosterMetadata = PosterMetadata(),
    val posters: List<PosterImage> = emptyList(),
    val backdrops: List<PosterImage> = emptyList(),
    val attempts: Map<PosterSource, PosterSearchAttempt> = emptyMap(),
)

internal interface PosterOnlineSource {
    suspend fun search(query: String, year: Int?, isTv: Boolean, config: PosterScraperConfig): PosterSearchResult
    suspend fun match(
        identity: ParsedIdentity, config: PosterScraperConfig, posterAvailable: suspend (PosterImage) -> Boolean,
    ): AutomaticPosterMatch
    suspend fun enrich(candidate: PosterCandidate, identity: ParsedIdentity?, config: PosterScraperConfig): PosterCandidate
}

internal class OnlinePosterScraper(
    private val http: PosterHttpTransport,
    private val clock: () -> Long = System::currentTimeMillis,
) : PosterOnlineSource {
    private val rateLimitDeadlines = java.util.concurrent.ConcurrentHashMap<String, Long>()

    override suspend fun search(query: String, year: Int?, isTv: Boolean, config: PosterScraperConfig): PosterSearchResult {
        val term = query.trim().take(240)
        if (term.isBlank()) return PosterSearchResult(emptyList(), emptyMap())
        val candidates = mutableListOf<PosterCandidate>()
        val attempts = linkedMapOf<PosterSource, PosterSearchAttempt>()
        if (config.credentials.configured) {
            val tmdb = Tmdb(config)
            // Manual search deliberately leaves the year unfiltered so that conflicting candidates remain visible.
            candidates += tmdb.search(term, isTv, "zh-CN")
            candidates += tmdb.search(term, isTv, "en-US")
            attempts[PosterSource.TMDB] = tmdb.attempt
        }
        if (!isTv) for ((country, source) in stores) {
            val (matches, attempt) = itunes(term, country, source, config)
            candidates += matches
            attempts[source] = attempt
            if (attempt.status == PosterSearchStatus.WifiRequired || attempt.status == PosterSearchStatus.RateLimited) break
        }
        val distinct = candidates.distinctBy { it.source to it.id }
        return PosterSearchResult(if (year == null) distinct else distinct.sortedByDescending {
            it.metadata.year == year
        }, attempts)
    }

    override suspend fun match(
        identity: ParsedIdentity, config: PosterScraperConfig, posterAvailable: suspend (PosterImage) -> Boolean,
    ): AutomaticPosterMatch {
        val attempts = linkedMapOf<PosterSource, PosterSearchAttempt>()
        val titles = (listOf(identity.title) + identity.aliases).map { it.trim().take(240) }
            .filter { it.isNotBlank() }.distinct().take(3)
        var tmdb = PosterMetadata()
        if (config.credentials.configured) {
            val service = Tmdb(config)
            val explicit = identity.tmdb?.let { service.byId(it, identity.isTv, identity) }
                ?: identity.imdb?.let { service.byImdb(it, identity) }
            if (explicit != null && !yearConflict(identity.year, explicit.metadata.year)) {
                tmdb = explicit.metadata
            } else if (identity.imdb == null && identity.tmdb == null) {
                for (language in languages) {
                    if (tmdb.title != null || service.blocked) break
                    val results = titles.flatMap { service.search(it, identity.isTv, language) }
                    val best = confident(results.distinctBy { it.id }, identity)
                    if (best != null) {
                        val full = service.enrich(best, identity).metadata
                        if (!yearConflict(identity.year, full.year)) tmdb = full
                    }
                }
            }
            attempts[PosterSource.TMDB] = service.attempt
        }
        var itunes = PosterMetadata()
        val posters = mutableListOf<PosterImage>()
        tmdb.poster?.let(posters::add)
        val needsFallback = tmdb.poster?.let { posterAvailable(it) } != true || tmdb.synopsis == null || tmdb.genres.isEmpty() || tmdb.year == null
        if (!identity.isTv && needsFallback) {
            for ((country, source) in stores) {
                var stop = false
                val candidates = mutableListOf<PosterCandidate>()
                for (title in titles) {
                    val (matches, attempt) = itunes(title, country, source, config)
                    candidates += matches
                    val prior = attempts[source]
                    if (prior?.status != PosterSearchStatus.Success || attempt.status != PosterSearchStatus.Empty) {
                        attempts[source] = attempt
                    }
                    stop = attempt.status == PosterSearchStatus.WifiRequired || attempt.status == PosterSearchStatus.RateLimited
                    if (stop) break
                }
                val best = confident(candidates.distinctBy { it.id }, identity)
                if (best != null) {
                    itunes = itunes.fillFrom(best.metadata)
                    best.metadata.poster?.let(posters::add)
                    if (best.metadata.poster?.let { posterAvailable(it) } == true && itunes.synopsis != null && itunes.genres.isNotEmpty() &&
                        itunes.year != null) break
                }
                if (stop) break
            }
        }
        return AutomaticPosterMatch(tmdb, itunes, posters.distinct(), listOfNotNull(tmdb.backdrop), attempts)
    }

    override suspend fun enrich(candidate: PosterCandidate, identity: ParsedIdentity?, config: PosterScraperConfig) =
        if (candidate.source == PosterSource.TMDB && config.credentials.configured) Tmdb(config).enrich(candidate, identity)
        else candidate

    private suspend fun itunes(
        query: String, country: String, source: PosterSource, config: PosterScraperConfig,
    ): Pair<List<PosterCandidate>, PosterSearchAttempt> {
        val url = itunesBase.newBuilder().addQueryParameter("media", "movie").addQueryParameter("entity", "movie")
            .addQueryParameter("country", country).addQueryParameter("term", query).addQueryParameter("limit", "8").build()
        val response = json(PosterHttpRequest(url, config.settings.wifiOnly))
        val results = response.body?.objects("results").orEmpty().mapNotNull { entry ->
            val id = entry.string("trackId") ?: return@mapNotNull null
            val title = entry.string("trackName") ?: return@mapNotNull null
            val original = entry.string("artworkUrl100")?.let(::posterImageUrl)
            val large = original?.newBuilder()?.encodedPath(
                original.encodedPath.replace("100x100bb", "600x900bb"),
            )?.build()?.takeUnless { it == original }
            PosterCandidate(source, id, false, PosterMetadata(
                title = title, year = entry.year("releaseDate"), genres = listOfNotNull(entry.string("primaryGenreName")),
                synopsis = entry.string("longDescription") ?: entry.string("shortDescription"),
                poster = original?.let { if (large == null) PosterImage(it.toString(), fallbackLocation = it.toString())
                    else PosterImage(large.toString(), fallbackLocation = it.toString()) },
            ))
        }
        return results to response.attempt.withResults(results.isNotEmpty())
    }

    private inner class Tmdb(private val config: PosterScraperConfig) {
        private val api = posterHttpsBase(config.settings.tmdbApiBase)
        private val images = posterHttpsBase(config.settings.tmdbImageBase)
        var attempt = PosterSearchAttempt(PosterSearchStatus.Empty)
            private set
        val blocked: Boolean get() = attempt.status in setOf(PosterSearchStatus.RateLimited,
            PosterSearchStatus.Unauthorized, PosterSearchStatus.WifiRequired, PosterSearchStatus.InvalidConfiguration)

        suspend fun search(query: String, isTv: Boolean, language: String): List<PosterCandidate> {
            val body = get(listOf("search", kind(isTv)), language, listOf("query" to query, "include_adult" to "false"))
            val results = body?.objects("results").orEmpty().mapNotNull { candidate(it, isTv) }
            if (body != null && attempt.status != PosterSearchStatus.Success) attempt = attempt.withResults(results.isNotEmpty())
            return results
        }

        suspend fun byImdb(id: String, identity: ParsedIdentity): PosterCandidate? {
            val body = get(listOf("find", id), "zh-CN", listOf("external_source" to "imdb_id"))
            val candidates = body?.objects(if (identity.isTv) "tv_results" else "movie_results").orEmpty()
            val entry = candidates.singleOrNull()?.let { candidate(it, identity.isTv) } ?: return null
            return enrich(entry.copy(metadata = entry.metadata.copy(imdbId = id)), identity)
        }

        suspend fun byId(id: Int, isTv: Boolean, identity: ParsedIdentity): PosterCandidate? {
            val entry = detail(id.toString(), isTv, "zh-CN") ?: detail(id.toString(), isTv, "en-US") ?: return null
            val initial = candidate(entry, isTv) ?: return null
            return enrich(initial, identity, entry)
        }

        suspend fun enrich(candidate: PosterCandidate, identity: ParsedIdentity?, first: JsonObject? = null): PosterCandidate {
            val zh = first ?: detail(candidate.id, candidate.isTv, "zh-CN")
            var metadata = zh?.let { metadata(it, candidate.isTv) } ?: PosterMetadata()
            if (metadata.title == null || metadata.synopsis == null || metadata.poster == null || metadata.backdrop == null ||
                metadata.genres.isEmpty() || metadata.originalTitle == null || metadata.year == null ||
                metadata.rating == null || metadata.imdbId == null) {
                detail(candidate.id, candidate.isTv, "en-US")?.let { metadata = metadata.fillFrom(metadata(it, candidate.isTv)) }
            }
            metadata = metadata.fillFrom(candidate.metadata)
            if (candidate.isTv && identity?.season != null) {
                val path = listOf("tv", candidate.id, "season", identity.season.toString())
                fun episode(body: JsonObject?) = body?.objects("episodes")
                    ?.firstOrNull { it.integer("episode_number") == identity.episode }
                val chinese = episode(get(path, "zh-CN"))
                val english = if (chinese?.string("overview") == null || chinese.string("name") == null ||
                    chinese.string("still_path") == null) episode(get(path, "en-US")) else null
                metadata = metadata.copy(
                    synopsis = chinese?.string("overview") ?: english?.string("overview") ?: metadata.synopsis,
                    episodeTitle = chinese?.string("name") ?: english?.string("name"),
                    season = identity.season,
                    episode = identity.episode,
                    backdrop = image(chinese?.string("still_path") ?: english?.string("still_path"), "w1280")
                        ?: metadata.backdrop,
                )
            } else if (candidate.isTv && identity?.episode != null) {
                metadata = metadata.copy(episode = identity.episode)
            }
            return candidate.copy(metadata = metadata)
        }

        private suspend fun detail(id: String, isTv: Boolean, language: String) =
            get(listOf(kind(isTv), id), language, listOf("append_to_response" to "external_ids"))

        private suspend fun get(path: List<String>, language: String, query: List<Pair<String, String>> = emptyList()): JsonObject? {
            if (blocked) return null
            if (api == null || images == null || !config.credentials.authorizedFor(api)) {
                attempt = PosterSearchAttempt(PosterSearchStatus.InvalidConfiguration)
                return null
            }
            val basePath = if (api.pathSegments.lastOrNull { it.isNotBlank() } == "3") path else listOf("3") + path
            val builder = api.posterPath(*basePath.toTypedArray()).newBuilder().addQueryParameter("language", language)
            query.forEach { (name, value) -> builder.addQueryParameter(name, value) }
            val token = config.credentials.bearer
            if (token == null) config.credentials.apiKey?.let { builder.addQueryParameter("api_key", it) }
            val response = json(PosterHttpRequest(builder.build(), config.settings.wifiOnly,
                if (token == null) emptyMap() else mapOf("Authorization" to "Bearer $token")))
            // The transport does not follow redirects. No TMDB credential can cross the configured origin.
            if (response.attempt.status != PosterSearchStatus.Success) attempt = response.attempt
            if (response.body != null && response.body["results"] == null &&
                (response.body.integer("id") != null || path.first() == "find")) attempt = response.attempt
            return response.body
        }

        private fun candidate(entry: JsonObject, isTv: Boolean): PosterCandidate? {
            val id = entry.integer("id")?.takeIf { it > 0 } ?: return null
            val data = metadata(entry, isTv)
            if (data.title == null && data.originalTitle == null) return null
            return PosterCandidate(PosterSource.TMDB, id.toString(), isTv, data)
        }

        private fun metadata(entry: JsonObject, tv: Boolean): PosterMetadata = PosterMetadata(
            title = entry.string(if (tv) "name" else "title"),
            originalTitle = entry.string(if (tv) "original_name" else "original_title"),
            year = entry.year(if (tv) "first_air_date" else "release_date"),
            rating = entry.string("vote_average")?.toFloatOrNull()?.takeIf { it > 0 && it <= 10 },
            genres = entry.objects("genres").mapNotNull { it.string("name") },
            synopsis = entry.string("overview"),
            imdbId = entry.string("imdb_id") ?: (entry["external_ids"] as? JsonObject)?.string("imdb_id"),
            tmdbId = entry.integer("id"),
            poster = image(entry.string("poster_path"), "w500"),
            backdrop = image(entry.string("backdrop_path"), "w1280"),
        )

        private fun image(path: String?, size: String): PosterImage? {
            val name = path?.takeIf { it.startsWith('/') }?.removePrefix("/") ?: return null
            if (!imageName.matches(name)) return null
            return images?.posterPath(size, name)?.let { PosterImage(it.toString()) }
        }
    }

    private data class JsonResponse(val body: JsonObject?, val attempt: PosterSearchAttempt)

    private suspend fun json(request: PosterHttpRequest): JsonResponse {
        val origin = "${request.url.host}:${request.url.port}"
        val remaining = (rateLimitDeadlines[origin] ?: 0L) - clock()
        if (remaining > 0) return JsonResponse(null,
            PosterSearchAttempt(PosterSearchStatus.RateLimited, 429, (remaining + 999) / 1000))
        val bytes = ByteArrayOutputStream()
        val response = try {
            http.get(request) { it.copyPosterBytes(bytes, 2 * 1024 * 1024) }
        } catch (_: PosterNetworkRestricted) {
            return JsonResponse(null, PosterSearchAttempt(PosterSearchStatus.WifiRequired))
        } catch (_: IOException) {
            return JsonResponse(null, PosterSearchAttempt(PosterSearchStatus.Unavailable))
        }
        kotlin.coroutines.coroutineContext.ensureActive()
        val status = when (response.code) {
            in 200..299 -> PosterSearchStatus.Success
            401, 403 -> PosterSearchStatus.Unauthorized
            404 -> PosterSearchStatus.Empty
            429 -> PosterSearchStatus.RateLimited
            else -> PosterSearchStatus.Unavailable
        }
        val attempt = PosterSearchAttempt(status, response.code, retrySeconds(response.retryAfter))
        if (status == PosterSearchStatus.RateLimited) {
            rateLimitDeadlines[origin] = clock() + (attempt.retryAfterSeconds ?: 120L).coerceIn(1, 604_800) * 1000
        }
        if (status != PosterSearchStatus.Success) return JsonResponse(null, attempt)
        val body = try {
            Json.parseToJsonElement(bytes.toString("UTF-8")) as? JsonObject
        } catch (_: SerializationException) {
            null
        }
        return JsonResponse(body, if (body == null) attempt.copy(status = PosterSearchStatus.Unavailable) else attempt)
    }

    private fun retrySeconds(value: String?): Long? {
        value ?: return null
        value.toLongOrNull()?.let { return it.coerceAtLeast(0) }
        val date = java.text.SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss zzz", Locale.US).apply { isLenient = false }
        val time = date.parse(value, java.text.ParsePosition(0)) ?: return null
        return ((time.time - System.currentTimeMillis()) / 1000).coerceAtLeast(0)
    }

    private fun confident(candidates: List<PosterCandidate>, identity: ParsedIdentity): PosterCandidate? {
        val wanted = (listOf(identity.title) + identity.aliases).map(::matchTitle).filter(String::isNotEmpty).toSet()
        val scored = candidates.mapNotNull { candidate ->
            val data = candidate.metadata
            if (candidate.isTv != identity.isTv || yearConflict(identity.year, data.year)) return@mapNotNull null
            val names = listOfNotNull(data.title, data.originalTitle).map(::matchTitle)
            if (names.none(wanted::contains)) return@mapNotNull null
            // Very short or purely numeric titles need an exact year to be distinguishable.
            val strongTitle = names.any { it in wanted && it.length >= 2 && it.any(Char::isLetter) }
            if (!strongTitle && (identity.year == null || identity.year != data.year)) return@mapNotNull null
            val score = when {
                identity.year != null && identity.year == data.year -> 100
                identity.year != null && data.year != null -> 90
                identity.year == null && data.year != null -> 80
                else -> 0
            }
            (score to candidate).takeIf { score >= 80 }
        }.sortedByDescending { it.first }
        val best = scored.firstOrNull() ?: return null
        return best.second.takeIf { scored.getOrNull(1)?.let { best.first - it.first >= 10 } != false }
    }

    companion object {
        private val languages = listOf("zh-CN", "en-US")
        private val stores = listOf("tw" to PosterSource.ITUNES_TW, "hk" to PosterSource.ITUNES_HK,
            "us" to PosterSource.ITUNES_US)
        private val itunesBase = "https://itunes.apple.com/search".toHttpUrl()
        private val imageName = Regex("[A-Za-z0-9_.-]+\\.(?:jpe?g|png|webp)", RegexOption.IGNORE_CASE)
        // Unicode 13.0.0 letter and number categories, including supplementary code points.
        private const val titleLettersAndNumbers =
            "0-9A-Za-z\u00AA\u00B2-\u00B3\u00B5\u00B9-\u00BA\u00BC-\u00BE\u00C0-\u00D6\u00D8-\u00F6\u00F8-\u02C1" +
            "\u02C6-\u02D1\u02E0-\u02E4\u02EC\u02EE\u0370-\u0374\u0376-\u0377\u037A-\u037D\u037F\u0386\u0388-\u038A" +
            "\u038C\u038E-\u03A1\u03A3-\u03F5\u03F7-\u0481\u048A-\u052F\u0531-\u0556\u0559\u0560-\u0588" +
            "\u05D0-\u05EA\u05EF-\u05F2\u0620-\u064A\u0660-\u0669\u066E-\u066F\u0671-\u06D3\u06D5\u06E5-\u06E6" +
            "\u06EE-\u06FC\u06FF\u0710\u0712-\u072F\u074D-\u07A5\u07B1\u07C0-\u07EA\u07F4-\u07F5\u07FA\u0800-\u0815" +
            "\u081A\u0824\u0828\u0840-\u0858\u0860-\u086A\u08A0-\u08B4\u08B6-\u08C7\u0904-\u0939\u093D\u0950" +
            "\u0958-\u0961\u0966-\u096F\u0971-\u0980\u0985-\u098C\u098F-\u0990\u0993-\u09A8\u09AA-\u09B0\u09B2" +
            "\u09B6-\u09B9\u09BD\u09CE\u09DC-\u09DD\u09DF-\u09E1\u09E6-\u09F1\u09F4-\u09F9\u09FC\u0A05-\u0A0A" +
            "\u0A0F-\u0A10\u0A13-\u0A28\u0A2A-\u0A30\u0A32-\u0A33\u0A35-\u0A36\u0A38-\u0A39\u0A59-\u0A5C\u0A5E" +
            "\u0A66-\u0A6F\u0A72-\u0A74\u0A85-\u0A8D\u0A8F-\u0A91\u0A93-\u0AA8\u0AAA-\u0AB0\u0AB2-\u0AB3" +
            "\u0AB5-\u0AB9\u0ABD\u0AD0\u0AE0-\u0AE1\u0AE6-\u0AEF\u0AF9\u0B05-\u0B0C\u0B0F-\u0B10\u0B13-\u0B28" +
            "\u0B2A-\u0B30\u0B32-\u0B33\u0B35-\u0B39\u0B3D\u0B5C-\u0B5D\u0B5F-\u0B61\u0B66-\u0B6F\u0B71-\u0B77" +
            "\u0B83\u0B85-\u0B8A\u0B8E-\u0B90\u0B92-\u0B95\u0B99-\u0B9A\u0B9C\u0B9E-\u0B9F\u0BA3-\u0BA4" +
            "\u0BA8-\u0BAA\u0BAE-\u0BB9\u0BD0\u0BE6-\u0BF2\u0C05-\u0C0C\u0C0E-\u0C10\u0C12-\u0C28\u0C2A-\u0C39" +
            "\u0C3D\u0C58-\u0C5A\u0C60-\u0C61\u0C66-\u0C6F\u0C78-\u0C7E\u0C80\u0C85-\u0C8C\u0C8E-\u0C90" +
            "\u0C92-\u0CA8\u0CAA-\u0CB3\u0CB5-\u0CB9\u0CBD\u0CDE\u0CE0-\u0CE1\u0CE6-\u0CEF\u0CF1-\u0CF2" +
            "\u0D04-\u0D0C\u0D0E-\u0D10\u0D12-\u0D3A\u0D3D\u0D4E\u0D54-\u0D56\u0D58-\u0D61\u0D66-\u0D78" +
            "\u0D7A-\u0D7F\u0D85-\u0D96\u0D9A-\u0DB1\u0DB3-\u0DBB\u0DBD\u0DC0-\u0DC6\u0DE6-\u0DEF\u0E01-\u0E30" +
            "\u0E32-\u0E33\u0E40-\u0E46\u0E50-\u0E59\u0E81-\u0E82\u0E84\u0E86-\u0E8A\u0E8C-\u0EA3\u0EA5" +
            "\u0EA7-\u0EB0\u0EB2-\u0EB3\u0EBD\u0EC0-\u0EC4\u0EC6\u0ED0-\u0ED9\u0EDC-\u0EDF\u0F00\u0F20-\u0F33" +
            "\u0F40-\u0F47\u0F49-\u0F6C\u0F88-\u0F8C\u1000-\u102A\u103F-\u1049\u1050-\u1055\u105A-\u105D\u1061" +
            "\u1065-\u1066\u106E-\u1070\u1075-\u1081\u108E\u1090-\u1099\u10A0-\u10C5\u10C7\u10CD\u10D0-\u10FA" +
            "\u10FC-\u1248\u124A-\u124D\u1250-\u1256\u1258\u125A-\u125D\u1260-\u1288\u128A-\u128D\u1290-\u12B0" +
            "\u12B2-\u12B5\u12B8-\u12BE\u12C0\u12C2-\u12C5\u12C8-\u12D6\u12D8-\u1310\u1312-\u1315\u1318-\u135A" +
            "\u1369-\u137C\u1380-\u138F\u13A0-\u13F5\u13F8-\u13FD\u1401-\u166C\u166F-\u167F\u1681-\u169A" +
            "\u16A0-\u16EA\u16EE-\u16F8\u1700-\u170C\u170E-\u1711\u1720-\u1731\u1740-\u1751\u1760-\u176C" +
            "\u176E-\u1770\u1780-\u17B3\u17D7\u17DC\u17E0-\u17E9\u17F0-\u17F9\u1810-\u1819\u1820-\u1878" +
            "\u1880-\u1884\u1887-\u18A8\u18AA\u18B0-\u18F5\u1900-\u191E\u1946-\u196D\u1970-\u1974\u1980-\u19AB" +
            "\u19B0-\u19C9\u19D0-\u19DA\u1A00-\u1A16\u1A20-\u1A54\u1A80-\u1A89\u1A90-\u1A99\u1AA7\u1B05-\u1B33" +
            "\u1B45-\u1B4B\u1B50-\u1B59\u1B83-\u1BA0\u1BAE-\u1BE5\u1C00-\u1C23\u1C40-\u1C49\u1C4D-\u1C7D" +
            "\u1C80-\u1C88\u1C90-\u1CBA\u1CBD-\u1CBF\u1CE9-\u1CEC\u1CEE-\u1CF3\u1CF5-\u1CF6\u1CFA\u1D00-\u1DBF" +
            "\u1E00-\u1F15\u1F18-\u1F1D\u1F20-\u1F45\u1F48-\u1F4D\u1F50-\u1F57\u1F59\u1F5B\u1F5D\u1F5F-\u1F7D" +
            "\u1F80-\u1FB4\u1FB6-\u1FBC\u1FBE\u1FC2-\u1FC4\u1FC6-\u1FCC\u1FD0-\u1FD3\u1FD6-\u1FDB\u1FE0-\u1FEC" +
            "\u1FF2-\u1FF4\u1FF6-\u1FFC\u2070-\u2071\u2074-\u2079\u207F-\u2089\u2090-\u209C\u2102\u2107" +
            "\u210A-\u2113\u2115\u2119-\u211D\u2124\u2126\u2128\u212A-\u212D\u212F-\u2139\u213C-\u213F\u2145-\u2149" +
            "\u214E\u2150-\u2189\u2460-\u249B\u24EA-\u24FF\u2776-\u2793\u2C00-\u2C2E\u2C30-\u2C5E\u2C60-\u2CE4" +
            "\u2CEB-\u2CEE\u2CF2-\u2CF3\u2CFD\u2D00-\u2D25\u2D27\u2D2D\u2D30-\u2D67\u2D6F\u2D80-\u2D96\u2DA0-\u2DA6" +
            "\u2DA8-\u2DAE\u2DB0-\u2DB6\u2DB8-\u2DBE\u2DC0-\u2DC6\u2DC8-\u2DCE\u2DD0-\u2DD6\u2DD8-\u2DDE\u2E2F" +
            "\u3005-\u3007\u3021-\u3029\u3031-\u3035\u3038-\u303C\u3041-\u3096\u309D-\u309F\u30A1-\u30FA" +
            "\u30FC-\u30FF\u3105-\u312F\u3131-\u318E\u3192-\u3195\u31A0-\u31BF\u31F0-\u31FF\u3220-\u3229" +
            "\u3248-\u324F\u3251-\u325F\u3280-\u3289\u32B1-\u32BF\u3400-\u4DBF\u4E00-\u9FFC\uA000-\uA48C" +
            "\uA4D0-\uA4FD\uA500-\uA60C\uA610-\uA62B\uA640-\uA66E\uA67F-\uA69D\uA6A0-\uA6EF\uA717-\uA71F" +
            "\uA722-\uA788\uA78B-\uA7BF\uA7C2-\uA7CA\uA7F5-\uA801\uA803-\uA805\uA807-\uA80A\uA80C-\uA822" +
            "\uA830-\uA835\uA840-\uA873\uA882-\uA8B3\uA8D0-\uA8D9\uA8F2-\uA8F7\uA8FB\uA8FD-\uA8FE\uA900-\uA925" +
            "\uA930-\uA946\uA960-\uA97C\uA984-\uA9B2\uA9CF-\uA9D9\uA9E0-\uA9E4\uA9E6-\uA9FE\uAA00-\uAA28" +
            "\uAA40-\uAA42\uAA44-\uAA4B\uAA50-\uAA59\uAA60-\uAA76\uAA7A\uAA7E-\uAAAF\uAAB1\uAAB5-\uAAB6" +
            "\uAAB9-\uAABD\uAAC0\uAAC2\uAADB-\uAADD\uAAE0-\uAAEA\uAAF2-\uAAF4\uAB01-\uAB06\uAB09-\uAB0E" +
            "\uAB11-\uAB16\uAB20-\uAB26\uAB28-\uAB2E\uAB30-\uAB5A\uAB5C-\uAB69\uAB70-\uABE2\uABF0-\uABF9" +
            "\uAC00-\uD7A3\uD7B0-\uD7C6\uD7CB-\uD7FB\uF900-\uFA6D\uFA70-\uFAD9\uFB00-\uFB06\uFB13-\uFB17\uFB1D" +
            "\uFB1F-\uFB28\uFB2A-\uFB36\uFB38-\uFB3C\uFB3E\uFB40-\uFB41\uFB43-\uFB44\uFB46-\uFBB1\uFBD3-\uFD3D" +
            "\uFD50-\uFD8F\uFD92-\uFDC7\uFDF0-\uFDFB\uFE70-\uFE74\uFE76-\uFEFC\uFF10-\uFF19\uFF21-\uFF3A" +
            "\uFF41-\uFF5A\uFF66-\uFFBE\uFFC2-\uFFC7\uFFCA-\uFFCF\uFFD2-\uFFD7\uFFDA-\uFFDC" +
            "\uD800\uDC00-\uD800\uDC0B\uD800\uDC0D-\uD800\uDC26\uD800\uDC28-\uD800\uDC3A\uD800\uDC3C-\uD800\uDC3D" +
            "\uD800\uDC3F-\uD800\uDC4D\uD800\uDC50-\uD800\uDC5D\uD800\uDC80-\uD800\uDCFA\uD800\uDD07-\uD800\uDD33" +
            "\uD800\uDD40-\uD800\uDD78\uD800\uDD8A-\uD800\uDD8B\uD800\uDE80-\uD800\uDE9C\uD800\uDEA0-\uD800\uDED0" +
            "\uD800\uDEE1-\uD800\uDEFB\uD800\uDF00-\uD800\uDF23\uD800\uDF2D-\uD800\uDF4A\uD800\uDF50-\uD800\uDF75" +
            "\uD800\uDF80-\uD800\uDF9D\uD800\uDFA0-\uD800\uDFC3\uD800\uDFC8-\uD800\uDFCF\uD800\uDFD1-\uD800\uDFD5" +
            "\uD801\uDC00-\uD801\uDC9D\uD801\uDCA0-\uD801\uDCA9\uD801\uDCB0-\uD801\uDCD3\uD801\uDCD8-\uD801\uDCFB" +
            "\uD801\uDD00-\uD801\uDD27\uD801\uDD30-\uD801\uDD63\uD801\uDE00-\uD801\uDF36\uD801\uDF40-\uD801\uDF55" +
            "\uD801\uDF60-\uD801\uDF67\uD802\uDC00-\uD802\uDC05\uD802\uDC08\uD802\uDC0A-\uD802\uDC35" +
            "\uD802\uDC37-\uD802\uDC38\uD802\uDC3C\uD802\uDC3F-\uD802\uDC55\uD802\uDC58-\uD802\uDC76" +
            "\uD802\uDC79-\uD802\uDC9E\uD802\uDCA7-\uD802\uDCAF\uD802\uDCE0-\uD802\uDCF2\uD802\uDCF4-\uD802\uDCF5" +
            "\uD802\uDCFB-\uD802\uDD1B\uD802\uDD20-\uD802\uDD39\uD802\uDD80-\uD802\uDDB7\uD802\uDDBC-\uD802\uDDCF" +
            "\uD802\uDDD2-\uD802\uDE00\uD802\uDE10-\uD802\uDE13\uD802\uDE15-\uD802\uDE17\uD802\uDE19-\uD802\uDE35" +
            "\uD802\uDE40-\uD802\uDE48\uD802\uDE60-\uD802\uDE7E\uD802\uDE80-\uD802\uDE9F\uD802\uDEC0-\uD802\uDEC7" +
            "\uD802\uDEC9-\uD802\uDEE4\uD802\uDEEB-\uD802\uDEEF\uD802\uDF00-\uD802\uDF35\uD802\uDF40-\uD802\uDF55" +
            "\uD802\uDF58-\uD802\uDF72\uD802\uDF78-\uD802\uDF91\uD802\uDFA9-\uD802\uDFAF\uD803\uDC00-\uD803\uDC48" +
            "\uD803\uDC80-\uD803\uDCB2\uD803\uDCC0-\uD803\uDCF2\uD803\uDCFA-\uD803\uDD23\uD803\uDD30-\uD803\uDD39" +
            "\uD803\uDE60-\uD803\uDE7E\uD803\uDE80-\uD803\uDEA9\uD803\uDEB0-\uD803\uDEB1\uD803\uDF00-\uD803\uDF27" +
            "\uD803\uDF30-\uD803\uDF45\uD803\uDF51-\uD803\uDF54\uD803\uDFB0-\uD803\uDFCB\uD803\uDFE0-\uD803\uDFF6" +
            "\uD804\uDC03-\uD804\uDC37\uD804\uDC52-\uD804\uDC6F\uD804\uDC83-\uD804\uDCAF\uD804\uDCD0-\uD804\uDCE8" +
            "\uD804\uDCF0-\uD804\uDCF9\uD804\uDD03-\uD804\uDD26\uD804\uDD36-\uD804\uDD3F\uD804\uDD44\uD804\uDD47" +
            "\uD804\uDD50-\uD804\uDD72\uD804\uDD76\uD804\uDD83-\uD804\uDDB2\uD804\uDDC1-\uD804\uDDC4" +
            "\uD804\uDDD0-\uD804\uDDDA\uD804\uDDDC\uD804\uDDE1-\uD804\uDDF4\uD804\uDE00-\uD804\uDE11" +
            "\uD804\uDE13-\uD804\uDE2B\uD804\uDE80-\uD804\uDE86\uD804\uDE88\uD804\uDE8A-\uD804\uDE8D" +
            "\uD804\uDE8F-\uD804\uDE9D\uD804\uDE9F-\uD804\uDEA8\uD804\uDEB0-\uD804\uDEDE\uD804\uDEF0-\uD804\uDEF9" +
            "\uD804\uDF05-\uD804\uDF0C\uD804\uDF0F-\uD804\uDF10\uD804\uDF13-\uD804\uDF28\uD804\uDF2A-\uD804\uDF30" +
            "\uD804\uDF32-\uD804\uDF33\uD804\uDF35-\uD804\uDF39\uD804\uDF3D\uD804\uDF50\uD804\uDF5D-\uD804\uDF61" +
            "\uD805\uDC00-\uD805\uDC34\uD805\uDC47-\uD805\uDC4A\uD805\uDC50-\uD805\uDC59\uD805\uDC5F-\uD805\uDC61" +
            "\uD805\uDC80-\uD805\uDCAF\uD805\uDCC4-\uD805\uDCC5\uD805\uDCC7\uD805\uDCD0-\uD805\uDCD9" +
            "\uD805\uDD80-\uD805\uDDAE\uD805\uDDD8-\uD805\uDDDB\uD805\uDE00-\uD805\uDE2F\uD805\uDE44" +
            "\uD805\uDE50-\uD805\uDE59\uD805\uDE80-\uD805\uDEAA\uD805\uDEB8\uD805\uDEC0-\uD805\uDEC9" +
            "\uD805\uDF00-\uD805\uDF1A\uD805\uDF30-\uD805\uDF3B\uD806\uDC00-\uD806\uDC2B\uD806\uDCA0-\uD806\uDCF2" +
            "\uD806\uDCFF-\uD806\uDD06\uD806\uDD09\uD806\uDD0C-\uD806\uDD13\uD806\uDD15-\uD806\uDD16" +
            "\uD806\uDD18-\uD806\uDD2F\uD806\uDD3F\uD806\uDD41\uD806\uDD50-\uD806\uDD59\uD806\uDDA0-\uD806\uDDA7" +
            "\uD806\uDDAA-\uD806\uDDD0\uD806\uDDE1\uD806\uDDE3\uD806\uDE00\uD806\uDE0B-\uD806\uDE32\uD806\uDE3A" +
            "\uD806\uDE50\uD806\uDE5C-\uD806\uDE89\uD806\uDE9D\uD806\uDEC0-\uD806\uDEF8\uD807\uDC00-\uD807\uDC08" +
            "\uD807\uDC0A-\uD807\uDC2E\uD807\uDC40\uD807\uDC50-\uD807\uDC6C\uD807\uDC72-\uD807\uDC8F" +
            "\uD807\uDD00-\uD807\uDD06\uD807\uDD08-\uD807\uDD09\uD807\uDD0B-\uD807\uDD30\uD807\uDD46" +
            "\uD807\uDD50-\uD807\uDD59\uD807\uDD60-\uD807\uDD65\uD807\uDD67-\uD807\uDD68\uD807\uDD6A-\uD807\uDD89" +
            "\uD807\uDD98\uD807\uDDA0-\uD807\uDDA9\uD807\uDEE0-\uD807\uDEF2\uD807\uDFB0\uD807\uDFC0-\uD807\uDFD4" +
            "\uD808\uDC00-\uD808\uDF99\uD809\uDC00-\uD809\uDC6E\uD809\uDC80-\uD809\uDD43\uD80C\uDC00-\uD80D\uDC2E" +
            "\uD811\uDC00-\uD811\uDE46\uD81A\uDC00-\uD81A\uDE38\uD81A\uDE40-\uD81A\uDE5E\uD81A\uDE60-\uD81A\uDE69" +
            "\uD81A\uDED0-\uD81A\uDEED\uD81A\uDF00-\uD81A\uDF2F\uD81A\uDF40-\uD81A\uDF43\uD81A\uDF50-\uD81A\uDF59" +
            "\uD81A\uDF5B-\uD81A\uDF61\uD81A\uDF63-\uD81A\uDF77\uD81A\uDF7D-\uD81A\uDF8F\uD81B\uDE40-\uD81B\uDE96" +
            "\uD81B\uDF00-\uD81B\uDF4A\uD81B\uDF50\uD81B\uDF93-\uD81B\uDF9F\uD81B\uDFE0-\uD81B\uDFE1\uD81B\uDFE3" +
            "\uD81C\uDC00-\uD821\uDFF7\uD822\uDC00-\uD823\uDCD5\uD823\uDD00-\uD823\uDD08\uD82C\uDC00-\uD82C\uDD1E" +
            "\uD82C\uDD50-\uD82C\uDD52\uD82C\uDD64-\uD82C\uDD67\uD82C\uDD70-\uD82C\uDEFB\uD82F\uDC00-\uD82F\uDC6A" +
            "\uD82F\uDC70-\uD82F\uDC7C\uD82F\uDC80-\uD82F\uDC88\uD82F\uDC90-\uD82F\uDC99\uD834\uDEE0-\uD834\uDEF3" +
            "\uD834\uDF60-\uD834\uDF78\uD835\uDC00-\uD835\uDC54\uD835\uDC56-\uD835\uDC9C\uD835\uDC9E-\uD835\uDC9F" +
            "\uD835\uDCA2\uD835\uDCA5-\uD835\uDCA6\uD835\uDCA9-\uD835\uDCAC\uD835\uDCAE-\uD835\uDCB9\uD835\uDCBB" +
            "\uD835\uDCBD-\uD835\uDCC3\uD835\uDCC5-\uD835\uDD05\uD835\uDD07-\uD835\uDD0A\uD835\uDD0D-\uD835\uDD14" +
            "\uD835\uDD16-\uD835\uDD1C\uD835\uDD1E-\uD835\uDD39\uD835\uDD3B-\uD835\uDD3E\uD835\uDD40-\uD835\uDD44" +
            "\uD835\uDD46\uD835\uDD4A-\uD835\uDD50\uD835\uDD52-\uD835\uDEA5\uD835\uDEA8-\uD835\uDEC0" +
            "\uD835\uDEC2-\uD835\uDEDA\uD835\uDEDC-\uD835\uDEFA\uD835\uDEFC-\uD835\uDF14\uD835\uDF16-\uD835\uDF34" +
            "\uD835\uDF36-\uD835\uDF4E\uD835\uDF50-\uD835\uDF6E\uD835\uDF70-\uD835\uDF88\uD835\uDF8A-\uD835\uDFA8" +
            "\uD835\uDFAA-\uD835\uDFC2\uD835\uDFC4-\uD835\uDFCB\uD835\uDFCE-\uD835\uDFFF\uD838\uDD00-\uD838\uDD2C" +
            "\uD838\uDD37-\uD838\uDD3D\uD838\uDD40-\uD838\uDD49\uD838\uDD4E\uD838\uDEC0-\uD838\uDEEB" +
            "\uD838\uDEF0-\uD838\uDEF9\uD83A\uDC00-\uD83A\uDCC4\uD83A\uDCC7-\uD83A\uDCCF\uD83A\uDD00-\uD83A\uDD43" +
            "\uD83A\uDD4B\uD83A\uDD50-\uD83A\uDD59\uD83B\uDC71-\uD83B\uDCAB\uD83B\uDCAD-\uD83B\uDCAF" +
            "\uD83B\uDCB1-\uD83B\uDCB4\uD83B\uDD01-\uD83B\uDD2D\uD83B\uDD2F-\uD83B\uDD3D\uD83B\uDE00-\uD83B\uDE03" +
            "\uD83B\uDE05-\uD83B\uDE1F\uD83B\uDE21-\uD83B\uDE22\uD83B\uDE24\uD83B\uDE27\uD83B\uDE29-\uD83B\uDE32" +
            "\uD83B\uDE34-\uD83B\uDE37\uD83B\uDE39\uD83B\uDE3B\uD83B\uDE42\uD83B\uDE47\uD83B\uDE49\uD83B\uDE4B" +
            "\uD83B\uDE4D-\uD83B\uDE4F\uD83B\uDE51-\uD83B\uDE52\uD83B\uDE54\uD83B\uDE57\uD83B\uDE59\uD83B\uDE5B" +
            "\uD83B\uDE5D\uD83B\uDE5F\uD83B\uDE61-\uD83B\uDE62\uD83B\uDE64\uD83B\uDE67-\uD83B\uDE6A" +
            "\uD83B\uDE6C-\uD83B\uDE72\uD83B\uDE74-\uD83B\uDE77\uD83B\uDE79-\uD83B\uDE7C\uD83B\uDE7E" +
            "\uD83B\uDE80-\uD83B\uDE89\uD83B\uDE8B-\uD83B\uDE9B\uD83B\uDEA1-\uD83B\uDEA3\uD83B\uDEA5-\uD83B\uDEA9" +
            "\uD83B\uDEAB-\uD83B\uDEBB\uD83C\uDD00-\uD83C\uDD0C\uD83E\uDFF0-\uD83E\uDFF9\uD840\uDC00-\uD869\uDEDD" +
            "\uD869\uDF00-\uD86D\uDF34\uD86D\uDF40-\uD86E\uDC1D\uD86E\uDC20-\uD873\uDEA1\uD873\uDEB0-\uD87A\uDFE0" +
            "\uD87E\uDC00-\uD87E\uDE1D\uD880\uDC00-\uD884\uDF4A"
        private val punctuation = Regex("[^$titleLettersAndNumbers]")
        private fun kind(isTv: Boolean) = if (isTv) "tv" else "movie"
        private fun matchTitle(title: String) = Normalizer.normalize(title, Normalizer.Form.NFKC)
            .lowercase(Locale.ROOT).replace(punctuation, "")
        private fun yearConflict(expected: Int?, actual: Int?) = expected != null && actual != null &&
            kotlin.math.abs(expected - actual) > 1
    }
}

internal fun posterImageUrl(value: String): HttpUrl? =
    value.toHttpUrlOrNull()?.takeIf {
        it.isHttps && it.username.isEmpty() && it.password.isEmpty() && it.fragment == null
    }

private fun PosterSearchAttempt.withResults(hasResults: Boolean) =
    if (status == PosterSearchStatus.Success && !hasResults) copy(status = PosterSearchStatus.Empty) else this

private fun JsonObject.objects(key: String) = (get(key) as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
private fun JsonObject.string(key: String) = (get(key) as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotEmpty)
private fun JsonObject.integer(key: String) = string(key)?.toIntOrNull()
private fun JsonObject.year(key: String) = string(key)?.take(4)?.toIntOrNull()?.takeIf { it in 1880..2099 }
