package com.nuvio.tv.data.local

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.nuvio.tv.TestProfileStores
import com.nuvio.tv.core.poster.PosterScoresChoice
import com.nuvio.tv.data.mdblist.MdbListScoresRepository
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PosterScoresSettingsDataStoreTest {
    private val profiles = TestProfileStores()
    private val isMdbListActive = MutableStateFlow(false)
    private val scores = mockk<MdbListScoresRepository> { every { isActive } returns isMdbListActive }
    private val store = PosterScoresSettingsDataStore(profiles.factory, profiles.profileManager, scores)

    private val choiceKey = stringPreferencesKey("poster_scores")
    private val addressKey = stringPreferencesKey("custom_poster_url_pattern")
    private val layout get() = profiles.preferences(profiles.active.value, "layout_settings")
    private val copy get() = profiles.preferences(profiles.active.value, PosterScoresSettingsDataStore.FEATURE)

    private fun TestScope.start() {
        backgroundScope.launch { store.keepSettled() }
        runCurrent()
    }

    @Test
    fun `without a choice it follows MDBList and stores nothing`() = runTest {
        start()
        assertEquals(PosterScoresChoice.OFF, store.choice.first())
        isMdbListActive.value = true
        runCurrent()
        assertEquals(PosterScoresChoice.OWN_LABELS, store.choice.first())
        assertNull(layout.value[choiceKey])
        assertNull(copy.value[choiceKey])
    }

    @Test
    fun `an address of a rating service is settled on this TV and not told other devices`() = runTest {
        layout.edit { it[addressKey] = "https://api.ratingposterdb.com/made-up/imdb/poster-default/{imdb_id}.jpg" }
        isMdbListActive.value = true
        start()
        assertEquals(PosterScoresChoice.RATING_SERVICE, store.choice.first())
        assertNull(layout.value[choiceKey])
        layout.edit { it.remove(addressKey) }
        runCurrent()
        assertEquals("the first start decides", PosterScoresChoice.RATING_SERVICE, store.choice.first())
    }

    @Test
    fun `settings of an older app without a choice do not undo it`() = runTest {
        start()
        store.setChoice(PosterScoresChoice.OWN_LABELS)
        layout.edit { it.clear() }
        runCurrent()
        assertEquals(PosterScoresChoice.OWN_LABELS, store.choice.first())
        // One of another device counts, and is kept too; one that this app does not know changes nothing.
        layout.edit { it[choiceKey] = "off" }
        runCurrent()
        assertEquals("off", copy.value[choiceKey])
        layout.edit { it[choiceKey] = "sparkles" }
        runCurrent()
        assertEquals(PosterScoresChoice.OFF, store.choice.first())
        assertEquals("off", copy.value[choiceKey])
    }

    @Test
    fun `each profile has its own choice`() = runTest {
        start()
        store.setChoice(PosterScoresChoice.OWN_LABELS)
        profiles.active.value = 2
        runCurrent()
        assertEquals(PosterScoresChoice.OFF, store.choice.first())
        assertNull(copy.value[choiceKey])
        profiles.active.value = 1
        runCurrent()
        assertEquals(PosterScoresChoice.OWN_LABELS, store.choice.first())
    }
}
