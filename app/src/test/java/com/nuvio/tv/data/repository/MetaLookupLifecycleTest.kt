package com.nuvio.tv.data.repository

import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class MetaLookupLifecycleTest {
    // An immediately executing dispatcher deterministically exercises completion
    // during publication, without scheduler races or arbitrary settling waits.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val lookups = ConcurrentHashMap<String, Deferred<String>>()

    @After
    fun tearDown() = scope.cancel()

    @Test
    fun `an immediate failure is published first and leaves the next request retryable`() = runBlocking {
        val failed = lookups.getOrStartMetaLookup("item", scope) {
            assertTrue("the producer must already be published", lookups.containsKey("item"))
            throw IOException("offline")
        }
        assertTrue(failed.isCompleted)
        assertTrue(runCatching { failed.await() }.exceptionOrNull() is IOException)
        assertFalse("a completed failure must not remain shared", lookups.containsKey("item"))

        val recovered = lookups.getOrStartMetaLookup("item", scope) { "metadata" }
        assertEquals("metadata", recovered.await())
        assertFalse(lookups.containsKey("item"))
    }

    @Test
    fun `overlapping callers share one producer and its result`() = runBlocking {
        val response = CompletableDeferred<String>()
        var calls = 0
        val first = lookups.getOrStartMetaLookup("item", scope) {
            calls++
            response.await()
        }
        val second = lookups.getOrStartMetaLookup("item", scope) {
            calls++
            "unexpected second request"
        }
        assertSame(first, second)
        assertEquals(1, calls)
        response.complete("metadata")
        assertEquals("metadata", first.await())
        assertEquals("metadata", second.await())
        assertFalse(lookups.containsKey("item"))
    }

    @Test
    fun `an older producer cannot remove a replacement lookup`() = runBlocking {
        val oldResponse = CompletableDeferred<String>()
        val newResponse = CompletableDeferred<String>()
        val old = lookups.getOrStartMetaLookup("item", scope) { oldResponse.await() }
        lookups.remove("item", old)
        val replacement = lookups.getOrStartMetaLookup("item", scope) { newResponse.await() }

        oldResponse.complete("old metadata")
        assertEquals("old metadata", old.await())
        assertSame(replacement, lookups["item"])
        newResponse.complete("new metadata")
        assertEquals("new metadata", replacement.await())
        assertFalse(lookups.containsKey("item"))
    }
}
