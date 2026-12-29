package com.nuvio.app.core.storage

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import com.nuvio.app.core.poster.CustomPosterUrlRepository
import com.nuvio.app.core.poster.CustomPosterUrlStorage
import com.nuvio.app.features.debrid.DebridSettingsStorage
import com.nuvio.app.features.downloads.DownloadsStorage
import com.nuvio.app.features.mdblist.MdbListScoresStorage
import com.nuvio.app.features.mdblist.MdbListServer
import com.nuvio.app.features.mdblist.MdbListServerStorage
import com.nuvio.app.features.mdblist.MdbListSettingsRepository
import com.nuvio.app.features.mdblist.MdbListSettingsStorage
import com.nuvio.app.features.mdblist.PlatformMdbListAuthPersistence
import com.nuvio.app.features.mdblist.PlatformMdbListScoresStorage
import com.nuvio.app.features.mdblist.PlatformMdbListSyncStorage
import com.nuvio.app.features.mdblist.initializeScoresStorages
import com.nuvio.app.features.mdblist.scoresAccess
import com.nuvio.app.features.playback.classification.AndroidAnimationToggles
import com.nuvio.app.features.playback.classification.AnimationToggleSurface
import com.nuvio.app.features.playback.classification.CanonicalTitle
import com.nuvio.app.features.profiles.ProfileRepository
import com.nuvio.app.features.profiles.ProfileStorage
import com.nuvio.app.features.rpdb.PosterScoresChoice
import com.nuvio.app.features.rpdb.RpdbSettingsRepository
import com.nuvio.app.features.rpdb.RpdbSettingsStorage
import com.nuvio.app.features.search.SearchHistoryRepository
import com.nuvio.app.features.search.SearchHistoryStorage
import com.nuvio.app.features.tmdb.TmdbSettingsRepository
import com.nuvio.app.features.tmdb.TmdbSettingsStorage
import com.nuvio.app.features.tracking.WatchProgressSource
import com.nuvio.app.features.watchprogress.CachedNextUpItem
import com.nuvio.app.features.watchprogress.ContinueWatchingEnrichmentCache
import com.nuvio.app.features.watchprogress.ContinueWatchingEnrichmentStorage
import kotlinx.coroutines.runBlocking
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LocalAccountDataCleanerTest {
    private lateinit var preferences: SharedPreferences

    @BeforeTest
    fun initialize() {
        val context = RuntimeEnvironment.getApplication()
        preferences = context.getSharedPreferences("nuvio_cw_enrichment", Context.MODE_PRIVATE)
        preferences.edit().clear().commit()
        ContinueWatchingEnrichmentStorage.initialize(context)
        PlatformLocalAccountDataCleaner.initialize(context)
        ContinueWatchingEnrichmentCache.clearLocalState()
    }

    @AfterTest
    fun clearState() {
        ContinueWatchingEnrichmentCache.clearLocalState()
        preferences.edit().clear().commit()
    }

    @Test
    fun storageWipeClearsSnapshotsReloadedDuringAccountCleanup() {
        val initialGeneration = ContinueWatchingEnrichmentCache.generation.value
        assertTrue(save("old account", initialGeneration))
        ContinueWatchingEnrichmentCache.clearLocalState()
        val cleanupGeneration = ContinueWatchingEnrichmentCache.generation.value

        LocalAccountDataCleaner.wipePlatformStorage {
            assertEquals("old account", snapshots().single().name)
            PlatformLocalAccountDataCleaner.wipe()
        }

        assertTrue(snapshots().isEmpty())
        assertFalse(save("old resolver", initialGeneration))
        assertFalse(save("cleanup resolver", cleanupGeneration))
        assertTrue(save("new account", ContinueWatchingEnrichmentCache.generation.value))
        assertEquals("new account", snapshots().single().name)
    }

    @Test
    fun failedStorageWipeStillInvalidatesReloadedSnapshotsAndResolverGenerations() {
        assertTrue(save("old account", ContinueWatchingEnrichmentCache.generation.value))
        ContinueWatchingEnrichmentCache.clearLocalState()
        val cleanupGeneration = ContinueWatchingEnrichmentCache.generation.value
        val failure = IllegalStateException("Remaining storage cleanup failed")

        val thrown = assertFailsWith<IllegalStateException> {
            LocalAccountDataCleaner.wipePlatformStorage {
                assertEquals("old account", snapshots().single().name)
                PlatformLocalAccountDataCleaner.wipe()
                throw failure
            }
        }

        assertSame(failure, thrown)
        assertTrue(snapshots().isEmpty())
        assertFalse(save("cleanup resolver", cleanupGeneration))
    }

    @Test
    fun everySignOutForgetsKeysPosterAddressAndSearchesAndKeepsTheDownloads() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        PlatformMdbListAuthPersistence.initialize(context)
        PlatformMdbListSyncStorage.initialize(context)
        MdbListSettingsStorage.initialize(context)
        TmdbSettingsStorage.initialize(context)
        RpdbSettingsStorage.initialize(context)
        CustomPosterUrlStorage.initialize(context)
        SearchHistoryStorage.initialize(context)
        DownloadsStorage.initialize(context)
        ProfileStorage.initialize(context)
        DebridSettingsStorage.initialize(context)
        AndroidAnimationToggles.initialize(context)
        val toggles = assertNotNull(AndroidAnimationToggles.repository)
        val title = CanonicalTitle("tt1", "movie")
        DownloadsStorage.savePayload("""{"items":[]}""")
        for (account in listOf("one", "two")) {
            ProfileRepository.selectProfile(1)
            MdbListSettingsRepository.setApiKey("made-up-mdblist-$account")
            TmdbSettingsRepository.setApiKey("made-up-tmdb-$account")
            RpdbSettingsRepository.setApiKey("made-up-rpdb-$account")
            CustomPosterUrlRepository.setPattern("https://$account.example/{imdb_id}.jpg")
            SearchHistoryRepository.recordSearch("search of $account")
            toggles.setExplicit("1", title, "T", true, AnimationToggleSurface.entries.first()).getOrThrow()
            assertEquals(true, toggles.state("1", title).value.explicitValue)
            assertNotNull(TmdbSettingsStorage.loadApiKey())

            LocalAccountDataCleaner.wipe()
            // What is in memory, then what the next use finds.
            repeat(2) {
                assertEquals("", TmdbSettingsRepository.uiState.value.apiKey, account)
                assertEquals("", RpdbSettingsRepository.uiState.value.apiKey, account)
                assertEquals("", CustomPosterUrlRepository.pattern.value, account)
                assertEquals(emptyList(), SearchHistoryRepository.uiState.value, account)
                assertEquals("", MdbListSettingsRepository.snapshot().apiKey, account)
                assertNull(toggles.state("1", title).value.explicitValue, account)
                TmdbSettingsRepository.ensureLoaded()
                RpdbSettingsRepository.ensureLoaded()
                CustomPosterUrlRepository.ensureLoaded()
                SearchHistoryRepository.ensureLoaded()
                toggles.load("1")
            }
            assertNull(MdbListSettingsStorage.loadApiKey(), account)
            assertNull(TmdbSettingsStorage.loadApiKey(), account)
            assertNull(RpdbSettingsStorage.loadApiKey(), account)
            assertNull(CustomPosterUrlStorage.loadPattern(), account)
            assertNull(SearchHistoryStorage.loadPayload(), account)
            assertNotNull(DownloadsStorage.loadPayload(), account)
        }
    }

    @Test
    fun everySignOutForgetsTheScoresTheirNumbersAndTheirServer() {
        val context = RuntimeEnvironment.getApplication()
        initializeScoresStorages()
        SearchHistoryStorage.initialize(context)
        AndroidAnimationToggles.initialize(context)
        for (account in listOf("one", "two", "three")) {
            ProfileRepository.selectProfile(1)
            MdbListSettingsRepository.setEnabled(true)
            MdbListSettingsRepository.setServer("https://$account.example", "made-up-key-$account")
            assertEquals(
                MdbListServer.of("https://$account.example", "made-up-key-$account"),
                assertNotNull(MdbListSettingsRepository.snapshot().scoresAccess()).server,
            )
            RpdbSettingsRepository.setChoice(PosterScoresChoice.OWN_LABELS)
            val files = listOf(MdbListScoresStorage.TITLES, MdbListScoresStorage.QUOTA, MdbListScoresStorage.SERVER_TITLES)
            files.forEach { PlatformMdbListScoresStorage.write(it, account) }

            LocalAccountDataCleaner.wipe()
            assertNull(MdbListSettingsRepository.snapshot().scoresAccess(), account)
            assertNull(MdbListSettingsRepository.snapshot().server, account)
            assertEquals("", MdbListSettingsRepository.serverAddress.value, account)
            assertNull(MdbListServerStorage.loadKey(), account)
            assertNull(MdbListSettingsStorage.loadEnabled(), account)
            assertNull(RpdbSettingsStorage.loadChoice(), account)
            files.forEach { assertNull(PlatformMdbListScoresStorage.read(it), "$it $account") }
        }
    }

    private fun snapshots(): List<CachedNextUpItem> =
        ContinueWatchingEnrichmentCache.getNextUpSnapshot(1, WatchProgressSource.SIMKL)

    private fun save(name: String, generation: Int): Boolean = ContinueWatchingEnrichmentCache.saveSnapshots(
        profileId = 1,
        source = WatchProgressSource.SIMKL,
        generation = generation,
        nextUp = listOf(
            CachedNextUpItem(
                contentId = "show",
                contentType = "series",
                name = name,
                videoId = "show:1:2",
                lastWatched = 1L,
                sortTimestamp = 2L,
            ),
        ),
        inProgress = emptyList(),
    )
}
