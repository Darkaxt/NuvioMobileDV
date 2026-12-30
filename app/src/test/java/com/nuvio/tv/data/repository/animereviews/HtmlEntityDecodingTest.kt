package com.nuvio.tv.data.repository.animereviews

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Test

class HtmlEntityDecodingTest {
    @Test
    fun `numeric entities are decoded, invalid ones stay`() {
        mapOf(
            "it&#39;s &#039;fine&#x27; &#X27;" to "it's 'fine' '",
            "&amp;#39; and &amp;amp;lt;" to "' and &lt;",
            "&#128512;&#x1F600;" to "\uD83D\uDE00\uD83D\uDE00",
            "&#38;#x41;" to "A",
            "&amp;#38;#x41;" to "A",
            "&#; &#x; &#xZZ; &#12a; &#55296; &#1114112; &#99999999999; &#7; &#39" to
                "&#; &#x; &#xZZ; &#12a; &#55296; &#1114112; &#99999999999; &#7; &#39"
        ).forEach { (input, expected) ->
            assertEquals(input, expected, decodeHtmlEntities(input))
            assertEquals(input, patternDecode(input), decodeHtmlEntities(input))
        }
    }

    @Test
    fun `the result is the one of the former patterns for any mix`() {
        val parts = listOf("&", "#", "x", "X", ";", "3", "8", "39", "27", "a", "F", "0", "amp;", "lt;", "&#", "&#x", "&#39;", "&#38;", "&amp;", " ", "é")
        val random = Random(172)
        repeat(20_000) {
            val input = (0..random.nextInt(14)).joinToString("") { parts[random.nextInt(parts.size)] }
            assertEquals(input, patternDecode(input), decodeHtmlEntities(input))
        }
    }

    /** What the patterns did before; the named entities used here are enough for the parts above. */
    private fun patternDecode(input: String): String {
        var current = input
        repeat(2) {
            var next = current.replace("&lt;", "<")
            next = Regex("&#(\\d+);").replace(next) { it.groupValues[1].toIntOrNull()?.let(::text) ?: it.value }
            next = Regex("(?i)&#x([0-9a-f]+);").replace(next) { it.groupValues[1].toIntOrNull(16)?.let(::text) ?: it.value }
            current = next.replace("&amp;", "&")
        }
        return current
    }

    private fun text(codePoint: Int): String? =
        if (codePoint < 0x20 || codePoint > 0x10FFFF || codePoint in 0xD800..0xDFFF) null else String(Character.toChars(codePoint))
}
