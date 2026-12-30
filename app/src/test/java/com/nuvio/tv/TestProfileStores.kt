package com.nuvio.tv

import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.local.ProfileDataStoreFactory
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow

/** The settings of several profiles in memory. */
internal class TestProfileStores {
    private val stores = mutableMapOf<Pair<Int, String>, TestPreferencesStore>()
    val active = MutableStateFlow(1)

    fun preferences(profileId: Int, feature: String) = stores.getOrPut(profileId to feature) { TestPreferencesStore() }

    val factory = mockk<ProfileDataStoreFactory> { every { get(any(), any()) } answers { preferences(firstArg(), secondArg()) } }
    val profileManager = mockk<ProfileManager> { every { activeProfileId } returns active }
}
