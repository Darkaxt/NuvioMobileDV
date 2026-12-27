package com.nuvio.app.features.profiles

import android.app.Application
import androidx.startup.AppInitializer
import com.russhwolf.settings.SettingsInitializer
import org.junit.After
import org.junit.Before
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals

/** A sign-in link can start the app before anything else has loaded the selected profile. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CachedProfileRestoreTest {
    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication()
        AppInitializer.getInstance(context).initializeComponent(SettingsInitializer::class.java)
        ProfileStorage.initialize(context)
        ProfilePinCacheStorage.initialize(context)
        ProfileRepository.clearInMemory()
    }

    @After
    fun tearDown() {
        ProfileStorage.savePayload("")
        ProfileRepository.clearInMemory()
    }

    @Test
    fun aColdStartRestoresTheSelectedProfileAndAWarmOneKeepsIts() {
        store(active = 2)
        ProfileRepository.restoreCachedProfiles()
        assertEquals(2, ProfileRepository.activeProfileId)

        store(active = 1)
        ProfileRepository.restoreCachedProfiles()
        assertEquals(2, ProfileRepository.activeProfileId)
    }

    private fun store(active: Int) = ProfileStorage.savePayload(
        """{"userId":"user","activeProfileIndex":$active,"profiles":[""" +
            """{"profile_index":1,"name":"One"},{"profile_index":2,"name":"Two"}]}""",
    )
}
