package com.nuvio.tv.core.sync

import android.content.Context
import android.content.pm.PackageManager
import com.nuvio.tv.core.auth.AccountLocalDataResetService
import com.nuvio.tv.core.auth.AccountSessionCleaner
import com.nuvio.tv.core.network.AccountHttpCaches
import com.nuvio.tv.core.network.ExtensionCookies
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.core.recommendations.ProgramBuilder
import com.nuvio.tv.core.recommendations.TvRecommendationManager
import com.nuvio.tv.data.local.CachedInProgressItem
import com.nuvio.tv.data.local.CachedNextUpItem
import com.nuvio.tv.data.local.ContinueWatchingEnrichmentCache
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.data.local.ProfileDataStoreFactory
import com.nuvio.tv.domain.model.WatchProgress
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What outlives the app or waits its turn: HTTP caches, cookies, the Watch Next row and saved lists of the home screen. */
class SignOutLateStoresTest {
    private val directory: File = Files.createTempDirectory("sign_out_late_test").toFile()
    private val cacheDir = File(directory, "cache")
    private val context = mockk<Context>(relaxed = true) {
        every { applicationContext } returns this
        every { filesDir } returns directory
        every { dataDir } returns directory
        every { cacheDir } returns this@SignOutLateStoresTest.cacheDir
        every { packageManager } returns mockk<PackageManager>(relaxed = true) {
            every { hasSystemFeature(PackageManager.FEATURE_LEANBACK) } returns true
        }
    }
    private val profiles = mockk<ProfileManager>(relaxed = true) {
        every { activeProfileId } returns MutableStateFlow(1)
    }
    private val programs = mockk<ProgramBuilder>(relaxed = true) {
        every { watchNextId(any()) } answers { firstArg<WatchProgress>().contentId }
        every { getAllWatchNextInternalIds() } returns emptySet()
    }
    private val layout = mockk<LayoutPreferenceDataStore>(relaxed = true) {
        every { customPosterUrlPattern } returns flowOf("")
        every { customPosterEnabledScreens } returns flowOf(emptySet())
    }
    private val recommendations = TvRecommendationManager(context, programs, layout)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val signOut = AccountLocalDataResetService(
        context, ProfileDataStoreFactory(context), mockk(relaxed = true), mockk(relaxed = true), emptySet(),
        mockk(relaxed = true),
        AccountSessionCleaner(
            context, { mockk(relaxed = true) }, { mockk(relaxed = true) }, { mockk(relaxed = true) },
            { mockk(relaxed = true) }, { mockk(relaxed = true) }, { mockk(relaxed = true) },
            mockk(relaxed = true), mockk(relaxed = true), { recommendations }
        )
    )
    private val server = MockWebServer()

    @After
    fun tearDown() {
        TvRecommendationManager.isPlaybackActive.value = false
        scope.cancel()
        server.close()
        directory.deleteRecursively()
    }

    private fun filesOfTheAccount() = directory.walk().filter(File::isFile)
        .filter { MARK in it.readText(Charsets.ISO_8859_1) }.map { it.name }.toList()

    private suspend fun waitUntil(condition: () -> Boolean) = withTimeout(20_000) { while (!condition()) delay(20) }

    private val asked = CountDownLatch(1)
    private val mayAnswer = CountDownLatch(1)

    /** A client like that of the extensions, for one request at a time; the answer to one with "slow" can be held. */
    private val client by lazy {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty().trim('/')
                if ("slow" in path) {
                    asked.countDown()
                    mayAnswer.await(20, TimeUnit.SECONDS)
                }
                return MockResponse().setHeader("Cache-Control", "max-age=600")
                    .setHeader("Set-Cookie", "session=$path").setBody("answer")
            }
        }
        server.start()
        OkHttpClient.Builder()
            .dispatcher(okhttp3.Dispatcher().apply { maxRequests = 1 })
            .cookieJar(ExtensionCookies)
            .cache(AccountHttpCaches.open(cacheDir, "http_cache", 1024L * 1024L))
            .let(AccountHttpCaches::guard)
            .build()
    }

    private fun ask(path: String): CompletableDeferred<Unit> {
        val done = CompletableDeferred<Unit>()
        val call = client.newCall(Request.Builder().url(server.url(path)).build())
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                done.completeExceptionally(e)
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { it.body!!.string() }
                done.complete(Unit)
            }
        })
        return done
    }

    @Test
    fun `a request that waited its turn during the sign-out is not cached`() = runBlocking {
        withTimeout(20_000) { ask("/before-$MARK").await() }
        assertTrue(filesOfTheAccount().isNotEmpty())
        val calls = listOf(ask("/slow-$MARK"), ask("/waiting-$MARK"))
        assertTrue(asked.await(20, TimeUnit.SECONDS))
        assertEquals(1, client.dispatcher.queuedCallsCount())

        signOut.clearAfterSignOut()
        assertEquals(emptyList<String>(), filesOfTheAccount())
        mayAnswer.countDown()
        withTimeout(20_000) { calls.awaitAll() }

        assertEquals(emptyList<String>(), filesOfTheAccount())
        withTimeout(20_000) { ask("/of-the-next-account").await() }
        assertTrue(cacheDir.walk().filter(File::isFile).any { "of-the-next-account" in it.readText(Charsets.ISO_8859_1) })
    }

    @Test
    fun `the cookies of extensions go with the account`() = runBlocking {
        withTimeout(20_000) { ask("/before-$MARK").await() }
        val url = server.url("/")
        assertEquals("before-$MARK", ExtensionCookies.loadForRequest(url).single().value)
        val call = ask("/slow-$MARK")
        assertTrue(asked.await(20, TimeUnit.SECONDS))

        signOut.clearAfterSignOut()
        assertEquals(emptyList<Any>(), ExtensionCookies.loadForRequest(url))
        mayAnswer.countDown()
        withTimeout(20_000) { call.await() }

        assertEquals(emptyList<Any>(), ExtensionCookies.loadForRequest(url))
        withTimeout(20_000) { ask("/of-the-next-account").await() }
        assertEquals("of-the-next-account", ExtensionCookies.loadForRequest(url).single().value)
    }

    @Test
    fun `a cache that nobody has opened yet goes with the account`() = runBlocking {
        val left = File(cacheDir, "http_cache/entry.0").apply { parentFile!!.mkdirs() }
        left.writeText("https://addon.example/$MARK")
        val pictures = File(cacheDir, "image_cache/picture").apply { parentFile!!.mkdirs() }
        pictures.writeText("a poster")

        signOut.clearAfterSignOut()

        assertFalse(left.exists())
        assertTrue(pictures.exists())
    }

    @Test
    fun `lists of the home screen found late are not kept for the next account`() = runBlocking {
        val cache = ContinueWatchingEnrichmentCache(context, profiles)
        val account = AccountWrites.ticket()
        withContext(account) {
            cache.saveNextUpSnapshot(listOf(nextUp(MARK)), force = true)
            cache.saveInProgressSnapshot(listOf(inProgress(MARK)), force = true)
        }
        assertEquals(2, filesOfTheAccount().size)

        signOut.clearAfterSignOut()
        withContext(account) {
            cache.saveNextUpSnapshot(listOf(nextUp(MARK)), force = true)
            cache.saveInProgressSnapshot(listOf(inProgress(MARK)), force = true)
        }

        assertEquals(emptyList<String>(), filesOfTheAccount())
        cache.saveNextUpSnapshot(listOf(nextUp("new")), profileId = 2)
        assertTrue(File(directory, "cw_enrichment/nextup_2.json").exists())
        assertFalse(File(directory, "cw_enrichment/nextup_1.json").exists())
    }

    @Test
    fun `the Watch Next row is emptied and what waits for the end of the film stays out`() = runBlocking {
        recommendations.updateSingleWatchNextProgram(progress("shown"))
        verify(exactly = 1) { programs.upsertWatchNextProgram(any(), "shown") }
        TvRecommendationManager.isPlaybackActive.value = true
        recommendations.updateSingleWatchNextProgram(progress(MARK))

        signOut.clearAfterSignOut()
        verify(exactly = 1) { programs.clearAllWatchNextPrograms() }
        TvRecommendationManager.isPlaybackActive.value = false
        delay(500)
        verify(exactly = 0) { programs.upsertWatchNextProgram(any(), MARK) }

        // The same title of the next account is not taken for one that is in the row already.
        recommendations.updateSingleWatchNextProgram(progress("shown"))
        verify(exactly = 2) { programs.upsertWatchNextProgram(any(), "shown") }
    }

    @Test
    fun `a Watch Next row that waits for its posters is not published for the next account`() = runBlocking {
        val asked = MutableStateFlow(0)
        val mayAnswer = CompletableDeferred<Unit>()
        every { layout.customPosterUrlPattern } returns flow {
            asked.value++
            mayAnswer.await()
            emit("")
        }
        val late = listOf(
            scope.launch { recommendations.updateWatchNext(listOf(progress(MARK))) },
            scope.launch(AccountWrites.ticket()) { delay(200); recommendations.updateSingleWatchNextProgram(progress(MARK)) }
        )
        waitUntil { asked.value == 1 }

        withTimeout(20_000) { signOut.clearAfterSignOut() }
        mayAnswer.complete(Unit)
        withTimeout(20_000) { late.joinAll() }

        verify(exactly = 0) { programs.upsertWatchNextProgram(any(), any()) }
        recommendations.updateWatchNext(listOf(progress("new")))
        verify(exactly = 1) { programs.upsertWatchNextProgram(any(), "new") }
    }

    private fun progress(id: String) = WatchProgress(
        contentId = id, contentType = "movie", name = id, poster = null, backdrop = null, logo = null, videoId = id,
        season = null, episode = null, episodeTitle = null, position = 300_000L, duration = 5_400_000L, lastWatched = 1L
    )

    private fun nextUp(id: String) = CachedNextUpItem(
        contentId = id, contentType = "series", name = id, poster = null, backdrop = null, logo = null, videoId = id,
        season = 1, episode = 2, episodeTitle = null, thumbnail = null, lastWatched = 1L, sortTimestamp = 1L
    )

    private fun inProgress(id: String) = CachedInProgressItem(
        contentId = id, contentType = "movie", name = id, poster = null, backdrop = null, logo = null, videoId = id,
        season = null, episode = null, episodeTitle = null, position = 1L, duration = 2L, lastWatched = 1L,
        progressPercent = null
    )

    private companion object {
        const val MARK = "of-the-old-account"
    }
}
