package com.nuvio.tv.core.auth

import android.app.Application
import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.MainDispatcherRule
import com.nuvio.tv.core.cloud.CloudLibraryFile
import com.nuvio.tv.core.cloud.CloudLibraryItem
import com.nuvio.tv.core.cloud.CloudLibraryItemType
import com.nuvio.tv.core.cloud.CloudLibraryPlaybackContext
import com.nuvio.tv.core.cloud.CloudLibraryPlaybackProgressStore
import com.nuvio.tv.core.cloud.CloudLibraryPlaybackSessionStore
import com.nuvio.tv.core.di.NetworkModule
import com.nuvio.tv.core.player.ExternalPlaybackMetadata
import com.nuvio.tv.core.player.ExternalPlaybackTracker
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.sync.AccountWrites
import com.nuvio.tv.data.local.AddonPreferences
import com.nuvio.tv.data.local.ProfileDataStoreFactory
import com.nuvio.tv.data.remote.api.AddonApi
import com.nuvio.tv.data.remote.dto.AddonManifestDto
import com.nuvio.tv.data.repository.AddonRepositoryImpl
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import retrofit2.Response

/** A whole sign-out with the real stores: everything of the account carries the word [mark] and must be gone. */
@RunWith(RobolectricTestRunner::class)
// The app ships the Android build of Conscrypt, which has no native library for the host.
@ConscryptMode(ConscryptMode.Mode.OFF)
@Config(sdk = [34], application = Application::class)
class AccountSignOutTest {
    @get:Rule
    val main = MainDispatcherRule(UnconfinedTestDispatcher())

    private val mark = "of-the-old-account"
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val factory = ProfileDataStoreFactory(context)
    private val positions = CloudLibraryPlaybackProgressStore(context)
    private val sessions = CloudLibraryPlaybackSessionStore(context)
    private val http = NetworkModule.provideOkHttpClient(context)
    private val addonHttp = NetworkModule.provideAddonPermissiveOkHttpClient(context, http)
    private val server = MockWebServer()
    private val slowAsked = CompletableDeferred<Unit>()
    private val slowMayAnswer = CompletableDeferred<Unit>()
    private val api = mockk<AddonApi> {
        coEvery { getManifest(any()) } coAnswers {
            if ("slow" in firstArg<String>()) {
                slowAsked.complete(Unit)
                slowMayAnswer.await()
            }
            Response.success(AddonManifestDto(id = "addon", name = "Addon", version = "1"))
        }
    }
    private val profiles = mockk<ProfileManager>(relaxed = true) {
        every { activeProfile } returns null
        every { activeProfileId } returns MutableStateFlow(1)
        every { profiles } returns MutableStateFlow(emptyList())
    }
    private val addonPreferences = AddonPreferences(factory, profiles)
    private val addons = AddonRepositoryImpl(
        api, addonPreferences, mockk(relaxed = true), mockk(relaxed = true), context, Dispatchers.IO,
        System::currentTimeMillis
    )
    private val tracker = ExternalPlaybackTracker(
        context, mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true),
        mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true), positions, sessions, profiles,
        mockk(relaxed = true)
    )
    private val signOut = AccountLocalDataResetService(
        context, factory, mockk(relaxed = true), mockk(relaxed = true), emptySet(), mockk(relaxed = true),
        AccountSessionCleaner(
            context, { tracker }, { addons }, { mockk(relaxed = true) }, { mockk(relaxed = true) },
            { mockk(relaxed = true) }, { mockk(relaxed = true) }, positions, sessions,
            { mockk(relaxed = true) }
        )
    )

    @After
    fun tearDown() {
        server.close()
    }

    private fun filesOfTheAccount(): List<String> = context.dataDir.walk().filter(File::isFile)
        .filter { mark in it.name || mark in runCatching { it.readText(Charsets.ISO_8859_1) }.getOrDefault("") }
        .map { it.name }.toList()

    private suspend fun waitUntil(what: String, condition: () -> Boolean) {
        val end = System.nanoTime() + 10_000_000_000L
        while (!condition()) {
            assertTrue("$what: ${filesOfTheAccount()}", System.nanoTime() < end)
            delay(20)
        }
    }

    private fun ask(client: OkHttpClient, path: String) =
        client.newCall(Request.Builder().url(server.url(path)).build()).execute().use { it.body!!.string() }

    @Test
    fun `every sign-out leaves nothing on disk and in memory`() = runBlocking {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) =
                MockResponse().setHeader("Cache-Control", "max-age=600").setBody("answer")
        }
        server.start()
        val key = stringPreferencesKey("api_key")
        repeat(2) { round ->
            factory.get(1, "tmdb_settings").edit { it[key] = mark }
            factory.get(2, "tmdb_settings").edit { it[key] = mark }
            addonPreferences.addAddon("https://addon.example/$mark")
            val file = CloudLibraryFile(id = "f-$mark", name = "$mark.mkv")
            val item = CloudLibraryItem("p", "P", "i-$mark", CloudLibraryItemType.File, mark, files = listOf(file))
            val session = sessions.create(CloudLibraryPlaybackContext(item, file.stableKey), AccountWrites.ticket())!!
            positions.save(item, file, 60_000, 600_000, completed = false)
            tracker.startTracking(
                ExternalPlaybackMetadata(
                    contentId = mark, contentType = "movie", contentName = mark, poster = null, backdrop = null,
                    logo = null, videoId = mark, season = null, episode = null, episodeTitle = null, year = null,
                    profileId = 1
                )
            )
            context.getSharedPreferences("cs3_plugin_preferences", Context.MODE_PRIVATE).edit()
                .putString("login", mark).commit()
            ask(http, "/first?key=$mark")
            ask(addonHttp, "/second?key=$mark")
            waitUntil("saved") {
                val saved = filesOfTheAccount()
                listOf(
                    "tmdb_settings.preferences_pb.bak", "tmdb_settings_p2.preferences_pb.bak",
                    "addon_manifest_cache.xml", "cloud_library_playback_sessions.xml",
                    "external_playback_pending.xml", "cs3_plugin_preferences.xml"
                ).all { it in saved } && saved.count { it.endsWith(".0") } == 2
            }

            signOut.clearAfterSignOut()

            assertNull(factory.get(1, "tmdb_settings").data.first()[key])
            assertNull(sessions.load(session))
            sessions.update(session, CloudLibraryPlaybackContext(item, file.stableKey))
            assertNull(sessions.load(session))
            assertNull(positions.load(item, file))
            assertNull(tracker.pendingMetadata)
            tracker.raiseAutoNextOverlayOnReturn()
            assertNull(tracker.autoNextOverlay.value)
            // A manifest is saved together with all that are in memory.
            addons.fetchAddon("https://addon.example/new-$round")
            waitUntil("the next account's manifest") {
                context.getSharedPreferences("addon_manifest_cache", Context.MODE_PRIVATE)
                    .getString("manifests_v2", "")!!.contains("new-$round")
            }
            waitUntil("round $round left something") { filesOfTheAccount().isEmpty() }
        }
    }

    @Test
    fun `a manifest asked for before the sign-out is not kept after it`() = runBlocking {
        val asked = async(Dispatchers.IO) { addons.fetchAddon("https://addon.example/slow-$mark") }
        withTimeout(10_000) { slowAsked.await() }

        signOut.clearAfterSignOut()
        slowMayAnswer.complete(Unit)
        asked.await()

        addons.fetchAddon("https://addon.example/new")
        waitUntil("the next account's manifest") {
            context.getSharedPreferences("addon_manifest_cache", Context.MODE_PRIVATE)
                .getString("manifests_v2", "")!!.contains("new")
        }
        assertFalse(
            context.getSharedPreferences("addon_manifest_cache", Context.MODE_PRIVATE).all.toString().contains(mark)
        )
    }

    @Test
    fun `an answer that comes after the sign-out is not stored`() = runBlocking {
        val arrived = CountDownLatch(1)
        val mayAnswer = CountDownLatch(1)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                arrived.countDown()
                mayAnswer.await(20, TimeUnit.SECONDS)
                return MockResponse().setHeader("Cache-Control", "max-age=600").setBody("answer")
            }
        }
        server.start()
        val answer = async(Dispatchers.IO) { ask(addonHttp, "/late?key=$mark") }
        assertTrue(arrived.await(10, TimeUnit.SECONDS))

        signOut.clearAfterSignOut()
        mayAnswer.countDown()

        assertEquals("answer", answer.await())
        assertNotNull(addonHttp.cache)
        assertFalse(addonHttp.cache!!.urls().hasNext())
        ask(addonHttp, "/next")
        assertTrue("the next account has a cache again", addonHttp.cache!!.urls().hasNext())
    }
}
