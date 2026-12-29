package com.nuvio.tv.data.repository.animereviews

import com.nuvio.tv.data.repository.TraktCommentsPage
import com.nuvio.tv.domain.model.CommentSource
import com.nuvio.tv.domain.model.TraktCommentReview
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** A server that sends its headers and the start of the body, and then nothing more. */
class AnimeReviewsHttpCancelTest {

    private class StalledServer : AutoCloseable {
        private val socket = ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"))
        val url = "http://127.0.0.1:${socket.localPort}/reviews"
        val bodyStarted = CountDownLatch(1)
        val clientLeft = CountDownLatch(1)

        init {
            thread(isDaemon = true) {
                runCatching {
                    socket.accept().use { client ->
                        val input = client.getInputStream()
                        val head = StringBuilder()
                        while (!head.endsWith("\r\n\r\n")) head.append(input.read().toChar())
                        client.getOutputStream().apply {
                            write("HTTP/1.1 200 OK\r\nContent-Type: text/html\r\nContent-Length: 1000\r\n\r\nstart".toByteArray())
                            flush()
                        }
                        bodyStarted.countDown()
                        runCatching { while (input.read() != -1) Unit }
                        clientLeft.countDown()
                    }
                }
            }
        }

        override fun close() = socket.close()
    }

    private val client = AnimeReviewsHttpClient(OkHttpClient())

    @Test
    fun timeoutEndsTheWaitForAStalledBody() {
        StalledServer().use { server ->
            val started = System.nanoTime()
            runBlocking {
                try {
                    withTimeout(1_000) { client.request("GET", server.url) }
                    fail("Expected TimeoutCancellationException")
                } catch (_: TimeoutCancellationException) {
                    // Expected
                }
            }
            val seconds = TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - started)
            assertTrue("waited $seconds seconds for a request limited to one", seconds < 10)
            assertTrue("the connection stayed open", server.clientLeft.await(5, TimeUnit.SECONDS))
        }
    }

    @Test
    fun leavingCancelsTheRealCallAtOnce() {
        StalledServer().use { server ->
            runBlocking {
                val call = async(Dispatchers.Default) { client.request("GET", server.url) }
                withContext(Dispatchers.IO) { assertTrue(server.bodyStarted.await(10, TimeUnit.SECONDS)) }
                call.cancel()
                val closed = withContext(Dispatchers.IO) { server.clientLeft.await(5, TimeUnit.SECONDS) }
                assertTrue("the connection stayed open after leaving", closed)
                try {
                    call.await()
                    fail("Expected CancellationException")
                } catch (_: CancellationException) {
                    // Expected
                }
            }
        }
    }

    @Test
    fun stalledSourceDoesNotHoldBackTheReviewsOfAnother() {
        StalledServer().use { server ->
            val ready = TraktCommentReview(
                id = 1,
                authorDisplayName = "Ready",
                comment = "text",
                source = CommentSource.ANILIST
            )
            val repository = AnimeCommentsRepositoryCore(
                isTraktConnected = { true },
                activeProfileId = { 1 },
                hasDirectTraktOrTmdbId = { _, _ -> true },
                fetchTrakt = { _, _, _, _, _, _, _ ->
                    client.request("GET", server.url)
                    TraktCommentsPage(emptyList(), 1, 0, 0)
                },
                resolveAnimeIds = { _, _, _, _ -> ResolvedAnimeIds(listOf(AnimeEntry(anilist = 10))) },
                fetchAniList = { _, _ -> SourceReviewsPage(listOf(ready)) },
                fetchMyAnimeList = { _, _, _ -> MalFetchResult(emptyList()) },
                sourceTimeoutMs = 1_000
            )
            val started = System.nanoTime()
            val page = runBlocking { repository.getCommentsPage(testMeta(id = "tt2560140", rawType = "anime")) }
            assertEquals(listOf(ready), page.items)
            val seconds = TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - started)
            assertTrue("waited $seconds seconds for a source limited to one", seconds < 10)
        }
    }
}
