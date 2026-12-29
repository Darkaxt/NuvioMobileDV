package com.nuvio.tv.data.repository.animereviews

import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.Meta
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal sealed interface MediaExternalId {
    val cacheKey: String

    data class Kitsu(val id: Int) : MediaExternalId {
        override val cacheKey: String get() = "kitsu:$id"
    }

    data class MyAnimeList(val id: Int) : MediaExternalId {
        override val cacheKey: String get() = "mal:$id"
    }

    data class AniList(val id: Int) : MediaExternalId {
        override val cacheKey: String get() = "anilist:$id"
    }

    data class Imdb(val id: String) : MediaExternalId {
        override val cacheKey: String get() = "imdb:$id"
    }

    data class Tmdb(val id: Int) : MediaExternalId {
        override val cacheKey: String get() = "tmdb:$id"
    }
}

@Serializable
internal data class ArmEntry(
    @SerialName("anilist") val anilist: Int? = null,
    @SerialName("myanimelist") val myanimelist: Int? = null,
    @SerialName("kitsu") val kitsu: Int? = null,
    @SerialName("imdb") val imdb: String? = null,
    @SerialName("themoviedb") val themoviedb: Int? = null,
    @SerialName("media") val media: String? = null,
    @SerialName("themoviedb-season") val tmdbSeason: Int? = null
)

/** The numbers a title itself is known by; null where it has none. */
internal data class KnownIds(
    val imdb: String? = null,
    val tmdb: Int? = null,
    val kitsu: Int? = null,
    val mal: Int? = null,
    val anilist: Int? = null
) {
    /**
     * True when [entry] names another number than the title. A missing number says nothing.
     * For a lookup by a direct anime number (Kitsu, MAL, AniList), only another Kitsu, MAL or
     * AniList number drops it; IMDb and TMDB count only for lookups by IMDb or TMDB number.
     */
    fun contradicts(entry: ArmEntry, isMovie: Boolean, isDirectAnimeLookup: Boolean = false): Boolean {
        val animeContradiction =
            differs(kitsu, entry.kitsu) ||
                differs(mal, entry.myanimelist) ||
                differs(anilist, entry.anilist)
        if (isDirectAnimeLookup) return animeContradiction
        // TMDB counts films and series separately, and a season link always means the series.
        val sameTmdbKind = isMovie == (entry.tmdbSeason == null)
        return animeContradiction ||
            differs(imdb?.lowercase(), entry.imdb?.trim()?.lowercase()?.ifEmpty { null }) ||
            (sameTmdbKind && differs(tmdb, entry.themoviedb))
    }

    fun cacheKey(): String =
        "imdb=${imdb?.lowercase().orEmpty()},tmdb=${tmdb ?: ""},kitsu=${kitsu ?: ""},mal=${mal ?: ""},anilist=${anilist ?: ""}"

    private fun <T : Any> differs(own: T?, other: T?): Boolean = own != null && other != null && own != other
}

// AniList gives at most this many seasons in one answer.
private const val ANILIST_SEASONS_PER_BATCH = 25
private const val DEFAULT_ARM_RATE_LIMIT_COOLDOWN_MS = 60_000L

internal data class ResolvedAnimeIds(
    val entries: List<ArmEntry>,
    /** Set when a lookup failed on the way: the entries are usable, but may not be all. */
    val lookupError: Throwable? = null,
    val isMultiSeason: Boolean = entries.size > 1
) {
    val anilistIds: List<Int> get() = entries.mapNotNull { it.anilist }.distinct()
    val malIds: List<Int> get() = entries.mapNotNull { it.myanimelist }.distinct()
    val isEmpty: Boolean get() = anilistIds.isEmpty() && malIds.isEmpty()

    /** The seasons as AniList is asked for them, one batch after another; MAL-only seasons are batched separately with idMal_in. */
    fun aniListBatches(): List<ResolvedAnimeIds> {
        val withAniList = entries.filter { it.anilist != null }.distinctBy { it.anilist }
        val malOnly = entries.filter { it.anilist == null && it.myanimelist != null }.distinctBy { it.myanimelist }
        val aniListBatches = withAniList.chunked(ANILIST_SEASONS_PER_BATCH).map { copy(entries = it) }
        val malOnlyBatches = malOnly.chunked(ANILIST_SEASONS_PER_BATCH).map { copy(entries = it) }
        return aniListBatches + malOnlyBatches
    }

    /**
     * IMDb id from ARM that fits the title's kind, for Trakt lookup when the title only has an anime id.
     * Never uses a TMDB number from a season link.
     */
    fun traktImdbId(isMovie: Boolean): String? {
        return entries.firstOrNull { entry ->
            val imdb = entry.imdb?.trim()
            if (imdb.isNullOrBlank() || !imdb.startsWith("tt") || imdb.length < 7) return@firstOrNull false
            val entryIsMovie = entry.media.equals("MOVIE", ignoreCase = true)
            if (isMovie) entryIsMovie else !entryIsMovie
        }?.imdb?.trim()
    }

    fun fallbackSeasonLabelsByMalId(): Map<Int, String> {
        if (!isMultiSeason) return emptyMap()
        val resolvedEntries = entries
        return buildMap {
            resolvedEntries.forEachIndexed { index, entry ->
                val malId = entry.myanimelist ?: return@forEachIndexed
                val seasonNum = entry.tmdbSeason?.takeIf { it > 0 } ?: (index + 1)
                if (malId !in this) put(malId, "Season $seasonNum")
            }
        }
    }
}

private val armJson = Json { ignoreUnknownKeys = true }

internal object AnimeIdResolver {
    private val cacheMutex = Mutex()

    /** ARM's answers as they came: whether an entry fits is decided for each title. */
    private val sessionCache = mutableMapOf<String, List<ArmEntry>>()
    private var armRateLimitUntilMs: Long = 0L
    internal var nowMs: () -> Long = { System.currentTimeMillis() }

    fun isAnimeCandidate(
        meta: Meta,
        fallbackItemId: String? = null,
        fallbackItemType: String? = null
    ): Boolean {
        val rawIds = listOfNotNull(meta.id, fallbackItemId)
        for (rawId in rawIds) {
            val id = rawId.trim().lowercase()
            if (
                id.startsWith("kitsu:") ||
                id.startsWith("mal:") ||
                id.startsWith("myanimelist:") ||
                id.startsWith("anilist:")
            ) {
                return true
            }
        }
        val ext = meta.externalIds
        if (ext != null && (ext.kitsu != null || ext.mal != null || ext.anilist != null)) {
            return true
        }
        val rawTypes = listOfNotNull(meta.apiType, meta.rawType, fallbackItemType)
        if (rawTypes.any { it.trim().equals("anime", ignoreCase = true) }) return true
        return meta.genres.any { genre ->
            val g = genre.trim()
            g.equals("anime", ignoreCase = true) || g.equals("animation", ignoreCase = true)
        }
    }

    internal fun isMovieMeta(meta: Meta, fallbackItemType: String? = null): Boolean {
        if (meta.type == ContentType.MOVIE) return true
        val raw = listOfNotNull(meta.apiType, meta.rawType, fallbackItemType)
            .firstOrNull { it.isNotBlank() }
            ?.trim()
        return raw.equals("movie", ignoreCase = true)
    }

    internal fun parseExternalId(meta: Meta, fallbackItemId: String? = null): MediaExternalId? =
        parseExternalIds(meta, fallbackItemId).firstOrNull()

    /**
     * Ordered lookup candidates for ARM. Direct anime ids come first; when a title has both an IMDb id
     * and a TMDB id, IMDb is preferred and TMDB is only tried if IMDb gives nothing.
     */
    internal fun parseExternalIds(meta: Meta, fallbackItemId: String? = null): List<MediaExternalId> {
        val all = allExternalIds(meta, fallbackItemId)
        // Direct anime id is authoritative; do not mix with TMDB fallback.
        return all.filter { it.isDirectAnimeId }.ifEmpty { all }
    }

    private val MediaExternalId.isDirectAnimeId: Boolean
        get() = this is MediaExternalId.Kitsu || this is MediaExternalId.MyAnimeList || this is MediaExternalId.AniList

    /** The entry a direct AniList or MyAnimeList number stands for without any lookup. */
    private fun directEntry(externalId: MediaExternalId): ArmEntry? = when (externalId) {
        is MediaExternalId.AniList -> ArmEntry(anilist = externalId.id)
        is MediaExternalId.MyAnimeList -> ArmEntry(myanimelist = externalId.id)
        else -> null
    }

    /** What the title's own AniList or MyAnimeList number gives without asking anybody. */
    internal fun directIds(meta: Meta, fallbackItemId: String? = null): ResolvedAnimeIds =
        ResolvedAnimeIds(parseExternalIds(meta, fallbackItemId).mapNotNull(::directEntry))

    internal fun knownIds(meta: Meta, fallbackItemId: String? = null): KnownIds {
        val all = allExternalIds(meta, fallbackItemId)
        return KnownIds(
            imdb = all.firstNotNullOfOrNull { (it as? MediaExternalId.Imdb)?.id },
            tmdb = all.firstNotNullOfOrNull { (it as? MediaExternalId.Tmdb)?.id },
            kitsu = all.firstNotNullOfOrNull { (it as? MediaExternalId.Kitsu)?.id },
            mal = all.firstNotNullOfOrNull { (it as? MediaExternalId.MyAnimeList)?.id },
            anilist = all.firstNotNullOfOrNull { (it as? MediaExternalId.AniList)?.id }
        )
    }

    private fun allExternalIds(meta: Meta, fallbackItemId: String?): List<MediaExternalId> {
        val candidates = mutableListOf<MediaExternalId>()
        var tmdbCandidate: MediaExternalId.Tmdb? = null
        var imdbCandidate: MediaExternalId.Imdb? = null

        fun inspectId(raw: String?) {
            val id = raw?.trim().orEmpty()
            if (id.isEmpty()) return
            val parts = id.split(":")
            if (parts.size >= 2) {
                val prefix = parts[0].trim().lowercase()
                val rawValue = parts[1].trim()
                when (prefix) {
                    "kitsu" -> rawValue.toIntOrNull()?.let { candidates += MediaExternalId.Kitsu(it) }
                    "mal", "myanimelist" -> rawValue.toIntOrNull()?.let { candidates += MediaExternalId.MyAnimeList(it) }
                    "anilist" -> rawValue.toIntOrNull()?.let { candidates += MediaExternalId.AniList(it) }
                    "tmdb" -> if (tmdbCandidate == null) {
                        rawValue.toIntOrNull()?.let { tmdbCandidate = MediaExternalId.Tmdb(it) }
                    }
                }
            }
            if (imdbCandidate == null) {
                if (id.startsWith("tt") && id.length >= 7) {
                    imdbCandidate = MediaExternalId.Imdb(id.substringBefore(":"))
                } else {
                    for (part in parts) {
                        val trimmed = part.trim()
                        if (trimmed.startsWith("tt") && trimmed.length >= 7) {
                            imdbCandidate = MediaExternalId.Imdb(trimmed)
                            break
                        }
                    }
                }
            }
        }

        inspectId(meta.id)
        inspectId(fallbackItemId)

        val ext = meta.externalIds
        if (ext != null) {
            ext.kitsu?.toInt()?.let { candidates += MediaExternalId.Kitsu(it) }
            ext.mal?.toInt()?.let { candidates += MediaExternalId.MyAnimeList(it) }
            ext.anilist?.toInt()?.let { candidates += MediaExternalId.AniList(it) }
            if (imdbCandidate == null) {
                val extImdb = ext.imdb?.trim()
                if (!extImdb.isNullOrBlank() && extImdb.startsWith("tt") && extImdb.length >= 7) {
                    imdbCandidate = MediaExternalId.Imdb(extImdb)
                }
            }
            if (tmdbCandidate == null) {
                ext.tmdb?.toInt()?.let { tmdbCandidate = MediaExternalId.Tmdb(it) }
            }
        }

        if (imdbCandidate == null) {
            val imdb = meta.imdbId?.trim()
            if (!imdb.isNullOrBlank() && imdb.startsWith("tt") && imdb.length >= 7) {
                imdbCandidate = MediaExternalId.Imdb(imdb)
            }
        }
        imdbCandidate?.let { candidates += it }
        tmdbCandidate?.let { candidates += it }
        return candidates.distinctBy { it.cacheKey }
    }

    internal fun selectArmEntries(
        entries: List<ArmEntry>,
        isMovie: Boolean,
        externalId: MediaExternalId,
        known: KnownIds = KnownIds()
    ): List<ArmEntry> {
        val valid = entries.filter {
            (it.anilist != null || it.myanimelist != null) &&
                !known.contradicts(it, isMovie, isDirectAnimeLookup = externalId.isDirectAnimeId)
        }
        if (valid.isEmpty()) return emptyList()

        // Direct Kitsu/MAL/AniList id names one exact entry: never drop it by film/series filter.
        if (externalId.isDirectAnimeId) {
            // The answer may leave the number out that was asked for; it still counts.
            val direct = directEntry(externalId)
            return deduplicateEntries(
                valid.map {
                    it.copy(
                        anilist = it.anilist ?: direct?.anilist,
                        myanimelist = it.myanimelist ?: direct?.myanimelist
                    )
                }
            )
        }

        val filtered = when (externalId) {
            is MediaExternalId.Tmdb -> {
                if (isMovie) {
                    // TMDB season links (including season 0) belong to TV shows, never TMDB films.
                    valid.filter { entry ->
                        entry.media.equals("MOVIE", ignoreCase = true) && entry.tmdbSeason == null
                    }
                } else {
                    val seriesOnly = valid.filter { entry ->
                        entry.tmdbSeason != null && !entry.media.equals("MOVIE", ignoreCase = true)
                    }
                    preferNonSpecial(seriesOnly)
                }
            }
            is MediaExternalId.Imdb -> {
                val imdbMatched = valid.filter { entry ->
                    entry.imdb.isNullOrBlank() || entry.imdb.equals(externalId.id, ignoreCase = true)
                }
                if (isMovie) {
                    imdbMatched.filter { entry ->
                        entry.media.equals("MOVIE", ignoreCase = true) || entry.media.isNullOrBlank()
                    }
                } else {
                    val nonMovie = imdbMatched.filter { !it.media.equals("MOVIE", ignoreCase = true) }
                    preferNonSpecial(nonMovie)
                }
            }
            else -> valid
        }

        val sorted = filtered.sortedWith(compareBy(nullsLast()) { it.tmdbSeason })
        return deduplicateEntries(sorted)
    }

    private fun preferNonSpecial(entries: List<ArmEntry>): List<ArmEntry> {
        val regular = entries.filter { entry ->
            val media = entry.media?.trim()?.uppercase()
            media.isNullOrEmpty() || (media != "SPECIAL" && media != "MUSIC")
        }
        return if (regular.isNotEmpty()) regular else entries
    }

    private fun deduplicateEntries(entries: List<ArmEntry>): List<ArmEntry> {
        val seen = mutableSetOf<Pair<Int?, Int?>>()
        return entries.filter { entry -> seen.add(entry.anilist to entry.myanimelist) }
    }

    internal suspend fun resolve(
        meta: Meta,
        fallbackItemId: String? = null,
        fallbackItemType: String? = null,
        fetcher: suspend (String) -> String?
    ): ResolvedAnimeIds {
        val isMovie = isMovieMeta(meta, fallbackItemType)
        val known = knownIds(meta, fallbackItemId)
        var lastError: Throwable? = null
        for (externalId in parseExternalIds(meta, fallbackItemId)) {
            var rateLimited = false
            val entries = try {
                lookUp(externalId, fetcher)
            } catch (e: CancellationException) {
                throw e
            } catch (e: RateLimitedException) {
                lastError = e
                rateLimited = true
                emptyList()
            } catch (e: Exception) {
                lastError = e
                emptyList()
            }
            // A direct AniList/MAL id is used without ARM too. When IMDb gives nothing, TMDB is next.
            val selected = selectArmEntries(entries, isMovie, externalId, known)
                .ifEmpty { listOfNotNull(directEntry(externalId)) }
            if (selected.isNotEmpty()) return ResolvedAnimeIds(selected, lookupError = lastError)
            if (rateLimited) break
        }
        if (lastError != null) throw lastError
        return ResolvedAnimeIds(emptyList())
    }

    internal suspend fun clearCache() {
        cacheMutex.withLock {
            sessionCache.clear()
            armRateLimitUntilMs = 0L
        }
    }

    private suspend fun lookUp(externalId: MediaExternalId, fetcher: suspend (String) -> String?): List<ArmEntry> {
        cacheMutex.withLock {
            sessionCache[externalId.cacheKey]?.let { return it }
            val remainingMs = armRateLimitUntilMs - nowMs()
            if (remainingMs > 0L) {
                val remainingSec = (remainingMs + 999L) / 1000L
                throw RateLimitedException(
                    "ARM rate limit active (${remainingSec}s remaining)",
                    retryAfterSeconds = remainingSec
                )
            }
        }
        val url = when (externalId) {
            is MediaExternalId.Kitsu -> "https://arm.haglund.dev/api/v2/ids?source=kitsu&id=${externalId.id}"
            is MediaExternalId.MyAnimeList -> "https://arm.haglund.dev/api/v2/ids?source=myanimelist&id=${externalId.id}"
            is MediaExternalId.AniList -> "https://arm.haglund.dev/api/v2/ids?source=anilist&id=${externalId.id}"
            is MediaExternalId.Imdb -> "https://arm.haglund.dev/api/v2/imdb?id=${externalId.id}"
            is MediaExternalId.Tmdb -> "https://arm.haglund.dev/api/v2/themoviedb?id=${externalId.id}"
        }
        val body = try {
            fetcher(url)
        } catch (e: RateLimitedException) {
            val cooldownMs = (e.retryAfterSeconds?.takeIf { it > 0 }?.times(1000L))
                ?: DEFAULT_ARM_RATE_LIMIT_COOLDOWN_MS
            cacheMutex.withLock { armRateLimitUntilMs = nowMs() + cooldownMs }
            throw e
        }
        val entries = if (body.isNullOrBlank()) emptyList() else parseArmBody(body, externalId.isDirectAnimeId)
        // Only real answers (200 or 404/empty) are kept, never failures.
        cacheMutex.withLock { sessionCache[externalId.cacheKey] = entries }
        return entries
    }

    internal fun parseArmBody(body: String, isSingleObject: Boolean): List<ArmEntry> {
        val trimmed = body.trim()
        if (trimmed.isEmpty() || trimmed == "null" || trimmed == "[]") return emptyList()
        return if (isSingleObject && trimmed.startsWith("{")) {
            listOf(armJson.decodeFromString<ArmEntry>(trimmed))
        } else if (trimmed.startsWith("[")) {
            armJson.decodeFromString<List<ArmEntry>>(trimmed)
        } else if (trimmed.startsWith("{")) {
            listOf(armJson.decodeFromString<ArmEntry>(trimmed))
        } else {
            emptyList()
        }
    }

    internal suspend fun defaultArmFetch(httpClient: AnimeReviewsHttpClient, url: String): String? {
        val response = httpClient.request(
            method = "GET",
            url = url,
            headers = mapOf("Accept" to "application/json")
        )
        if (response.status == 404) return null
        if (response.status == 429) {
            throw RateLimitedException(
                "ARM rate limit exceeded (HTTP 429)",
                retryAfterSeconds = parseRetryAfterSeconds(response.headers)
            )
        }
        if (response.status !in 200..299) {
            throw IllegalStateException("ARM request failed with HTTP ${response.status}")
        }
        return response.body
    }
}
