package com.nuvio.app.features.settings

import android.app.Application
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.nuvio.app.core.ui.NuvioTheme
import com.nuvio.app.features.simkl.SimklAuthUiState
import com.nuvio.app.features.tracking.TrackingSettingsUiState
import com.nuvio.app.features.trakt.TraktAuthUiState
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.settings_trakt_comments_description
import nuvio.composeapp.generated.resources.trakt_continue_watching_window
import org.jetbrains.compose.resources.stringResource
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertFalse

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp")
class TrackingCommentsSwitchTest {
    @get:Rule
    val compose = createComposeRule()

    @BeforeTest
    fun initialize() {
        ThemeSettingsStorage.initialize(RuntimeEnvironment.getApplication())
        ThemeSettingsRepository.clearLocalState()
        ThemeSettingsRepository.ensureLoaded()
    }

    @Test
    fun commentsSwitchWorksWithoutATraktLogin() {
        var enabled by mutableStateOf(true)
        lateinit var comments: String
        lateinit var traktWindow: String
        compose.setContent {
            NuvioTheme {
                comments = stringResource(Res.string.settings_trakt_comments_description)
                traktWindow = stringResource(Res.string.trakt_continue_watching_window)
                LazyColumn(Modifier.fillMaxSize()) {
                    trackingSettingsContent(
                        isTablet = false,
                        traktUiState = TraktAuthUiState(),
                        simklUiState = SimklAuthUiState(),
                        settingsUiState = TrackingSettingsUiState(),
                        commentsEnabled = enabled,
                        onCommentsEnabledChange = { enabled = it },
                        mdbListConnected = false,
                    )
                }
            }
        }
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(comments))
        compose.onNodeWithText(comments).performClick()
        compose.runOnIdle { assertFalse(enabled) }
        compose.onNodeWithText(traktWindow).assertDoesNotExist()
    }
}
