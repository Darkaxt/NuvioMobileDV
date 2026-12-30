package com.nuvio.tv.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.nuvio.tv.TestPreferencesStore
import com.nuvio.tv.TestProfileStores
import com.nuvio.tv.core.auth.AuthManager
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.poster.PosterScoresChoice
import com.nuvio.tv.core.poster.usedPosterAddress
import com.nuvio.tv.core.poster.withCustomPosterUrl
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.sync.LibrarySyncService
import com.nuvio.tv.core.tracking.LOCAL_LIBRARY_LIST_KEY
import com.nuvio.tv.core.tracking.TrackingExternalIds
import com.nuvio.tv.core.tracking.TrackingLibraryProvider
import com.nuvio.tv.core.tracking.TrackingListManager
import com.nuvio.tv.core.tracking.TrackingLibraryProviderRegistry
import com.nuvio.tv.core.tracking.TrackingMembershipRemovalConfirmation
import com.nuvio.tv.core.tracking.TrackingMembershipRemovalImpact
import com.nuvio.tv.core.tracking.TrackingProviderId
import com.nuvio.tv.core.tracking.TrackingRefreshIntent
import com.nuvio.tv.data.local.LibraryPreferences
import com.nuvio.tv.data.local.TraktSettingsDataStore
import com.nuvio.tv.data.mdblist.MdbListTestScoresStorage
import com.nuvio.tv.data.mdblist.ServerTitleNumbers
import com.nuvio.tv.data.mdblist.testMeta
import com.nuvio.tv.data.mdblist.testPreview
import com.nuvio.tv.data.mediaserver.ServerItemRef
import com.nuvio.tv.domain.model.LibraryDeltaEvent
import com.nuvio.tv.domain.model.LibraryEntry
import com.nuvio.tv.domain.model.LibraryEntryInput
import com.nuvio.tv.domain.model.LibraryListTab
import com.nuvio.tv.domain.model.LibraryListPrivacy
import com.nuvio.tv.domain.model.LibrarySourceMode
import com.nuvio.tv.domain.model.LibrarySyncKey
import com.nuvio.tv.domain.model.ListMembershipChanges
import com.nuvio.tv.domain.model.ListMembershipSnapshot
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.domain.model.SavedLibraryItem
import com.nuvio.tv.domain.repository.MetaRepository
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.io.IOException
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryRepositoryTrackingTest {
    @Test
    fun `screen tabs follow active provider while membership tabs include every connection`() = runTest {
        val sourceMode = MutableStateFlow(LibrarySourceMode.SIMKL)
        val traktTab = tab("trakt:watchlist", TrackingProviderId.TRAKT)
        val simklTab = tab("simkl:plantowatch", TrackingProviderId.SIMKL)
        val repository = repository(
            sourceMode = sourceMode,
            providers = setOf(
                FakeLibraryProvider(TrackingProviderId.TRAKT, traktTab),
                FakeLibraryProvider(TrackingProviderId.SIMKL, simklTab)
            )
        )

        assertEquals(listOf(simklTab), repository.listTabs.first())
        assertEquals(listOf(traktTab, simklTab), repository.membershipListTabs.first())

        sourceMode.value = LibrarySourceMode.TRAKT

        assertEquals(listOf(traktTab), repository.listTabs.first())
        assertEquals(listOf(traktTab, simklTab), repository.membershipListTabs.first())
    }

    @Test
    fun `manual refresh targets only the active tracking provider`() = runTest {
        val sourceMode = MutableStateFlow(LibrarySourceMode.SIMKL)
        val trakt = FakeLibraryProvider(
            TrackingProviderId.TRAKT,
            tab("trakt:watchlist", TrackingProviderId.TRAKT)
        )
        val simkl = FakeLibraryProvider(
            TrackingProviderId.SIMKL,
            tab("simkl:plantowatch", TrackingProviderId.SIMKL)
        )
        val repository = repository(sourceMode, setOf(trakt, simkl))

        repository.refreshNow()

        assertEquals(emptyList<TrackingRefreshIntent>(), trakt.refreshIntents)
        assertEquals(listOf(TrackingRefreshIntent.USER_INITIATED), simkl.refreshIntents)

        sourceMode.value = LibrarySourceMode.TRAKT
        repository.refreshNow()

        assertEquals(listOf(TrackingRefreshIntent.USER_INITIATED), trakt.refreshIntents)
        assertEquals(listOf(TrackingRefreshIntent.USER_INITIATED), simkl.refreshIntents)
    }

    @Test
    fun `default toggle waits for destructive removal confirmation`() = runTest {
        val sourceMode = MutableStateFlow(LibrarySourceMode.SIMKL)
        val simklTab = tab("simkl:status:plantowatch", TrackingProviderId.SIMKL)
        val confirmation = TrackingMembershipRemovalConfirmation(
            providerId = TrackingProviderId.SIMKL,
            impacts = setOf(TrackingMembershipRemovalImpact.WATCHED_HISTORY)
        )
        val simkl = FakeLibraryProvider(
            providerId = TrackingProviderId.SIMKL,
            tab = simklTab,
            membership = mapOf(simklTab.key to true),
            removalConfirmation = confirmation
        )
        val repository = repository(sourceMode, setOf(simkl))
        val item = LibraryEntryInput("tt123", "series", "Series")

        val preflight = repository.toggleDefault(item)

        assertTrue(preflight.requiresRemovalConfirmation)
        assertEquals(listOf(confirmation), preflight.requiredRemovalConfirmations)
        assertEquals(0, simkl.applyCalls)

        val confirmed = repository.toggleDefault(
            item = item,
            confirmedRemovalProviders = setOf(TrackingProviderId.SIMKL)
        )

        assertFalse(confirmed.requiresRemovalConfirmation)
        assertEquals(1, simkl.applyCalls)
        assertEquals(mapOf(simklTab.key to false), simkl.lastChanges?.desiredMembership)
        assertTrue(simkl.lastConfirmed)
    }

    @Test
    fun `default toggle applies active provider immediately when confirmation is not required`() = runTest {
        val sourceMode = MutableStateFlow(LibrarySourceMode.TRAKT)
        val traktTab = tab("watchlist", TrackingProviderId.TRAKT)
        val trakt = FakeLibraryProvider(
            providerId = TrackingProviderId.TRAKT,
            tab = traktTab,
            membership = mapOf(
                traktTab.key to true,
                "personal:42" to true
            )
        )
        val repository = repository(sourceMode, setOf(trakt))

        val result = repository.toggleDefault(
            LibraryEntryInput("tt456", "movie", "Movie")
        )

        assertFalse(result.requiresRemovalConfirmation)
        assertEquals(1, trakt.applyCalls)
        assertEquals(
            mapOf(
                traktTab.key to false,
                "personal:42" to true
            ),
            trakt.lastChanges?.desiredMembership
        )
        assertFalse(trakt.lastConfirmed)
    }

    @Test
    fun `MDBList management routes through its selected provider without Trakt calls`() = runTest {
        val source = MutableStateFlow(LibrarySourceMode.MDBLIST)
        val mdblistManager = mockk<TrackingListManager>(relaxed = true)
        val traktManager = mockk<TrackingListManager>(relaxed = true)
        val mdblist = FakeLibraryProvider(TrackingProviderId.MDBLIST, tab("mdblist:watchlist", TrackingProviderId.MDBLIST), listManager = mdblistManager)
        val trakt = FakeLibraryProvider(TrackingProviderId.TRAKT, tab("watchlist", TrackingProviderId.TRAKT), listManager = traktManager)
        val repository = repository(source, setOf(mdblist, trakt))
        repository.createPersonalList("List", null, LibraryListPrivacy.PRIVATE, LibrarySourceMode.MDBLIST)
        repository.updatePersonalList("mdblist:list:7", "Renamed", null, LibraryListPrivacy.PUBLIC, LibrarySourceMode.MDBLIST)
        repository.deletePersonalList("mdblist:list:7", LibrarySourceMode.MDBLIST)
        coVerify(exactly = 1) { mdblistManager.createList("List", null, LibraryListPrivacy.PRIVATE) }
        coVerify(exactly = 1) { mdblistManager.updateList("mdblist:list:7", "Renamed", null, LibraryListPrivacy.PUBLIC) }
        coVerify(exactly = 1) { mdblistManager.deleteList("mdblist:list:7") }
        coVerify(exactly = 0) { traktManager.createList(any(), any(), any()) }
        coVerify(exactly = 0) { traktManager.updateList(any(), any(), any(), any()) }
        coVerify(exactly = 0) { traktManager.deleteList(any()) }
    }

    @Test
    fun `source changes and foreign list keys are rejected before management writes`() = runTest {
        val source = MutableStateFlow(LibrarySourceMode.MDBLIST)
        val manager = mockk<TrackingListManager>(relaxed = true)
        val provider = FakeLibraryProvider(TrackingProviderId.MDBLIST, tab("mdblist:watchlist", TrackingProviderId.MDBLIST), listManager = manager)
        val repository = repository(source, setOf(provider))
        val foreign = runCatching { repository.deletePersonalList("personal:7", LibrarySourceMode.MDBLIST) }
        assertTrue(foreign.exceptionOrNull() is IllegalArgumentException)
        source.value = LibrarySourceMode.LOCAL
        val changed = runCatching { repository.createPersonalList("List", null, LibraryListPrivacy.PRIVATE, LibrarySourceMode.MDBLIST) }
        assertTrue(changed.exceptionOrNull() is IllegalStateException)
        coVerify(exactly = 0) { manager.createList(any(), any(), any()) }
        coVerify(exactly = 0) { manager.deleteList(any()) }
    }

    @Test
    fun `MDBList participates in membership alongside both existing providers`() = runTest {
        val tabs = listOf(tab("watchlist", TrackingProviderId.TRAKT), tab("simkl:plantowatch", TrackingProviderId.SIMKL), tab("mdblist:watchlist", TrackingProviderId.MDBLIST))
        val providers = TrackingProviderId.entries.zip(tabs).map { (id, tab) -> FakeLibraryProvider(id, tab) }
        val source = MutableStateFlow(LibrarySourceMode.MDBLIST)
        val repository = repository(source, providers.toSet())
        assertEquals(listOf(tabs.last()), repository.listTabs.first())
        assertEquals(tabs, repository.membershipListTabs.first())
        repository.refreshNow()
        assertTrue(providers.take(2).all { it.refreshIntents.isEmpty() })
        assertEquals(listOf(TrackingRefreshIntent.USER_INITIATED), providers.last().refreshIntents)
    }

    private val trakt = setOf(FakeLibraryProvider(TrackingProviderId.TRAKT, tab("trakt:watchlist", TrackingProviderId.TRAKT)))
    private val local = MutableStateFlow(LibrarySourceMode.LOCAL)

    @Test
    fun `a server title saved without being opened keeps its numbers over a restart`() = runTest {
        val profiles = TestProfileStores()
        val storage = MdbListTestScoresStorage()
        val ids = (1..2).map { ServerItemRef("c", "library-$it").encode() }
        val numbers = TrackingExternalIds(imdb = "tt7", tmdb = 7)
        val titles = ServerTitleNumbers(storage, backgroundScope)
        titles.see(ids.associateWith { numbers })
        val repository = repository(local, trakt, LibraryPreferences(profiles.factory, profiles.profileManager), serverTitles = titles)
        repository.toggleDefault(LibraryEntryInput(ids[0], "movie", "One"))
        repository.applyMembershipChanges(LibraryEntryInput(ids[1], "movie", "Two"), ListMembershipChanges(mapOf(LOCAL_LIBRARY_LIST_KEY to true)))
        runCurrent()
        assertEquals(emptyMap<String, String>(), storage.files)

        val later = ServerTitleNumbers(storage, backgroundScope)
        val restarted = repository(local, trakt, LibraryPreferences(profiles.factory, profiles.profileManager), serverTitles = later)
        assertEquals(ids.toSet(), restarted.libraryItems.first().map { it.id }.toSet())
        assertEquals(listOf(numbers, numbers), ids.map { later.known.value.of(it) })
        // It is a number for scores; the title still belongs to its server.
        assertTrue(restarted.libraryItems.first().all { it.imdbId == null })
    }

    private fun printed(id: String) = "https://api.ratingposterdb.com/made-up/imdb/poster-default/$id.jpg"
    private val original = "https://pictures.example/original.jpg"

    private fun saved(id: String, poster: String?, type: String = "movie") = SavedLibraryItem(
        id = id, type = type, name = id, poster = poster, posterShape = PosterShape.POSTER, background = null, description = null,
        releaseInfo = null, imdbRating = null, genres = emptyList(), addonBaseUrl = null, addedAt = 5L
    )

    /** An add-on that knows [pictures]; without an answer for any other title. */
    private inner class Addon(val pictures: MutableMap<String, String?>) {
        val asked = ConcurrentLinkedQueue<String>()
        val repository = mockk<MetaRepository> {
            every { getMetaFromPrimaryAddon(any(), any()) } answers {
                val id = secondArg<String>()
                asked += id
                flowOf(
                    if (id in pictures) NetworkResult.Success(testMeta(id, firstArg()).copy(poster = pictures[id])) else NetworkResult.Error("offline")
                )
            }
        }
    }

    /** The lookups run on threads of their own. */
    private fun TestScope.waitUntil(done: () -> Boolean) {
        repeat(400) {
            runCurrent()
            if (done()) return
            Thread.sleep(5)
        }
        assertTrue("waited in vain", done())
    }

    private fun TestScope.shownPosters(repository: LibraryRepositoryImpl): () -> Map<String, String?>? {
        var shown: List<LibraryEntry>? = null
        backgroundScope.launch { repository.libraryItems.collect { shown = it } }
        runCurrent()
        return { shown?.associate { it.id to it.poster } }
    }

    @Test
    fun `instead of a saved picture of the rating service the library shows the title's own, or none`() = runTest {
        val profiles = TestProfileStores()
        val preferences = LibraryPreferences(profiles.factory, profiles.profileManager)
        val own = "https://pictures.example/own.jpg"
        val preprinted = "https://api.ratingposterdb.com/of-the-addon/imdb/poster-default/tt2.jpg"
        val items = listOf(saved("tt1", printed("tt1")), saved("tt2", printed("tt2")), saved("tt3", own), saved("tt4", printed("tt4")))
        preferences.applyRemoteSnapshot(1, items, cursorEventId = 1)
        val before = preferences.getSyncState(1)
        val addon = Addon(mutableMapOf("tt2" to preprinted, "tt4" to null))
        val repository = repository(local, trakt, preferences, addon.repository)
        val shown = shownPosters(repository)
        waitUntil { shown()?.get("tt4") == null && addon.asked.size == 3 }
        assertEquals(mapOf("tt1" to printed("tt1"), "tt2" to printed("tt2"), "tt3" to own, "tt4" to null), shown())

        // No answer the first time: with the next change it is asked again, the others are not.
        addon.pictures["tt1"] = original
        waitUntil {
            runBlocking { repository.libraryItems.first() }
            shown()?.get("tt1") == original
        }
        assertEquals(mapOf("tt1" to original, "tt2" to printed("tt2"), "tt3" to own, "tt4" to null), shown())
        assertEquals(listOf(1, 0, 1), listOf("tt2", "tt3", "tt4").map { id -> addon.asked.count { it == id } })
        assertTrue(repository.libraryItems.first().all { it.rawPosterUrl == it.poster })
        assertEquals(before, preferences.getSyncState(1))
    }

    @Test
    fun `a picture found for a list on the screen appears there`() = runTest {
        val profiles = TestProfileStores()
        val preferences = LibraryPreferences(profiles.factory, profiles.profileManager)
        preferences.applyRemoteSnapshot(1, listOf(saved("tt1", printed("tt1"), "series")), cursorEventId = 1)
        val answer = CompletableDeferred<Unit>()
        val metas = mockk<MetaRepository> {
            every { getMetaFromPrimaryAddon("series", "tt1") } returns flow {
                answer.await()
                emit(NetworkResult.Success(testMeta("tt1", "series").copy(poster = original)))
            }
        }
        val shown = shownPosters(repository(local, trakt, preferences, metas))
        assertEquals(mapOf("tt1" to printed("tt1")), shown())
        answer.complete(Unit)
        waitUntil { shown() == mapOf("tt1" to original) }
    }

    @Test
    fun `a title deleted on another device meanwhile stays deleted`() = runTest {
        val profiles = TestProfileStores()
        val preferences = LibraryPreferences(profiles.factory, profiles.profileManager)
        val old = saved("tt1", printed("tt1"))
        preferences.applyRemoteSnapshot(1, listOf(old, saved("tt3", null)), cursorEventId = 1)
        val shown = shownPosters(repository(local, trakt, preferences, Addon(mutableMapOf("tt1" to original)).repository))
        waitUntil { shown()?.get("tt1") == original }
        Thread.sleep(50)
        assertEquals(emptyList<LibrarySyncKey>(), preferences.getSyncState(1).pendingUpsertKeys)

        preferences.applyRemoteDelta(1, listOf(LibraryDeltaEvent(2, "delete", old)))
        waitUntil { shown()?.keys == setOf("tt3") }
        Thread.sleep(50)
        val state = preferences.getSyncState(1)
        assertEquals(listOf("tt3"), state.items.map { it.id })
        assertEquals(emptyList<LibrarySyncKey>(), state.pendingUpsertKeys + state.pendingDeleteKeys)
    }

    @Test
    fun `a full device shows the found picture and nothing is written`() = runTest {
        val store = TestPreferencesStore()
        var isFull = false
        val writes = AtomicInteger()
        val device = object : DataStore<Preferences> by store {
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                if (!isFull) return store.updateData(transform)
                writes.incrementAndGet()
                throw IOException("No space left on device")
            }
        }
        val preferences = LibraryPreferences(mockk { every { get(any(), any()) } returns device }, TestProfileStores().profileManager)
        preferences.applyRemoteSnapshot(1, listOf(saved("tt1", printed("tt1")), saved("tt3", null)), cursorEventId = 1)
        isFull = true
        val shown = shownPosters(repository(local, trakt, preferences, Addon(mutableMapOf("tt1" to original)).repository))
        waitUntil { shown() == mapOf("tt1" to original, "tt3" to null) }
        Thread.sleep(50)
        assertEquals(0, writes.get())
    }

    @Test
    fun `a title without a picture is saved without one and has none with the other choices`() = runTest {
        val address = "https://api.ratingposterdb.com/made-up/imdb/poster-default/{imdb_id}.jpg"
        val profiles = TestProfileStores()
        val repository = repository(local, trakt, LibraryPreferences(profiles.factory, profiles.profileManager))
        val card = testPreview("tt1", "movie", poster = null).withCustomPosterUrl(address)
        repository.toggleDefault(LibraryEntryInput("tt1", "movie", "One", poster = card.originalPoster))
        val entry = repository.libraryItems.first().single()
        fun shown(choice: PosterScoresChoice) = entry.withCustomPosterUrl(usedPosterAddress(address, choice))
        assertNull(shown(PosterScoresChoice.OFF).poster)
        assertNull(shown(PosterScoresChoice.OWN_LABELS).poster)
        val generated = shown(PosterScoresChoice.RATING_SERVICE)
        assertEquals(printed("tt1"), generated.poster)
        // Its menu can save it again.
        assertNull(generated.toMetaPreview().originalPoster)
    }

    private fun repository(
        sourceMode: MutableStateFlow<LibrarySourceMode>,
        providers: Set<TrackingLibraryProvider>,
        preferences: LibraryPreferences = mockk(relaxed = true),
        metaRepository: MetaRepository = mockk(relaxed = true),
        serverTitles: ServerTitleNumbers = mockk(relaxed = true)
    ): LibraryRepositoryImpl {
        val settings = mockk<TraktSettingsDataStore>(relaxed = true) {
            every { librarySourceMode } returns sourceMode
        }
        return LibraryRepositoryImpl(
            appContext = mockk<Context>(relaxed = true),
            libraryPreferences = preferences,
            traktSettingsDataStore = settings,
            librarySyncService = mockk<LibrarySyncService>(relaxed = true),
            authManager = mockk<AuthManager>(relaxed = true),
            metaRepository = metaRepository,
            trackingProviders = TrackingLibraryProviderRegistry(providers),
            profileManager = mockk<ProfileManager> { every { activeProfileId } returns MutableStateFlow(1) },
            serverTitles = serverTitles
        )
    }

    private fun tab(key: String, providerId: TrackingProviderId) = LibraryListTab(
        key = key,
        title = key,
        type = LibraryListTab.Type.WATCHLIST,
        trackingProviderId = providerId.storageId
    )

    private class FakeLibraryProvider(
        override val providerId: TrackingProviderId,
        private val tab: LibraryListTab,
        private val membership: Map<String, Boolean> = emptyMap(),
        private val removalConfirmation: TrackingMembershipRemovalConfirmation? = null,
        override val listManager: TrackingListManager? = null
    ) : TrackingLibraryProvider {
        val refreshIntents = mutableListOf<TrackingRefreshIntent>()
        var applyCalls = 0
        var lastChanges: ListMembershipChanges? = null
        var lastConfirmed = false
        override val isAuthenticated = flowOf(true)
        override val isRefreshing = flowOf(false)
        override val items = flowOf(emptyList<LibraryEntry>())
        override val tabs = flowOf(listOf(tab))

        override fun recognizesListKey(key: String): Boolean = key == tab.key || key.startsWith("${providerId.storageId}:")

        override fun observeMembership(itemId: String, itemType: String): Flow<Set<String>> =
            flowOf(emptySet())

        override fun toggledDefaultMembership(
            currentMembership: Map<String, Boolean>
        ): Map<String, Boolean> =
            currentMembership + (tab.key to (currentMembership[tab.key] != true))

        override suspend fun getMembershipSnapshot(item: LibraryEntryInput) =
            ListMembershipSnapshot(membership)

        override suspend fun membershipRemovalConfirmation(
            item: LibraryEntryInput,
            changes: ListMembershipChanges
        ) = removalConfirmation

        override suspend fun applyMembershipChanges(
            item: LibraryEntryInput,
            changes: ListMembershipChanges,
            destructiveRemovalConfirmed: Boolean
        ) {
            applyCalls += 1
            lastChanges = changes
            lastConfirmed = destructiveRemovalConfirmed
        }

        override suspend fun refresh(intent: TrackingRefreshIntent) {
            refreshIntents += intent
        }
    }
}
