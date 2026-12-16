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

    @Test
    fun declared_utf16_without_a_bom_is_honoured() {
        val bytes = "1\n00:00:01,000 --> 00:00:02,000\nHi\n".toByteArray(Charsets.UTF_16LE)
        assertEquals("Hi", SubtitleDownload(bytes, Charsets.UTF_16LE).declaredText()?.lines()?.get(2))
    }

    @Test
    fun a_complete_byte_order_mark_leaves_decoding_to_the_detector() {
        val bytes = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + "Hi".toByteArray(Charsets.UTF_16LE)
        assertNull(SubtitleDownload(bytes, Charsets.UTF_16LE).declaredText())
    }
}
