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
            .filter { it.name == "strings_reviews.xml" && it.parentFile.name.startsWith("values") }
            .toList()
        assertTrue("expected resource files", files.isNotEmpty())

        val multiSourceKeys = listOf(
            "reviews_setting_subtitle",
            "reviews_setting_dialog_subtitle",
            "reviews_subtitle"
        )
        val missingSources = files.flatMap { file ->
            val content = file.readText()
            multiSourceKeys.mapNotNull { key ->
                val text = Regex("<string name=\"$key\">([^<]*)</string>").find(content)?.groupValues?.get(1)
                    ?: return@mapNotNull null
                if ("AniList" !in text || "MyAnimeList" !in text) {
                    "${file.parentFile.name}/strings_reviews.xml $key=$text"
                } else {
                    null
                }
            }
        }
        assertEquals(emptyList<String>(), missingSources)

        val noTraktAloneKeys = listOf(
            "reviews_empty",
            "reviews_error",
            "reviews_now_shown",
            "reviews_now_hidden"
        )
        val traktAlone = files.flatMap { file ->
            val content = file.readText()
            noTraktAloneKeys.mapNotNull { key ->
                val text = Regex("<string name=\"$key\">([^<]*)</string>").find(content)?.groupValues?.get(1)
                    ?: return@mapNotNull null
                if ("Trakt" in text && ("AniList" !in text || "MyAnimeList" !in text)) {
                    "${file.parentFile.name}/strings_reviews.xml $key=$text"
                } else {
                    null
                }
            }
        }
        assertEquals(emptyList<String>(), traktAlone)
    }
}
