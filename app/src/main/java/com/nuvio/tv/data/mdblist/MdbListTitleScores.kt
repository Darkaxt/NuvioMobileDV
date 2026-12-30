package com.nuvio.tv.data.mdblist

import com.nuvio.tv.core.tracking.TrackingExternalIds
import com.nuvio.tv.domain.model.MetaPreview

/**
 * A title as MDBList is asked about it: its IMDb number, or its TMDB or TVDB number with film or series. A MyAnimeList
 * number says neither, so its [mediaType] is "any".
 */
internal data class MdbListTitleRef(
    val idProvider: String,
    val mediaType: String,
    val id: String,
)

/** What MDBList answered about a title: scores in percent by provider id, and its age rating. */
internal data class MdbListTitleScores(
    val scores: Map<String, Int> = emptyMap(),
    val ageRating: String? = null,
    /** When MDBList gave this answer; never later than that. */
    val givenAtEpochMs: Long,
    /** The scores that whole percents cannot hold, on the scale of their site. */
    val exact: Map<String, Double> = emptyMap(),
    /** "Certified Fresh" and "Verified Hot" of Rotten Tomatoes. */
    val certified: Set<String> = emptySet(),
) {
    /** A time ahead of the clock means that the clock was set back; such an answer is asked for again. */
    fun isFresh(nowEpochMs: Long): Boolean =
        nowEpochMs - givenAtEpochMs in -CLOCK_TOLERANCE_MS until FRESH_MS

    companion object {
        const val FRESH_MS = 24 * 60 * 60_000L
        const val CLOCK_TOLERANCE_MS = 5 * 60_000L
    }
}

/** Adds [answers]; an older answer never replaces a newer one. */
internal fun Map<MdbListTitleRef, MdbListTitleScores>.withAnswers(
    answers: Map<MdbListTitleRef, MdbListTitleScores>,
    nowEpochMs: Long,
): Map<MdbListTitleRef, MdbListTitleScores> {
    if (answers.isEmpty()) return this
    val merged = toMutableMap()
    answers.forEach { (ref, answer) ->
        val known = merged[ref]
        val isNewer = known == null || answer.givenAtEpochMs >= known.givenAtEpochMs ||
            known.givenAtEpochMs > nowEpochMs + MdbListTitleScores.CLOCK_TOLERANCE_MS
        if (isNewer) merged[ref] = answer
    }
    return merged
}

private val imdbIdPattern = Regex("(?:imdb:)?(tt[0-9]+)(?::.*)?", RegexOption.IGNORE_CASE)
private val numberPattern = Regex("(tmdb|tvdb|mal):([0-9]+)", RegexOption.IGNORE_CASE)

/**
 * Null without a sure number. The number that opens the title comes first, as its page and the hero know that one too;
 * titles of media servers, which open by an id of the server, bring theirs in [numbers].
 */
internal fun MetaPreview.mdbListRef(numbers: ServerTitleNumbers.Known): MdbListTitleRef? =
    mdbListRef(id, apiType, imdbId?.let { TrackingExternalIds(imdb = it) } ?: numbers.of(id))

internal fun mdbListRef(id: String, type: String, externalIds: TrackingExternalIds? = null): MdbListTitleRef? {
    val mediaType = when (type.trim().lowercase()) {
        "movie", "film" -> "movie"
        "series", "show", "tv", "tvshow" -> "show"
        "collection" -> return null
        else -> null
    }
    fun imdb(value: String?) = value?.let(::imdbId)?.let { MdbListTitleRef("imdb", mediaType ?: "show", it) }
    // A TMDB or TVDB number means one title as a film and another one as a series.
    fun number(provider: String, value: String?) = when {
        value == null -> null
        provider == "mal" -> MdbListTitleRef(provider, "any", value)
        else -> mediaType?.let { MdbListTitleRef(provider, it, value) }
    }
    val (provider, ownNumber) = numberPattern.matchEntire(id.trim())?.destructured?.toList() ?: listOf("", null)
    return imdb(id)
        ?: number(provider.orEmpty().lowercase(), ownNumber)
        ?: imdb(externalIds?.imdb)
        ?: number("tmdb", externalIds?.tmdb?.takeIf { it > 0 }?.toString())
}

private fun imdbId(value: String): String? =
    imdbIdPattern.matchEntire(value.trim())?.groupValues?.get(1)?.lowercase()
