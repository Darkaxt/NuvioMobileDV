package com.nuvio.tv.data.repository

import android.content.Context
import com.nuvio.tv.TestProfileStores
import com.nuvio.tv.core.auth.AuthManager
import com.nuvio.tv.core.network.NetworkResult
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
import com.nuvio.tv.data.mediaserver.ServerItemRef
import com.nuvio.tv.domain.model.LibraryEntry
import com.nuvio.tv.domain.model.LibraryEntryInput
import com.nuvio.tv.domain.model.LibraryListTab
import com.nuvio.tv.domain.model.LibraryListPrivacy
import com.nuvio.tv.domain.model.LibrarySourceMode
import com.nuvio.tv.domain.model.ListMembershipChanges
import com.nuvio.tv.domain.model.ListMembershipSnapshot
import com.nuvio.tv.domain.repository.MetaRepository
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.util.concurrent.ConcurrentLinkedQueue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @Test
    fun `a saved picture of the rating service is replaced by the original one`() = runTest {
        val profiles = TestProfileStores()
        val preferences = LibraryPreferences(profiles.factory, profiles.profileManager)
        fun printed(id: String) = "https://api.ratingposterdb.com/made-up/imdb/poster-default/$id.jpg"
        val original = "https://pictures.example/original.jpg"
        var isOnline = false
        val asked = ConcurrentLinkedQueue<String>()
        val metas = mockk<MetaRepository> {
            every { getMetaFromPrimaryAddon("movie", any()) } answers {
                val id = secondArg<String>()
                asked += id
                val answer = testMeta(id, "movie")
                flowOf(
                    when {
                        id == "tt2" -> NetworkResult.Success(answer.copy(poster = printed(id)))
                        isOnline -> NetworkResult.Success(answer.copy(poster = printed(id), rawPosterUrl = original))
                        else -> NetworkResult.Error("offline")
                    }
                )
            }
        }
        val repository = repository(local, trakt, preferences, metas)
        for ((id, poster) in listOf("tt1" to printed("tt1"), "tt2" to printed("tt2"), "tt3" to "https://pictures.example/own.jpg")) {
            repository.toggleDefault(LibraryEntryInput(id, "movie", id, poster = poster))
        }
        val addedAt = preferences.getAllItems(1).associate { it.id to it.addedAt }
        fun waitUntil(done: () -> Boolean) = repeat(400) { if (!done()) Thread.sleep(5) }

        repository.libraryItems.first()
        waitUntil { asked.size == 2 }
        Thread.sleep(50)
        assertEquals(printed("tt1"), preferences.getAllItems(1).first { it.id == "tt1" }.poster)
        isOnline = true
        repository.libraryItems.first()
        waitUntil { runBlocking { preferences.getAllItems(1).first { it.id == "tt1" }.poster } == original }
        assertEquals(
            mapOf("tt1" to original, "tt2" to printed("tt2"), "tt3" to "https://pictures.example/own.jpg"),
            preferences.getAllItems(1).associate { it.id to it.poster }
        )
        assertEquals(addedAt, preferences.getAllItems(1).associate { it.id to it.addedAt })
        // An add-on's own picture with scores is looked up once.
        assertEquals(1, asked.count { it == "tt2" })
        assertTrue("tt3" !in asked)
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
