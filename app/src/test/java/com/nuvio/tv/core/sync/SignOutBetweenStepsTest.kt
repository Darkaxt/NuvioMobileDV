package com.nuvio.tv.core.sync

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.nuvio.tv.core.auth.AccountLocalDataResetService
import com.nuvio.tv.core.auth.AccountSessionCleaner
import com.nuvio.tv.core.cloud.CloudLibraryFile
import com.nuvio.tv.core.cloud.CloudLibraryItem
import com.nuvio.tv.core.cloud.CloudLibraryItemType
import com.nuvio.tv.core.cloud.CloudLibraryPlaybackContext
import com.nuvio.tv.core.cloud.CloudLibraryPlaybackSessionStore
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.tracking.TrackingRefreshIntent
import com.nuvio.tv.data.local.ProfileDataStore
import com.nuvio.tv.data.local.ProfileDataStoreFactory
import com.nuvio.tv.data.local.WatchedSeriesStateHolder
import com.nuvio.tv.data.mediaserver.FakeServerProvider
import com.nuvio.tv.data.mediaserver.ServerPersistence
import com.nuvio.tv.data.mediaserver.ServerProvider
import com.nuvio.tv.data.mediaserver.ServerRepository
import com.nuvio.tv.data.mediaserver.ServerSignIn
import com.nuvio.tv.data.repository.TraktProgressService
import com.nuvio.tv.data.repository.WatchProgressRepositoryImpl
import com.nuvio.tv.data.simkl.SimklAuthState
import com.nuvio.tv.data.simkl.SimklAuthStorage
import com.nuvio.tv.data.simkl.SimklLibraryEntry
import com.nuvio.tv.data.simkl.SimklMedia
import com.nuvio.tv.data.simkl.SimklMediaType
import com.nuvio.tv.data.simkl.SimklSyncEngine
import com.nuvio.tv.data.simkl.SimklSyncRepository
import com.nuvio.tv.data.simkl.SimklSyncSnapshot
import com.nuvio.tv.data.simkl.SimklSyncStorage
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.LibrarySourceMode
import com.nuvio.tv.domain.model.Meta
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.domain.model.UserProfile
import com.nuvio.tv.domain.model.Video
import com.nuvio.tv.domain.repository.LibraryRepository
import com.nuvio.tv.domain.repository.MetaRepository
import com.nuvio.tv.domain.repository.WatchProgressRepository
import com.nuvio.tv.ui.components.posteroptions.PosterOptionsController
import com.nuvio.tv.ui.screens.player.PlayerRuntimeController
import com.nuvio.tv.ui.screens.player.saveWatchProgressInternal
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The clean-up of a sign-out falls between two steps of something that was started for the old account. Profile 1 is
 * active before and after it, so nothing but the clean-up itself empties what is kept in memory.
 */
class SignOutBetweenStepsTest {
    private val directory: File = Files.createTempDirectory("sign_out_steps_test").toFile()
    private val context = mockk<Context>(relaxed = true) {
        every { applicationContext } returns this
        every { filesDir } returns directory
        every { dataDir } returns directory
        every { cacheDir } returns File(directory, "cache")
    }
    private val factory = ProfileDataStoreFactory(context)
    private val profiles = mockk<ProfileManager>(relaxed = true) {
        every { activeProfileId } returns MutableStateFlow(1)
    }
    private val badges = WatchedSeriesStateHolder(factory, profiles)
    private val storage = MemorySimklStorage()
    private val engine = mockk<SimklSyncEngine>()
    private val simkl = SimklSyncRepository(
        engine, storage, mockk(relaxed = true),
        mockk<SimklAuthStorage>(relaxed = true) {
            every { state } returns MutableStateFlow(SimklAuthState(isAuthenticated = true))
        },
        profiles
    )
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val signOut = AccountLocalDataResetService(
        context, factory, mockk(relaxed = true), mockk(relaxed = true), emptySet(), mockk(relaxed = true),
        AccountSessionCleaner(
            context, { mockk(relaxed = true) }, { mockk(relaxed = true) },
            { mockk<WatchProgressRepositoryImpl>(relaxed = true) }, { badges },
            { mockk<TraktProgressService>(relaxed = true) }, { simkl },
            mockk(relaxed = true), mockk(relaxed = true), { mockk(relaxed = true) }
        )
    )
    private val asked = CompletableDeferred<Unit>()
    private val mayAnswer = CompletableDeferred<Unit>()

    @After
    fun tearDown() {
        scope.cancel()
        listOf(badges, simkl).forEach { service ->
            (service.javaClass.getDeclaredField("scope").apply { isAccessible = true }.get(service) as CoroutineScope)
                .cancel()
        }
        directory.deleteRecursively()
    }

    private suspend fun wipe() {
        storage.saved = null
        signOut.clearAfterSignOut()
    }

    private suspend fun assertNothingIsSaved() {
        repeat(5) {
            // Some stores save in the background.
            delay(100)
            val files = directory.walk().filter(File::isFile).filter { MARK in it.readText(Charsets.ISO_8859_1) }
            assertEquals(emptyList<String>(), files.map { it.name }.toList())
        }
    }

    private suspend fun waitUntil(condition: () -> Boolean) = withTimeout(20_000) { while (!condition()) delay(20) }

    @Test
    fun `no profile is selected while the clean-up runs`() = runBlocking {
        val store = mockk<ProfileDataStore>(relaxed = true) {
            every { activeProfileId } returns flowOf(1)
            every { profilesList } returns flowOf(listOf(UserProfile(1, "One", "#000000"), UserProfile(2, "Two", "#000000")))
        }
        val manager = ProfileManager(store, factory, emptySet(), context)
        waitUntil { manager.profiles.value.size == 2 }
        AccountWrites.cleanUp {
            scope.async { runCatching { manager.setActiveProfile(2) } }.await()
        }
        coVerify(exactly = 0) { store.setActiveProfile(any()) }

        manager.setActiveProfile(2)
        coVerify(exactly = 1) { store.setActiveProfile(2) }
    }

    @Test
    fun `badges found out for the old account are not kept for the next one`() = runBlocking {
        badges.loadFromDisk(1)
        badges.update(setOf(MARK))
        waitUntil { directory.walk().any { it.isFile && MARK in it.readText(Charsets.ISO_8859_1) } }
        val account = AccountWrites.ticket()
        val found = badges.fullyWatchedSeriesIds.value + "$MARK-2"

        wipe()
        assertEquals(emptySet<String>(), badges.fullyWatchedSeriesIds.value)
        badges.updateWithValidation(found, found, account = account)

        assertEquals(emptySet<String>(), badges.fullyWatchedSeriesIds.value)
        assertFalse(badges.hasBeenValidated("$MARK-2"))
        assertNothingIsSaved()
        badges.updateWithValidation(setOf("new"), setOf("new"))
        assertEquals(setOf("new"), badges.fullyWatchedSeriesIds.value)
    }

    @Test
    fun `badges read from the disk of the old account are not kept for the next one`() = runBlocking {
        val slow = object : DataStore<Preferences> {
            override val data = flow {
                asked.complete(Unit)
                mayAnswer.await()
                emit(
                    preferencesOf(
                        stringSetPreferencesKey("fully_watched_ids") to setOf(MARK),
                        intPreferencesKey("validation_reset_version") to 1
                    )
                )
            }

            override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences) = emptyPreferences()
        }
        val holder = WatchedSeriesStateHolder(mockk { every { get(any(), any()) } returns slow }, profiles)
        val read = scope.launch { holder.loadFromDisk(1) }
        withTimeout(20_000) { asked.await() }
        AccountWrites.cleanUp { holder.forgetAccount() }
        mayAnswer.complete(Unit)
        withTimeout(20_000) { read.join() }

        assertEquals(emptySet<String>(), holder.fullyWatchedSeriesIds.value)
    }

    @Test
    fun `nothing but the clean-up writes until every clean-up has ended`() = runBlocking {
        val store = factory.get(1, "watched_items")
        suspend fun change() = scope.async { runCatching { store.edit { it[stringPreferencesKey("items")] = MARK } } }
            .await()
        suspend fun changeWithTicket() = scope.async(AccountWrites.ticket()) {
            runCatching { store.edit { it[stringPreferencesKey("items")] = MARK } }
        }.await()
        AccountWrites.cleanUp {
            store.edit { it.clear() }
            // A second one starts and ends meanwhile.
            scope.launch { AccountWrites.cleanUp {} }.join()
            assertTrue("a change made just then is dropped quietly", change().isSuccess)
            assertTrue(changeWithTicket().exceptionOrNull() is AccountSignedOutException)
            assertTrue(store.data.first().asMap().isEmpty())
        }
        assertTrue(store.data.first().asMap().isEmpty())
        assertNothingIsSaved()

        change()
        assertEquals(1, store.data.first().asMap().size)
    }

    @Test
    fun `a progress the player saves late is not kept for the next account`() = runBlocking {
        val uncaught = mutableListOf<Throwable>()
        val screen = CoroutineScope(scope.coroutineContext + CoroutineExceptionHandler { _, error -> uncaught += error })
        val ended = CompletableDeferred<Unit>()
        val repository = mockk<WatchProgressRepository>(relaxed = true) {
            coEvery { normalizeParentContentId(any(), any(), any()) } coAnswers {
                currentCoroutineContext().job.invokeOnCompletion { ended.complete(Unit) }
                asked.complete(Unit)
                mayAnswer.await()
                firstArg()
            }
            coEvery { saveProgress(any(), any(), any()) } coAnswers {
                factory.get(1, "watch_progress").edit { it[stringPreferencesKey("progress")] = MARK }
            }
        }
        val player = mockk<PlayerRuntimeController>(relaxed = true) {
            every { scope } returns AccountWrites.scopeOfAccount(screen)
            every { contentType } returns "movie"
            every { contentId } returns "tt1"
            every { profileId } returns 1
            every { currentVideoId } returns "tt1"
            every { hasMarkedCurrentEpisodeCompleted } returns false
            every { watchProgressRepository } returns repository
        }
        player.saveWatchProgressInternal(position = 5_000L, duration = 100_000L)
        withTimeout(20_000) { asked.await() }
        wipe()
        mayAnswer.complete(Unit)
        withTimeout(20_000) { ended.await() }

        assertNothingIsSaved()
        assertEquals(emptyList<Throwable>(), uncaught)
        AccountWrites.scopeOfAccount(screen).launch { error("a fault of its own") }.join()
        assertEquals(listOf("a fault of its own"), uncaught.map { it.message })
    }

    @Test
    fun `a cloud position whose session was just found goes with the account`() = runBlocking {
        val sessions = CloudLibraryPlaybackSessionStore(context)
        val file = CloudLibraryFile("1", MARK)
        val opened = CloudLibraryPlaybackContext(
            CloudLibraryItem("fake", "Fake", "1", CloudLibraryItemType.Torrent, MARK, files = listOf(file)), file.stableKey
        )
        val account = AccountWrites.ticket()
        val token = sessions.create(opened, account)
        var position: Long? = null
        val found = CountDownLatch(1)
        val saving = scope.launch {
            sessions.whileOpen(token) {
                found.countDown()
                // With the fix the clean-up waits for this.
                Thread.sleep(1_000)
                position = 5_000L
            }
        }
        assertTrue(found.await(20, TimeUnit.SECONDS))
        AccountWrites.cleanUp {
            sessions.clear()
            position = null
        }
        withTimeout(20_000) { saving.join() }

        assertEquals(null, position)
        sessions.whileOpen(token) { position = 6_000L }
        assertEquals("the session is gone", null, position)
        assertEquals("a file asked for before the sign-out", null, sessions.create(opened, account))
    }

    @Test
    fun `a backup that is just being written goes with the account`() = runBlocking {
        val backups = File(directory, "datastore").apply { mkdirs() }
        val lock = factory.javaClass.getDeclaredField("shadowLock").apply { isAccessible = true }.get(factory)!!
        val writing = CountDownLatch(1)
        val copy = CountDownLatch(1)
        val writer = thread {
            synchronized(lock) {
                writing.countDown()
                copy.await(20, TimeUnit.SECONDS)
                File(backups, "watched_items.preferences_pb.bak").writeText(MARK)
            }
        }
        assertTrue(writing.await(20, TimeUnit.SECONDS))
        val cleanUp = scope.launch { wipe() }
        // Long enough for the clean-up to come to the backups, where it waits.
        delay(1_500)
        assertFalse(cleanUp.isCompleted)
        copy.countDown()
        writer.join()
        withTimeout(20_000) { cleanUp.join() }

        assertNothingIsSaved()
    }

    /** The metadata of the series is still being fetched when the account signs out. */
    private fun markASeriesWatched(videos: List<Video>) = runBlocking {
        val watchProgress = mockk<WatchProgressRepository>(relaxed = true) {
            every { isWatched(any(), any(), any(), any()) } returns flowOf(false)
            coEvery { markAsCompletedBatch(any()) } coAnswers {
                factory.get(1, "watched_items").edit { it[stringPreferencesKey("items")] = MARK }
            }
        }
        val library = mockk<LibraryRepository>(relaxed = true) {
            every { sourceMode } returns flowOf(LibrarySourceMode.LOCAL)
            every { listTabs } returns flowOf(emptyList())
            every { membershipListTabs } returns flowOf(emptyList())
            every { isInLibrary(any(), any()) } returns flowOf(false)
        }
        val series = mockk<Meta>(relaxed = true) { every { this@mockk.videos } returns videos }
        val metadata = mockk<MetaRepository>(relaxed = true) {
            every { getMetaFromPrimaryAddon(any(), any()) } returns flow {
                asked.complete(Unit)
                mayAnswer.await()
                emit(NetworkResult.Success(series))
            }
        }
        badges.loadFromDisk(1)
        badges.update(setOf("$MARK-before"))
        val controller = PosterOptionsController(context, library, watchProgress, metadata, badges, mockk(relaxed = true))
        controller.bind(scope)
        controller.show(preview(), addonBaseUrl = null)
        waitUntil { controller.state.value.target != null }
        controller.toggleSeriesWatched()
        withTimeout(20_000) { asked.await() }

        wipe()
        mayAnswer.complete(Unit)
        waitUntil { !controller.state.value.isWatchedPending }

        assertEquals(emptySet<String>(), badges.fullyWatchedSeriesIds.value)
        assertNothingIsSaved()
    }

    @Test
    fun `a series marked watched marks nothing for the next account`() =
        markASeriesWatched(listOf(Video("$MARK:1:1", MARK, null, null, season = 1, episode = 1, overview = null)))

    @Test
    fun `a mark that fails does not bring back the badges of the old account`() = markASeriesWatched(emptyList())

    @Test
    fun `a library Simkl answers with is not kept for the next account`() = runBlocking {
        val library = SimklSyncSnapshot(
            isInitialized = true,
            entries = listOf(
                SimklLibraryEntry(
                    mediaType = SimklMediaType.MOVIES,
                    movie = SimklMedia(title = MARK, ids = mapOf("imdb" to JsonPrimitive("tt1")))
                )
            )
        )
        coEvery { engine.synchronize(any()) } returns library
        simkl.refresh(TrackingRefreshIntent.USER_INITIATED)
        assertEquals(1, simkl.state.value.snapshot.entries.size)

        // The next answer is being saved when the account signs out.
        coEvery { engine.synchronize(any()) } returns library.copy(lastCheckedAtEpochMs = 1L)
        storage.beforeSave = {
            asked.complete(Unit)
            withTimeout(20_000) { mayAnswer.await() }
        }
        val refresh = scope.launch { simkl.refresh(TrackingRefreshIntent.INVALIDATED) }
        withTimeout(20_000) { asked.await() }
        val cleanUp = scope.launch { signOut.clearAfterSignOut().also { storage.saved = null } }
        delay(300)
        assertFalse("the clean-up waits for a save that has begun", cleanUp.isCompleted)
        mayAnswer.complete(Unit)
        withTimeout(20_000) {
            refresh.join()
            cleanUp.join()
        }

        assertEquals(0, simkl.state.value.snapshot.entries.size)
        assertEquals(null, storage.saved)
    }

    @Test
    fun `a media server is not connected for the next account`() = runBlocking {
        val saving = CountDownLatch(1)
        val wiped = CountDownLatch(1)
        val persistence = object : ServerPersistence {
            var saved: String? = null
            override fun read(profileId: Int): String? = null
            override fun write(profileId: Int, value: String?) {
                saving.countDown()
                // With the fix the clean-up waits for this, so the time runs out.
                wiped.await(1, TimeUnit.SECONDS)
                saved = value
            }
            override fun clear() {
                saved = null
            }
        }
        val provider = mockk<ServerProvider>(relaxed = true) {
            every { id } returns "fake"
            coEvery { signIn(any(), any(), any()) } returns
                ServerSignIn("https://fake.example", MARK, "server", "user", "viewer", "token")
            coEvery { libraries(any()) } returns listOf(FakeServerProvider.MOVIE_LIBRARY)
        }
        val servers = ServerRepository(persistence, listOf(provider), scope)
        val connect = scope.async { runCatching { servers.connect(provider, "https://fake.example", "viewer", "") } }
        assertTrue(saving.await(20, TimeUnit.SECONDS))
        AccountWrites.cleanUp { servers.clearAllProfiles() }
        wiped.countDown()
        withTimeout(20_000) { connect.await() }

        assertEquals(null, persistence.saved)
        assertEquals(0, servers.uiState.value.connections.size)
    }

    private fun preview() = MetaPreview(
        id = "old-series",
        type = ContentType.SERIES,
        name = MARK,
        poster = null,
        posterShape = PosterShape.POSTER,
        background = null,
        logo = null,
        description = null,
        releaseInfo = null,
        imdbRating = null,
        genres = emptyList()
    )

    private class MemorySimklStorage : SimklSyncStorage {
        var beforeSave: suspend () -> Unit = {}

        @Volatile
        var saved: String? = null

        override suspend fun load(profileId: Int): String? = saved

        override suspend fun save(profileId: Int, payload: String) {
            beforeSave()
            saved = payload
        }

        override suspend fun remove(profileId: Int) {
            saved = null
        }
    }

    private companion object {
        const val MARK = "of-the-old-account"
    }
}
