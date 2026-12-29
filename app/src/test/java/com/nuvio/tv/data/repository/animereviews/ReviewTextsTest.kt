package com.nuvio.tv.data.repository.animereviews

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Every language that has these texts names all three sources and never names Trakt alone for combined reviews. */
class ReviewTextsTest {
    @Test
    fun reviewTextsNameAllSourcesInEveryLanguage() {
        val resDir = listOf(File("app/src/main/res"), File("src/main/res")).first { it.isDirectory }
        val files = resDir.walk()
            .filter { it.name == "strings.xml" && it.parentFile.name.startsWith("values") }
            .toList()
        assertTrue("expected resource files", files.isNotEmpty())

        val multiSourceKeys = listOf(
            "trakt_comments_subtitle",
            "trakt_comments_dialog_subtitle",
            "detail_comments_subtitle"
        )
        val missingSources = files.flatMap { file ->
            val content = file.readText()
            multiSourceKeys.mapNotNull { key ->
                val text = Regex("<string name=\"$key\">([^<]*)</string>").find(content)?.groupValues?.get(1)
                    ?: return@mapNotNull null
                if ("AniList" !in text || "MyAnimeList" !in text) {
                    "${file.parentFile.name}/strings.xml $key=$text"
                } else {
                    null
                }
            }
        }
        assertEquals(emptyList<String>(), missingSources)

        val noTraktAloneKeys = listOf(
            "detail_comments_empty",
            "detail_comments_error",
            "trakt_comments_now_shown",
            "trakt_comments_now_hidden"
        )
        val traktAlone = files.flatMap { file ->
            val content = file.readText()
            noTraktAloneKeys.mapNotNull { key ->
                val text = Regex("<string name=\"$key\">([^<]*)</string>").find(content)?.groupValues?.get(1)
                    ?: return@mapNotNull null
                if ("Trakt" in text && ("AniList" !in text || "MyAnimeList" !in text)) {
                    "${file.parentFile.name}/strings.xml $key=$text"
                } else {
                    null
                }
            }
        }
        assertEquals(emptyList<String>(), traktAlone)
    }
}
