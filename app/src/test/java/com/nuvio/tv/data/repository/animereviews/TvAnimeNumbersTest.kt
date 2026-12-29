package com.nuvio.tv.data.repository.animereviews

import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.tracking.TrackingExternalIds
import com.nuvio.tv.data.local.TraktAuthDataStore
import com.nuvio.tv.data.repository.TraktCommentsPage
import com.nuvio.tv.data.repository.TraktCommentsService
import com.nuvio.tv.domain.model.CommentSource
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.Meta
import com.nuvio.tv.domain.model.TraktCommentReview
import com.nuvio.tv.domain.model.Video
import com.nuvio.tv.ui.screens.detail.CommentsAudienceContext
import com.nuvio.tv.ui.screens.detail.extractTrustedPublicId
import com.nuvio.tv.ui.screens.detail.resolveCommentsRequestMeta
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** Which numbers of a title count, and that a title once taken for an anime stays one. */
class TvAnimeNumbersTest {
    private val attackOnTitan = listOf(16498, 20958, 99147, 104578, 110277, 131681, 18397)
    private val frieren = listOf(154587, 182255, 209939)
    private val serverId = "srv1:conn1:99999"

    private val platform = FakeAnimeListPlatform()
    private val list = platform.store()

    private suspend fun seasons(meta: Meta): List<Int> = AnimeIdResolver.resolve(meta, list = list).anilistIds

    @Test
    fun titlesFindTheirOwnEntries() = runTest {
        assertEquals(frieren, seasons(testMeta(id = "tt22248376")))
        assertEquals(frieren, seasons(testMeta(id = "tmdb:209867")))
        assertEquals(attackOnTitan, seasons(testMeta(id = "tt2560140")))
        assertEquals(listOf(20954), seasons(testMeta(id = "tmdb:378064", type = ContentType.MOVIE)))
        assertEquals(listOf(182255), seasons(testMeta(id = "mal:59978")))
        assertEquals(listOf(16498), seasons(testMeta(id = "kitsu:7442")))
        assertEquals(frieren, seasons(testMeta(id = "Frieren").copy(externalIds = TrackingExternalIds(tmdb = 209867))))
        assertEquals(1, platform.asked.size)
    }

    @Test
    fun cartoonWithoutAnEntryShowsOnlyTraktsComments() = runTest {
        val comment = TraktCommentReview(id = 1, authorDisplayName = "U", comment = "text", source = CommentSource.TRAKT)
        val repository = AnimeCommentsRepositoryCore(
            isTraktConnected = { true },
            activeProfileId = { 1 },
            hasDirectTraktOrTmdbId = { _, _ -> true },
            fetchTrakt = { _, _, _, _, page, _, _ -> TraktCommentsPage(listOf(comment), page, 1, 1) },
            resolveAnimeIds = { meta, id, type, isRetry -> AnimeIdResolver.resolve(meta, id, type, list, isRetry) },
            fetchAniList = { _, _ -> throw AssertionError("AniList was asked") },
            fetchMyAnimeList = { _, _, _ -> throw AssertionError("MyAnimeList was asked") }
        )
        val cartoon = testMeta(id = "tt0096697", genres = listOf("Animation"))
        assertEquals(listOf(comment), repository.getCommentsPage(cartoon).items)
    }

    /** What the real repository tells Trakt about a number that names no service. */
    private fun bareNumberAllowed(meta: Meta, episode: Video?): List<Boolean> {
        val allowed = mutableListOf<Boolean>()
        val trakt = mockk<TraktCommentsService> {
            every { hasDirectOrTmdbId(any(), any(), any()) } returns true
            coEvery { getCommentsPage(any(), any(), any(), any(), any(), any(), any()) } answers {
                allowed += arg<Boolean>(6)
                TraktCommentsPage(emptyList(), 1, 0, 0)
            }
        }
        val profiles = mockk<ProfileManager> { every { activeProfileId } returns MutableStateFlow(1) }
        val auth = mockk<TraktAuthDataStore> { every { isEffectivelyAuthenticated } returns flowOf(true) }
        val offline = OkHttpClient.Builder().addInterceptor { throw IOException("no network in this test") }.build()
        val lists = mockk<AndroidAnimeListPlatform> {
            every { read(any()) } returns null
            every { write(any(), any()) } returns Unit
            coEvery { download(any(), any(), any()) } returns AnimeListAnswer(503, null)
        }
        val repository = AnimeCommentsRepository(trakt, auth, profiles, offline, lists)
        // Without reviews and with failed services the page ends in an error; only the question to Trakt counts here.
        runBlocking {
            try {
                repository.getCommentsPage(meta, targetEpisode = episode, forceAnimeCandidate = true)
            } catch (_: Exception) {
                // See above.
            }
        }
        return allowed
    }

    @Test
    fun titleTakenForAnAnimeByThePageStaysOneForTrakt() {
        // Its genres are translated, so nothing in the title itself says that it is an anime.
        val title = testMeta(id = "1429", genres = listOf("Animación"), imdbId = "tt22248376")
        assertFalse(AnimeIdResolver.isAnimeCandidate(title))
        assertEquals(listOf(false), bareNumberAllowed(title, episode = null))
        val episode = Video(
            id = "1429:1:1", title = "Ep 1", released = null, thumbnail = null, overview = null, season = 1, episode = 1
        )
        assertEquals(listOf(false), bareNumberAllowed(title, episode))
    }

    @Test
    fun numbersThatDoNotFitAreNone() {
        val trakt = TraktCommentsService(mockk(), mockk(), mockk())
        for (bad in listOf(Int.MAX_VALUE + 1L, 4_294_967_297L, 0L, -5L)) {
            val numbers = TrackingExternalIds(tmdb = bad, trakt = bad, mal = bad, anilist = bad, kitsu = bad)
            val title = testMeta(id = serverId).copy(externalIds = numbers)
            assertFalse("$bad", trakt.hasDirectOrTmdbId(title, null))
            assertFalse("$bad", AnimeIdResolver.isAnimeCandidate(title))
            assertTrue("$bad", AnimeIdResolver.parseExternalIds(title).isEmpty())
            assertNull("$bad", extractTrustedPublicId(title))
        }
        assertTrue(trakt.hasDirectOrTmdbId(testMeta(id = serverId).copy(externalIds = TrackingExternalIds(tmdb = 603)), null))
    }

    @Test
    fun severalNumbersOfAServerTitleAreOneSeasonAndAniListComesFirst() {
        val numbers = TrackingExternalIds(imdb = "tt2560140", tmdb = 1429, mal = 111, anilist = 222, kitsu = 333)
        val title = testMeta(id = serverId).copy(externalIds = numbers)
        assertEquals(
            listOf(MediaExternalId.AniList(222), MediaExternalId.MyAnimeList(111), MediaExternalId.Kitsu(333)),
            AnimeIdResolver.parseExternalIds(title, serverId)
        )
        assertEquals("anilist:222", extractTrustedPublicId(title))
        val direct = AnimeIdResolver.directIds(title)
        assertEquals(listOf(222) to listOf(111), direct.anilistIds to direct.malIds)
        assertFalse(direct.isMultiSeason)
        // The number in the title's own id comes before the others.
        assertEquals(5, AnimeIdResolver.knownIds(title.copy(id = "anilist:5")).anilist)
    }

    @Test
    fun serversOwnReferenceIsNeverReadAsANumber() {
        for (id in listOf("srv1:conn1:tt1234567", "srv1:tt1234567:5", "srv1:conn1:1429")) {
            val title = testMeta(id = id, genres = listOf("Animation"))
            assertTrue(id, AnimeIdResolver.parseExternalIds(title, id).isEmpty())
            val context = CommentsAudienceContext(
                commentsEnabled = true,
                traktAuthenticated = true,
                isServerItem = true,
                rawAnimeCandidate = false,
                tmdbAnimationGenre = false
            )
            assertNull(id, resolveCommentsRequestMeta(title, id, "series", context))
        }
    }
}
