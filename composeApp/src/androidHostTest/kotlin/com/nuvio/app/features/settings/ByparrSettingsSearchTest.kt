package com.nuvio.app.features.settings

import android.app.Application
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import com.nuvio.app.core.network.ByparrAddressStorage
import com.nuvio.app.core.ui.NuvioTheme
import com.nuvio.app.features.mdblist.initializeScoresStorages
import com.nuvio.app.features.mdblist.searchSettings
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.byparr_address
import nuvio.composeapp.generated.resources.byparr_title
import nuvio.composeapp.generated.resources.settings_search_empty
import org.jetbrains.compose.resources.stringResource
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.Test

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ByparrSettingsSearchTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun phoneFindsTheExistingByparrControls() = verifySearch()

    @Test
    @Config(qualifiers = "w1000dp-h900dp")
    fun tabletFindsTheExistingByparrControls() = verifySearch()

    private fun verifySearch() {
        initializeScoresStorages()
        ByparrAddressStorage.initialize(RuntimeEnvironment.getApplication())
        val original = ByparrAddressStorage.load()
        val address = "https://private-relay.example"
        ByparrAddressStorage.save(address)
        lateinit var title: String
        lateinit var fieldLabel: String
        lateinit var empty: String
        try {
            compose.setContent {
                NuvioTheme {
                    title = stringResource(Res.string.byparr_title)
                    fieldLabel = stringResource(Res.string.byparr_address)
                    empty = stringResource(Res.string.settings_search_empty)
                    SettingsScreen()
                }
            }
            compose.searchSettings(address)
            compose.onNodeWithText(empty).assertExists()
            compose.onNode(hasSetTextAction()).performTextReplacement(title)
            compose.onNode(hasText(title) and !hasSetTextAction()).performClick()
            compose.onNode(hasText(fieldLabel) and hasSetTextAction()).assertTextContains(address)
        } finally {
            ByparrAddressStorage.save(original)
        }
    }
}
