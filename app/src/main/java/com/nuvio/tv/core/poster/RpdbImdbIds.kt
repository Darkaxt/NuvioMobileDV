package com.nuvio.tv.core.poster

import com.nuvio.tv.core.tmdb.TmdbEntityBrowseData
import com.nuvio.tv.core.tmdb.TmdbService
import com.nuvio.tv.domain.model.LibraryEntry
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.WatchProgress
import com.nuvio.tv.ui.screens.home.ContinueWatchingItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeMark
import kotlin.time.TimeSource

data class RpdbTmdbTitle(val tmdbId: Int, val mediaType: String)

/**
 * Session cache of IMDb IDs for TMDB-only titles used by custom RPDB poster URLs.
 *
 * RPDB can return another show's poster when queried by TMDB ID; querying by IMDb ID returns
 * the right one, and when no IMDb ID is found or the lookup fails/times out, the normal poster
 * is kept.
 */
@Singleton
class RpdbImdbIds internal constructor(
    private val scope: CoroutineScope,
    private val time: TimeSource = TimeSource.Monotonic,
    private val lookup: suspend (RpdbTmdbTitle) -> String?,
) {
    @Inject
    constructor(tmdbService: TmdbService) : this(
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        time = TimeSource.Monotonic,
        lookup = { title -> tmdbService.tmdbToImdb(title.tmdbId, title.mediaType) },
    )

    /** Cached lookup result; a miss expires after 5 minutes in case the request failed. */
    class Answer(val imdbId: String?, private val receivedAt: TimeMark) {
        val isValid: Boolean
            get() = imdbId != null || receivedAt.elapsedNow() < 5.minutes
    }

    private val answers = MutableStateFlow<Map<RpdbTmdbTitle, Answer>>(emptyMap())
    private val requests = Semaphore(MAX_REQUESTS)

    fun known(title: RpdbTmdbTitle): Answer? = answers.value[title]?.takeIf { it.isValid }

    /**
     * Returns the IMDb ID, or null when TMDB lists none or does not answer in time.
     *
     * When [timeoutIncludesQueue] is true (waiting screens), [WAIT_LIMIT_MS] covers both waiting
     * for a concurrency slot and the request itself; a title that never got a slot is NOT stored
     * as a miss so it can be looked up on the next load.
     * When [timeoutIncludesQueue] is false (background paths), the caller waits for a slot and
     * [WAIT_LIMIT_MS] applies only to the request itself.
     */
    suspend fun find(title: RpdbTmdbTitle, timeoutIncludesQueue: Boolean = true): String? {
        known(title)?.let { return it.imdbId }
        // A blocked HTTP call cannot be cancelled, so it runs in [scope] and only the wait is limited.
        // A caller that leaves while waiting for its turn sends nothing.
        var started = false
        if (timeoutIncludesQueue) {
            withTimeoutOrNull(WAIT_LIMIT_MS) {
                requests.acquire()
                started = true
                scope.async {
                    try {
                        if (known(title) == null) {
                            store(title, runCatching { lookup(title) }.getOrNull()?.takeIf { it.isNotBlank() })
                        }
                    } finally {
                        requests.release()
                    }
                }.await()
            }
        } else {
            requests.acquire()
            started = true
            val request = scope.async {
                try {
                    if (known(title) == null) {
                        store(title, runCatching { lookup(title) }.getOrNull()?.takeIf { it.isNotBlank() })
                    }
                } finally {
                    requests.release()
                }
            }
            withTimeoutOrNull(WAIT_LIMIT_MS) { request.await() }
        }
        // Only a request that actually started and timed out counts as a miss; a title that never
        // got its turn in the queue is left uncached so it will be asked next time.
        if (started && known(title) == null) store(title, null)
        return known(title)?.imdbId
    }

    /**
     * Resolves a batch of TMDB titles in parallel for a waiting screen, capped at [WAIT_LIMIT_MS]
     * in total. Titles that never got a slot are not stored as misses.
     */
    suspend fun resolveAll(titles: Collection<RpdbTmdbTitle>): Map<RpdbTmdbTitle, String> {
        val unique = titles.distinct()
        if (unique.isEmpty()) return emptyMap()
        withTimeoutOrNull(WAIT_LIMIT_MS) {
            coroutineScope {
                unique.map { title ->
                    async { find(title, timeoutIncludesQueue = true) }
                }.awaitAll()
            }
        }
        return unique.mapNotNull { title -> known(title)?.imdbId?.let { title to it } }.toMap()
    }

    /**
     * Resolves the entire list in background batches without a queue timeout; [WAIT_LIMIT_MS]
     * applies only to each individual request. Calls [onBatch] after each non-empty batch.
     */
    suspend fun resolveInBackground(
        titles: Collection<RpdbTmdbTitle>,
        batchSize: Int = BACKGROUND_BATCH_SIZE,
        onBatch: suspend (Map<RpdbTmdbTitle, String>) -> Unit,
    ) {
        val unique = titles.distinct()
        if (unique.isEmpty()) return
        for (chunk in unique.chunked(batchSize.coerceAtLeast(1))) {
            val resolved = coroutineScope {
                chunk.map { title ->
                    async { title to find(title, timeoutIncludesQueue = false) }
                }.awaitAll()
                    .mapNotNull { (title, imdbId) -> imdbId?.let { title to it } }
                    .toMap()
            }
            if (resolved.isNotEmpty()) {
                onBatch(resolved)
            }
        }
    }

    /** Resolves the entire list in the background without a queue timeout. */
    suspend fun resolveAllInBackground(titles: Collection<RpdbTmdbTitle>): Map<RpdbTmdbTitle, String> {
        val unique = titles.distinct()
        if (unique.isEmpty()) return emptyMap()
        return coroutineScope {
            unique.map { title ->
                async { title to find(title, timeoutIncludesQueue = false) }
            }.awaitAll()
                .mapNotNull { (title, imdbId) -> imdbId?.let { title to it } }
                .toMap()
        }
    }

    /** A known IMDb ID stays: a later failed request for the same title never overwrites it. */
    private fun store(title: RpdbTmdbTitle, imdbId: String?) {
        val answer = Answer(imdbId, time.markNow())
        answers.update { if (it[title]?.imdbId != null) it else it + (title to answer) }
    }

    companion object {
        private const val MAX_REQUESTS = 8
        private const val WAIT_LIMIT_MS = 3_000L
        private const val BACKGROUND_BATCH_SIZE = 16

        fun disabled(): RpdbImdbIds = RpdbImdbIds(CoroutineScope(SupervisorJob())) { null }
    }
}

suspend fun List<MetaPreview>.withCustomPosterUrls(
    pattern: String,
    rpdbImdbIds: RpdbImdbIds,
): List<MetaPreview> {
    if (pattern.isBlank() || isEmpty()) return this
    if (!CustomPosterUrlResolver.isRpdbPattern(pattern)) return withCustomPosterUrls(pattern)
    val titles = mapNotNull { item ->
        CustomPosterUrlResolver.tmdbTitle(
            metaId = item.id,
            type = item.type.toApiString(item.rawType),
            explicitImdbId = item.imdbId,
        )
    }
    val resolved = rpdbImdbIds.resolveAll(titles)
    return withCustomPosterUrls(pattern) { resolved[it] }
}

suspend fun TmdbEntityBrowseData.withCustomPosterUrls(
    pattern: String,
    rpdbImdbIds: RpdbImdbIds,
): TmdbEntityBrowseData {
    if (pattern.isBlank()) return this
    if (!CustomPosterUrlResolver.isRpdbPattern(pattern)) return withCustomPosterUrls(pattern)
    val titles = rails.flatMap { rail ->
        rail.items.mapNotNull { item ->
            CustomPosterUrlResolver.tmdbTitle(
                metaId = item.id,
                type = item.type.toApiString(item.rawType),
                explicitImdbId = item.imdbId,
            )
        }
    }
    val resolved = rpdbImdbIds.resolveAll(titles)
    return withCustomPosterUrls(pattern) { resolved[it] }
}

@JvmName("withCustomPosterUrlsCwResolved")
suspend fun List<ContinueWatchingItem>.withCustomPosterUrls(
    pattern: String,
    rpdbImdbIds: RpdbImdbIds,
): List<ContinueWatchingItem> {
    if (pattern.isBlank() || isEmpty()) return this
    if (!CustomPosterUrlResolver.isRpdbPattern(pattern)) return withCustomPosterUrls(pattern)
    val titles = mapNotNull { item ->
        when (item) {
            is ContinueWatchingItem.InProgress -> CustomPosterUrlResolver.tmdbTitle(
                metaId = item.progress.contentId,
                type = if (item.progress.contentType.equals("movie", ignoreCase = true)) "movie" else "series",
            )
            is ContinueWatchingItem.NextUp -> CustomPosterUrlResolver.tmdbTitle(
                metaId = item.info.contentId,
                type = if (item.info.contentType.equals("movie", ignoreCase = true)) "movie" else "series",
            )
        }
    }
    val resolved = rpdbImdbIds.resolveAll(titles)
    return withCustomPosterUrls(pattern) { resolved[it] }
}

suspend fun WatchProgress.withCustomPosterArt(
    pattern: String,
    rpdbImdbIds: RpdbImdbIds,
): WatchProgress {
    if (pattern.isBlank()) return this
    if (!CustomPosterUrlResolver.isRpdbPattern(pattern)) return withCustomPosterArt(pattern)
    val type = if (contentType.equals("movie", ignoreCase = true)) "movie" else "series"
    val title = CustomPosterUrlResolver.tmdbTitle(contentId, type)
    val resolved = title?.let { rpdbImdbIds.find(it, timeoutIncludesQueue = false) }
    return withCustomPosterArt(pattern) { if (it == title) resolved else null }
}

@JvmName("withCustomPosterArtListResolved")
suspend fun List<WatchProgress>.withCustomPosterArt(
    pattern: String,
    rpdbImdbIds: RpdbImdbIds,
): List<WatchProgress> {
    if (pattern.isBlank() || isEmpty()) return this
    if (!CustomPosterUrlResolver.isRpdbPattern(pattern)) return withCustomPosterArt(pattern)
    val titles = mapNotNull { progress ->
        val type = if (progress.contentType.equals("movie", ignoreCase = true)) "movie" else "series"
        CustomPosterUrlResolver.tmdbTitle(progress.contentId, type)
    }
    val resolved = rpdbImdbIds.resolveAllInBackground(titles)
    return withCustomPosterArt(pattern) { resolved[it] }
}

fun List<LibraryEntry>.tmdbTitlesForRpdb(): List<RpdbTmdbTitle> = mapNotNull { entry ->
    val type = entry.type.let { if (it.equals("tv", ignoreCase = true)) "series" else it }
    CustomPosterUrlResolver.tmdbTitle(
        metaId = entry.id,
        type = type,
        explicitImdbId = entry.imdbId,
    )
}
