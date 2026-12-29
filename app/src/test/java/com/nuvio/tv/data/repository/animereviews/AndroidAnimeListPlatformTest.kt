package com.nuvio.tv.data.repository.animereviews

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import okio.Buffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

@RunWith(RobolectricTestRunner::class)
// The app ships the Android build of Conscrypt, which has no native library for the host.
@ConscryptMode(ConscryptMode.Mode.OFF)
@Config(sdk = [34], application = Application::class)
class AndroidAnimeListPlatformTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val platform = AndroidAnimeListPlatform(context, OkHttpClient())

    private fun packed(): Buffer = ByteArrayOutputStream()
        .also { out -> GZIPOutputStream(out).use { it.write(AnimeListFixture.ALL.toByteArray()) } }
        .let { Buffer().write(it.toByteArray()) }

    private fun response() =
        MockResponse().setHeader("ETag", "W/\"1\"").setHeader("Content-Encoding", "gzip").setBody(packed())

    @Test
    fun fileIsReplacedAsAWholeAndLeavesNothingBeside() {
        assertNull(platform.read("list"))
        platform.write("list", byteArrayOf(1, 2, 3))
        platform.write("list", byteArrayOf(4))
        assertArrayEquals(byteArrayOf(4), platform.read("list"))
        assertEquals(listOf("list"), File(context.noBackupFilesDir, "anime-list").list()?.toList())
    }

    @Test
    fun packedListIsUnpackedAndAnUnchangedOneIsNotSentAgain() = MockWebServer().use { server ->
        server.enqueue(response())
        server.enqueue(MockResponse().setResponseCode(304))
        val url = server.url("/list").toString()
        val received = ByteArrayOutputStream()
        runBlocking {
            val answer = platform.download(url, null) { bytes, length -> received.write(bytes, 0, length) }
            assertEquals(200 to "W/\"1\"", answer.status to answer.etag)
            assertEquals(AnimeListFixture.ALL, received.toString("UTF-8"))
            assertEquals(304, platform.download(url, answer.etag) { _, _ -> error("no body expected") }.status)
        }
        assertNull(server.takeRequest().getHeader("If-None-Match"))
        assertEquals("W/\"1\"", server.takeRequest().getHeader("If-None-Match"))
    }

    @Test
    fun downloadThatEndsTooEarlyIsAnError() = MockWebServer().use { server ->
        server.enqueue(response().setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY))
        val failure = runCatching {
            runBlocking { platform.download(server.url("/list").toString(), null) { _, _ -> } }
        }.exceptionOrNull()
        if (failure !is IOException) fail("Expected an IOException, got $failure")
    }
}
