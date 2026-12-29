package com.nuvio.tv.data.repository.animereviews

import com.nuvio.tv.data.repository.TraktCommentsPage
import com.nuvio.tv.domain.model.CommentSource
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.TraktCommentReview
import com.nuvio.tv.domain.model.Video
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AnimeReviewsPagingTest {

    private fun review(id: Long, source: CommentSource, likes: Int = 10) = TraktCommentReview(
        id = id,
        authorDisplayName = "${source.displayName}-$id",
        comment = "Comment $id",
        likes = likes,
        source = source
    )

    @Test
    fun kitsuTitleWithOwnImdbAsksTraktWithOwnImdb() = runTest {
        val traktImdbs = mutableListOf<String?>()
        val repo = AnimeCommentsRepositoryCore(
            isTraktConnected = { true },
            activeProfileId = { 1 },
            hasDirectTraktOrTmdbId = { meta, _ -> !meta.imdbId.isNullOrBlank() },
            fetchTrakt = { meta, _, _, _, page, _ ->
                traktImdbs += meta.imdbId
                TraktCommentsPage(listOf(review(1, CommentSource.TRAKT)), page, 1, 1)
            },
            resolveAnimeIds = { _, _, _ ->
                ResolvedAnimeIds(listOf(ArmEntry(anilist = 16498, myanimelist = 16498, kitsu = 7442, imdb = "tt9999999")))
            },
            fetchAniList = { _, _ -> SourceReviewsPage(listOf(review(2, CommentSource.ANILIST))) },
            fetchMyAnimeList = { _, _, _ -> MalFetchResult(emptyList()) }
        )

        val meta = testMeta(id = "kitsu:7442", imdbId = "tt2560140")
        val page = repo.getCommentsPage(meta, page = 1)
        assertEquals(listOf("tt2560140"), traktImdbs)
        assertEquals(listOf(CommentSource.TRAKT, CommentSource.ANILIST), page.items.map { it.source })
    }

    @Test
    fun underFiveRuleTriggersMalFallbackAndRespectsFourTwentyNineCooldown() = runTest {
        var now = 1_000L
        var malCalls = 0
        val repo = AnimeCommentsRepositoryCore(
            isTraktConnected = { false },
            activeProfileId = { 1 },
            hasDirectTraktOrTmdbId = { _, _ -> false },
            fetchTrakt = { _, _, _, _, _, _ -> TraktCommentsPage(emptyList(), 1, 0, 0) },
            resolveAnimeIds = { _, _, _ -> ResolvedAnimeIds(listOf(ArmEntry(anilist = 10, myanimelist = 20))) },
            fetchAniList = { _, _ -> SourceReviewsPage(listOf(review(1, CommentSource.ANILIST))) },
            fetchMyAnimeList = { pending, _, _ ->
                malCalls++
                if (malCalls == 1) {
                    MalFetchResult(emptyList(), error = RateLimitedException("429", 30), rateLimited = RateLimitedException("429", 30), pending = pending)
                } else {
                    MalFetchResult(listOf(review(2, CommentSource.MYANIMELIST)))
                }
            },
            nowMs = { now }
        )

        val p1 = repo.getCommentsPage(testMeta(id = "anilist:10"))
        assertEquals(1, p1.items.size)
        assertEquals(1, malCalls)

        // Different title during 30s cooldown must not call MAL again.
        now += 10_000L
        repo.getCommentsPage(testMeta(id = "anilist:11"))
        assertEquals(1, malCalls)

        // After cooldown expires, MAL is called again.
        now += 25_000L
        val p3 = repo.getCommentsPage(testMeta(id = "anilist:12"))
        assertEquals(2, malCalls)
        assertEquals(2, p3.items.size)
    }

    @Test
    fun episodeCommentsStayTraktOnlyWithAndWithoutTrakt() = runTest {
        var aniListCalled = false
        var traktConnected = false
        val episode = Video(
            id = "tt2560140:1:1",
            title = "Ep 1",
            released = null,
            thumbnail = null,
            overview = null,
            season = 1,
            episode = 1
        )
        val repo = AnimeCommentsRepositoryCore(
            isTraktConnected = { traktConnected },
            activeProfileId = { 1 },
            hasDirectTraktOrTmdbId = { _, _ -> true },
            fetchTrakt = { _, _, _, ep, page, _ ->
                TraktCommentsPage(
                    items = listOf(review(if (ep != null) 99 else 1, CommentSource.TRAKT)),
                    currentPage = page,
                    pageCount = 1,
                    itemCount = 1
                )
            },
            resolveAnimeIds = { _, _, _ -> ResolvedAnimeIds(listOf(ArmEntry(anilist = 10))) },
            fetchAniList = { _, _ ->
                aniListCalled = true
                SourceReviewsPage(listOf(review(2, CommentSource.ANILIST)))
            },
            fetchMyAnimeList = { _, _, _ -> MalFetchResult(emptyList()) }
        )

        val meta = testMeta(id = "tt2560140", type = ContentType.SERIES, rawType = "anime")
        // Without Trakt: episode mode returns empty and never calls AniList.
        val epNoTrakt = repo.getCommentsPage(meta, targetEpisode = episode)
        assertTrue(epNoTrakt.items.isEmpty())
        assertEquals(false, aniListCalled)

        // With Trakt: episode mode returns Trakt episode comments only.
        traktConnected = true
        val epWithTrakt = repo.getCommentsPage(meta, targetEpisode = episode)
        assertEquals(listOf(99L), epWithTrakt.items.map { it.id })
        assertEquals(false, aniListCalled)
    }

    @Test
    fun profileSwitchDoesNotStoreCacheUnderOldProfile() = runTest {
        var activeProfile = 1
        var aniListCalls = 0
        val repo = AnimeCommentsRepositoryCore(
            isTraktConnected = { false },
            activeProfileId = { activeProfile },
            hasDirectTraktOrTmdbId = { _, _ -> false },
            fetchTrakt = { _, _, _, _, _, _ -> TraktCommentsPage(emptyList(), 1, 0, 0) },
            resolveAnimeIds = { _, _, _ -> ResolvedAnimeIds(listOf(ArmEntry(anilist = 10))) },
            fetchAniList = { _, _ ->
                aniListCalls++
                activeProfile = 2
                SourceReviewsPage(listOf(review(1, CommentSource.ANILIST)))
            },
            fetchMyAnimeList = { _, _, _ -> MalFetchResult(emptyList()) }
        )

        repo.getCommentsPage(testMeta(id = "anilist:10"), profileId = 1)
        assertEquals(0, repo.cachedTitleCount())
    }

    @Test
    fun cacheIsBoundedToTwentyTitles() = runTest {
        val repo = AnimeCommentsRepositoryCore(
            isTraktConnected = { false },
            activeProfileId = { 1 },
            hasDirectTraktOrTmdbId = { _, _ -> false },
            fetchTrakt = { _, _, _, _, _, _ -> TraktCommentsPage(emptyList(), 1, 0, 0) },
            resolveAnimeIds = { meta, _, _ -> ResolvedAnimeIds(listOf(ArmEntry(anilist = meta.id.substringAfter(":").toInt()))) },
            fetchAniList = { _, _ -> SourceReviewsPage(List(5) { review(it.toLong() + 1, CommentSource.ANILIST) }) },
            fetchMyAnimeList = { _, _, _ -> MalFetchResult(emptyList()) }
        )
        for (i in 1..25) {
            repo.getCommentsPage(testMeta(id = "anilist:$i"))
        }
        assertEquals(20, repo.cachedTitleCount())
    }

    @Test
    fun cacheKeyIncludesKnownIdsSoNewContradictingImdbDoesNotReuseOldReviews() = runTest {
        var calls = 0
        val repo = AnimeCommentsRepositoryCore(
            isTraktConnected = { false },
            activeProfileId = { 1 },
            hasDirectTraktOrTmdbId = { _, _ -> false },
            fetchTrakt = { _, _, _, _, _, _ -> TraktCommentsPage(emptyList(), 1, 0, 0) },
            resolveAnimeIds = { meta, _, _ ->
                calls++
                if (meta.imdbId == "tt2222222") {
                    ResolvedAnimeIds(emptyList())
                } else {
                    ResolvedAnimeIds(listOf(ArmEntry(anilist = 10)))
                }
            },
            fetchAniList = { _, _ -> SourceReviewsPage(List(5) { review(it.toLong() + 1, CommentSource.ANILIST) }) },
            fetchMyAnimeList = { _, _, _ -> MalFetchResult(emptyList()) }
        )

        val first = repo.getCommentsPage(testMeta(id = "tmdb:1429", genres = listOf("Animation")))
        assertEquals(5, first.items.size)
        assertEquals(1, calls)

        val reopened = repo.getCommentsPage(testMeta(id = "tmdb:1429", imdbId = "tt2222222", genres = listOf("Animation")))
        assertTrue(reopened.items.isEmpty())
        assertEquals(2, calls)
    }
}
