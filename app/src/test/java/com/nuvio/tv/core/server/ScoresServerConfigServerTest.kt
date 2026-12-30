package com.nuvio.tv.core.server

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import java.net.HttpURLConnection
import java.net.URL
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/** The page for the phone, asked over a real connection. */
@RunWith(RobolectricTestRunner::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
@Config(sdk = [34], application = Application::class)
class ScoresServerConfigServerTest {
    private val saved = mutableListOf<Pair<String, String>>()
    private val server = requireNotNull(
        ScoresServerConfigServer.startOnAvailablePort(
            context = ApplicationProvider.getApplicationContext(),
            current = { "https://scores.example" to true },
            onSave = { address, key -> address.startsWith("https://").also { if (it) saved += address to key } }
        )
    )

    @After
    fun stop() = server.stop()

    private fun ask(path: String, body: String? = null, type: String = "application/json"): Pair<Int, String> {
        val connection = URL("http://127.0.0.1:${server.listeningPort}$path").openConnection() as HttpURLConnection
        if (body != null) {
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", type)
            connection.outputStream.use { it.write(body.toByteArray()) }
        }
        val code = connection.responseCode
        val text = (if (code < 400) connection.inputStream else connection.errorStream)?.use { it.readBytes().decodeToString() }
        return code to text.orEmpty()
    }

    @Test
    fun `the page and the stored address are given, of the key only that there is one`() {
        val (code, page) = ask("/")
        assertEquals(200, code)
        assertTrue("Scores server" in page)
        // Until the script has seen an address that can be used.
        assertTrue("""autocomplete="off" disabled>""" in page)
        assertTrue("""onclick="save()" disabled>""" in page)
        assertTrue("""oninput="changed()"""" in page)
        assertEquals(200 to """{"address":"https://scores.example","hasKey":true}""", ask("/api/server"))
    }

    @Test
    fun `a pair is saved as typed and a wrong address is said`() {
        assertEquals(200, ask("/api/server", """{"address":"https://new.example","key":"made-up ü"}""").first)
        assertEquals(listOf("https://new.example" to "made-up ü"), saved)
        assertEquals(400, ask("/api/server", """{"address":"http://new.example","key":"x"}""").first)
        assertEquals(400, ask("/api/server", "no form").first)
        assertEquals(1, saved.size)
    }

    @Test
    fun `a page of another origin cannot save anything`() {
        // Without a question first, a browser sends only these types across origins.
        for (type in listOf("text/plain", "application/x-www-form-urlencoded")) {
            assertEquals(404, ask("/api/server", """{"address":"https://evil.example","key":"x"}""", type).first)
        }
        assertFalse(saved.any())
    }
}
