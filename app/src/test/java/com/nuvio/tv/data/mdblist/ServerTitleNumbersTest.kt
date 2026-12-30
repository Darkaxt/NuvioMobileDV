package com.nuvio.tv.data.mdblist

import com.nuvio.tv.core.tracking.TrackingExternalIds
import com.nuvio.tv.data.mediaserver.ServerItemRef
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** A media server's title keeps its numbers when it is played or opened, so its posters have scores elsewhere too. */
@OptIn(ExperimentalCoroutinesApi::class)
class ServerTitleNumbersTest {
    @Test
    fun onlyPlayedAndOpenedTitlesAreStoredAndTheOldestGoFirst() = runTest {
        val storage = MdbListTestScoresStorage()
        fun open() = ServerTitleNumbers(storage, backgroundScope, maxKept = 2).also { runCurrent() }
        fun id(number: Int) = ServerItemRef("c", "$number").encode()
        val numbers = open()
        numbers.see((1..4).associate { id(it) to TrackingExternalIds(tmdb = it.toLong()) } + ("tt1" to TrackingExternalIds(imdb = "tt1")))
        assertEquals(TrackingExternalIds(tmdb = 4), numbers.known.value.of(id(4)))
        assertNull(numbers.known.value.of("tt1"))
        // Nothing is known of these.
        numbers.keep(id(9))
        numbers.keep(id(8), TrackingExternalIds(tvdb = "8"))
        numbers.keep("tt1", TrackingExternalIds(imdb = "tt1"))
        runCurrent()
        assertNull(storage.files[MdbListScoresStorage.SERVER_TITLES])
        (1..3).forEach { numbers.keep(id(it)) }
        runCurrent()
        assertEquals(setOf(id(2), id(3)), open().known.value.kept.keys)
        storage.files[MdbListScoresStorage.SERVER_TITLES] = "damaged"
        assertEquals(emptyMap(), open().known.value.kept)
    }

    @Test
    fun aTitleStillToBeWrittenDoesNotComeBackAfterAWipe() = runTest {
        val storage = MdbListTestScoresStorage()
        val id = ServerItemRef("c", "1").encode()
        val numbers = ServerTitleNumbers(storage, backgroundScope)
        numbers.keep(id, TrackingExternalIds(tmdb = 1))
        numbers.wipe()
        runCurrent()
        assertNull(numbers.known.value.of(id))
        assertEquals(emptyMap(), storage.files)
        // One that is played afterwards is kept, and goes with the next wipe.
        numbers.keep(id, TrackingExternalIds(tmdb = 1))
        runCurrent()
        assertEquals(setOf(MdbListScoresStorage.SERVER_TITLES), storage.files.keys)
        numbers.wipe()
        val reopened = ServerTitleNumbers(storage, backgroundScope)
        runCurrent()
        assertNull(reopened.known.value.of(id))
    }

    @Test
    fun aFullDeviceCostsOnlyTheMemoryAcrossRestarts() = runTest {
        val storage = MdbListTestScoresStorage()
        fun id(item: Int) = ServerItemRef("c", "$item").encode()
        val numbers = ServerTitleNumbers(storage, backgroundScope)
        numbers.keep(id(1), TrackingExternalIds(tmdb = 1))
        runCurrent()
        val before = storage.files.toMap()
        storage.beforeWrite = { throw java.io.IOException("No space left on device") }
        numbers.keep(id(2), TrackingExternalIds(tmdb = 2))
        runCurrent()
        assertEquals(TrackingExternalIds(tmdb = 2), numbers.known.value.of(id(2)))
        assertEquals(setOf(id(1)), numbers.known.value.kept.keys)
        assertEquals(before, storage.files)
        // With room again the next time saves it.
        storage.beforeWrite = {}
        numbers.keep(id(2))
        runCurrent()
        assertEquals(setOf(id(1), id(2)), numbers.known.value.kept.keys)
    }
}
