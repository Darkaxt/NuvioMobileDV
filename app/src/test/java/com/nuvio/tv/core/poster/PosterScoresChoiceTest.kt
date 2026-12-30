package com.nuvio.tv.core.poster

import com.nuvio.tv.core.poster.PosterScoresChoice.OFF
import com.nuvio.tv.core.poster.PosterScoresChoice.OWN_LABELS
import com.nuvio.tv.core.poster.PosterScoresChoice.RATING_SERVICE
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PosterScoresChoiceTest {
    private val ratingAddress = "https://API.RatingPosterDB.com/key/imdb/poster-default/{imdb_id}.jpg"
    private val otherAddress = "https://posters.example/{imdb_id}.jpg"

    @Test
    fun whoeverNeverChoseGetsWhatTheTableSays() {
        fun decide(address: Boolean, mdbList: Boolean) = PosterScoresInputs(null, address, mdbList).decide()
        assertEquals(PosterScoresDecision(RATING_SERVICE, isSettled = true), decide(address = true, mdbList = true))
        assertEquals(PosterScoresDecision(RATING_SERVICE, isSettled = true), decide(address = true, mdbList = false))
        assertEquals(PosterScoresDecision(OWN_LABELS, isSettled = false), decide(address = false, mdbList = true))
        assertEquals(PosterScoresDecision(OFF, isSettled = false), decide(address = false, mdbList = false))
    }

    @Test
    fun aStoredChoiceStaysWhateverElseChanges() {
        for (stored in PosterScoresChoice.entries) for (address in listOf(true, false)) for (mdbList in listOf(true, false)) {
            assertEquals(PosterScoresDecision(stored, isSettled = true), PosterScoresInputs(stored, address, mdbList).decide())
        }
    }

    @Test
    fun aRatingServicesAddressIsOnlyUsedWithItsChoiceAndOtherAddressesAlways() {
        for (choice in PosterScoresChoice.entries) {
            assertEquals(otherAddress, usedPosterAddress(otherAddress, choice))
            assertEquals(if (choice == RATING_SERVICE) ratingAddress else "", usedPosterAddress(ratingAddress, choice))
        }
        assertEquals(ratingAddress, usedPosterAddress(ratingAddress, null))
    }

    @Test
    fun theHomeScreenOfAndroidTvAloneIsNoScreenOfTheApp() {
        val home = CustomPosterScreen.TV_RECOMMENDATIONS
        assertFalse(hasRatingAddressInApp(ratingAddress, setOf(home)))
        assertFalse(hasRatingAddressInApp(otherAddress, CustomPosterScreen.entries.toSet()))
        assertTrue(hasRatingAddressInApp(ratingAddress, setOf(home, CustomPosterScreen.CONTINUE_WATCHING)))
    }

    @Test
    fun aChoiceOfANewerAppIsNoChoice() {
        PosterScoresChoice.entries.forEach { assertEquals(it, PosterScoresChoice.fromKey(it.key)) }
        assertNull(PosterScoresChoice.fromKey("sparkles"))
        assertNull(PosterScoresChoice.fromKey(null))
    }
}
