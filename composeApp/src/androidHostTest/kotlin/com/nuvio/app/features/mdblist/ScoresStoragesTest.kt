package com.nuvio.app.features.mdblist

import android.app.Application
import com.nuvio.app.features.servers.ServerItemRef
import com.nuvio.app.features.tracking.TrackingExternalIds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** What the scores keep in Android's own storage, read as after a restart of the app. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ScoresStoragesTest {
    private val scope = CoroutineScope(Dispatchers.Unconfined)

    @BeforeTest
    fun initialize() = initializeScoresStorages()

    @Test
    fun theNumbersOfPlayedAndOpenedServerTitlesAreThereAfterARestart() {
        val (listed, opened, seen) = listOf("1", "2", "3").map { ServerItemRef("c", it).encode() }
        ServerTitleNumbers(PlatformMdbListScoresStorage, scope).apply {
            see(mapOf(listed to TrackingExternalIds(imdb = "tt77"), seen to TrackingExternalIds(imdb = "tt78")))
            keep(listed)
            keep(opened, TrackingExternalIds(tmdb = 550))
        }
        val restarted = ServerTitleNumbers(PlatformMdbListScoresStorage, scope)
        assertEquals(TrackingExternalIds(imdb = "tt77"), restarted.known.value.of(listed))
        assertEquals(TrackingExternalIds(tmdb = 550), restarted.known.value.of(opened))
        assertNull(restarted.known.value.of(seen))
        restarted.wipe()
        assertNull(ServerTitleNumbers(PlatformMdbListScoresStorage, scope).known.value.of(listed))
    }

    @Test
    fun scoresAndQuotaAreApart() {
        PlatformMdbListScoresStorage.write(MdbListScoresStorage.TITLES, "scores")
        PlatformMdbListScoresStorage.write(MdbListScoresStorage.QUOTA, "quota")
        assertEquals("scores", PlatformMdbListScoresStorage.read(MdbListScoresStorage.TITLES))
        PlatformMdbListScoresStorage.clear(MdbListScoresStorage.TITLES)
        assertNull(PlatformMdbListScoresStorage.read(MdbListScoresStorage.TITLES))
        assertEquals("quota", PlatformMdbListScoresStorage.read(MdbListScoresStorage.QUOTA))
    }
}
