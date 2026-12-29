package com.nuvio.app.core.sync

import android.app.Application
import android.content.Context
import androidx.startup.AppInitializer
import com.nuvio.app.core.auth.AuthRepository
import com.nuvio.app.core.auth.AuthState
import com.nuvio.app.core.auth.AuthStorage
import com.nuvio.app.core.network.ServerCapabilities
import com.nuvio.app.core.network.ServerConfiguration
import com.nuvio.app.core.network.ServerConfigurationRepository
import com.nuvio.app.core.network.SupabaseProvider
import com.nuvio.app.core.storage.LocalAccountDataCleaner
import com.nuvio.app.core.storage.PlatformLocalAccountDataCleaner
import com.nuvio.app.core.ui.CardDepthStyleStorage
import com.nuvio.app.features.collection.CollectionRepository
import com.nuvio.app.features.collection.CollectionStorage
import com.nuvio.app.features.collection.CollectionSyncService
import com.nuvio.app.features.home.HomeCatalogSettingsRepository
import com.nuvio.app.features.home.HomeCatalogSettingsStorage
import com.nuvio.app.features.home.HomeCatalogSettingsSyncService
import com.nuvio.app.features.profiles.ProfileRepository
import com.nuvio.app.features.profiles.ProfileStorage
import com.nuvio.app.features.servers.ServerRepository
import com.nuvio.app.features.servers.ServerStorage
import com.nuvio.app.features.tmdb.TmdbSettingsRepository
import com.nuvio.app.features.tmdb.TmdbSettingsStorage
import com.russhwolf.settings.SettingsInitializer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** A server on this machine keeps back what the old account asked for until its clean-up is over. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SignOutDuringPullTest {
    @Test
    fun settingsOfTheOldAccountAreNotSaved() = pullAcrossTheCleanUp(
        rpc = "sync_pull_profile_settings_blob",
        answer = """[{"profile_id":1,"settings_json":{"features":{"card_depth_style_settings_payload":"{\"note\":\"$MARK\"}"}}}]""",
        pull = { ProfileSettingsSync.pull(1) },
        find = ::savedFiles,
    )

    @Test
    fun keysOfTheOldAccountAreNotSaved() = pullAcrossTheCleanUp(
        rpc = "sync_pull_provider_credentials",
        answer = """[{"provider":"tmdb","credential_json":{"api_key":"$MARK"}}]""",
        pull = { ProviderCredentialSync.syncFromRemote(1) },
        find = {
            listOfNotNull(
                TmdbSettingsStorage.loadApiKey()?.takeIf { it == MARK },
                TmdbSettingsRepository.uiState.value.apiKey.takeIf { it == MARK },
            )
        },
    )

    @Test
    fun mediaServersOfTheOldAccountAreNotSaved() = TestAndroidKeyStore.during {
        pullAcrossTheCleanUp(
            rpc = "sync_pull_media_servers",
            answer = """[{"servers_json":[{"id":"s","provider_id":"jellyfin","name":"$MARK","address":"http://127.0.0.1:1",
            "remote_server_id":"r","remote_user_id":"u","user_name":"n","token":"made-up"}]}]""",
            pull = { MediaServerSync.syncFromRemote(1) },
            // A screen that shows the servers reads them again right after the clean-up.
            afterCleanUp = ServerRepository::ensureLoaded,
            find = { savedFiles() + ServerRepository.uiState.value.connections.map { it.name }.filter { it == MARK } },
        )
    }

    @Test
    fun collectionsOfTheOldAccountAreNotSaved() = pullAcrossTheCleanUp(
        rpc = "sync_pull_collections",
        answer = """[{"profile_id":1,"collections_json":[{"id":"c","title":"$MARK"}]}]""",
        pull = { CollectionSyncService.pullFromServer(1) },
        find = { savedFiles() + CollectionRepository.collections.value.map { it.title }.filter { it == MARK } },
    )

    @Test
    fun theHomeOfTheOldAccountIsNotSaved() = pullAcrossTheCleanUp(
        rpc = "sync_pull_home_catalog_settings",
        answer = """[{"profile_id":1,"settings_json":{"items":[{"addon_id":"a","type":"movie","catalog_id":"c",
            "custom_title":"$MARK"}]}}]""",
        pull = { HomeCatalogSettingsSyncService.pullFromServer(1) },
        find = {
            savedFiles() + HomeCatalogSettingsRepository.exportToSyncPayload().items
                .map { it.customTitle }.filter { it == MARK }
        },
    )

    @Test
    fun profilesOfTheOldAccountAreNotSaved() = pullAcrossTheCleanUp(
        rpc = "sync_pull_profiles",
        answer = """[{"profile_index":1,"name":"$MARK"},{"profile_index":2,"name":"$MARK"}]""",
        pull = { ProfileRepository.pullProfiles() },
        find = { savedFiles() + ProfileRepository.state.value.profiles.map { it.name }.filter { it == MARK } },
    )

    private fun pullAcrossTheCleanUp(
        rpc: String,
        answer: String,
        pull: suspend () -> Unit,
        afterCleanUp: () -> Unit = {},
        find: () -> List<String>,
    ) = withAccountServer(rpc, answer) { server ->
        LocalAccountDataCleaner.wipe()
        pull()
        assertNotEquals(emptyList(), find(), "without a sign-out the answer is saved")
        LocalAccountDataCleaner.wipe()
        assertEquals(emptyList(), find(), "after the clean-up")

        val asked = CountDownLatch(1)
        val answered = CountDownLatch(1)
        server.beforeAnswer = {
            asked.countDown()
            answered.await(30, TimeUnit.SECONDS)
        }
        val held = launch(Dispatchers.Default) { runCatching { pull() } }
        assertTrue(asked.await(30, TimeUnit.SECONDS), "the pull did not ask")
        LocalAccountDataCleaner.wipe()
        afterCleanUp()
        answered.countDown()
        withTimeout(30_000) { held.join() }
        assertEquals(emptyList(), find(), "an answer that came after the clean-up")
    }

    private fun savedFiles(): List<String> = SETTINGS_FILES.filter { name ->
        MARK in RuntimeEnvironment.getApplication().getSharedPreferences(name, Context.MODE_PRIVATE).all.toString()
    }

    private class AccountServer {
        @Volatile
        var beforeAnswer: () -> Unit = {}
    }

    private fun withAccountServer(
        rpc: String,
        answer: String,
        test: suspend CoroutineScope.(AccountServer) -> Unit,
    ) {
        initializeStorage()
        val state = AccountServer()
        val configuration = flowOf<ServerConfiguration>(ServerConfigurationRepository, "_active")
        val authState = flowOf<AuthState>(AuthRepository, "_state")
        val before = configuration.value to authState.value
        MockWebServer().use { server ->
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val known = request.requestUrl?.encodedPath == "/rest/v1/rpc/$rpc"
                    if (known) state.beforeAnswer()
                    return MockResponse().setHeader("Content-Type", "application/json")
                        .setBody(if (known) answer else """{"message":"Unexpected test request"}""")
                        .setResponseCode(if (known) 200 else 404)
                }
            }
            server.start()
            try {
                runBlocking {
                    configuration.value = ServerConfiguration(
                        backendUrl = server.url("/").toString().trimEnd('/'),
                        publishableKey = "test-publishable-key",
                        capabilities = ServerCapabilities(emailPasswordAuth = true, tvLogin = false),
                        isCustom = true,
                    )
                    SupabaseProvider.reset()
                    // As during the clean-up of a sign-out, which ends the session first and says so last.
                    authState.value = AuthState.Authenticated(userId = "old-account", email = null, isAnonymous = false)
                    test(state)
                }
            } finally {
                configuration.value = before.first
                authState.value = before.second
                runBlocking { SupabaseProvider.reset() }
                LocalAccountDataCleaner.wipe()
            }
        }
    }

    private fun initializeStorage() {
        val context = RuntimeEnvironment.getApplication()
        AppInitializer.getInstance(context).initializeComponent(SettingsInitializer::class.java)
        AuthStorage.initialize(context)
        ProfileStorage.initialize(context)
        PlatformLocalAccountDataCleaner.initialize(context)
        CardDepthStyleStorage.initialize(context)
        TmdbSettingsStorage.initialize(context)
        ServerStorage.initialize(context)
        CollectionStorage.initialize(context)
        HomeCatalogSettingsStorage.initialize(context)
        SyncClientIdentityStorage.initialize(context)
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> flowOf(owner: Any, name: String): MutableStateFlow<T> =
        owner.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(owner) as MutableStateFlow<T>

    private companion object {
        const val MARK = "mark-of-the-old-account"
        val SETTINGS_FILES = listOf(
            "nuvio_card_depth_style",
            "nuvio_collections",
            "nuvio_home_catalog_settings",
            "nuvio_profile_cache",
        )
    }
}
