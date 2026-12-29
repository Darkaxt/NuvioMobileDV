package com.nuvio.tv.data.repository.animereviews

import com.nuvio.tv.data.repository.TraktCommentsPage
import com.nuvio.tv.domain.model.CommentSource
import com.nuvio.tv.domain.model.TraktCommentReview
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val HOUR = 60 * 60_000L
private const val DAY = 24 * HOUR

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class AnimeListStoreTest {
    private val platform = FakeAnimeListPlatform()
    private var now = 100 * DAY
    private var store = platform.store({ now })

    private fun startAgain() {
        store = platform.store({ now })
    }

    private suspend fun frieren(isRetry: Boolean = false, waits: Boolean = true): List<Int?>? =
        store.find(waits, isRetry) { list -> list.find(MediaExternalId.Imdb("tt22248376")).map { it.anilist } }

    private val seasons = listOf<Int?>(154587, 182255, 209939)

    private fun review(id: Long) =
        TraktCommentReview(id = id, authorDisplayName = "U$id", comment = "text $id", source = CommentSource.ANILIST)

    private fun repository(aniListAsked: MutableList<ResolvedAnimeIds>) = AnimeCommentsRepositoryCore(
        isTraktConnected = { false },
        activeProfileId = { 1 },
        hasDirectTraktOrTmdbId = { _, _ -> false },
        fetchTrakt = { _, _, _, _, page, _, _ -> TraktCommentsPage(emptyList(), page, 0, 0) },
        resolveAnimeIds = { meta, id, type, isRetry -> AnimeIdResolver.resolve(meta, id, type, store, isRetry) },
        fetchAniList = { ids, _ ->
            aniListAsked += ids
            SourceReviewsPage(List(5) { review(it.toLong()) })
        },
        fetchMyAnimeList = { _, _, _ -> MalFetchResult(emptyList()) }
    )

    private val title = testMeta(id = "tt22248376", genres = listOf("Animation"))

    @Test
    fun copyIsUsedForAWeekAlsoAfterANewStart() = runTest {
        assertEquals(seasons, frieren())
        startAgain()
        now += 7 * DAY - 1
        assertEquals(seasons, frieren())
        assertEquals(listOf<String?>(null), platform.asked)
    }

    @Test
    fun oldCopyIsUsedAtOnceAndRenewedForTheNextLookup() = runTest {
        frieren()
        now += 7 * DAY
        startAgain()
        platform.etag = "\"2\""
        platform.published = "[${AnimeListFixture.ATTACK_ON_TITAN}]"
        val answer = CompletableDeferred<Unit>()
        platform.beforeAnswer = { answer.await() }
        assertEquals(seasons, frieren())
        assertEquals(seasons, frieren())
        assertEquals(listOf(null, "\"1\""), platform.asked)
        answer.complete(Unit)
        assertEquals(emptyList<Int?>(), frieren())

        startAgain()
        assertEquals(emptyList<Int?>(), frieren())
        assertEquals(2, platform.asked.size)
    }

    @Test
    fun unchangedListIsGoodForAnotherWeek() = runTest {
        frieren()
        now += 7 * DAY
        assertEquals(seasons, frieren())
        now += 7 * DAY - 1
        startAgain()
        assertEquals(seasons, frieren())
        assertEquals(listOf(null, "\"1\""), platform.asked)
        now += 1
        frieren()
        assertEquals(listOf(null, "\"1\"", "\"1\""), platform.asked)
    }

    @Test
    fun badDownloadNeverReplacesTheCopyAndIsNotRepeatedForAnHour() = runTest {
        frieren()
        val copy = platform.files.getValue("anime-list.bin")
        platform.etag = "\"2\""
        val good = platform.published
        val failures = listOf<() -> Unit>(
            { platform.status = 503 },
            { platform.status = 404 },
            { platform.beforeAnswer = { throw IllegalStateException("no network") } },
            { platform.published = good.dropLast(30) },
            { platform.published = "<html></html>" },
            { platform.published = "[]" },
        )
        now += 7 * DAY
        for (fail in failures) {
            platform.status = 200
            platform.beforeAnswer = {}
            platform.published = good
            platform.etag = "\"2\""
            fail()
            val before = platform.asked.size
            assertEquals(seasons, frieren())
            assertEquals(before + 1, platform.asked.size)
            now += HOUR - 1
            assertEquals(seasons, frieren())
            // With a copy the page's Retry does not ask sooner either, nor does a new start.
            startAgain()
            assertEquals(seasons, frieren(isRetry = true))
            assertEquals(before + 1, platform.asked.size)
            assertArrayEquals(copy, platform.files.getValue("anime-list.bin"))
            now += 1
        }
    }

    @Test
    fun withoutACopyAFailureWaitsForAnHourOrForRetry() = runTest {
        platform.status = 503
        assertIllegalState { frieren() }
        assertIllegalState { frieren() }
        startAgain()
        assertIllegalState { frieren() }
        assertEquals(1, platform.asked.size)
        assertIllegalState { frieren(isRetry = true) }
        assertEquals(2, platform.asked.size)

        platform.status = 200
        assertEquals(seasons, frieren(isRetry = true))
        assertEquals(3, platform.asked.size)
    }

    @Test
    fun anHourAfterTheFailureItIsAskedAgainWithoutRetry() = runTest {
        platform.status = 503
        assertIllegalState { frieren() }
        platform.status = 200
        now += HOUR
        assertEquals(seasons, frieren())
    }

    @Test
    fun damagedCopyIsFetchedAgainInFull() = runTest {
        frieren()
        platform.files.getValue("anime-list.bin").let { it[it.size / 2] = (it[it.size / 2] + 1).toByte() }
        startAgain()
        assertEquals(seasons, frieren())
        assertEquals(listOf<String?>(null, null), platform.asked)
        assertNotNull(AnimeList.fromByteArray(platform.files.getValue("anime-list.bin")))
    }

    @Test
    fun damagedStateOrAChangedClockOnlyAsksAgain() = runTest {
        frieren()
        platform.files["anime-list.state"] = "x".encodeToByteArray()
        startAgain()
        assertEquals(seasons, frieren())
        assertEquals(2, platform.asked.size)
        now -= 50 * DAY
        startAgain()
        assertEquals(seasons, frieren())
        assertEquals(3, platform.asked.size)
    }

    @Test
    fun fullDiskKeepsTheListForThisRunAndTheOldCopyWhole() = runTest {
        platform.canWrite = false
        assertEquals(seasons, frieren())
        assertEquals(seasons, frieren())
        assertEquals(1, platform.asked.size)
        assertTrue(platform.files.isEmpty())
    }

    /** The list A on the disk, and B only in memory because it could not be saved. */
    private suspend fun keepNewListInMemoryOnly() {
        platform.published = "[${AnimeListFixture.ATTACK_ON_TITAN}]"
        assertEquals(emptyList<Int?>(), frieren())
        platform.published = AnimeListFixture.ALL
        platform.etag = "\"2\""
        platform.canWrite = false
        now += 7 * DAY
        frieren()
        assertEquals(seasons, frieren())
        platform.canWrite = true
        now += 7 * DAY
    }

    @Test
    fun listThatCouldNotBeSavedIsSavedWithTheNextAnswer() = runTest {
        keepNewListInMemoryOnly()
        assertEquals(seasons, frieren())
        assertEquals(listOf(null, "\"1\"", "\"2\""), platform.asked)
        startAgain()
        assertEquals(seasons, frieren())
        assertEquals(3, platform.asked.size)
    }

    @Test
    fun failureAfterAnUnsavedListDoesNotMakeTheSavedOneCurrent() = runTest {
        keepNewListInMemoryOnly()
        platform.status = 503
        assertEquals(seasons, frieren())
        platform.status = 200
        startAgain()
        // The failure's pause holds; then the list on the disk is asked for with its own mark.
        assertEquals(emptyList<Int?>(), frieren())
        now += HOUR
        frieren()
        assertEquals(listOf(null, "\"1\"", "\"2\"", "\"1\""), platform.asked)
        assertEquals(seasons, frieren())
    }

    @Test
    fun twoPagesShareOneDownload() = runTest {
        val answer = CompletableDeferred<Unit>()
        platform.beforeAnswer = { answer.await() }
        val pages = List(2) { async { frieren() } }
        runCurrent()
        answer.complete(Unit)
        assertEquals(listOf<List<Int?>?>(seasons, seasons), pages.map { it.await() })
        assertEquals(1, platform.asked.size)
    }

    @Test
    fun leavingThePageDoesNotEndTheDownload() = runTest {
        val answer = CompletableDeferred<Unit>()
        platform.beforeAnswer = { answer.await() }
        val page = launch { frieren() }
        runCurrent()
        page.cancel()
        page.join()
        answer.complete(Unit)
        assertEquals(seasons, frieren())
        assertEquals(1, platform.asked.size)
    }

    @Test
    fun pageWaitsEightSecondsAndItsRetryJoinsTheSameDownload() = runTest {
        val answer = CompletableDeferred<Unit>()
        platform.beforeAnswer = { answer.await() }
        val asked = mutableListOf<ResolvedAnimeIds>()
        val repository = repository(asked)
        assertIllegalState { repository.getCommentsPage(title) }
        assertEquals(8_000L, testScheduler.currentTime)
        assertTrue(asked.isEmpty())

        answer.complete(Unit)
        assertEquals(5, repository.getCommentsPage(title, forceRefresh = true).items.size)
        assertEquals(listOf(154587, 182255, 209939), asked.single().anilistIds)
        assertEquals(1, platform.asked.size)
    }

    @Test
    fun retryOfThePageAsksAgainAtOnce() = runTest {
        platform.status = 503
        val repository = repository(mutableListOf())
        assertIllegalState { repository.getCommentsPage(title) }
        platform.status = 200
        assertIllegalState { repository.getCommentsPage(title) }
        assertEquals(1, platform.asked.size)
        assertEquals(5, repository.getCommentsPage(title, forceRefresh = true).items.size)
        assertEquals(2, platform.asked.size)
    }

    @Test
    fun titleWithItsOwnNumberDoesNotWaitButStartsTheDownload() = runTest {
        val answer = CompletableDeferred<Unit>()
        platform.beforeAnswer = { answer.await() }
        val asked = mutableListOf<ResolvedAnimeIds>()
        val repository = repository(asked)
        val direct = testMeta(id = "mal:59978")
        assertEquals(5, repository.getCommentsPage(direct).items.size)
        assertEquals(0L, testScheduler.currentTime)
        assertEquals(listOf(59978) to emptyList<Int>(), asked.single().let { it.malIds to it.anilistIds })
        assertEquals(1, platform.asked.size)
        assertNotNull(AnimeIdResolver.resolve(direct, list = store).lookupError)

        answer.complete(Unit)
        val complete = AnimeIdResolver.resolve(direct, list = store)
        assertNull(complete.lookupError)
        assertEquals(listOf(182255), complete.anilistIds)
    }
}
