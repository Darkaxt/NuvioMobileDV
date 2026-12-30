package com.nuvio.tv.core.poster

/** Where the scores on posters come from (NUVIODV_POSTER_SCORES_SPEC.md; the keys are those of the other NuvioDV apps). */
enum class PosterScoresChoice(internal val key: String) {
    /** Drawn by the app with MDBList's scores. */
    OWN_LABELS("own_labels"),

    /** Posters with printed scores, from the user's own address of such a service. */
    RATING_SERVICE("rating_service"),
    OFF("off"),
    ;

    internal companion object {
        /** Null for nothing stored, or a choice of a newer app that this one does not know. */
        fun fromKey(key: String?): PosterScoresChoice? = entries.firstOrNull { it.key == key?.trim() }
    }
}

/** What decides about posters. TV has no switch for RPDB, only the own address. */
internal data class PosterScoresInputs(
    val stored: PosterScoresChoice?,
    /** An own address of a rating service is set for at least one screen of the app. */
    val hasRatingAddress: Boolean,
    val mdbListActive: Boolean
)

internal data class PosterScoresDecision(
    val choice: PosterScoresChoice,
    /** False while it still follows MDBList being connected; only a settled choice is stored. */
    val isSettled: Boolean
)

/** What someone gets who never chose; a stored choice always stays. */
internal fun PosterScoresInputs.decide(): PosterScoresDecision = when {
    stored != null -> PosterScoresDecision(stored, isSettled = true)
    hasRatingAddress -> PosterScoresDecision(PosterScoresChoice.RATING_SERVICE, isSettled = true)
    mdbListActive -> PosterScoresDecision(PosterScoresChoice.OWN_LABELS, isSettled = false)
    else -> PosterScoresDecision(PosterScoresChoice.OFF, isSettled = false)
}

/** [address] when it is used in the app: one of a rating service only with that choice, or before any choice. */
internal fun usedPosterAddress(address: String, stored: PosterScoresChoice?): String =
    if (stored == null || stored == PosterScoresChoice.RATING_SERVICE || !CustomPosterUrlResolver.isRatingPosterUrl(address)) {
        address
    } else {
        ""
    }

/** Android TV's own home screen is no screen of the app: labels cannot be drawn there. */
internal fun hasRatingAddressInApp(address: String, screens: Set<CustomPosterScreen>): Boolean =
    CustomPosterUrlResolver.isRatingPosterUrl(address) && screens.any { it != CustomPosterScreen.TV_RECOMMENDATIONS }
