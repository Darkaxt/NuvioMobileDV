package com.nuvio.tv.data.mdblist

import com.nuvio.tv.core.tracking.TrackingExternalIds
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MdbListTitleRefTest {
    @Test
    fun titlesAreNamedByImdbElseByTmdbWithFilmOrSeries() {
        assertEquals(MdbListTitleRef("imdb", "movie", "tt12"), ref("tt12", "movie"))
        assertEquals(MdbListTitleRef("imdb", "show", "tt12"), ref("imdb:tt12", "series"))
        assertEquals(MdbListTitleRef("tmdb", "movie", "5"), ref("tmdb:5", "movie"))
        assertEquals(MdbListTitleRef("tmdb", "show", "5"), ref("tmdb:5", "tv"))
        // The number that opens the title goes first, as its page knows no other one.
        assertEquals(MdbListTitleRef("tmdb", "movie", "5"), ref("tmdb:5", "movie", TrackingExternalIds(imdb = "tt12", tmdb = 5)))
        assertNull(ref("tmdb:5", "anime"))
        assertNull(ref("kitsu:5", "series"))
    }

    @Test
    fun titlesOfMediaServersUseTheNumbersTheyBring() {
        assertNull(ref("srv1:c1:tt12", "movie"))
        assertEquals(MdbListTitleRef("imdb", "movie", "tt9"), ref("srv1:c1:tt12", "movie", TrackingExternalIds(imdb = "tt9")))
        assertEquals(MdbListTitleRef("tmdb", "show", "3"), ref("kitsu:1", "series", TrackingExternalIds(tmdb = 3, kitsu = 1)))
        assertNull(ref("srv1:c1:7", "collection", TrackingExternalIds(imdb = "tt9")))
    }

    /** TV asked MDBList with these numbers before too. */
    @Test
    fun tvdbNeedsFilmOrSeriesAndAnAnimeNumberDoesNot() {
        assertEquals(MdbListTitleRef("tvdb", "show", "8"), ref("tvdb:8", "series"))
        assertEquals(MdbListTitleRef("tvdb", "movie", "8"), ref("tvdb:8", "movie"))
        assertNull(ref("tvdb:8", "anime"))
        assertEquals(MdbListTitleRef("mal", "any", "9"), ref("mal:9", "anime"))
        assertEquals(MdbListTitleRef("mal", "any", "9"), ref("MAL:9", "movie"))
    }

    @Test
    fun aPosterTakesTheImdbNumberItsCatalogNamesOrTheOneOfItsServer() {
        val known = ServerTitleNumbers.Known(kept = mapOf("srv1:c1:7" to TrackingExternalIds(tmdb = 3)))
        assertEquals(MdbListTitleRef("imdb", "show", "tt5"), testPreview("kitsu:1", "series", imdbId = "tt5").mdbListRef(known))
        assertEquals(MdbListTitleRef("tmdb", "movie", "3"), testPreview("srv1:c1:7", "movie").mdbListRef(known))
        assertNull(testPreview("srv1:c1:8", "movie").mdbListRef(known))
    }

    /** An answer about an anime number says nothing about the title's film or series number, nor the other way round. */
    @Test
    fun anAnswerIsAlsoKeptForOtherNumbersOfTheSameKindOnly() {
        val payload = """[{"ids":{"imdb":"tt1","tmdb":2,"tvdb":3,"mal":4,"other":[5]},"ratings":[{"source":"mal","value":8.5}]}]"""
        fun others(ref: MdbListTitleRef) = parseMdbListTitleAnswers(payload).repliesTo(listOf(ref), 1).getValue(ref)
            .also { assertEquals(MdbListTitleState.OK, it.state) }.otherRefs.toSet()
        assertEquals(
            setOf(MdbListTitleRef("tmdb", "show", "2"), MdbListTitleRef("tvdb", "show", "3")),
            others(MdbListTitleRef("imdb", "show", "tt1")),
        )
        assertEquals(emptySet(), others(MdbListTitleRef("mal", "any", "4")))
        assertEquals(2, others(MdbListTitleRef("tvdb", "show", "3")).size)
    }

    private fun ref(id: String, type: String, ids: TrackingExternalIds? = null) = mdbListRef(id, type, ids)
}
