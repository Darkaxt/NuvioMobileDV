package com.nuvio.tv.data.repository.animereviews

import com.nuvio.tv.core.poster.CustomPosterUrlResolver
import com.nuvio.tv.core.tracking.TrackingExternalIds
import com.nuvio.tv.data.repository.TraktCommentsPage
import com.nuvio.tv.domain.model.CommentSource
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.TraktCommentReview
import com.nuvio.tv.domain.model.Video
import com.nuvio.tv.ui.screens.detail.CommentsAudienceContext
import com.nuvio.tv.ui.screens.detail.CommentsMode
import com.nuvio.tv.ui.screens.detail.CommentsRowFocusTarget
import com.nuvio.tv.ui.screens.detail.DetailFocusTarget
import com.nuvio.tv.ui.screens.detail.DetailFocusTargetsState
import com.nuvio.tv.ui.screens.detail.MetaDetailsUiState
import com.nuvio.tv.ui.screens.detail.PeopleSectionTab
import com.nuvio.tv.ui.screens.detail.canShowEpisodeComments
import com.nuvio.tv.ui.screens.detail.defaultCommentPickerSeason
import com.nuvio.tv.ui.screens.detail.eligibleCommentEpisodes
import com.nuvio.tv.ui.screens.detail.eligibleCommentSeasons
import com.nuvio.tv.ui.screens.detail.hasMountedRatingsGrid
import com.nuvio.tv.ui.screens.detail.hasMountedRatingsTabs
import com.nuvio.tv.ui.screens.detail.isCommentsResultStale
import com.nuvio.tv.ui.screens.detail.isRealEpisodeVideo
import com.nuvio.tv.ui.screens.detail.resolveCommentsRequestMeta
import com.nuvio.tv.ui.screens.detail.resolveCommentsRowFocusTarget
import com.nuvio.tv.ui.screens.detail.resolveCommentsUpTarget
import com.nuvio.tv.ui.screens.detail.resolveFastLandingTarget
import com.nuvio.tv.ui.screens.detail.resolveRawEpisodeTarget
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class TvAuditRound1RegressionTest {

    private fun repoFile(relativePath: String): File =
        listOf(File(relativePath), File("app/$relativePath"), File("../$relativePath"))
            .first { it.isFile }

    @Test
    fun issue126_metaDetailsViewModelWithinGrowthAllowance() {
        val size = repoFile("src/main/java/com/nuvio/tv/ui/screens/detail/MetaDetailsViewModel.kt").length()
        assertTrue(
            "MetaDetailsViewModel.kt is $size bytes, exceeds 133898 + 2048 = 135946",
            size <= 133_898L + 2_048L
        )
    }

    @Test
    fun issue127_homeViewModelWithinGrowthAllowance() {
        val size = repoFile("src/main/java/com/nuvio/tv/ui/screens/home/HomeViewModel.kt").length()
        assertTrue(
            "HomeViewModel.kt is $size bytes, exceeds 49778 + 2048 = 51826",
            size <= 49_778L + 2_048L
        )
    }

    @Test
    fun issue131_unnumberedVideosDisableEpisodeCommentsAndRejectSyntheticTarget() {
        val rawUnnumbered = Video(
            id = "ep-raw-1",
            title = "Episode 1",
            released = null,
            thumbnail = null,
            overview = null,
            season = null,
            episode = null
        )
        val syntheticCopy = rawUnnumbered.copy(season = 1, episode = 1)
        val meta = testMeta(id = "tt2560140", type = ContentType.SERIES, genres = listOf("Animation"))
            .copy(videos = listOf(rawUnnumbered))

        assertFalse(canShowEpisodeComments(meta, traktAuthenticated = true))
        assertNull(resolveRawEpisodeTarget(meta, preferredSeason = 1, existingTarget = syntheticCopy, nextToWatch = null))
        assertFalse(isRealEpisodeVideo(meta, syntheticCopy))

        val numbered = rawUnnumbered.copy(id = "ep-real-1", season = 1, episode = 1)
        val realMeta = meta.copy(videos = listOf(numbered))
        assertTrue(canShowEpisodeComments(realMeta, traktAuthenticated = true))
        assertEquals(numbered, resolveRawEpisodeTarget(realMeta, preferredSeason = 1, existingTarget = null, nextToWatch = null))
        assertTrue(isRealEpisodeVideo(realMeta, numbered))
    }

    @Test
    fun issue132_localizedTmdbGenresKeepAnimeEligibilityViaOriginalSignalOrGenreId() {
        val localizedMeta = testMeta(
            id = "tt2560140",
            type = ContentType.SERIES,
            genres = listOf("Animación", "Acción")
        )
        // Without original/TMDB signal, localized Spanish genre alone is not matched.
        val withoutSignal = resolveCommentsRequestMeta(
            meta = localizedMeta,
            fallbackItemId = "tt2560140",
            fallbackItemType = "series",
            ctx = CommentsAudienceContext(
                commentsEnabled = true,
                traktAuthenticated = false,
                isServerItem = false,
                rawAnimeCandidate = false,
                tmdbAnimationGenre = false
            )
        )
        assertNull(withoutSignal)

        // With TMDB animation genre ID 16 preserved, signed-out anime reviews stay enabled.
        val withTmdbId = resolveCommentsRequestMeta(
            meta = localizedMeta,
            fallbackItemId = "tt2560140",
            fallbackItemType = "series",
            ctx = CommentsAudienceContext(
                commentsEnabled = true,
                traktAuthenticated = false,
                isServerItem = false,
                rawAnimeCandidate = false,
                tmdbAnimationGenre = true
            )
        )
        assertNotNull(withTmdbId)
        assertTrue(withTmdbId!!.isAnime)

        // With original raw candidate preserved, signed-out anime reviews also stay enabled.
        val withRawSignal = resolveCommentsRequestMeta(
            meta = localizedMeta,
            fallbackItemId = "tt2560140",
            fallbackItemType = "series",
            ctx = CommentsAudienceContext(
                commentsEnabled = true,
                traktAuthenticated = false,
                isServerItem = false,
                rawAnimeCandidate = true,
                tmdbAnimationGenre = false
            )
        )
        assertNotNull(withRawSignal)
        assertTrue(withRawSignal!!.isAnime)
    }

    @Test
    fun issue133_bareNumericIdIsNotTreatedAsTmdbOnAnimePath() {
        val meta = testMeta(id = "1429", type = ContentType.SERIES, genres = listOf("Animation"))
        assertTrue(
            "Bare numeric ID must not resolve to TMDB",
            AnimeIdResolver.parseExternalIds(meta).isEmpty()
        )
    }

    @Test
    fun issue134_modeSwitchBackToTitleReusesFreshCacheWithoutForceRefresh() = runTest {
        var aniListCalls = 0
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
            isTraktConnected = { true },
            activeProfileId = { 1 },
            hasDirectTraktOrTmdbId = { _, _ -> true },
            fetchTrakt = { _, _, _, ep, page, _, _ ->
                TraktCommentsPage(
                    items = listOf(
                        TraktCommentReview(
                            id = if (ep != null) 99L else 1L,
                            authorDisplayName = "User",
                            comment = "Body",
                            source = CommentSource.TRAKT
                        )
                    ),
                    currentPage = page,
                    pageCount = 1,
                    itemCount = 1
                )
            },
            resolveAnimeIds = { _, _, _, _ -> ResolvedAnimeIds(listOf(AnimeEntry(anilist = 10))) },
            fetchAniList = { _, _ ->
                aniListCalls++
                SourceReviewsPage(
                    List(5) {
                        TraktCommentReview(
                            id = it.toLong() + 10,
                            authorDisplayName = "AL",
                            comment = "Review $it",
                            source = CommentSource.ANILIST
                        )
                    }
                )
            },
            fetchMyAnimeList = { _, _, _ -> MalFetchResult(emptyList()) }
        )

        val meta = testMeta(id = "tt2560140", type = ContentType.SERIES, genres = listOf("Animation"))
        repo.getCommentsPage(meta, page = 1, forceRefresh = false)
        assertEquals(1, aniListCalls)

        // Switch to episode (cached load) and back to title (cached load): fresh 10m cache must be reused.
        repo.getCommentsPage(meta, targetEpisode = episode, page = 1, forceRefresh = false)
        repo.getCommentsPage(meta, page = 1, forceRefresh = false)
        assertEquals(1, aniListCalls)
    }

    @Test
    fun issue135_commentsRowFocusTargetRoutesToMountedElementOrSkipsAbove() {
        assertEquals(
            CommentsRowFocusTarget.REVIEW_CARD,
            resolveCommentsRowFocusTarget(true, isLoading = false, hasError = false, hasComments = true, canToggleEpisodeComments = false)
        )
        assertEquals(
            CommentsRowFocusTarget.RETRY,
            resolveCommentsRowFocusTarget(true, isLoading = false, hasError = true, hasComments = false, canToggleEpisodeComments = false)
        )
        assertEquals(
            CommentsRowFocusTarget.MODE_CONTROLS,
            resolveCommentsRowFocusTarget(true, isLoading = false, hasError = false, hasComments = false, canToggleEpisodeComments = true)
        )
        assertEquals(
            CommentsRowFocusTarget.SKIP_TO_ABOVE,
            resolveCommentsRowFocusTarget(true, isLoading = false, hasError = false, hasComments = false, canToggleEpisodeComments = false)
        )
        assertEquals(
            CommentsRowFocusTarget.SKIP_TO_ABOVE,
            resolveCommentsRowFocusTarget(false, isLoading = false, hasError = false, hasComments = true, canToggleEpisodeComments = true)
        )
    }

    @Test
    fun issue136_serverItemHasCommentsWhenItHasAPublicIdAndNeverSendsTheServerReference() {
        val withImdb = testMeta(
            id = "srv1:conn1:item1",
            type = ContentType.SERIES,
            genres = listOf("Animation"),
            imdbId = "tt2560140"
        )
        val context = CommentsAudienceContext(
            commentsEnabled = true,
            traktAuthenticated = false,
            isServerItem = true,
            rawAnimeCandidate = false,
            tmdbAnimationGenre = false
        )
        assertNull(resolveCommentsRequestMeta(withImdb.copy(imdbId = null), "srv1:conn1:item1", "series", context))

        val resolved = resolveCommentsRequestMeta(withImdb, "srv1:conn1:item1", "series", context)
        assertNotNull(resolved)
        assertEquals("tt2560140", resolved!!.meta.id)
        assertNull(resolved.fallbackItemId)
    }

    @Test
    fun issue137_ratingPosterHostComparisonIsCaseInsensitiveAndIgnoresPathAndQuery() {
        assertTrue(CustomPosterUrlResolver.isRatingPosterUrl("https://API.RatingPosterDB.com/key/imdb/poster-default/tt1234567.jpg"))
        assertTrue(CustomPosterUrlResolver.isRatingPosterUrl("https://sub.AIORATINGS.COM/p/tt1234567.jpg"))
        assertTrue(CustomPosterUrlResolver.isRpdbPattern("https://API.RatingPosterDB.com/{api_key}/{id_type}/{id}.jpg"))
        assertFalse(CustomPosterUrlResolver.isRatingPosterUrl("https://example.com/posters/ratingposterdb.com/tt1234567.jpg"))
        assertFalse(CustomPosterUrlResolver.isRatingPosterUrl("https://cdn.example.com/img.jpg?ref=aioratings.com"))
        assertFalse(CustomPosterUrlResolver.isRatingPosterUrl("https://notratingposterdb.com/tt1234567.jpg"))
        assertFalse(CustomPosterUrlResolver.isRpdbPattern("https://example.com/{id}?src=top-posters.com"))
    }

    @Test
    fun issue138_staleGuardRejectsResultAfterAuthChange() {
        val meta = testMeta(id = "tt2560140", type = ContentType.SERIES, genres = listOf("Animation"))
        val state = MetaDetailsUiState(meta = meta, commentsMode = CommentsMode.TITLE)
        assertTrue(
            isCommentsResultStale(
                state = state,
                metaId = meta.id,
                profileId = 1,
                activeProfileId = 1,
                mode = CommentsMode.TITLE,
                episodeTarget = null,
                traktAuthenticatedAtRequest = true,
                currentTraktAuthenticated = false
            )
        )
    }

    @Test
    fun mediaServerExternalIdsSupportEveryIdKindAndPriorityWithoutReadingOpaqueServerId() {
        val base = testMeta(id = "srv1:conn1:99999", type = ContentType.SERIES, genres = emptyList())

        // Opaque server id alone is never read as a number and is not anime.
        assertFalse(AnimeIdResolver.isAnimeCandidate(base))
        assertTrue(AnimeIdResolver.parseExternalIds(base).isEmpty())

        // Kitsu via externalIds: anime candidate + direct Kitsu lookup.
        val kitsuMeta = base.copy(externalIds = TrackingExternalIds(kitsu = 7442L))
        assertTrue(AnimeIdResolver.isAnimeCandidate(kitsuMeta))
        assertEquals(listOf(MediaExternalId.Kitsu(7442)), AnimeIdResolver.parseExternalIds(kitsuMeta))
        assertEquals(7442, AnimeIdResolver.knownIds(kitsuMeta).kitsu)

        // MyAnimeList via externalIds: anime candidate + direct MAL id without the list.
        val malMeta = base.copy(externalIds = TrackingExternalIds(mal = 16498L))
        assertTrue(AnimeIdResolver.isAnimeCandidate(malMeta))
        assertEquals(listOf(MediaExternalId.MyAnimeList(16498)), AnimeIdResolver.parseExternalIds(malMeta))
        assertEquals(listOf(16498), AnimeIdResolver.directIds(malMeta).malIds)

        // AniList via externalIds: anime candidate + direct AniList id without the list.
        val aniListMeta = base.copy(externalIds = TrackingExternalIds(anilist = 16498L))
        assertTrue(AnimeIdResolver.isAnimeCandidate(aniListMeta))
        assertEquals(listOf(MediaExternalId.AniList(16498)), AnimeIdResolver.parseExternalIds(aniListMeta))
        assertEquals(listOf(16498), AnimeIdResolver.directIds(aniListMeta).anilistIds)

        // IMDb via externalIds.
        val imdbMeta = base.copy(genres = listOf("Animation"), externalIds = TrackingExternalIds(imdb = "tt2560140"))
        assertEquals(listOf(MediaExternalId.Imdb("tt2560140")), AnimeIdResolver.parseExternalIds(imdbMeta))

        // TMDB via externalIds.
        val tmdbMeta = base.copy(genres = listOf("Animation"), externalIds = TrackingExternalIds(tmdb = 1429L))
        assertEquals(listOf(MediaExternalId.Tmdb(1429)), AnimeIdResolver.parseExternalIds(tmdbMeta))

        // Priority: direct anime before IMDb, IMDb before TMDB, and numbers in meta.id go first.
        val imdbAndTmdb = base.copy(
            genres = listOf("Animation"),
            externalIds = TrackingExternalIds(imdb = "tt2560140", tmdb = 1429L)
        )
        assertEquals(
            listOf(MediaExternalId.Imdb("tt2560140"), MediaExternalId.Tmdb(1429)),
            AnimeIdResolver.parseExternalIds(imdbAndTmdb)
        )
        val idFirst = testMeta(id = "anilist:100").copy(
            externalIds = TrackingExternalIds(anilist = 200L, imdb = "tt2560140", tmdb = 1429L)
        )
        assertEquals(MediaExternalId.AniList(100), AnimeIdResolver.parseExternalIds(idFirst).first())

        // Server item policy extracts trusted public ID for TMDB-only or AniList-only server title.
        val resolvedTmdb = resolveCommentsRequestMeta(
            meta = tmdbMeta,
            fallbackItemId = "srv1:conn1:99999",
            fallbackItemType = "series",
            ctx = CommentsAudienceContext(true, false, isServerItem = true, false, false)
        )
        assertNotNull(resolvedTmdb)
        assertEquals("tmdb:1429", resolvedTmdb!!.meta.id)
        assertNull(resolvedTmdb.fallbackItemId)
    }

    @Test
    fun issue131_mixedVideosFilterPerVideoAndDeriveEligiblePickerSeasons() {
        val season0Special = Video("ep-s0", "Special", null, null, season = 0, episode = 1, overview = null)
        val season1Unnumbered = Video("ep-s1-noep", "Recap", null, null, season = 1, episode = null, overview = null)
        val season2Numbered = Video("ep-s2-1", "Episode 1", null, null, season = 2, episode = 1, overview = null)
        val season2SiblingNoEp = Video("ep-s2-noep", "Bonus", null, null, season = 2, episode = null, overview = null)
        val meta = testMeta(id = "tt2560140", type = ContentType.SERIES, genres = listOf("Animation"))
            .copy(videos = listOf(season0Special, season1Unnumbered, season2Numbered, season2SiblingNoEp))

        // Per-video predicate accepts numbered episodes and rejects season-only siblings.
        assertTrue(isRealEpisodeVideo(meta, season2Numbered))
        assertFalse(isRealEpisodeVideo(meta, season2SiblingNoEp))
        assertFalse(isRealEpisodeVideo(meta, season1Unnumbered))
        assertTrue(isRealEpisodeVideo(meta, season0Special))

        // Eligible episodes and seasons exclude season 1 (no selectable episode) and put regular season 2 before season 0.
        assertEquals(listOf("ep-s0", "ep-s2-1"), eligibleCommentEpisodes(meta).map { it.id })
        assertEquals(listOf(2, 0), eligibleCommentSeasons(eligibleCommentEpisodes(meta)))

        // Picker opens on numbered regular season 2 even when season 0 or unnumbered season 1 comes first.
        assertEquals(
            2,
            defaultCommentPickerSeason(
                eligibleSeasons = eligibleCommentSeasons(eligibleCommentEpisodes(meta)),
                selectedEpisode = null,
                preferredSeason = 1
            )
        )
    }

    @Test
    fun issue135_detailFocusTargetsNeverSelectUnmountedRatingsOrComments() {
        val s0Only = listOf(Video("s0e1", "Special", null, null, season = 0, episode = 1, overview = null))
        val s1Numbered = listOf(Video("s1e1", "Ep 1", null, null, season = 1, episode = 1, overview = null))
        val s1UnnumberedS2Numbered = listOf(
            Video("s1-noep", "Recap", null, null, season = 1, episode = null, overview = null),
            Video("s2e1", "Ep 1", null, null, season = 2, episode = 1, overview = null)
        )
        assertFalse(hasMountedRatingsTabs(isLoading = true, error = null, videos = s1Numbered))
        assertFalse(hasMountedRatingsTabs(isLoading = false, error = "err", videos = s1Numbered))
        assertFalse(hasMountedRatingsTabs(isLoading = false, error = null, videos = s0Only))
        assertTrue(hasMountedRatingsTabs(isLoading = false, error = null, videos = s1Numbered))
        assertTrue(hasMountedRatingsGrid(isLoading = false, error = null, videos = s1Numbered))
        assertTrue(hasMountedRatingsTabs(isLoading = false, error = null, videos = s1UnnumberedS2Numbered))
        assertFalse(hasMountedRatingsGrid(isLoading = false, error = null, videos = s1UnnumberedS2Numbered))

        val base = DetailFocusTargetsState(
            isSeries = true,
            hasSeasonDown = true,
            shouldSplitCollection = false,
            hasCollection = false,
            hasVisiblePeopleSection = true,
            hasVisiblePeopleTabs = true,
            activePeopleTab = PeopleSectionTab.RATINGS,
            hasRatingsTabs = false,
            hasRatingsGrid = false,
            shouldShowCommentsSection = true,
            isCommentsLoading = false,
            hasCommentsError = false,
            hasComments = false,
            canToggleEpisodeComments = false
        )

        // Ratings active without mounted grid/tabs: Up goes to active people tab (not unmounted ratingsGrid).
        assertEquals(DetailFocusTarget.ACTIVE_PEOPLE_TAB, resolveCommentsUpTarget(base))
        // Ratings active without tabs bar either: falls back to episodes row (or hero for movie).
        assertEquals(DetailFocusTarget.SEASON_DOWN, resolveCommentsUpTarget(base.copy(hasVisiblePeopleTabs = false)))
        assertEquals(DetailFocusTarget.HERO_PLAY, resolveCommentsUpTarget(base.copy(hasVisiblePeopleTabs = false, isSeries = false)))
        // Ratings grid mounted: Up targets ratingsGrid; season tabs mounted without grid (e.g. season 1 unnumbered, season 2 numbered): Up targets ratingsContent.
        assertEquals(DetailFocusTarget.RATINGS_GRID, resolveCommentsUpTarget(base.copy(hasRatingsTabs = true, hasRatingsGrid = true)))
        assertEquals(DetailFocusTarget.RATINGS_CONTENT, resolveCommentsUpTarget(base.copy(hasRatingsTabs = true, hasRatingsGrid = false)))
        // Split collection takes precedence above comments.
        assertEquals(DetailFocusTarget.COLLECTION_SECTION, resolveCommentsUpTarget(base.copy(shouldSplitCollection = true, hasCollection = true)))
        // Other people tabs target their mounted section.
        assertEquals(DetailFocusTarget.CAST_SECTION, resolveCommentsUpTarget(base.copy(activePeopleTab = PeopleSectionTab.CAST)))
        assertEquals(DetailFocusTarget.MORE_LIKE_SECTION, resolveCommentsUpTarget(base.copy(activePeopleTab = PeopleSectionTab.MORE_LIKE_THIS)))
        assertEquals(DetailFocusTarget.TRAILER_SECTION, resolveCommentsUpTarget(base.copy(activePeopleTab = PeopleSectionTab.TRAILER)))
        assertEquals(DetailFocusTarget.COLLECTION_SECTION, resolveCommentsUpTarget(base.copy(activePeopleTab = PeopleSectionTab.COLLECTION)))

        // Fast landing skips unmounted ratings and empty/loading comments without mode controls.
        assertNull(resolveFastLandingTarget("cast_or_more_like", base))
        assertEquals(DetailFocusTarget.RATINGS_CONTENT, resolveFastLandingTarget("cast_or_more_like", base.copy(hasRatingsTabs = true)))
        assertNull(resolveFastLandingTarget("trakt_comments", base))
        assertNull(resolveFastLandingTarget("trakt_comments", base.copy(isCommentsLoading = true)))
        assertEquals(DetailFocusTarget.COMMENTS_MODE_CONTROLS, resolveFastLandingTarget("trakt_comments", base.copy(canToggleEpisodeComments = true)))
        assertEquals(DetailFocusTarget.COMMENTS_ROW_ENTRY, resolveFastLandingTarget("trakt_comments", base.copy(hasCommentsError = true)))
        assertEquals(DetailFocusTarget.COMMENTS_ROW_ENTRY, resolveFastLandingTarget("trakt_comments", base.copy(hasComments = true)))
    }

    @Test
    fun issue148_commentsSectionStaysUnder48KbAndWithinGrowthAllowance() {
        val size = repoFile("src/main/java/com/nuvio/tv/ui/screens/detail/CommentsSection.kt").length()
        assertTrue("CommentsSection.kt is $size bytes, exceeds 49152 (48 KB)", size <= 49_152L)
        assertTrue("CommentsSection.kt is $size bytes, exceeds 48267 + 2048", size <= 48_267L + 2_048L)
    }
}
