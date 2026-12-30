package com.nuvio.tv.data.mdblist

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MdbListRatingsClientTest {
    private val harness = MdbListTestHarness()
    private val keyRequests = mutableListOf<Pair<String, String>>()
    private val client = MdbListRatingsClient(
        harness.api,
        harness.store,
        post = { url, body -> keyRequests += url to body; MdbListHttpResponse(200, RATINGS) },
    )

    private suspend fun MdbListRatingsClient.ask(type: String, credential: MdbListRatingsCredential) =
        postMediaBatch(type, IDS, credential).body

    @Test
    fun connectedAccountFetchesRatingsAndMetadataWithoutAnApiKey() = runTest {
        harness.connected()
        val credential = requireNotNull(client.credential(""))
        harness.reply(body = RATINGS)

        assertEquals(RATINGS, client.ask("movie", credential))

        val request = harness.engine.requests.single()
        assertEquals("/imdb/movie/", request.path)
        assertTrue(request.accessToken == "access-one" && "apikey" !in request.query)
        assertEquals(BODY, request.body)
        assertTrue(keyRequests.isEmpty())
    }

    @Test
    fun explicitApiKeyOverridesTheConnectedAccountForAllRatingsRequests() = runTest {
        harness.connected()
        val credential = requireNotNull(client.credential(" separate+key "))

        assertEquals(RATINGS, client.ask("show", credential))

        assertEquals(listOf("https://api.mdblist.com/imdb/show/?apikey=separate%2Bkey" to BODY), keyRequests)
        assertTrue(harness.engine.requests.isEmpty())
        assertTrue(harness.store.state.value.isAuthenticated)
    }

    @Test
    fun clearingTheKeyRestoresTheAccount() = runTest {
        harness.connected()
        client.ask("movie", requireNotNull(client.credential("override")))

        harness.reply(body = RATINGS)
        client.ask("movie", requireNotNull(client.credential(" ")))

        assertEquals(1, keyRequests.size)
        assertEquals("access-one", harness.engine.requests.single().accessToken)
    }

    @Test
    fun rejectedAccountTokenRefreshesAndReplaysTheRatingsRequest() = runTest {
        harness.connected()
        harness.reply(401)
        harness.reply(body = MdbListTestHarness.TOKEN_RESPONSE)
        harness.reply(body = RATINGS)

        assertEquals(RATINGS, client.ask("movie", requireNotNull(client.credential(""))))

        assertEquals(listOf("/imdb/movie/", "/oauth/token/", "/imdb/movie/"), harness.engine.requests.map { it.path })
        assertEquals("access-two", harness.engine.requests.last().accessToken)
        assertEquals(BODY, harness.engine.requests.last().body)
    }

    @Test
    fun failingOverrideDoesNotFallBackToOrDisconnectTheAccount() = runTest {
        harness.connected()
        val failingClient = MdbListRatingsClient(harness.api, harness.store,
            post = { _, _ -> throw IOException("Rejected key") })

        expectMdbListFailure<IOException> {
            failingClient.ask("movie", requireNotNull(client.credential("override")))
        }

        assertTrue(harness.engine.requests.isEmpty())
        assertTrue(harness.store.state.value.isAuthenticated)
    }

    @Test
    fun accountChangesDiscardStaleRequestsAndUseSeparateCacheIdentities() = runTest {
        harness.connected()
        val original = requireNotNull(client.credential(""))
        harness.reply(body = RATINGS)
        harness.engine.intercept = { harness.store.selectProfile(2) }

        expectMdbListFailure<CancellationException> { client.ask("movie", original) }
        assertNull(client.credential(""))
        harness.connected("profile-two")
        assertNotEquals(original, client.credential(""))
        expectMdbListFailure<CancellationException> { client.checkCredential(original) }
    }

    private companion object {
        val IDS = listOf("tt1234567", "tt7654321")
        const val BODY = """{"ids":["tt1234567","tt7654321"],"append_to_response":["keyword"]}"""
        const val RATINGS = """[{"imdb_id":"tt1234567","ratings":[{"source":"imdb","value":8.1}]}]"""
    }
}
