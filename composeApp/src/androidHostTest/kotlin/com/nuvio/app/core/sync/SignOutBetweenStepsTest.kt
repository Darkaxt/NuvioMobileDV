package com.nuvio.app.core.sync

import android.app.Application
import com.nuvio.app.core.auth.AuthStorage
import com.nuvio.app.core.storage.LocalAccountDataCleaner
import com.nuvio.app.core.storage.PlatformLocalAccountDataCleaner
import com.nuvio.app.features.details.MetaDetails
import com.nuvio.app.features.details.MetaDetailsRepository
import com.nuvio.app.features.details.MetaVideo
import com.nuvio.app.features.details.MetadataFetchInFlightCoordinator
import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.mdblist.PlatformMdbListAuthPersistence
import com.nuvio.app.features.mdblist.PlatformMdbListSyncStorage
import com.nuvio.app.features.profiles.ProfilePreload
import com.nuvio.app.features.profiles.ProfileRepository
import com.nuvio.app.features.profiles.ProfileStorage
import com.nuvio.app.features.servers.FakeServerProvider
import com.nuvio.app.features.servers.ServerLibrary
import com.nuvio.app.features.servers.ServerProvider
import com.nuvio.app.features.servers.ServerRepository
import com.nuvio.app.features.servers.ServerSession
import com.nuvio.app.features.servers.ServerSignIn
import com.nuvio.app.features.servers.ServerStorage
import com.nuvio.app.features.simkl.SimklAuthStorage
import com.nuvio.app.features.simkl.SimklSyncStorage
import com.nuvio.app.features.tracking.TrackingAuthProvider
import com.nuvio.app.features.tracking.TrackingProgressProvider
import com.nuvio.app.features.tracking.TrackingProgressSnapshot
import com.nuvio.app.features.tracking.TrackingProviderId
import com.nuvio.app.features.tracking.TrackingProviderRegistry
import com.nuvio.app.features.tracking.TrackingSettingsUiState
import com.nuvio.app.features.tracking.WatchProgressSource
import com.nuvio.app.features.trakt.TraktSettingsRepository
import com.nuvio.app.features.usenet.RequestOutcome
import com.nuvio.app.features.usenet.UsenetSourceStats
import com.nuvio.app.features.usenet.UsenetStatsStorage
import com.nuvio.app.features.watched.WatchedRepository
import com.nuvio.app.features.watched.WatchedStorage
import com.nuvio.app.features.watched.resolveWatchedBadgesBulk
import com.nuvio.app.features.watching.application.WatchingActions
import com.nuvio.app.features.watchprogress.WatchProgressEntry
import com.nuvio.app.features.watchprogress.WatchProgressRepository
import com.nuvio.app.features.watchprogress.WatchProgressStorage
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The clean-up of a sign-out falls between two steps of something that was started for the old account. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SignOutBetweenStepsTest {
    private val reached = CountDownLatch(1)
    private val wiped = CountDownLatch(1)

    @BeforeTest
    fun setUp() {
        val context = RuntimeEnvironment.getApplication()
        AuthStorage.initialize(context)
        ProfileStorage.initialize(context)
        PlatformLocalAccountDataCleaner.initialize(context)
        ServerStorage.initialize(context)
        PlatformMdbListAuthPersistence.initialize(context)
        PlatformMdbListSyncStorage.initialize(context)
        SimklAuthStorage.initialize(context)
        SimklSyncStorage.initialize(context)
        WatchProgressStorage.initialize(context)
        WatchedStorage.initialize(context)
        LocalAccountDataCleaner.wipe()
    }

    @AfterTest
    fun tearDown() = LocalAccountDataCleaner.wipe()

    @Test
    fun noProfileIsSelectedDuringTheCleanUp() {
        AccountWrites.cleanUp { ProfileRepository.selectProfile(2) }
        assertEquals(1, ProfileRepository.activeProfileId)
        assertEquals(false, ProfileRepository.state.value.hasEverSelectedProfile)
    }

    @Test
    fun whatIsReadAheadDuringTheCleanUpCountsForNobody() {
        val preload = ProfilePreload<String>()
        var during: String? = null
        AccountWrites.cleanUp {
            preload.put(AccountWrites.ticket(), 1, MARK)
            during = preload.take(1)
            preload.put(AccountWrites.ticket(), 1, MARK)
        }
        assertNull(during)
        assertNull(preload.take(1))
    }

    @Test
    fun otherNumbersOfWatchedSeriesAreNotSaved() = withTracker(
        before = { WatchedRepository.updateFullyWatchedSeriesStates(mapOf("series:$SERIES:-1:-1" to true)) },
        progress = { original ->
            object : TrackingProgressProvider by original {
                override fun showIdSiblings() = object : AbstractMap<String, Set<String>>() {
                    override val entries = setOf(entry(SERIES to setOf(MARK)))

                    // The keys have been read, the new ones are not saved yet.
                    override fun get(key: String): Set<String>? {
                        hold(seconds = 2)
                        return super.get(key)
                    }
                }
            }
        },
    ) {
        // Loaded first, or a later first use would load over the source chosen here.
        TraktSettingsRepository.ensureLoaded()
        val settings = TraktSettingsRepository.privateField<MutableStateFlow<TrackingSettingsUiState>>("_uiState")
        settings.value = settings.value.copy(watchProgressSource = SOURCE)
        val resolve = launch(Dispatchers.Default) { resolveWatchedBadgesBulk(emptyList(), emptyList()) }
        wipeOnceReached()
        withTimeout(30_000) { resolve.join() }

        assertEquals(emptySet(), WatchedRepository.currentExpandedSiblingKeys())
        assertEquals(emptySet(), WatchedRepository.fullyWatchedSeriesKeys.value)
        assertNoFileIsMarked()
    }

    @Test
    fun aPosterMarkedWatchedMarksNothingForTheNextAccount() = runBlocking {
        val lease = MetaDetailsRepository
            .privateField<MetadataFetchInFlightCoordinator<MetaDetails>>("metadataFetchInFlightCoordinator")
            .acquire("series:$SERIES")
        assertTrue(lease.isOwner)
        val toggle = launch(Dispatchers.Default, CoroutineStart.UNDISPATCHED) {
            WatchingActions.togglePosterWatched(MetaPreview(id = SERIES, type = "series", name = MARK))
        }
        LocalAccountDataCleaner.wipe()
        lease.complete(
            MetaDetails(
                id = SERIES,
                type = "series",
                name = MARK,
                videos = listOf(MetaVideo(id = "$SERIES:1:1", title = MARK, released = "2020-01-01", season = 1, episode = 1)),
            ),
        )
        withTimeout(30_000) { toggle.join() }

        assertEquals(emptyList(), WatchedRepository.uiState.value.items)
        assertEquals(emptySet(), WatchedRepository.fullyWatchedSeriesKeys.value)
        assertNoFileIsMarked()
    }

    @Test
    fun progressOfATrackerIsNotShownAgain() {
        var publisher: Thread? = null
        var reads = 0
        withTracker(
            progress = { original ->
                object : TrackingProgressProvider by original {
                    override fun snapshot(): TrackingProgressSnapshot {
                        // The entries come with the first reading, and they are sorted by the second one.
                        if (Thread.currentThread() === publisher && ++reads == 2) hold(seconds = 30)
                        return TrackingProgressSnapshot(entries = listOf(progress()), hasLoadedRemoteProgress = true)
                    }
                }
            },
        ) {
            WatchProgressRepository.invoke("updateActiveSource", SOURCE)
            publisher = thread(start = false) { WatchProgressRepository.invoke("publish") }.also(Thread::start)
            wipeOnceReached()
            publisher?.join(30_000)

            assertEquals(emptyList(), WatchProgressRepository.uiState.value.entries)
            WatchProgressRepository.invoke("updateActiveSource", WatchProgressSource.NUVIO_SYNC)
        }
    }

    @Test
    fun aMediaServerIsNotConnectedForTheNextAccount() = TestAndroidKeyStore.during {
        runBlocking {
            val provider = object : ServerProvider by FakeServerProvider() {
                // Looked at after the check whether the profile is still the same.
                override suspend fun libraries(session: ServerSession) = object : AbstractList<ServerLibrary>() {
                    override val size = 1

                    override fun get(index: Int): ServerLibrary {
                        hold(seconds = 30)
                        return FakeServerProvider().movies
                    }
                }
            }
            val signIn = ServerSignIn("http://127.0.0.1:1", MARK, "server", "user", "name", MARK)
            val connect = launch(Dispatchers.Default) {
                runCatching {
                    ServerRepository.connect(provider) { signIn }
                }
            }
            wipeOnceReached()
            withTimeout(30_000) { connect.join() }

            ServerRepository.ensureLoaded()
            assertEquals(emptyList(), ServerRepository.uiState.value.connections)
            ServerRepository.connect(provider) { signIn }
            assertEquals(1, ServerRepository.uiState.value.connections.size)
        }
    }

    @Test
    fun countsOfUsenetSourcesThatWaitToBeSavedAreDropped() {
        val waiting = mutableListOf<() -> Unit>()
        var saved: String? = null
        val stats = UsenetSourceStats(
            storage = object : UsenetStatsStorage {
                override fun load(): String? = null
                override fun save(value: String) {
                    saved = value
                }
                override fun clear() = Unit
                override fun loadPreference(name: String): String? = null
                override fun savePreference(name: String, value: String) = Unit
            },
            background = { waiting += it },
        )
        stats.indexerRequest(MARK, null, RequestOutcome.ANSWERED)
        assertTrue(waiting.isNotEmpty())
        LocalAccountDataCleaner.wipe()
        waiting.forEach { it() }

        assertNull(saved)
    }

    private fun hold(seconds: Long) {
        reached.countDown()
        wiped.await(seconds, TimeUnit.SECONDS)
    }

    private fun wipeOnceReached() {
        assertTrue(reached.await(30, TimeUnit.SECONDS), "the point to hold was not reached")
        LocalAccountDataCleaner.wipe()
        wiped.countDown()
    }

    private fun assertNoFileIsMarked() {
        repeat(5) {
            assertTrue(MARK !in WatchedStorage.loadPayload(1).orEmpty(), "watched items in the file")
            assertTrue(SERIES !in WatchedStorage.loadPayload(1).orEmpty(), "watched items in the file")
            // It is written in the background.
            Thread.sleep(200)
        }
    }

    /**
     * A tracker that counts as connected, with [progress] in place of its own. [before] is for what registers the real
     * one again, as every use of the watched items does.
     */
    private fun withTracker(
        progress: (TrackingProgressProvider) -> TrackingProgressProvider,
        before: () -> Unit = {},
        test: suspend kotlinx.coroutines.CoroutineScope.() -> Unit,
    ) {
        before()
        val id = assertNotNull(SOURCE.providerId)
        val auth = assertNotNull(TrackingProviderRegistry.authProvider(id))
        val original = assertNotNull(TrackingProviderRegistry.progressProvider(id))
        TrackingProviderRegistry.register(
            object : TrackingAuthProvider by auth {
                override val isAuthenticated = MutableStateFlow(true)
            },
        )
        TrackingProviderRegistry.registerProgressProvider(progress(original))
        try {
            runBlocking { test() }
        } finally {
            TrackingProviderRegistry.register(auth)
            TrackingProviderRegistry.registerProgressProvider(original)
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> Any.privateField(name: String): T =
        javaClass.getDeclaredField(name).apply { isAccessible = true }.get(this) as T

    private fun Any.invoke(name: String, vararg arguments: Any) {
        javaClass.declaredMethods.single { it.name == name && it.parameterCount == arguments.size }
            .apply { isAccessible = true }.invoke(this, *arguments)
    }

    private companion object {
        const val MARK = "mark-of-the-old-account"
        const val SERIES = "old-series"
        val SOURCE = WatchProgressSource.TRAKT

        fun entry(pair: Pair<String, Set<String>>) = object : Map.Entry<String, Set<String>> {
            override val key = pair.first
            override val value = pair.second
        }

        fun progress() = WatchProgressEntry(
            contentType = "movie",
            parentMetaId = "tt0000001",
            parentMetaType = "movie",
            videoId = "tt0000001",
            title = MARK,
            lastPositionMs = 3_000_000L,
            durationMs = 6_000_000L,
            lastUpdatedEpochMs = 1_700_000_000_000L,
        )
    }
}
