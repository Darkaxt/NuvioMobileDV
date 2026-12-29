package com.nuvio.tv.core.sync

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.nuvio.tv.core.auth.AccountLocalDataResetService
import com.nuvio.tv.core.auth.AuthManager
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.tracking.TrackingProgressProviderRegistry
import com.nuvio.tv.data.local.AnimeSkipSettingsDataStore
import com.nuvio.tv.data.local.DebridSettingsDataStore
import com.nuvio.tv.data.local.MDBListSettingsDataStore
import com.nuvio.tv.data.local.ProfileDataStoreFactory
import com.nuvio.tv.data.local.TraktSettingsDataStore
import com.nuvio.tv.data.local.WatchProgressSource
import com.nuvio.tv.data.local.WatchedItemsPreferences
import com.nuvio.tv.data.local.WatchedSeriesStateHolder
import com.nuvio.tv.domain.model.AuthState
import com.nuvio.tv.domain.model.UserProfile
import com.nuvio.tv.domain.model.WatchedItem
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.result.PostgrestResult
import io.github.jan.supabase.serializer.KotlinXSerializer
import io.ktor.http.Headers
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.nio.file.Files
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
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A sign-out while a pull of the old account is on its way, with the real stores and clean-up. */
class SignOutDuringPullTest {
    private val directory: File = Files.createTempDirectory("sign_out_pull_test").toFile()
    private val context = mockk<Context>(relaxed = true) {
        every { applicationContext } returns this
        every { filesDir } returns directory
    }
    private val factory = ProfileDataStoreFactory(context)
    private val theme = stringPreferencesKey("theme")
    private val authState = MutableStateFlow<AuthState>(AuthState.FullAccount("old", "old@account.example"))
    private val activeProfileId = MutableStateFlow(1)

    /** Called each time somebody asks for the profile number. */
    private var onProfileAsked: () -> Unit = {}
    private val profiles = mockk<ProfileManager>(relaxed = true) {
        every { activeProfileId } answers {
            onProfileAsked()
            this@SignOutDuringPullTest.activeProfileId
        }
        every { profiles } returns MutableStateFlow(listOf(UserProfile(1, "Primary", "#000000")))
    }
    private val auth = mockk<AuthManager>(relaxed = true) {
        every { authState } returns this@SignOutDuringPullTest.authState
        every { isAuthenticated } answers { this@SignOutDuringPullTest.authState.value is AuthState.FullAccount }
    }
    private val identity = mockk<SyncClientIdentity> { every { currentClientId() } returns "tv-test" }
    private val signOut = AccountLocalDataResetService(
        context, factory, mockk(relaxed = true), mockk(relaxed = true), emptySet(), mockk(relaxed = true),
        mockk(relaxed = true)
    )
    private val asked = CompletableDeferred<Unit>()
    private val mayAnswer = CompletableDeferred<Unit>()
    private val services = mutableListOf<Any>()

    @After
    fun tearDown() {
        services.forEach { service ->
            (service.javaClass.getDeclaredField("scope").apply { isAccessible = true }.get(service) as CoroutineScope)
                .cancel()
        }
        directory.deleteRecursively()
    }

    private fun postgrest(rpc: String, answer: String) = mockk<Postgrest>().also { postgrest ->
        every { postgrest.serializer } returns KotlinXSerializer()
        coEvery { postgrest.rpc(any(), any<JsonObject>()) } coAnswers {
            if (firstArg<String>() == rpc) {
                asked.complete(Unit)
                mayAnswer.await()
            }
            PostgrestResult(if (firstArg<String>() == rpc) answer else "[]", Headers.Empty, postgrest)
        }
    }

    private suspend fun signOut() {
        authState.value = AuthState.SignedOut
        signOut.clearAfterSignOut()
    }

    private fun savedFiles() = directory.walk().filter(File::isFile)
        .filter { MARK in it.readText(Charsets.ISO_8859_1) }.map { it.name }.toList()

    @Test
    fun `settings of the old account are not saved after its sign-out`() = runBlocking {
        val service = ProfileSettingsSyncService(
            auth,
            postgrest(
                "sync_pull_profile_settings_blob",
                """[{"profile_id":1,"settings_json":{"version":1,"features":{"theme_settings":
                    {"theme":{"type":"string","value":"$MARK"}}}}}]"""
            ),
            profiles, factory, identity, mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true),
            mockk(relaxed = true), mockk(relaxed = true)
        ).also(services::add)
        val pull = async(Dispatchers.IO) { service.pullCurrentProfileFromRemote() }
        withTimeout(20_000) { asked.await() }

        signOut()
        mayAnswer.complete(Unit)

        assertTrue(withTimeout(20_000) { pull.await() }.isFailure)
        assertNull(factory.get(1, "theme_settings").data.first()[theme])
        delay(200)
        assertEquals(emptyList<String>(), savedFiles())

        // What the next account asks for is saved.
        authState.value = AuthState.FullAccount("next", "next@account.example")
        assertTrue(service.pullCurrentProfileFromRemote().getOrThrow())
        assertEquals(MARK, factory.get(1, "theme_settings").data.first()[theme])
    }

    @Test
    fun `keys of the old account are not saved after its sign-out`() = runBlocking {
        val mdbList = MDBListSettingsDataStore(factory, profiles)
        val service = ProviderCredentialSyncService(
            postgrest(
                "sync_pull_provider_credentials",
                """[{"provider":"mdblist","credential_json":{"api_key":"$MARK"}}]"""
            ),
            auth, profiles, DebridSettingsDataStore(factory, profiles), mdbList,
            AnimeSkipSettingsDataStore(factory, profiles), identity
        ).also(services::add)
        val pull = async(Dispatchers.IO) { runCatching { service.syncFromRemote(1).getOrThrow() } }
        withTimeout(20_000) { asked.await() }
        // The first question after the answer is whether the account is still the same; the next comes between the keys.
        var questions = 0
        val puller = CompletableDeferred<Unit>()
        onProfileAsked = {
            if (Throwable().stackTrace.any { "applySnapshot" in it.methodName } && questions++ == 0) {
                runBlocking { signOut() }
                puller.complete(Unit)
            }
        }
        mayAnswer.complete(Unit)

        withTimeout(20_000) { puller.await() }
        assertTrue(withTimeout(20_000) { pull.await() }.isFailure)
        onProfileAsked = {}
        assertEquals("", mdbList.settings.first().apiKey)
        delay(200)
        assertEquals(emptyList<String>(), savedFiles())
    }

    @Test
    fun `watched items of the old account are not saved after its sign-out`() = runBlocking {
        val watched = WatchedItemsPreferences(factory, profiles)
        val service = watchedItemsService(
            watched,
            postgrest(
                "sync_pull_watched_items",
                """[{"content_id":"tt1","content_type":"movie","title":"$MARK","watched_at":1700000000000}]"""
            )
        )
        val pull = async(Dispatchers.IO) { service.syncSnapshotFromRemote(1) }
        withTimeout(20_000) { asked.await() }

        signOut()
        mayAnswer.complete(Unit)

        assertTrue(withTimeout(20_000) { pull.await() }.isFailure)
        assertEquals(emptyList<WatchedItem>(), watched.getAllItems(1))
        delay(200)
        assertEquals(emptyList<String>(), savedFiles())

        service.syncSnapshotFromRemote(1).getOrThrow()
        assertEquals(listOf(MARK), watched.getAllItems(1).map { it.title })
    }

    @Test
    fun `a push of the old account is not noted for the next one`() = runBlocking {
        val watched = WatchedItemsPreferences(factory, profiles)
        val mutations = WatchStateMutationStore(factory)
        mutations.queueWatchedUpserts(listOf(WatchedItem("tt1", "movie", MARK, null, null, 1_700_000_000_000L)), 1)
        val service = watchedItemsService(watched, postgrest("sync_push_watched_items", "[]"), mutations)
        val push = async(Dispatchers.IO) { service.pushToRemote(1) }
        withTimeout(20_000) { asked.await() }

        signOut()
        mayAnswer.complete(Unit)
        withTimeout(20_000) { push.await() }

        assertEquals(0L, watched.getLastSuccessfulPushMs(1))
    }

    @Test
    fun `badges of the old account are not kept in memory for the next one`() = runBlocking {
        val badges = WatchedSeriesStateHolder(factory, profiles).also(services::add)
        badges.loadFromDisk(1)
        badges.update(setOf(MARK))
        withTimeout(20_000) { while (savedFiles().isEmpty()) delay(20) }

        signOut()
        badges.loadFromDisk(1)

        assertEquals(emptySet<String>(), badges.fullyWatchedSeriesIds.value)
    }

    @Test
    fun `a job that saves on its own after the sign-out just ends`() = runBlocking {
        val uncaught = mutableListOf<Throwable>()
        val scope = CoroutineScope(
            SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, error -> uncaught += error }
        )
        val ended = CompletableDeferred<Unit>()
        val scheduler = PluginSyncScheduler(scope) { profileId, _ ->
            currentCoroutineContext().job.invokeOnCompletion { ended.complete(Unit) }
            asked.complete(Unit)
            mayAnswer.await()
            factory.get(profileId, "theme_settings").edit { it[theme] = MARK }
        }
        scheduler.enqueue(1)
        withTimeout(20_000) { asked.await() }

        signOut()
        mayAnswer.complete(Unit)
        withTimeout(20_000) { ended.await() }

        assertNull(factory.get(1, "theme_settings").data.first()[theme])
        delay(200)
        assertEquals(emptyList<Throwable>(), uncaught)
        scope.cancel()
    }

    private fun watchedItemsService(
        watched: WatchedItemsPreferences,
        postgrest: Postgrest,
        mutations: WatchStateMutationStore = WatchStateMutationStore(factory)
    ) = WatchedItemsSyncService(
        auth, postgrest, watched, TrackingProgressProviderRegistry(emptySet()),
        mockk<TraktSettingsDataStore> {
            coEvery { getWatchProgressSource(any()) } returns WatchProgressSource.NUVIO_SYNC
        },
        profiles, identity, mutations
    )

    @Test
    fun `a pull that finds its session ended cleans up although it is cancelled`() = runBlocking {
        factory.get(1, "theme_settings").edit { it[theme] = MARK }
        launch(Dispatchers.IO) {
            cancel()
            runCatching { signOut() }
        }.join()
        assertNull(factory.get(1, "theme_settings").data.first()[theme])
    }

    @Test
    fun `the clean-up waits for a save that has begun and ends the tickets taken meanwhile`() = runBlocking {
        val saving = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val order = mutableListOf<String>()
        launch(Dispatchers.IO + AccountWrites.ticket()) {
            AccountWrites.write {
                saving.complete(Unit)
                finish.await()
                order += "saved"
            }
        }
        saving.await()
        var meanwhile = AccountWrites.ticket()
        val cleanUp = launch(Dispatchers.IO) {
            AccountWrites.cleanUp {
                order += "wiped"
                meanwhile = AccountWrites.ticket()
                AccountWrites.write { order += "of the clean-up" }
            }
        }
        delay(200)
        assertFalse(cleanUp.isCompleted)
        finish.complete(Unit)
        withTimeout(20_000) { cleanUp.join() }
        assertEquals(listOf("saved", "wiped", "of the clean-up"), order)
        val late = async(meanwhile + kotlinx.coroutines.SupervisorJob()) { AccountWrites.write { "saved" } }
        assertTrue(runCatching { late.await() }.exceptionOrNull() is AccountSignedOutException)
        AccountWrites.write { order += "of this device" }
        assertEquals("of this device", order.last())
    }

    private companion object {
        const val MARK = "of-the-old-account"
    }
}
