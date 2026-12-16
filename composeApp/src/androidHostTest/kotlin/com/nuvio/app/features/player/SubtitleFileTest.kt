package com.nuvio.app.features.player

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class SubtitleFileTest {

    @Test
    fun generation_zero_files_are_created_and_unique() {
        val dir = Files.createTempDirectory("subtitle-file-test").toFile()
        try {
            val first = createSubtitleFile(dir, 0L, "ass")
            val second = createSubtitleFile(dir, 0L, "ass")
            assertTrue(first.isFile && second.isFile)
            assertTrue(first.name.endsWith(".ass"))
            assertNotEquals(first, second)
        } finally {
            dir.deleteRecursively()
        }
    }
}
