package com.nuvio.app.features.mdblist

import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import com.nuvio.app.core.poster.CustomPosterUrlStorage
import com.nuvio.app.features.debrid.DebridSettingsStorage
import com.nuvio.app.features.downloads.DownloadsStorage
import com.nuvio.app.features.profiles.ProfileStorage
import com.nuvio.app.features.rpdb.RpdbSettingsStorage
import com.nuvio.app.features.servers.ServerStorage
import com.nuvio.app.features.settings.ThemeSettingsStorage
import com.nuvio.app.features.tmdb.TmdbSettingsStorage
import org.robolectric.RuntimeEnvironment

/** What the start of the app opens for the scores and the settings around them. */
internal fun initializeScoresStorages() {
    val context = RuntimeEnvironment.getApplication()
    PlatformMdbListAuthPersistence.initialize(context)
    PlatformMdbListSyncStorage.initialize(context)
    PlatformMdbListScoresStorage.initialize(context)
    MdbListSettingsStorage.initialize(context)
    MdbListServerStorage.initialize(context)
    RpdbSettingsStorage.initialize(context)
    CustomPosterUrlStorage.initialize(context)
    TmdbSettingsStorage.initialize(context)
    DebridSettingsStorage.initialize(context)
    ServerStorage.initialize(context)
    ProfileStorage.initialize(context)
    DownloadsStorage.initialize(context)
    ThemeSettingsStorage.initialize(context)
}

/** Pulls the search field of the settings out, as a finger does, and types [text] into it. */
internal fun ComposeTestRule.searchSettings(text: String) {
    onAllNodes(hasScrollAction())[0].performTouchInput { swipeDown() }
    waitUntil(5_000) { onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
    onNode(hasSetTextAction()).performTextInput(text)
    waitForIdle()
}
