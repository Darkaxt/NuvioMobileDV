package com.nuvio.tv.data.local

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Reads the sources, so that a new store can't be forgotten by the clean-up of a sign-out. */
class AccountStoresTest {
    private val sources = listOf(File("src"), File("app/src")).first(File::isDirectory)

    /** Files that open a store under a name they were given; the givers are read instead. */
    private val namesOfOthers = setOf(
        "AccountSessionCleaner.kt", "PluginDataStore.kt", "ProfileDataStoreFactory.kt", "ProtectedProfilePreferences.kt"
    )

    private val openings = listOf(
        Regex("""getSharedPreferences\(\s*([^,\s]+)\s*,"""),
        Regex("""ProtectedProfilePreferences\(\s*context,\s*([^,\s]+)\s*,"""),
        Regex("""preferencesDataStore\(\s*(?:name\s*=\s*)?([^,\s)]+)"""),
        Regex("""preferencesDataStoreFile\(\s*([^,\s)]+)"""),
        Regex("""\b(?:filesDir|noBackupFilesDir)(?:,\s*|\.resolve\(\s*)([^,\s)]+)""")
    )

    @Test
    fun `every store is cleared by a sign-out or stays for a reason`() {
        val used = mutableSetOf("plugin_code")
        sources.listFiles().orEmpty().filter { !it.name.contains("test", ignoreCase = true) }
            .flatMap { it.walk().filter { file -> file.extension == "kt" } }
            .forEach { file ->
                val text = file.readText()
                openings.flatMap { it.findAll(text) }.map { it.groupValues[1] }.forEach { name ->
                    val constant = if (name.startsWith('"')) null else Regex("""val $name\s*=\s*("[^"]+")""").find(text)
                    val literal = constant?.groupValues?.get(1) ?: name
                    if (literal.startsWith('"')) used += literal.trim('"').substringBefore("_p\$")
                    else assertTrue("Which store does ${file.name} open with $name?", file.name in namesOfOthers)
                }
            }
        assertTrue("found only $used", used.size > 25)

        val lists = listOf(AccountStores.clearedByName, AccountStores.clearedByOwner.keys, AccountStores.staysOnTheDevice.keys)
        assertEquals("neither cleared nor kept", emptySet<String>(), used - lists.flatten().toSet())
        assertEquals("no longer used", emptySet<String>(), lists.flatten().toSet() - used)
        assertEquals("listed twice", lists.flatten().toSet().size, lists.sumOf { it.size })
    }

    @Test
    fun `every folder in the cache is emptied by a sign-out or stays for a reason`() {
        val opening = Regex("""(?:\w\.cacheDir,|\bcacheDir\.resolve\()\s*([^,\s)]+)""")
        val used = mutableSetOf<String>()
        sources.listFiles().orEmpty().filter { !it.name.contains("test", ignoreCase = true) }
            .flatMap { it.walk().filter { file -> file.extension == "kt" } }
            .forEach { file ->
                val text = file.readText()
                opening.findAll(text).map { it.groupValues[1] }.forEach { name ->
                    val constant = if (name.startsWith('"')) null else Regex("""val $name\s*=\s*("[^"]+")""").find(text)
                    val literal = constant?.groupValues?.get(1) ?: name
                    assertTrue("Which folder does ${file.name} open with $name?", literal.startsWith('"'))
                    used += literal.trim('"').substringBefore('/')
                }
            }
        assertEquals(AccountStores.httpCaches + AccountStores.cachesOfTheDevice.keys, used)
    }
}
