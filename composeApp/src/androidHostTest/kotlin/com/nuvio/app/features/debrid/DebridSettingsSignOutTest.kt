package com.nuvio.app.features.debrid

import android.app.Application
import com.nuvio.app.core.storage.PlatformLocalAccountDataCleaner
import com.nuvio.app.features.profiles.ProfileRepository
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class DebridSettingsSignOutTest {
    @BeforeTest
    fun initialize() {
        val context = RuntimeEnvironment.getApplication()
        DebridSettingsStorage.initialize(context)
        PlatformLocalAccountDataCleaner.initialize(context)
        clear()
    }

    @AfterTest
    fun clear() {
        PlatformLocalAccountDataCleaner.wipe()
        DebridSettingsRepository.clearLocalState()
    }

    @Test
    fun signOutForgetsTheApiKeys() {
        DebridSettingsRepository.setTorboxApiKey("old account")
        assertEquals("old account", DebridSettingsRepository.uiState.value.torboxApiKey)

        PlatformLocalAccountDataCleaner.wipe()
        DebridSettingsRepository.clearLocalState()

        assertEquals("", DebridSettingsRepository.uiState.value.torboxApiKey)
        assertEquals("", DebridSettingsRepository.snapshot().torboxApiKey)
    }

    @Test
    fun aDeletedProfileLeavesNothingForTheNextOneWithItsNumber() {
        val active = ProfileRepository.activeProfileId
        val other = active + 1
        val preferences = RuntimeEnvironment.getApplication()
            .getSharedPreferences("nuvio_debrid_settings", android.content.Context.MODE_PRIVATE)
        DebridSettingsStorage.saveTorboxApiKey("deleted account")
        DebridSettingsStorage.savePendingDeviceAuthorization(DebridProviders.TORBOX_ID, "pending")
        preferences.edit().putString("debrid_torbox_api_key_$other", "other account").commit()

        DebridSettingsStorage.removeProfile(active)

        assertEquals(mapOf<String, Any?>("debrid_torbox_api_key_$other" to "other account"), preferences.all)
        assertEquals("", DebridSettingsRepository.snapshot().torboxApiKey)
    }

    @Test
    fun keysStoredAfterSignOutAreLoaded() {
        DebridSettingsRepository.setTorboxApiKey("old account")
        PlatformLocalAccountDataCleaner.wipe()
        DebridSettingsRepository.clearLocalState()

        DebridSettingsStorage.saveTorboxApiKey("new account")

        assertEquals("new account", DebridSettingsRepository.snapshot().torboxApiKey)
    }
}
