package com.nuvio.tv.core.poster

import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.domain.model.WatchProgress
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.testTimeSource
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RpdbImdbIdsTest {
    private val redRiver = RpdbTmdbTitle(314054, "series")
    private val rpdbPattern = "https://api.ratingposterdb.com/t0-free-rpdb/imdb/poster-default/{imdb_id}.jpg?fallback=true"
    private val aioratingsPattern = "https://api.aioratings.com/key/imdb/poster-default/{imdb_id}.jpg?fallback=true"

    @Test
    fun `a TMDB title is looked up once and resolved with its IMDb number`() = runTest {
        var lookups = 0
        val ids = RpdbImdbIds(backgroundScope, testTimeSource) { title ->
            lookups++
            if (title == redRiver) "tt41278592" else null
        }
        assertEquals(redRiver, CustomPosterUrlResolver.tmdbTitle("tmdb:314054", "tv"))
        assertNull(ids.known(redRiver))

        val item = MetaPreview(
            id = "tmdb:314054",
            type = ContentType.SERIES,
            name = "Red River",
            poster = "https://image.tmdb.org/original.jpg",
            posterShape = PosterShape.POSTER,
            background = null,
            logo = null,
            description = null,
            releaseInfo = null,
            imdbRating = null,
            genres = emptyList(),
        )
        val overlaid = listOf(item, item).withCustomPosterUrls(rpdbPattern, ids)

        assertEquals(1, lookups)
        assertEquals("tt41278592", ids.known(redRiver)?.imdbId)
        assertEquals(
            "https://api.ratingposterdb.com/t0-free-rpdb/imdb/poster-default/tt41278592.jpg?fallback=true",
            overlaid.first().poster,
        )
        assertEquals("https://image.tmdb.org/original.jpg", overlaid.first().rawPosterUrl)
    }

    @Test
    fun `when no IMDb number is found the normal poster stays`() = runTest {
        val ids = RpdbImdbIds(backgroundScope, testTimeSource) { null }
        val item = MetaPreview(
            id = "tmdb:999999",
            type = ContentType.SERIES,
            name = "Unknown Show",
            poster = "https://image.tmdb.org/original.jpg",
            posterShape = PosterShape.POSTER,
            background = null,
            logo = null,
            description = null,
            releaseInfo = null,
            imdbRating = null,
            genres = emptyList(),
        )

        val overlaid = listOf(item).withCustomPosterUrls(rpdbPattern, ids)
        assertEquals("https://image.tmdb.org/original.jpg", overlaid.single().poster)
    }

    @Test
    fun `non-RPDB patterns skip lookup and behave as before`() = runTest {
        var lookups = 0
        val ids = RpdbImdbIds(backgroundScope, testTimeSource) {
            lookups++
            "tt41278592"
        }
        val progress = WatchProgress(
            contentId = "tmdb:550",
            contentType = "movie",
            name = "Fight Club",
            poster = "https://image.tmdb.org/original.jpg",
            backdrop = null,
            logo = null,
            videoId = "tmdb:550",
            season = null,
            episode = null,
            episodeTitle = null,
            position = 1000L,
            duration = 5000L,
            lastWatched = 1L,
        )

        val overlaid = progress.withCustomPosterArt(aioratingsPattern, ids)
        assertEquals(0, lookups)
        assertEquals(
            "https://api.aioratings.com/key/tmdb/poster-default/movie-550.jpg?fallback=true",
            overlaid.poster,
        )
    }

    @Test
    fun `a hanging request holds no caller back for more than three seconds`() = runTest {
        val ids = RpdbImdbIds(backgroundScope, testTimeSource) {
            withContext(NonCancellable) { delay(60_000) }
            "tt41278592"
        }
        val found = (1..20).map { async { ids.find(RpdbTmdbTitle(it, "series")) } }.awaitAll()

        assertTrue(found.all { it == null })
        assertEquals(3_000, currentTime)

        assertNull(ids.find(RpdbTmdbTitle(1, "series")))
        assertEquals(3_000, currentTime)
        // Title 20 never got a semaphore slot, so it must not be stored as a miss.
        assertNull(ids.known(RpdbTmdbTitle(20, "series")))
        advanceTimeBy(60_000)
        assertEquals("tt41278592", ids.find(RpdbTmdbTitle(1, "series")))
    }

    @Test
    fun `100 titles with 8 slots and slow answers are all asked once with no queue misses`() = runTest {
        val lookupCounts = mutableMapOf<RpdbTmdbTitle, Int>()
        val ids = RpdbImdbIds(backgroundScope, testTimeSource) { title ->
            lookupCounts[title] = (lookupCounts[title] ?: 0) + 1
            delay(500)
            "tt${title.tmdbId.toString().padStart(7, '0')}"
        }
        val titles = (1..100).map { RpdbTmdbTitle(it, "series") }
        val batches = mutableListOf<Map<RpdbTmdbTitle, String>>()

        ids.resolveInBackground(titles) { batch ->
            batches += batch
        }

        val allResolved = batches.fold(emptyMap<RpdbTmdbTitle, String>()) { acc, b -> acc + b }
        assertEquals(100, allResolved.size)
        assertTrue(batches.size in 2..10)
        assertEquals(100, lookupCounts.size)
        assertTrue(lookupCounts.values.all { it == 1 })
        assertTrue(titles.all { ids.known(it)?.imdbId != null })
    }

    @Test
    fun `waiting batch stops at three seconds without storing unqueued titles as misses`() = runTest {
        val ids = RpdbImdbIds(backgroundScope, testTimeSource) { title ->
            delay(2_000)
            "tt${title.tmdbId.toString().padStart(7, '0')}"
        }
        val titles = (1..20).map { RpdbTmdbTitle(it, "series") }

        val firstPass = ids.resolveAll(titles)
        assertEquals(3_000, currentTime)
        assertEquals(8, firstPass.size)
        // Titles 17..20 never got a slot during the 3s budget, so they are not cached as misses.
        assertNull(ids.known(RpdbTmdbTitle(20, "series")))
    }

    @Test
    fun `a failed second request does not replace a known number`() = runTest {
        var lookups = 0
        val ids = RpdbImdbIds(backgroundScope, testTimeSource) {
            lookups++
            if (lookups == 1) {
                delay(10)
                "tt41278592"
            } else {
                delay(20)
                error("offline")
            }
        }
        val found = (1..2).map { async { ids.find(redRiver) } }.awaitAll()

        assertEquals(2, lookups)
        assertEquals(listOf<String?>("tt41278592", "tt41278592"), found)
        assertEquals("tt41278592", ids.known(redRiver)?.imdbId)
    }

    @Test
    fun `a title without a number is asked for again only after five minutes`() = runTest {
        var lookups = 0
        val ids = RpdbImdbIds(backgroundScope, testTimeSource) {
            lookups++
            if (lookups == 1) error("offline") else "tt41278592"
        }
        assertNull(ids.find(redRiver))
        assertNull(ids.find(redRiver))
        assertEquals(1, lookups)

        advanceTimeBy(5 * 60_000 + 1)
        assertEquals("tt41278592", ids.find(redRiver))
    }

    @Test
    fun `only TMDB movies and series without an IMDb id need a lookup`() {
        assertNull(CustomPosterUrlResolver.tmdbTitle("tt0133093", "movie"))
        assertNull(CustomPosterUrlResolver.tmdbTitle("kitsu:1", "series"))
        assertNull(CustomPosterUrlResolver.tmdbTitle("tmdb:1", "channel"))
        assertNull(CustomPosterUrlResolver.tmdbTitle("tmdb:314054", "series", explicitImdbId = "tt41278592"))
    }
}
