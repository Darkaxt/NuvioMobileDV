package com.nuvio.tv.data.mdblist

import com.nuvio.tv.core.poster.PosterScoresChoice
import com.nuvio.tv.core.tracking.TrackingExternalIds
import com.nuvio.tv.domain.model.CatalogFilter
import com.nuvio.tv.domain.model.CatalogSort
import com.nuvio.tv.domain.model.CatalogTitleFacts
import com.nuvio.tv.domain.model.MDBListSettings
import com.nuvio.tv.domain.model.filterKey
import com.nuvio.tv.ui.components.countFitting
import com.nuvio.tv.ui.components.fitsTwoWhenSmaller
import com.nuvio.tv.ui.screens.catalog.catalogListScores
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

class PosterScoresTest {
    private val sites = listOf("imdb", "tmdb", "trakt", "mal")
    private val scores = mapOf("trakt" to 71, "tmdb" to 72, "imdb" to 73, "mal" to 74, "metacritic" to 75)
    private val nothingKnown = ServerTitleNumbers.Known()

    @Test
    fun theSitesOfTheSettingsInTheirOrderAndNoMoreThanThree() {
        assertEquals(
            listOf(ListScore("imdb", 73), ListScore("tmdb", 72), ListScore("trakt", 71)),
            posterScores(scores, sites),
        )
        assertEquals(listOf(ListScore("mal", 74)), posterScores(mapOf("mal" to 74, "metacritic" to 75), sites))
        assertEquals(emptyList(), posterScores(emptyMap(), sites))
    }

    @Test
    fun theSortedNumberComesFirstExactlyAsUsedAndItsSiteOnlyOnce() {
        assertEquals(
            listOf(ListScore("trakt", 60), ListScore("imdb", 73), ListScore("tmdb", 72)),
            posterScores(scores, sites, ListScore("trakt", 60)),
        )
        assertEquals(
            listOf(ListScore("trakt", 60), ListScore("imdb", 73)),
            posterScores(mapOf("trakt" to 71, "imdb" to 73), sites, ListScore("trakt", 60)),
        )
        // The number of an add-on's own list says nothing about any site.
        assertEquals(
            listOf(ListScore(null, 81), ListScore("imdb", 73), ListScore("tmdb", 72)),
            posterScores(scores, sites, ListScore(null, 81)),
        )
        assertEquals(ListScore("metacritic", 75), posterScores(scores, sites, ListScore("metacritic", 75)).first())
    }

    @Test
    fun onlyOurOwnLabelsWithAWorkingMdbListShowOrAskAnything() {
        val settings = MDBListSettings(enabled = true, apiKey = "made-up")
        assertEquals(settings.enabledRatingOrder(), posterScoreSites(PosterScoresChoice.OWN_LABELS, settings, isActive = true))
        assertNull(posterScoreSites(PosterScoresChoice.OWN_LABELS, settings, isActive = false))
        assertNull(posterScoreSites(PosterScoresChoice.RATING_SERVICE, settings, isActive = true))
        assertNull(posterScoreSites(PosterScoresChoice.OFF, settings, isActive = true))
    }

    @Test
    fun labelsGetSmallerOnlyWhereThatMakesRoomForTheSecondOne() {
        assertEquals(true, fitsTwoWhenSmaller(listOf(50f, 45f, 40f), gap = 3f, available = 93f))
        // Both fit already, both still would not, or there is only one.
        assertEquals(false, fitsTwoWhenSmaller(listOf(50f, 45f, 40f), gap = 3f, available = 98f))
        assertEquals(false, fitsTwoWhenSmaller(listOf(50f, 45f), gap = 3f, available = 72f))
        assertEquals(false, fitsTwoWhenSmaller(listOf(100f), gap = 3f, available = 93f))
    }

    @Test
    fun onlyLabelsThatFitCompletelyAreCounted() {
        assertEquals(0, countFitting(listOf(50f), 4f, 49f))
        assertEquals(1, countFitting(listOf(50f, 40f, 10f), 4f, 80f))
        assertEquals(2, countFitting(listOf(50f, 40f, 10f), 4f, 94f))
        assertEquals(3, countFitting(listOf(50f, 40f, 10f), 4f, 108f))
        assertEquals(0, countFitting(emptyList(), 4f, 80f))
    }

    @Test
    fun theSameListIsEqualSoARecompositionAsksNothing() {
        val items = listOf(film(1), film(2))
        assertEquals(PosterScoresList.of(items), PosterScoresList.of(items))
        assertNotEquals(PosterScoresList.of(items), PosterScoresList.of(items + film(3)))
        assertEquals(imdbTitles(1..2), PosterScoresList.of(items).refs(nothingKnown))
    }

    @Test
    fun aListReadsTheNumbersOfItsServerTitlesOnceAndAgainWhenMoreAreKnown() {
        val served = com.nuvio.tv.data.mediaserver.ServerItemRef("c", "1").encode()
        val list = PosterScoresList.of(listOf(film(1), testPreview(served, "movie")))
        assertEquals(imdbTitles(1..1), list.refs(nothingKnown))
        val known = ServerTitleNumbers.Known(seen = mapOf(served to TrackingExternalIds(imdb = "tt2")))
        val titles = list.refs(known)
        assertEquals(imdbTitles(1..2), titles)
        assertEquals(true, titles === list.refs(known))
    }

    /** One title in two lists: each poster shows the number its own list was sorted with. */
    @Test
    fun eachListShowsTheNumberItWasSortedOrFilteredWith() {
        val title = film(1).copy(imdbRating = 8.4f)
        val facts = mapOf(title.filterKey to CatalogTitleFacts(mapOf("trakt" to 60)))
        fun shown(filter: CatalogFilter, origin: String?) = catalogListScores(listOf(title), filter, facts, origin).values.singleOrNull()
        assertEquals(ListScore("trakt", 60), shown(CatalogFilter(scoreSource = "trakt", sort = CatalogSort.SCORE), null))
        assertEquals(ListScore(null, 84), shown(CatalogFilter(minScore = 50), null))
        assertEquals(ListScore("tmdb", 84), shown(CatalogFilter(minScore = 50), "tmdb"))
        assertNull(shown(CatalogFilter(genre = "Drama"), "tmdb"))
    }

    private fun film(number: Int) = testPreview("tt$number", "movie")
}
