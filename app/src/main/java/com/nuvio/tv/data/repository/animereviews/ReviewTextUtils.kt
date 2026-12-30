package com.nuvio.tv.data.repository.animereviews

/** Long reviews make large answers: well above the 1 MiB default limit. */
internal const val REVIEWS_MAX_RESPONSE_BYTES = 4 * 1024 * 1024

/** What [AnimeReviewsHttpClient] puts at the end of a body it cut at its limit. */
internal const val CUT_BODY_MARK = "\n...[truncated]"

internal val REAL_HTML_TAG_REGEX = Regex("</?[a-zA-Z][^>]*>")

private val NAMED_ENTITIES = mapOf(
    "&nbsp;" to " ",
    "&lt;" to "<",
    "&gt;" to ">",
    "&quot;" to "\"",
    "&apos;" to "'",
    "&rsquo;" to "’",
    "&lsquo;" to "‘",
    "&rdquo;" to "”",
    "&ldquo;" to "“",
    "&mdash;" to "—",
    "&ndash;" to "–",
    "&hellip;" to "...",
    "&bull;" to "•",
    "&middot;" to "·",
    "&copy;" to "©",
    "&reg;" to "®",
    "&trade;" to "™",
    "&laquo;" to "«",
    "&raquo;" to "»",
    "&iexcl;" to "¡",
    "&iquest;" to "¿",
    "&eacute;" to "é",
    "&Eacute;" to "É",
    "&egrave;" to "è",
    "&ecirc;" to "ê",
    "&aacute;" to "á",
    "&agrave;" to "à",
    "&acirc;" to "â",
    "&atilde;" to "ã",
    "&auml;" to "ä",
    "&iacute;" to "í",
    "&oacute;" to "ó",
    "&ocirc;" to "ô",
    "&otilde;" to "õ",
    "&ouml;" to "ö",
    "&uacute;" to "ú",
    "&uuml;" to "ü",
    "&ntilde;" to "ñ",
    "&ccedil;" to "ç",
    "&szlig;" to "ß",
    "&times;" to "×",
    "&divide;" to "÷",
    "&hearts;" to "♥"
)

internal fun decodeHtmlEntities(input: String): String {
    if ('&' !in input) return input
    var current = input
    repeat(2) {
        val decoded = decodeHtmlEntitiesOnce(current)
        if (decoded == current || '&' !in decoded) return decoded
        current = decoded
    }
    return current
}

private fun decodeHtmlEntitiesOnce(input: String): String {
    var result = input
    for ((entity, replacement) in NAMED_ENTITIES) {
        if (entity in result) {
            result = result.replace(entity, replacement)
        }
    }
    // Decimal before hexadecimal: "&#38;#x41;" becomes "A" in one round.
    result = decodeNumericEntities(result, hex = false)
    result = decodeNumericEntities(result, hex = true)
    if ("&amp;" in result) {
        result = result.replace("&amp;", "&")
    }
    return result
}

/** Not a regular expression: on Android each of its matches copies the whole text. */
private fun decodeNumericEntities(input: String, hex: Boolean): String {
    var start = input.indexOf("&#")
    if (start < 0) return input
    val radix = if (hex) 16 else 10
    val result = StringBuilder(input.length)
    var copied = 0
    while (start >= 0) {
        val digits = start + if (hex) 3 else 2
        var end = digits
        if (!hex || input.getOrNull(start + 2).let { it == 'x' || it == 'X' }) {
            while (end < input.length && input[end].isAsciiDigit(hex)) end++
        }
        val text = if (end > digits && input.getOrNull(end) == ';') {
            input.substring(digits, end).toIntOrNull(radix)?.let(::codePointToUtf16)
        } else {
            null
        }
        if (text != null) {
            result.append(input, copied, start).append(text)
            copied = end + 1
        }
        start = input.indexOf("&#", maxOf(copied, start + 2))
    }
    return if (copied == 0) input else result.append(input, copied, input.length).toString()
}

private fun Char.isAsciiDigit(hex: Boolean): Boolean =
    this in '0'..'9' || hex && (this in 'a'..'f' || this in 'A'..'F')

private fun codePointToUtf16(codePoint: Int): String? = when {
    codePoint in 0x20..0xFFFF && codePoint !in 0xD800..0xDFFF -> codePoint.toChar().toString()
    codePoint in 0x10000..0x10FFFF -> {
        val offset = codePoint - 0x10000
        val high = (0xD800 + (offset ushr 10)).toChar()
        val low = (0xDC00 + (offset and 0x3FF)).toChar()
        charArrayOf(high, low).concatToString()
    }
    else -> null
}

/** Pure conversion from Unix epoch seconds to YYYY-MM-DD (UTC). */
internal fun epochSecondsToIsoDate(epochSeconds: Long): String {
    val z = floorDiv(epochSeconds, 86_400L) + 719_468L
    val era = (if (z >= 0) z else z - 146_096L) / 146_097L
    val doe = (z - era * 146_097L).toInt()
    val yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365
    val y = yoe + era * 400L
    val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
    val mp = (5 * doy + 2) / 153
    val d = doy - (153 * mp + 2) / 5 + 1
    val m = mp + if (mp < 10) 3 else -9
    val year = y + if (m <= 2) 1 else 0
    return "${year.toString().padStart(4, '0')}-${m.toString().padStart(2, '0')}-${d.toString().padStart(2, '0')}"
}

private fun floorDiv(a: Long, b: Long): Long {
    var q = a / b
    if ((a xor b) < 0 && q * b != a) q--
    return q
}
