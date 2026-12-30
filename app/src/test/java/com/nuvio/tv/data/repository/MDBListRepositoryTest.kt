package com.nuvio.tv.data.repository

import com.nuvio.tv.core.tracking.TrackingExternalIds
import com.nuvio.tv.data.mdblist.MdbListScoresStorage
import com.nuvio.tv.data.mdblist.MdbListScoresStore
import com.nuvio.tv.data.mdblist.MdbListServer
import com.nuvio.tv.data.mdblist.MdbListTestApp
import com.nuvio.tv.data.mdblist.MdbListTestScoresServer
import com.nuvio.tv.data.mdblist.MdbListTestServer
import com.nuvio.tv.data.mdblist.testMeta
import com.nuvio.tv.data.mdblist.testPreview
import com.nuvio.tv.domain.model.MDBListSettings
import com.nuvio.tv.domain.model.RottenTomatoesStatus
import com.nuvio.tv.domain.model.filterKey
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Hero, prefetch, title page and filter bar with the one store below them. */
@OptIn(ExperimentalCoroutinesApi::class)
class MDBListRepositoryTest {
    private var now = 1_800_000_000_000L
    private val mdbList = MdbListTestServer { now }.apply { body = { MEDIA } }
    private val pair = requireNotNull(MdbListServer.of("https://scores.example", "server-key"))
    private val keyOnly = MDBListSettings(enabled = true, apiKey = "key-one")

    private fun TestScope.app(settings: MDBListSettings = keyOnly) = MdbListTestApp(backgroundScope, mdbList, { now }, settings)
    private fun repository(app: MdbListTestApp) = MDBListRepository(app.scores, app.settingsDataStore)
    private val film = testMeta("tt1234567", "movie")
    private suspend fun MDBListRepository.ratings() = getRatingsForMeta(film, film.id, "movie")

    @Test
    fun `ratings are available with a key, an account or a server while the switch is on`() = runTest {
        val app = app()
        val repository = repository(app)
        val none = keyOnly.copy(apiKey = "")
        assertFalse(repository.isAvailable(none))
        assertTrue(repository.isAvailable(keyOnly))
        assertTrue(repository.isAvailable(none.copy(server = pair)))
        assertFalse(repository.isAvailable(keyOnly.copy(enabled = false, server = pair)))
        app.account.connected()
        assertTrue(repository.isAvailable(none))
        // The account of the profile before does not count while the next one is loaded.
        app.profile.value = 2
        assertFalse(repository.isAvailable(none))
    }

    @Test
    fun `home and detail share one question and sites are chosen from its answer`() = runTest {
        val app = app()
        val repository = repository(app)
        val home = async { repository.getImdbRatingForItem("tt1234567", "movie") }
        val detail = async { repository.ratings() }
        assertEquals(8.1, home.await())
        val ratings = assertNotNull(detail.await()).ratings
        assertEquals(
            listOf(8.1, 81.0, 78.0, 4.2, 72.0, 85.0, 75.0, 8.5),
            listOf(
                ratings.imdb, ratings.trakt, ratings.tmdb, ratings.letterboxd,
                ratings.tomatoes, ratings.audience, ratings.metacritic, ratings.mal
            )
        )
        assertEquals(RottenTomatoesStatus.CERTIFIED_FRESH, ratings.tomatoesStatus)
        assertEquals(RottenTomatoesStatus.VERIFIED_HOT, ratings.audienceStatus)

        app.settings.value = keyOnly.copy(showImdb = false, showAudience = false)
        val filtered = assertNotNull(repository.ratings())
        assertFalse(filtered.hasImdbRating)
        assertNull(filtered.ratings.audienceStatus)
        assertFalse(filtered.ratings.audienceCertified)
        // Continue watching shows the IMDb number whatever the title page shows.
        assertEquals(8.1, repository.getImdbRatingForItem("tt1234567", "movie"))
        assertEquals(1, mdbList.questions.size)
    }

    @Test
    fun `nothing is asked without a source or a site`() = runTest {
        val app = app(keyOnly.copy(apiKey = ""))
        val repository = repository(app)
        suspend fun asked(settings: MDBListSettings): Int {
            app.settings.value = settings
            runCurrent()
            assertNull(repository.ratings())
            return mdbList.questions.size
        }
        assertEquals(0, asked(keyOnly.copy(apiKey = "")))
        assertEquals(0, asked(keyOnly.copy(enabled = false)))
        assertEquals(
            0,
            asked(
                keyOnly.copy(
                    showTrakt = false, showImdb = false, showTmdb = false, showLetterboxd = false,
                    showTomatoes = false, showAudience = false, showMetacritic = false, showMal = false
                )
            )
        )
    }

    @Test
    fun `scores of one account are not shown for another profile or account`() = runTest {
        val app = app(keyOnly.copy(apiKey = ""))
        val repository = repository(app)
        app.account.connected()
        app.account.reply(body = """[{"ids":{"imdb":"tt1234567"},"ratings":[{"source":"imdb","value":8.1}]}]""")
        assertEquals(8.1, repository.getImdbRatingForItem("tt1234567", "movie"))
        app.account.store.selectProfile(2)
        app.profile.value = 2
        runCurrent()
        assertNull(repository.getImdbRatingForItem("tt1234567", "movie"))
        assertTrue(app.scores.state.value.scores.isEmpty())
        app.account.connected("profile-two")
        app.account.reply(body = """[{"ids":{"imdb":"tt1234567"},"ratings":[{"source":"imdb","value":6.3}]}]""")
        assertEquals(6.3, repository.getImdbRatingForItem("tt1234567", "movie"))
        assertEquals(listOf("access-one", "profile-two"), app.account.engine.requests.map { it.accessToken })
    }

    @Test
    fun `only the page of a title asks for new scores, first at the server`() = runTest {
        val app = app(keyOnly.copy(server = pair))
        app.server.entry = { MdbListTestScoresServer.ok(it, 60, age = 7_200) }
        val repository = repository(app)
        assertEquals(60.0, repository.ratings()?.ratings?.trakt)
        repository.getImdbRatingForItem("tt1234567", "movie")
        assertEquals(listOf(false), app.server.questions.map { it.opened })
        repository.getRatingsForMeta(film, film.id, "movie", opened = true)
        assertEquals(listOf(false, true), app.server.questions.map { it.opened })
        assertTrue(mdbList.questions.isEmpty())
    }

    @Test
    fun `an open page shows an answer that took longer than it waits`() = runTest {
        val gate = CompletableDeferred<Unit>()
        mdbList.beforeAnswer = { gate.await() }
        val app = app()
        val repository = repository(app)
        assertNull(repository.getRatingsForMeta(film, film.id, "movie", opened = true))
        val seen = mutableListOf<Double?>()
        backgroundScope.launch { repository.liveRatingsForMeta(film, film.id, "movie").collect { seen += it?.ratings?.imdb } }
        runCurrent()
        gate.complete(Unit)
        repeat(20) { runCurrent(); Thread.sleep(5) }
        assertEquals(8.1, repository.liveRatingsForMeta(film, film.id, "movie").first { it != null }?.ratings?.imdb)
    }

    @Test
    fun `titles of media servers and anime numbers are asked about by their number`() = runTest {
        mdbList.body = null
        val app = app()
        val repository = repository(app)
        app.serverTitles.see(mapOf("srv1:c1:7" to TrackingExternalIds(tmdb = 3)))
        repository.getImdbRatingForItem("srv1:c1:7", "movie")
        repository.getImdbRatingForItem("mal:9", "series")
        repository.getImdbRatingForItem("tvdb:8", "series")
        assertEquals(listOf("tmdb/movie" to "3", "mal/any" to "9", "tvdb/show" to "8"), mdbList.questions.map { it.kind to it.ids.single() })
        assertEquals(3, app.scores.state.value.scores.values.count { it.scores["trakt"] == 80 })
    }

    @Test
    fun `the filter bar gets what is there and fails only when nothing is`() = runTest {
        mdbList.body = null
        val app = app(keyOnly.copy(server = pair))
        val facts = MdbListTitleFactsRepository(app.scores, app.settingsDataStore)
        val bar = MdbListScoresStore.FilterBar()
        val items = (1..3).map { testPreview("tt$it", "movie") }
        app.server.entry = {
            if (it.endsWith("tt3")) MdbListTestScoresServer.without(it, "pending") else MdbListTestScoresServer.ok(it, 70)
        }
        assertEquals(setOf("tt1", "tt2").map { "movie:$it" }.toSet(), facts.load(items, bar).keys)
        assertEquals(70, facts.load(items.take(1), bar).getValue(items[0].filterKey).scores["trakt"])
        assertEquals("PG", facts.load(items.take(1), bar).getValue(items[0].filterKey).certification)
        val before = app.server.questions.size
        val failure = async { runCatching { facts.load(items.drop(2), bar) } }
        advanceTimeBy(60_000)
        assertNotNull(failure.await().exceptionOrNull())
        assertTrue(app.server.questions.size in before + 1..before + 4)
        // The same titles as the posters: these ask nothing more.
        val count = app.server.questions.size
        app.scores.answer(com.nuvio.tv.data.mdblist.MdbListTitleRef("imdb", "movie", "tt1"), opened = false)
        assertEquals(count, app.server.questions.size)
        app.settings.value = keyOnly.copy(enabled = false)
        runCurrent()
        assertNull(facts.scoreSources.first())
        assertFailsWith<Exception> { facts.load(items, bar) }
    }

    @Test
    fun `a title without an answer is asked about again only after Retry or in a new list`() = runTest {
        val app = app(keyOnly.copy(apiKey = "", server = pair))
        val facts = MdbListTitleFactsRepository(app.scores, app.settingsDataStore)
        var bar = MdbListScoresStore.FilterBar()
        val list = backgroundScope.launch { facts.show(bar) }
        val items = (1..3).map { testPreview("tt$it", "movie") }
        val failing = mutableSetOf("tt1", "tt3")
        app.server.entry = {
            if (it.substringAfterLast(':') in failing) MdbListTestScoresServer.without(it, "pending") else MdbListTestScoresServer.ok(it, 70)
        }
        suspend fun asked(vararg wanted: Int): List<String> {
            val before = app.server.questions.size
            val load = async { runCatching { facts.load(wanted.map { items[it - 1] }, bar) } }
            advanceTimeBy(60_000)
            load.await()
            return app.server.questions.drop(before).flatMap { it.titles }.map { it.substringAfterLast(':') }.distinct()
        }
        assertEquals(listOf("tt1"), asked(1))
        assertEquals(listOf("tt2"), asked(1, 2))
        assertEquals(emptyList<String>(), asked(1))
        failing -= "tt1"
        facts.retry(bar)
        assertEquals(listOf("tt1"), asked(1))
        assertEquals(listOf("tt3"), asked(3))
        assertEquals(emptyList<String>(), asked(3))
        list.cancel()
        runCurrent()
        assertTrue(app.scores.state.value.lists.isEmpty())
        bar = MdbListScoresStore.FilterBar()
        assertEquals(listOf("tt3"), asked(3))
    }

    @Test
    fun `removing the account forgets scores, limits and server titles, on the device too`() = runTest {
        val app = app()
        repository(app).ratings()
        app.serverTitles.keep("srv1:c1:7", TrackingExternalIds(tmdb = 3))
        runCurrent()
        assertEquals(
            setOf(MdbListScoresStorage.TITLES, MdbListScoresStorage.QUOTA, MdbListScoresStorage.SERVER_TITLES), app.storage.files.keys
        )
        app.scores.wipe()
        assertEquals(emptyMap(), app.storage.files)
        assertTrue(app.scores.state.value.scores.isEmpty())
        assertTrue(app.serverTitles.known.value.kept.isEmpty())
    }

    private companion object {
        const val MEDIA = """[{"ids":{"imdb":"tt1234567"},"ratings":[
            {"source":"imdb","value":8.1},{"source":"trakt","value":81},{"source":"tmdb","value":78},
            {"source":"letterboxd","value":4.2,"score":84},{"source":"metacritic","value":75},
            {"source":"myanimelist","value":8.5},{"source":"tomatoes","value":72},{"source":"popcorn","value":85}],
            "keywords":["certified-fresh","certified-hot"]}]"""
    }
}
