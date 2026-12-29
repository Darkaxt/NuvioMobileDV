package com.nuvio.tv.data.repository.animereviews

import com.nuvio.tv.domain.model.CommentSource
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.Meta
import com.nuvio.tv.domain.model.PosterShape
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

internal fun testMeta(
    id: String,
    type: ContentType = ContentType.SERIES,
    rawType: String = type.toApiString(),
    name: String = "Test",
    genres: List<String> = emptyList(),
    imdbId: String? = null
): Meta = Meta(
    id = id,
    type = type,
    rawType = rawType,
    name = name,
    poster = null,
    posterShape = PosterShape.POSTER,
    background = null,
    logo = null,
    description = null,
    releaseInfo = null,
    imdbRating = null,
    genres = genres,
    runtime = null,
    director = emptyList(),
    cast = emptyList(),
    videos = emptyList(),
    country = null,
    awards = null,
    language = null,
    links = emptyList(),
    imdbId = imdbId
)

class AnimeReviewsTest {

    @Test
    fun isAnimeCandidateMatchesDirectIdAnimeTypeOrGenreOnly() {
        assertTrue(AnimeIdResolver.isAnimeCandidate(testMeta(id = "kitsu:1234", type = ContentType.SERIES)))
        assertTrue(AnimeIdResolver.isAnimeCandidate(testMeta(id = "mal:16498", type = ContentType.SERIES)))
        assertTrue(AnimeIdResolver.isAnimeCandidate(testMeta(id = "anilist:16498", type = ContentType.SERIES)))
        assertTrue(AnimeIdResolver.isAnimeCandidate(testMeta(id = "tt2560140", type = ContentType.UNKNOWN, rawType = "anime")))
        assertTrue(AnimeIdResolver.isAnimeCandidate(testMeta(id = "tt2560140", type = ContentType.SERIES, genres = listOf("Action", "Animation"))))
        assertFalse(AnimeIdResolver.isAnimeCandidate(testMeta(id = "tt0903747", type = ContentType.SERIES, genres = listOf("Drama", "Crime"))))
    }

    @Test
    fun tmdbMovieDropsSeasonLinksAndKeepsRealMovie() {
        val entries = listOf(
            ArmEntry(anilist = 100465, myanimelist = 36702, themoviedb = 1429, media = "MOVIE", tmdbSeason = 0),
            ArmEntry(anilist = 21519, myanimelist = 32281, themoviedb = 1429, media = "MOVIE", tmdbSeason = null)
        )
        val selected = AnimeIdResolver.selectArmEntries(
            entries = entries,
            isMovie = true,
            externalId = MediaExternalId.Tmdb(1429),
            known = KnownIds(tmdb = 1429)
        )
        assertEquals(listOf(21519), selected.mapNotNull { it.anilist })
    }

    @Test
    fun tmdbSeriesDropsMoviesAndPrefersNonSpecials() {
        val entries = listOf(
            ArmEntry(anilist = 100, myanimelist = 100, themoviedb = 1429, media = "MOVIE", tmdbSeason = null),
            ArmEntry(anilist = 101, myanimelist = 101, themoviedb = 1429, media = "SPECIAL", tmdbSeason = 0),
            ArmEntry(anilist = 102, myanimelist = 102, themoviedb = 1429, media = "TV", tmdbSeason = 1),
            ArmEntry(anilist = 103, myanimelist = 103, themoviedb = 1429, media = "TV", tmdbSeason = 2)
        )
        val selected = AnimeIdResolver.selectArmEntries(
            entries = entries,
            isMovie = false,
            externalId = MediaExternalId.Tmdb(1429),
            known = KnownIds(tmdb = 1429)
        )
        assertEquals(listOf(102, 103), selected.mapNotNull { it.anilist })
    }

    @Test
    fun directKitsuLookupKeepsEntryWhenImdbOrTmdbDiffersButDropsOtherKitsu() {
        val kitsuMeta = testMeta(id = "kitsu:7442", imdbId = "tt2560140")
        val known = AnimeIdResolver.knownIds(kitsuMeta)
        val differingImdbEntry = ArmEntry(
            anilist = 16498,
            myanimelist = 16498,
            kitsu = 7442,
            imdb = "tt9999999",
            themoviedb = 99999,
            media = "TV"
        )
        val selected = AnimeIdResolver.selectArmEntries(
            entries = listOf(differingImdbEntry),
            isMovie = false,
            externalId = MediaExternalId.Kitsu(7442),
            known = known
        )
        assertEquals(listOf(16498), selected.mapNotNull { it.anilist })

        val otherKitsuEntry = differingImdbEntry.copy(kitsu = 8888)
        val dropped = AnimeIdResolver.selectArmEntries(
            entries = listOf(otherKitsuEntry),
            isMovie = false,
            externalId = MediaExternalId.Kitsu(7442),
            known = known
        )
        assertTrue(dropped.isEmpty())
    }

    @Test
    fun directAniListIdWorksWhenArmLookupFails() = runTest {
        AnimeIdResolver.clearCache()
        val meta = testMeta(id = "anilist:16498")
        val resolved = AnimeIdResolver.resolve(meta) { throw IllegalStateException("ARM down") }
        assertEquals(listOf(16498), resolved.anilistIds)
        assertNotNull(resolved.lookupError)
    }

    @Test
    fun aniListQueryAlwaysFiltersTypeAnime() {
        assertTrue(AniListReviewsSource.buildQuery(useAniListIds = true).contains("type: ANIME"))
        assertTrue(AniListReviewsSource.buildQuery(useAniListIds = false).contains("type: ANIME"))
    }

    @Test
    fun aniListCleansMarkdownHtmlSpoilersAndLongReview() {
        val longParagraph = "a".repeat(20_500)
        val raw = "# Heading\n\n**Bold** and _italic_ with ~!secret spoiler!~ and img220(https://x/y.png)\n\n$longParagraph"
        val cleaned = AniListReviewsSource.cleanAniListReviewBody(raw)
        assertTrue(cleaned.containsInlineSpoilers)
        assertFalse(cleaned.text.contains("~!"))
        assertFalse(cleaned.text.contains("**"))
        assertFalse(cleaned.text.contains("img220"))
        assertTrue(cleaned.text.contains("secret spoiler"))
        assertTrue(cleaned.text.length > 20_000)
    }

    @Test
    fun aniListSplitsSeasonsWhenBodyIsCut() = runTest {
        val calls = mutableListOf<String>()
        val page = AniListReviewsSource.fetchReviewsPage(
            anilistIds = listOf(1, 2),
            malIds = emptyList(),
            page = 1,
            multiSeason = true
        ) { payload ->
            calls += payload
            if (calls.size == 1) {
                RawHttpResponse(200, emptyMap(), "{\"data\":{}$CUT_BODY_MARK")
            } else {
                val id = if (calls.size == 2) 1 else 2
                val body = """{"data":{"Page":{"media":[{"id":$id,"idMal":$id,"title":{"english":"Season $id"},"reviews":{"pageInfo":{"currentPage":1,"lastPage":1,"hasNextPage":false,"total":1},"nodes":[{"id":$id,"body":"Review $id","score":80,"rating":$id,"createdAt":1700000000,"user":{"name":"User $id"}}]}}]}}}"""
                RawHttpResponse(200, emptyMap(), body)
            }
        }
        assertEquals(3, calls.size)
        assertEquals(2, page.items.size)
        assertEquals(CommentSource.ANILIST, page.items.first().source)
    }

    @Test
    fun malParsesHtmlSpoilersDatesAndHandlesChangedMarkup() {
        val html = """
            <div class="review-element js-review-element">
              <div class="username"><a href="#">Reviewer1</a></div>
              <div class="update_at">Dec 29, 2026</div>
              <div class="tag spoiler">Spoiler</div>
              <div class="rating"><span class="num">9</span></div>
              <div class="js-icon-reaction" data-id="555" data-reactions='{"num":"42"}'></div>
              <div class="text">First line.<br><br>Second &amp; final line.</div>
            </div>
        """.trimIndent()
        val parsed = MyAnimeListReviewsSource.parseMyAnimeListReviewsHtml(html, seasonLabel = "Season 1")
        assertEquals(1, parsed.size)
        val item = parsed.first()
        assertEquals(555L, item.id)
        assertEquals("Reviewer1", item.authorDisplayName)
        assertEquals(9, item.rating)
        assertEquals(42, item.likes)
        assertTrue(item.spoiler)
        assertEquals("2026-12-29", item.createdAt)
        assertEquals("Season 1", item.seasonLabel)
        assertEquals(CommentSource.MYANIMELIST, item.source)
        assertEquals("First line.\n\nSecond & final line.", item.comment)

        assertTrue(MyAnimeListReviewsSource.parseMyAnimeListReviewsHtml("<html><body>No reviews here</body></html>").isEmpty())
    }

    @Test
    fun aniListBatchesKeepsMalOnlySeasonsInSeparateBatch() {
        val resolved = ResolvedAnimeIds(
            entries = listOf(
                ArmEntry(anilist = 10, myanimelist = 100),
                ArmEntry(anilist = null, myanimelist = 200),
                ArmEntry(anilist = 20, myanimelist = 300),
                ArmEntry(anilist = null, myanimelist = 400)
            )
        )
        val batches = resolved.aniListBatches()
        assertEquals(2, batches.size)
        assertEquals(listOf(10, 20), batches[0].anilistIds)
        assertTrue(batches[1].anilistIds.isEmpty())
        assertEquals(listOf(200, 400), batches[1].malIds)
    }

    @Test
    fun malContinuesPastThreeFailedPagesToUntriedSeasonAndStopsOnRateLimit() = runTest {
        val goodHtml = """
            <div class="review-element">
              <div class="username"><a href="#">OkUser</a></div>
              <div class="text">Season 4 review</div>
            </div>
        """.trimIndent()
        val asked = mutableListOf<Int>()
        val result = MyAnimeListReviewsSource.fetchReviews(
            pending = listOf(MalPage(1), MalPage(2), MalPage(3), MalPage(4))
        ) { page ->
            asked += page.malId
            if (page.malId <= 3) throw IllegalStateException("broken ${page.malId}")
            goodHtml
        }
        assertEquals(listOf(1, 2, 3, 4), asked)
        assertEquals(1, result.items.size)
        assertEquals(1, result.finishedPages)
        assertEquals(listOf(MalPage(1), MalPage(2), MalPage(3)), result.pending)

        val rateLimitAsked = mutableListOf<Int>()
        val rateLimited = MyAnimeListReviewsSource.fetchReviews(
            pending = listOf(MalPage(1), MalPage(2))
        ) { page ->
            rateLimitAsked += page.malId
            throw RateLimitedException("429", 60)
        }
        assertEquals(listOf(1), rateLimitAsked)
        assertNotNull(rateLimited.rateLimited)
    }
}
