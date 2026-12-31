package com.nuvio.tv.data.repository.animereviews
import com.nuvio.tv.data.repository.TraktCommentsPage
import com.nuvio.tv.domain.model.CommentSource
import com.nuvio.tv.domain.model.TraktCommentReview
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import com.nuvio.tv.core.network.ByparrClient
import com.nuvio.tv.core.network.PublicMetadataResponse
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

class ByparrReviewsAuditTest {
    private fun review(id: Long, source: CommentSource) = TraktCommentReview(id = id, authorDisplayName = "U$id", comment = "text $id", source = source)

    @Test
    fun partialCardsArriveBeforePendingMalAndSurviveFailure() = runTest {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val partials = mutableListOf<List<Long>>()
        val repo = AnimeCommentsRepositoryCore(
            isTraktConnected = { false },
            activeProfileId = { 1 },
            hasDirectTraktOrTmdbId = { _, _ -> false },
            fetchTrakt = { _, _, _, _, _, _, _ -> TraktCommentsPage(emptyList(), 1, 0, 0) },
            resolveAnimeIds = { _, _, _, _ -> ResolvedAnimeIds(listOf(AnimeEntry(anilist = 10, myanimelist = 20))) },
            fetchAniList = { _, _ -> SourceReviewsPage(listOf(review(1, CommentSource.ANILIST))) },
            fetchMyAnimeList = { pending, labels, timeout ->
                MyAnimeListReviewsSource.fetchReviews(pending, labels, timeout) {
                    entered.complete(Unit)
                    release.await()
                    throw IllegalStateException("relay unavailable")
                }
            },
        )
        val task = async { repo.getCommentsPage(testMeta(id = "anilist:10"), onPartial = { partials += it.map { card -> card.id } }) }
        entered.await()
        assertEquals(listOf(listOf(1L)), partials)
        assertTrue(!task.isCompleted)
        release.complete(Unit)
        assertEquals(listOf(1L), task.await().items.map { it.id })
    }

    @Test
    fun validatedRelayRateLimitStopsPendingSeasonsAndOtherTitles() = runTest {
        for (retryAfter in listOf("30", null)) {
            var asked = 0
            val clock = TestTimeSource()
            val repo = AnimeCommentsRepositoryCore(
                isTraktConnected = { false },
                activeProfileId = { 1 },
            hasDirectTraktOrTmdbId = { _, _ -> false },
            fetchTrakt = { _, _, _, _, _, _, _ -> TraktCommentsPage(emptyList(), 1, 0, 0) },
                resolveAnimeIds = { _, _, _, _ -> ResolvedAnimeIds(listOf(AnimeEntry(anilist = 10, myanimelist = 20), AnimeEntry(myanimelist = 21))) },
                fetchAniList = { _, _ -> SourceReviewsPage(listOf(review(1, CommentSource.ANILIST))) },
                fetchMyAnimeList = { pending, labels, timeout ->
                    MyAnimeListReviewsSource.fetchReviews(pending, labels, timeout) { at ->
                        val url = "https://myanimelist.net/anime/${at.malId}/x/reviews"
                        val client = ByparrClient({ "http://relay.local:8191" }) { endpoint, _ ->
                            asked++
                            val timing = retryAfter?.let { "\"Retry-After\":\"$it\"" }.orEmpty()
                            PublicMetadataResponse(200, endpoint, """{"status":"ok","solution":{"status":429,"url":"$url","response":"rate limit","headers":{$timing}}}""")
                        }
                        MyAnimeListReviewsSource.reviewPageBody(at, client.render(url))
                    }
                },
                clock = clock,
            )
            repo.getCommentsPage(testMeta(id = "anilist:10"))
            assertEquals(1, asked)
            clock += 10.seconds
            repo.getCommentsPage(testMeta(id = "anilist:11"))
            assertEquals(1, asked)
            clock += (if (retryAfter == null) 51 else 21).seconds
            repo.getCommentsPage(testMeta(id = "anilist:12"))
            assertEquals(2, asked)
        }
    }

    @Test
    fun blankRelayDocumentIsNotCachedForSuccessfulLifetime() = runTest {
        var now = 1000L
        var asked = 0
        val repo = AnimeCommentsRepositoryCore(
            isTraktConnected = { false },
            activeProfileId = { 1 },
            hasDirectTraktOrTmdbId = { _, _ -> false },
            fetchTrakt = { _, _, _, _, _, _, _ -> TraktCommentsPage(emptyList(), 1, 0, 0) },
            resolveAnimeIds = { _, _, _, _ -> ResolvedAnimeIds(listOf(AnimeEntry(anilist = 10, myanimelist = 20))) },
            fetchAniList = { _, _ -> SourceReviewsPage(listOf(review(1, CommentSource.ANILIST))) },
            fetchMyAnimeList = { pending, labels, timeout ->
                MyAnimeListReviewsSource.fetchReviews(pending, labels, timeout) { at ->
                    val url = "https://myanimelist.net/anime/${at.malId}/x/reviews"
                    val client = ByparrClient({ "http://relay.local:8191" }) { endpoint, _ ->
                        asked++
                        PublicMetadataResponse(200, endpoint, """{"status":"ok","solution":{"status":200,"url":"$url","response":"  "}}""")
                    }
                    MyAnimeListReviewsSource.reviewPageBody(at, client.render(url))
                }
            },
            nowMs = { now },
        )
        assertEquals(listOf(1L), repo.getCommentsPage(testMeta(id = "anilist:10")).items.map { it.id })
        assertEquals(1, asked)
        now += 61_000L
        assertEquals(listOf(1L), repo.getCommentsPage(testMeta(id = "anilist:10")).items.map { it.id })
        assertEquals(2, asked)
    }
}
