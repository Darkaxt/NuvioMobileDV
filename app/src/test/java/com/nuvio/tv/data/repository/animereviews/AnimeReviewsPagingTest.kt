package com.nuvio.tv.data.repository.animereviews

import com.nuvio.tv.data.repository.TraktCommentsPage
import com.nuvio.tv.domain.model.CommentSource
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.TraktCommentReview
import com.nuvio.tv.domain.model.Video
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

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
            fetchTrakt = { meta, _, _, _, page, _, _ ->
                traktImdbs += meta.imdbId
                TraktCommentsPage(listOf(review(1, CommentSource.TRAKT)), page, 1, 1)
            },
            resolveAnimeIds = { _, _, _, _ ->
                ResolvedAnimeIds(listOf(AnimeEntry(anilist = 16498, myanimelist = 16498, kitsu = 7442, imdb = listOf("tt9999999"))))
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
        val clock = TestTimeSource()
        val repo = AnimeCommentsRepositoryCore(
            isTraktConnected = { false },
            activeProfileId = { 1 },
            hasDirectTraktOrTmdbId = { _, _ -> false },
            fetchTrakt = { _, _, _, _, _, _, _ -> TraktCommentsPage(emptyList(), 1, 0, 0) },
            resolveAnimeIds = { _, _, _, _ -> ResolvedAnimeIds(listOf(AnimeEntry(anilist = 10, myanimelist = 20))) },
            fetchAniList = { _, _ -> SourceReviewsPage(listOf(review(1, CommentSource.ANILIST))) },
            fetchMyAnimeList = { pending, _, _ ->
                malCalls++
                if (malCalls == 1) {
                    MalFetchResult(emptyList(), error = RateLimitedException("429", 30), rateLimited = RateLimitedException("429", 30), pending = pending)
                } else {
                    MalFetchResult(listOf(review(2, CommentSource.MYANIMELIST)))
                }
            },
            nowMs = { now },
            clock = clock
        )

        val p1 = repo.getCommentsPage(testMeta(id = "anilist:10"))
        assertEquals(1, p1.items.size)
        assertEquals(1, malCalls)

        // Different title during 30s cooldown must not call MAL again.
        now += 10_000L
        clock += 10.seconds
        repo.getCommentsPage(testMeta(id = "anilist:11"))
        assertEquals(1, malCalls)

        // After cooldown expires, MAL is called again.
        now += 25_000L
        clock += 25.seconds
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
            fetchTrakt = { _, _, _, ep, page, _, _ ->
                TraktCommentsPage(
                    items = listOf(review(if (ep != null) 99 else 1, CommentSource.TRAKT)),
                    currentPage = page,
                    pageCount = 1,
                    itemCount = 1
                )
            },
            resolveAnimeIds = { _, _, _, _ -> ResolvedAnimeIds(listOf(AnimeEntry(anilist = 10))) },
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
            fetchTrakt = { _, _, _, _, _, _, _ -> TraktCommentsPage(emptyList(), 1, 0, 0) },
            resolveAnimeIds = { _, _, _, _ -> ResolvedAnimeIds(listOf(AnimeEntry(anilist = 10))) },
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
    fun incompletePageIsNotKeptWhenTheClockIsSetBack() = runTest {
        var now = 100 * 60_000L
        var isListThere = false
        val repo = AnimeCommentsRepositoryCore(
            isTraktConnected = { false },
            activeProfileId = { 1 },
            hasDirectTraktOrTmdbId = { _, _ -> false },
            fetchTrakt = { _, _, _, _, _, _, _ -> TraktCommentsPage(emptyList(), 1, 0, 0) },
            resolveAnimeIds = { _, _, _, _ ->
                ResolvedAnimeIds(
                    listOf(AnimeEntry(anilist = if (isListThere) 5 else 4)),
                    lookupError = if (isListThere) null else IllegalStateException("not there yet")
                )
            },
            fetchAniList = { ids, _ -> SourceReviewsPage(List(5) { review(ids.anilistIds.single() * 10L + it, CommentSource.ANILIST) }) },
            fetchMyAnimeList = { _, _, _ -> MalFetchResult(emptyList()) },
            nowMs = { now }
        )
        // With an AniList number of its own the title would always be asked for by that one.
        assertEquals(40L, repo.getCommentsPage(testMeta("mal:4")).items.first().id)
        isListThere = true
        now -= 60 * 60_000L
        assertEquals(50L, repo.getCommentsPage(testMeta("mal:4")).items.first().id)
    }

    @Test
    fun refusalLastsItsTimeWhateverTheClockIsSetTo() = runTest {
        for (change in listOf(-60 * 60_000L, 60 * 60_000L)) {
            var now = 100 * 60_000L
            var asked = 0
            val clock = TestTimeSource()
            val repo = AnimeCommentsRepositoryCore(
                isTraktConnected = { false },
                activeProfileId = { 1 },
                hasDirectTraktOrTmdbId = { _, _ -> false },
                fetchTrakt = { _, _, _, _, _, _, _ -> TraktCommentsPage(emptyList(), 1, 0, 0) },
                resolveAnimeIds = { _, _, _, _ -> ResolvedAnimeIds(listOf(AnimeEntry(anilist = 10))) },
                fetchAniList = { _, _ ->
                    asked++
                    if (asked == 1) throw RateLimitedException("429", retryAfterSeconds = 30)
                    SourceReviewsPage(List(5) { review(it.toLong(), CommentSource.ANILIST) })
                },
                fetchMyAnimeList = { _, _, _ -> MalFetchResult(emptyList()) },
                nowMs = { now },
                clock = clock
            )
            runCatching { repo.getCommentsPage(testMeta("anilist:10")) }
            now += change
            clock += 10.seconds
            runCatching { repo.getCommentsPage(testMeta("anilist:10"), forceRefresh = true) }
            assertEquals(1, asked)
            clock += 20.seconds
            assertEquals(5, repo.getCommentsPage(testMeta("anilist:10"), forceRefresh = true).items.size)
            assertEquals(2, asked)
        }
    }

    @Test
    fun cacheIsBoundedToTwentyTitles() = runTest {
        val repo = AnimeCommentsRepositoryCore(
            isTraktConnected = { false },
            activeProfileId = { 1 },
            hasDirectTraktOrTmdbId = { _, _ -> false },
            fetchTrakt = { _, _, _, _, _, _, _ -> TraktCommentsPage(emptyList(), 1, 0, 0) },
            resolveAnimeIds = { meta, _, _, _ -> ResolvedAnimeIds(listOf(AnimeEntry(anilist = meta.id.substringAfter(":").toInt()))) },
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
            fetchTrakt = { _, _, _, _, _, _, _ -> TraktCommentsPage(emptyList(), 1, 0, 0) },
            resolveAnimeIds = { meta, _, _, _ ->
                calls++
                if (meta.imdbId == "tt2222222") {
                    ResolvedAnimeIds(emptyList())
                } else {
                    ResolvedAnimeIds(listOf(AnimeEntry(anilist = 10)))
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

    private fun malReviewHtml(id: Int): String = """
        <div class="review-element">
          <div class="username"><a href="#">User$id</a></div>
          <div class="js-icon-reaction" data-id="$id"></div>
          <div class="text">Review $id</div>
        </div>
    """.trimIndent()

    private fun malOnlyRepository(
        seasons: Int,
        rounds: MutableList<MutableList<Int>>,
        fetch: suspend (Int) -> String?
    ): AnimeCommentsRepositoryCore = AnimeCommentsRepositoryCore(
        isTraktConnected = { false },
        activeProfileId = { 1 },
        hasDirectTraktOrTmdbId = { _, _ -> false },
        fetchTrakt = { _, _, _, _, _, _, _ -> TraktCommentsPage(emptyList(), 1, 0, 0) },
        resolveAnimeIds = { _, _, _, _ -> ResolvedAnimeIds((1..seasons).map { AnimeEntry(myanimelist = it) }) },
        fetchAniList = { _, _ -> SourceReviewsPage(emptyList()) },
        fetchMyAnimeList = { pending, labels, timeout ->
            val asked = mutableListOf<Int>()
            rounds += asked
            MyAnimeListReviewsSource.fetchReviews(pending, labels, timeout) {
                asked += it.malId
                fetch(it.malId)
            }
        }
    )

    @Test
    fun threeFailedSeasonsDoNotHideTheFourth() = runTest {
        val rounds = mutableListOf<MutableList<Int>>()
        val repo = malOnlyRepository(4, rounds) { if (it == 4) malReviewHtml(44) else throw IllegalStateException("MAL 500") }
        assertEquals(listOf(44L), repo.getCommentsPage(testMeta(id = "tt2560140", rawType = "anime")).items.map { it.id })
        assertEquals(listOf(listOf(1, 2, 3), listOf(4)), rounds)
    }

    @Test
    fun fourFailedSeasonsEndWithTheErrorAfterFourRequests() = runTest {
        val rounds = mutableListOf<MutableList<Int>>()
        var isDown = true
        val repo = malOnlyRepository(4, rounds) {
            if (isDown) throw IllegalStateException("MAL 500") else if (it == 1) malReviewHtml(11) else null
        }
        try {
            repo.getCommentsPage(testMeta(id = "tt2560140", rawType = "anime"))
            fail("Expected IllegalStateException")
        } catch (error: IllegalStateException) {
            assertEquals("MAL 500", error.message)
        }
        assertEquals(listOf(listOf(1, 2, 3), listOf(4)), rounds)

        isDown = false
        assertEquals(
            listOf(11L),
            repo.getCommentsPage(testMeta(id = "tt2560140", rawType = "anime"), forceRefresh = true).items.map { it.id }
        )
    }

    @Test
    fun failedSeasonIsNotAskedAgainAfterTheOthersWereEmpty() = runTest {
        val rounds = mutableListOf<MutableList<Int>>()
        val repo = malOnlyRepository(5, rounds) { if (it == 1) throw IllegalStateException("MAL 500") else null }
        try {
            repo.getCommentsPage(testMeta(id = "tt2560140", rawType = "anime"))
            fail("Expected IllegalStateException")
        } catch (_: IllegalStateException) {
            // Expected
        }
        assertEquals(listOf(listOf(1, 2, 3), listOf(4, 5)), rounds)
    }

    @Test
    fun hangingSeasonDoesNotHideTheNext() = runTest {
        val rounds = mutableListOf<MutableList<Int>>()
        val repo = malOnlyRepository(2, rounds) {
            if (it == 1) delay(60_000)
            malReviewHtml(it)
        }
        assertEquals(listOf(2L), repo.getCommentsPage(testMeta(id = "tt2560140", rawType = "anime")).items.map { it.id })
        assertEquals(listOf(listOf(1), listOf(2)), rounds)
    }

    @Test
    fun hangingServiceIsGivenUpAfterTheSecondHang() = runTest {
        val rounds = mutableListOf<MutableList<Int>>()
        val repo = malOnlyRepository(12, rounds) {
            delay(60_000)
            null
        }
        try {
            repo.getCommentsPage(testMeta(id = "tt2560140", rawType = "anime"))
            fail("Expected IllegalStateException")
        } catch (_: IllegalStateException) {
            // Expected
        }
        assertEquals(listOf(listOf(1), listOf(2)), rounds)
        assertEquals(16_000L, testScheduler.currentTime)
    }

    @Test
    fun hangingServiceIsNotAskedAgainWhileAniListGoesOn() = runTest {
        val malAsked = mutableListOf<Int>()
        val repo = AnimeCommentsRepositoryCore(
            isTraktConnected = { false },
            activeProfileId = { 1 },
            hasDirectTraktOrTmdbId = { _, _ -> false },
            fetchTrakt = { _, _, _, _, _, _, _ -> TraktCommentsPage(emptyList(), 1, 0, 0) },
            // Three batches at AniList, of which only the last has a review.
            resolveAnimeIds = { _, _, _, _ -> ResolvedAnimeIds((1..60).map { AnimeEntry(anilist = it, myanimelist = it) }) },
            fetchAniList = { ids, _ ->
                SourceReviewsPage(if (60 in ids.anilistIds) listOf(review(60, CommentSource.ANILIST)) else emptyList())
            },
            fetchMyAnimeList = { pending, labels, timeout ->
                MyAnimeListReviewsSource.fetchReviews(pending, labels, timeout) {
                    malAsked += it.malId
                    delay(60_000)
                    null
                }
            }
        )
        assertEquals(listOf(60L), repo.getCommentsPage(testMeta(id = "tt2560140", rawType = "anime")).items.map { it.id })
        assertEquals(listOf(1, 2), malAsked)
    }

    @Test
    fun tooManyRequestsStopAtOnceAlsoAfterAFailedSeason() = runTest {
        val rounds = mutableListOf<MutableList<Int>>()
        val repo = malOnlyRepository(6, rounds) {
            throw if (it == 1) IllegalStateException("MAL 500") else RateLimitedException("MAL 429", retryAfterSeconds = 60)
        }
        try {
            repo.getCommentsPage(testMeta(id = "tt2560140", rawType = "anime"))
            fail("Expected IllegalStateException")
        } catch (_: IllegalStateException) {
            // Expected
        }
        assertEquals(listOf(listOf(1, 2)), rounds)
    }
}
