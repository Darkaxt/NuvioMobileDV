package com.nuvio.app.features.trakt

import com.nuvio.app.features.addons.RawHttpResponse
import com.nuvio.app.features.library.LibraryItem
import com.nuvio.app.features.library.LibraryProfileToken
import com.nuvio.app.features.library.LibraryRepository
import com.nuvio.app.features.profiles.ProfileRepository
import com.nuvio.app.features.tracking.TrackingRefreshIntent
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

class TraktLibraryRefreshTest {
    private class MemoryLibraryStore(var payload: String? = null) : TraktLibraryPayloadStore {
        override fun load(): String? = payload

        override fun save(payload: String) {
            this.payload = payload
        }

        override fun remove(profileId: Int) {
            payload = null
        }
    }

    private val defaultHttp = TraktLibraryRepository.http
    private val defaultHeaders = TraktLibraryRepository.headers
    private val defaultIsAuthenticated = TraktLibraryRepository.isAuthenticated
    private val defaultNow = TraktLibraryRepository.now
    private val defaultWatchlistTitle = TraktLibraryRepository.watchlistTitle

    private val defaultLoadFailedMessage = TraktLibraryRepository.loadFailedMessage

    private val lock = SynchronizedObject()
    private val requests = mutableListOf<String>()
    private val store = MemoryLibraryStore()
    private val remote = FakeTraktSyncRemote(activities(watchlist = "w1", lists = "l1"))
    private var clock = ms("2026-12-09T10:00:00Z")
    private var watchlist = listOf("tt0000001")
    private var listDates = mapOf(7 to "a1", 8 to "b1")
    private var beforeResponse: suspend (String) -> Unit = {}
    private var failedPath: String? = null

    @BeforeTest
    fun setUp() {
        resetTraktSyncRepository(remote = remote, now = { clock })
        TraktLibraryRepository.storage = store
        TraktLibraryRepository.headers = { emptyMap() }
        TraktLibraryRepository.isAuthenticated = { true }
        TraktLibraryRepository.now = { clock }
        TraktLibraryRepository.watchlistTitle = { "Watchlist" }
        TraktLibraryRepository.loadFailedMessage = { "Load failed" }
        TraktLibraryRepository.http = TraktWriteHttp { method, url, _, _ ->
            val path = url.removePrefix("https://api.trakt.tv").substringBefore('?')
            synchronized(lock) { requests += "$method $path" }
            beforeResponse(path)
            val status = if (path == failedPath) 500 else 200
            RawHttpResponse(status = status, statusText = "", url = url, body = if (status == 200) bodyFor(path) else "", headers = emptyMap())
        }
        TraktLibraryRepository.onProfileChanged()
        runBlocking {
            TraktSyncRepository.refresh(TrackingRefreshIntent.AUTOMATIC)
            TraktLibraryRepository.refreshNow()
        }
        takeRequests()
    }

    @AfterTest
    fun tearDown() {
        store.payload = null
        // The real error text needs Android resources, so no refresh may still end after it is back.
        TraktLibraryRepository.headers = { null }
        val running = TraktLibraryRepository.refreshJob
        TraktLibraryRepository.onProfileChanged()
        runBlocking { running?.join() }
        TraktLibraryRepository.http = defaultHttp
        TraktLibraryRepository.headers = defaultHeaders
        TraktLibraryRepository.isAuthenticated = defaultIsAuthenticated
        TraktLibraryRepository.now = defaultNow
        TraktLibraryRepository.watchlistTitle = defaultWatchlistTitle
        TraktLibraryRepository.loadFailedMessage = defaultLoadFailedMessage
    }

    @Test
    fun `nothing is fetched again while the Trakt dates stay the same`() = runBlocking {
        clock += 6 * 60_000L

        TraktLibraryRepository.ensureFresh()

        assertEquals(2, remote.activitiesCalls)
        assertEquals(emptyList(), takeRequests())
    }

    @Test
    fun `a changed watchlist fetches only the watchlist`() = runBlocking {
        watchlist = listOf("tt0000001", "tt0000002")
        remote.activities = activities(watchlist = "w2", lists = "l1")
        clock += 6 * 60_000L

        TraktLibraryRepository.ensureFresh()
        waitUntil { TraktLibraryRepository.isInAnyList("tt0000002", "movie") }

        assertEquals(
            setOf("GET /users/me/watchlist/movies/rank", "GET /users/me/watchlist/shows/rank"),
            takeRequests().toSet(),
        )
        assertTrue(TraktLibraryRepository.isInAnyList("tt0000007", "movie"))
    }

    @Test
    fun `a changed list fetches only that list`() = runBlocking {
        listDates = mapOf(7 to "a1", 8 to "b2")
        remote.activities = activities(watchlist = "w1", lists = "l2")
        clock += 6 * 60_000L

        TraktLibraryRepository.ensureFresh()
        waitUntil { !TraktLibraryRepository.uiState.value.isLoading }

        assertEquals(
            setOf("GET /users/me/lists", "GET /users/me/lists/8/items/movie", "GET /users/me/lists/8/items/show"),
            takeRequests().toSet(),
        )
        assertTrue(TraktLibraryRepository.isInAnyList("tt0000007", "movie"))
    }

    @Test
    fun `a manual refresh fetches everything`() = runBlocking {
        clock += 6 * 60_000L

        TraktLibraryRepository.refreshNow()

        assertEquals(7, takeRequests().size)
    }

    @Test
    fun `a library stored without dates is fetched once`() = runBlocking {
        store.payload = """{"version":1,"listTabs":[{"key":"trakt:watchlist","title":"Watchlist","type":"WATCHLIST"}],""" +
            """"entriesByList":{"trakt:watchlist":[]}}"""
        TraktLibraryRepository.onProfileChanged()

        TraktLibraryRepository.ensureFresh()
        assertEquals(7, takeRequests().size)

        TraktLibraryRepository.onProfileChanged()
        TraktLibraryRepository.ensureFresh()
        assertEquals(emptyList(), takeRequests())
    }

    @Test
    fun `list membership does not wait for a running refresh`() = runBlocking {
        val release = CompletableDeferred<Unit>()
        beforeResponse = { release.await() }
        clock += 6 * 60_000L
        val refresh = async(Dispatchers.Default) { TraktLibraryRepository.refreshNow() }
        waitUntil { synchronized(lock) { requests.isNotEmpty() } }

        val membership = withTimeout(2_000L) { TraktLibraryRepository.getMembershipSnapshot(movie("tt0000001")) }

        assertEquals(true, membership.listMembership["trakt:watchlist"])
        release.complete(Unit)
        refresh.await()
    }

    @Test
    fun `a title added during a refresh is not lost`() = runBlocking {
        val release = CompletableDeferred<Unit>()
        beforeResponse = { path -> if (path == "/users/me/lists") release.await() }
        clock += 6 * 60_000L
        val refresh = async(Dispatchers.Default) { TraktLibraryRepository.refreshNow() }
        waitUntil { synchronized(lock) { requests.isNotEmpty() } }

        TraktLibraryRepository.applyMembershipChanges(
            item = movie("tt0000009"),
            changes = TraktMembershipChanges(mapOf("trakt:watchlist" to true)),
        )
        watchlist = listOf("tt0000001", "tt0000009")
        release.complete(Unit)
        refresh.await()

        assertTrue(TraktLibraryRepository.isInAnyList("tt0000009", "movie"))
        assertEquals(2, takeRequests().count { it == "GET /users/me/lists" })
    }

    @Test
    fun `lists missing from the saved choice stay unchanged`() = runBlocking {
        TraktLibraryRepository.applyMembershipChanges(
            item = movie("tt0000007"),
            changes = TraktMembershipChanges(mapOf("trakt:watchlist" to true)),
        )

        assertEquals(listOf("POST /sync/watchlist"), takeRequests().filter { it.startsWith("POST") })
        assertEquals(
            setOf("trakt:watchlist", "trakt:list:7"),
            TraktLibraryRepository.uiState.value.membershipByContent["movie:tt0000007"],
        )
    }

    @Test
    fun profileSwitchWhileGettingHeadersSkipsTheOldWrite() = runBlocking {
        val headers = CompletableDeferred<Map<String, String>>()
        TraktLibraryRepository.headers = { headers.await() }
        val write = async(start = CoroutineStart.UNDISPATCHED) {
            TraktLibraryRepository.applyMembershipChanges(
                item = movie("tt0000009"),
                changes = TraktMembershipChanges(mapOf("trakt:watchlist" to true)),
            )
        }

        TraktLibraryRepository.onProfileChanged()
        headers.complete(emptyMap())
        write.await()

        assertEquals(emptyList(), takeRequests())
        assertFalse(TraktLibraryRepository.isInAnyList("tt0000009", "movie"))
    }

    @Test
    fun profileSwitchKeepsPendingWatchlistSavesSeparate() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        beforeResponse = { path ->
            if (path == "/sync/watchlist") {
                entered.complete(Unit)
                release.await()
            }
        }
        val write = async(Dispatchers.Default) {
            TraktLibraryRepository.applyMembershipChanges(
                item = movie("tt0000009"),
                changes = TraktMembershipChanges(mapOf("trakt:watchlist" to true)),
            )
        }
        try {
            withTimeout(5_000L) { entered.await() }
            clock += 6 * 60_000L
            val oldRefresh = async(Dispatchers.Default) { TraktLibraryRepository.refreshNow() }
            waitUntil { TraktLibraryRepository.uiState.value.isLoading }
            store.payload = null
            watchlist = listOf("tt0000002")
            TraktLibraryRepository.onProfileChanged()
            withTimeout(5_000L) { TraktLibraryRepository.refreshNow() }
            withTimeout(5_000L) { oldRefresh.await() }
            assertTrue(TraktLibraryRepository.isInAnyList("tt0000002", "movie"))
        } finally {
            release.complete(Unit)
            write.await()
        }
        assertFalse(TraktLibraryRepository.isInAnyList("tt0000009", "movie"))
        clock += 6 * 60_000L
        watchlist = listOf("tt0000003")
        withTimeout(5_000L) { TraktLibraryRepository.refreshNow() }
        assertTrue(TraktLibraryRepository.isInAnyList("tt0000003", "movie"))
    }

    private suspend fun save(imdb: String, vararg lists: String) = TraktLibraryRepository.applyMembershipChanges(
        item = movie(imdb),
        changes = TraktMembershipChanges(lists.associateWith { true }),
    )

    private fun lists(imdb: String) =
        TraktLibraryRepository.uiState.value.membershipByContent["movie:$imdb"].orEmpty()

    @Test
    fun aFailedSaveKeepsWhatAnotherOneSaved() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        failedPath = "/users/me/lists/7/items"
        beforeResponse = { path ->
            if (path == failedPath) {
                entered.complete(Unit)
                release.await()
            }
        }
        val stored = store.payload
        val failing = async(Dispatchers.Default) { runCatching { save("tt0000008", "trakt:list:7") } }
        withTimeout(5_000L) { entered.await() }
        val saving = async(Dispatchers.Default) { save("tt0000009", "trakt:watchlist") }
        waitUntil { lists("tt0000009").isNotEmpty() }
        assertEquals(setOf("trakt:list:7", "trakt:list:8"), lists("tt0000008"))
        assertEquals(stored, store.payload)

        release.complete(Unit)

        assertTrue(failing.await().isFailure)
        saving.await()
        assertEquals(setOf("trakt:list:8"), lists("tt0000008"))
        assertEquals(setOf("trakt:watchlist"), lists("tt0000009"))
        TraktLibraryRepository.onProfileChanged()
        TraktLibraryRepository.ensureLoaded()
        assertEquals(setOf("trakt:list:8"), lists("tt0000008"))
        assertEquals(setOf("trakt:watchlist"), lists("tt0000009"))
    }

    @Test
    fun aSecondListThatFailsLeavesTheFirstOneSaved() = runBlocking {
        failedPath = "/users/me/lists/8/items"

        assertTrue(runCatching { save("tt0000009", "trakt:list:7", "trakt:list:8") }.isFailure)

        assertEquals(setOf("trakt:list:7"), lists("tt0000009"))
    }

    @Test
    fun aSecondSaveOfTheSameTitleSendsWhatTheFailedOneDidNot() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        failedPath = "/users/me/lists/7/items"
        beforeResponse = { path ->
            // Only the first request fails.
            if (path == failedPath) {
                if (entered.complete(Unit)) release.await() else failedPath = null
            }
        }
        val failing = async(Dispatchers.Default) { runCatching { save("tt0000009", "trakt:list:7") } }
        withTimeout(5_000L) { entered.await() }
        val saving = async(Dispatchers.Default) { save("tt0000009", "trakt:list:7", "trakt:list:8") }
        waitUntil { "trakt:list:8" in lists("tt0000009") }
        release.complete(Unit)

        assertTrue(failing.await().isFailure)
        saving.await()

        assertEquals(setOf("trakt:list:7", "trakt:list:8"), lists("tt0000009"))
        assertEquals(2, takeRequests().count { it == "POST /users/me/lists/7/items" })
    }

    @Test
    fun anAddAndARemovalThatBothFailLeaveNothingBehind() = runBlocking {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        failedPath = "/users/me/lists/7/items"
        beforeResponse = { path ->
            if (path == failedPath) {
                entered.complete(Unit)
                release.await()
            }
        }
        val adding = async(Dispatchers.Default) { runCatching { save("tt0000009", "trakt:list:7") } }
        withTimeout(5_000L) { entered.await() }
        val removing = async(Dispatchers.Default) {
            TraktLibraryRepository.applyMembershipChanges(
                item = movie("tt0000009"),
                changes = TraktMembershipChanges(mapOf("trakt:list:7" to false)),
            )
        }
        waitUntil { lists("tt0000009").isEmpty() }
        release.complete(Unit)

        assertTrue(adding.await().isFailure)
        removing.await()

        assertEquals(emptySet(), lists("tt0000009"))
    }

    @Test
    fun aRemovalThatFailsPutsTheTitleBack() = runBlocking {
        failedPath = "/sync/watchlist/remove"
        val before = TraktLibraryRepository.uiState.value

        val removal = runCatching {
            TraktLibraryRepository.applyMembershipChanges(
                item = movie("tt0000001"),
                changes = TraktMembershipChanges(mapOf("trakt:watchlist" to false)),
            )
        }

        assertTrue(removal.isFailure)
        assertEquals(before.entriesByList, TraktLibraryRepository.uiState.value.entriesByList)
    }

    @Test
    fun listTabsOfThePreviousProfileAreNotShown() = runBlocking {
        store.payload = null
        TraktLibraryRepository.onProfileChanged()
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        beforeResponse = {
            entered.complete(Unit)
            release.await()
        }
        val preload = async(Dispatchers.Default) { TraktLibraryRepository.preloadListTabs() }
        withTimeout(5_000L) { entered.await() }

        TraktLibraryRepository.onProfileChanged()
        release.complete(Unit)
        preload.await()

        assertEquals(emptyList(), TraktLibraryRepository.uiState.value.listTabs)
    }

    private fun activities(watchlist: String, lists: String) = TraktSyncActivities(
        all = "$watchlist$lists",
        watchlistUpdatedAt = watchlist,
        listsUpdatedAt = lists,
    )

    @Test
    fun aListNotReadYetIsNotTakenForAnEmptyOne() = runBlocking {
        val release = CompletableDeferred<Unit>()
        beforeResponse = { path -> if (path == "/users/me/lists/7/items/movie") release.await() }
        store.payload = null
        TraktLibraryRepository.onProfileChanged()
        TraktLibraryRepository.isAuthenticated = { false }
        val refresh = async(Dispatchers.Default) { TraktLibraryRepository.refreshNow() }
        waitUntil { lists("tt0000001").isNotEmpty() }

        // Trakt says it deleted nothing, so the list is read to be sure.
        val removal = async(Dispatchers.Default) {
            runCatching {
                TraktLibraryRepository.applyMembershipChanges(movie("tt0000007"), TraktMembershipChanges(mapOf("trakt:list:7" to false)))
            }
        }
        waitUntil { synchronized(lock) { "POST /users/me/lists/7/items/remove" in requests } }
        assertEquals(null, store.payload)
        release.complete(Unit)
        assertTrue(removal.await().isFailure)
        withTimeout(5_000L) { refresh.await() }
        assertEquals(setOf("trakt:list:7"), lists("tt0000007"))
    }

    @Test
    fun leavingTheWatchlistKeepsTheListsNotReadYet() = runBlocking {
        val release = CompletableDeferred<Unit>()
        watchlist = listOf("tt0000007")
        beforeResponse = { path -> if (path == "/users/me/lists/7/items/movie") release.await() }
        store.payload = null
        TraktLibraryRepository.onProfileChanged()
        TraktLibraryRepository.isAuthenticated = { false }
        val refresh = async(Dispatchers.Default) { TraktLibraryRepository.refreshNow() }
        waitUntil { lists("tt0000007").isNotEmpty() }
        // Trakt says it deleted nothing, so the watchlist is read again.
        watchlist = emptyList()

        val item = movie("tt0000007")
        val membership = TraktTrackingLibraryProvider.membership(item)
        TraktTrackingLibraryProvider.applyMembership(
            ProfileRepository.activeProfileId,
            item,
            TraktTrackingLibraryProvider.toggledDefaultMembership(membership),
            false,
        )

        assertEquals(listOf("POST /sync/watchlist/remove"), takeRequests().filter { it.startsWith("POST") })
        release.complete(Unit)
        withTimeout(5_000L) { refresh.await() }
        assertEquals(setOf("trakt:list:7"), lists("tt0000007"))
    }

    @Test
    fun aRefreshThatFailsHalfwayKeepsTheOtherLists() = runBlocking {
        failedPath = "/users/me/lists/7/items/movie"
        clock += 6 * 60_000L

        TraktLibraryRepository.refreshNow()
        assertFalse(TraktLibraryRepository.uiState.value.isLoading)
        assertEquals(setOf("trakt:list:7"), lists("tt0000007"))
        TraktLibraryRepository.isAuthenticated = { false }
        save("tt0000009", "trakt:watchlist")

        TraktLibraryRepository.onProfileChanged()
        assertEquals(setOf("trakt:list:7"), lists("tt0000007"))
        assertEquals(setOf("trakt:watchlist"), lists("tt0000009"))
    }

    @Test
    fun aChangeForAnotherProfileIsNotSent() = runBlocking {
        TraktTrackingLibraryProvider.applyMembership(99, movie("tt0000009"), mapOf("trakt:watchlist" to true), false)

        assertEquals(emptyList(), takeRequests())
        assertTrue(runCatching { LibraryRepository.toggleSaved(movie("tt0000009"), token = LibraryProfileToken(99, 0L)) }.isFailure)
    }

    private fun bodyFor(path: String): String = when (path) {
        "/users/me/watchlist/movies/rank" -> watchlist.joinToString(",", "[", "]", transform = ::movieJson)
        "/users/me/lists" -> listDates.entries.joinToString(",", "[", "]") { (id, date) ->
            """{"name":"List $id","type":"personal","updated_at":"$date","ids":{"trakt":$id,"slug":"list-$id"}}"""
        }
        "/users/me/lists/7/items/movie" -> "[${movieJson("tt0000007")}]"
        "/users/me/lists/8/items/movie" -> "[${movieJson("tt0000008")}]"
        "/sync/watchlist", "/users/me/lists/7/items", "/users/me/lists/8/items" -> """{"added":{"movies":1}}"""
        else -> "[]"
    }

    private fun movieJson(imdb: String) =
        """{"rank":1,"listed_at":"2026-12-01T10:00:00.000Z","type":"movie",""" +
            """"movie":{"title":"$imdb","year":2026,"ids":{"imdb":"$imdb"}}}"""

    private fun movie(imdb: String) = LibraryItem(id = imdb, type = "movie", name = imdb, savedAtEpochMs = 1L)

    private fun takeRequests(): List<String> = synchronized(lock) { requests.toList().also { requests.clear() } }

    private suspend fun waitUntil(condition: () -> Boolean) = withTimeout(5_000L) {
        while (!condition()) delay(10L)
    }
}
