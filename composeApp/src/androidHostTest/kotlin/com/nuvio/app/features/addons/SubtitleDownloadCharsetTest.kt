package com.nuvio.app.features.addons

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SubtitleDownloadCharsetTest {

    private val cue = "1\n00:00:01,000 --> 00:00:02,000\nДа\n".toByteArray(charset("windows-1251"))

    @Test
    fun declared_legacy_charset_decodes_a_short_cyrillic_cue() {
        assertEquals("Да", SubtitleDownload(cue, charset("windows-1251")).declaredText()?.lines()?.get(2))
    }

    @Test
    fun utf8_or_missing_declarations_leave_detection_to_the_detector() {
        assertNull(SubtitleDownload(cue, Charsets.UTF_8).declaredText())
        assertNull(SubtitleDownload(cue, null).declaredText())
    }
}
