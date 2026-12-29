package com.nuvio.tv.data.local

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import io.mockk.every
import io.mockk.mockk
import java.io.File
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileDataStoreFactorySignOutTest {
    private val directory: File = Files.createTempDirectory("sign_out_test").toFile()
    private val stores = File(directory, "datastore")
    private val key = stringPreferencesKey("api_key")

    @After
    fun tearDown() {
        directory.deleteRecursively()
    }

    private fun newFactory() = ProfileDataStoreFactory(
        mockk<Context>(relaxed = true) {
            every { applicationContext } returns this
            every { filesDir } returns directory
        }
    )

    /** A store also copies itself in the background, which replaces its copy: the file is missing for a moment. */
    private fun leftovers() = stores.listFiles().orEmpty().filter {
        runCatching { "old-key" in it.readText(Charsets.ISO_8859_1) }.getOrDefault(false)
    }

    @Test
    fun `no shadow copy is left, of open stores and of others`() = runBlocking {
        val factory = newFactory()
        stores.mkdirs()
        File(stores, "tmdb_settings_p2.preferences_pb").writeText("old-key")
        File(stores, "tmdb_settings_p2.preferences_pb.bak").writeText("old-key")
        File(stores, "device_local_player_prefs.preferences_pb").writeText("the device's")
        val store = factory.get(1, "tmdb_settings")
        store.edit { it[key] = "old-key" }
        factory.writeShadowCopy("tmdb_settings", emptyPreferences())
        withTimeout(10_000) { while (leftovers().size != 4) delay(5) }

        factory.clearProfileScopedData()

        assertEquals(emptyList<File>(), leftovers())
        assertEquals(null, store.data.first()[key])
        assertTrue(File(stores, "device_local_player_prefs.preferences_pb").exists())
        // A writer that was only started before copies what the store holds now.
        factory.writeShadowCopy("tmdb_settings", emptyPreferences())
        assertFalse(File(stores, "tmdb_settings.preferences_pb.bak").exists())
    }

    @Test
    fun `writers that run during the clean-up bring nothing back`() = runBlocking {
        val factory = newFactory()
        val names = List(6) { "settings_$it" }
        repeat(20) { round ->
            names.forEach { name -> factory.get(1, name).edit { it[key] = "old-key $round" } }
            val stop = AtomicBoolean()
            val writers = names.map { name ->
                thread { while (!stop.get()) factory.writeShadowCopy(name, emptyPreferences()) }
            }
            factory.clearProfileScopedData()
            stop.set(true)
            writers.forEach { it.join() }
            assertEquals("round $round", emptyList<File>(), leftovers())
        }
    }

    @Test
    fun `a damaged store does not get the old settings back`() = runBlocking {
        stores.mkdirs()
        newFactory().apply {
            get(1, "tmdb_settings").edit { it[key] = "old-key" }
            writeShadowCopy("tmdb_settings", emptyPreferences())
            clearProfileScopedData()
        }
        // Another file name, as DataStore allows one store per file: the copy is what matters here.
        File(stores, "tmdb_settings.preferences_pb.bak").takeIf { it.exists() }
            ?.copyTo(File(stores, "mdblist_settings.preferences_pb.bak"))
        File(stores, "mdblist_settings.preferences_pb").writeBytes(ByteArray(40) { 0xFF.toByte() })

        val factory = newFactory()
        assertEquals(null, factory.get(1, "mdblist_settings").data.first()[key])
        assertTrue("mdblist_settings" in factory.corruptedFileNames)
    }
}
