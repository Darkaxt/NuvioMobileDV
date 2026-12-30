package com.nuvio.tv.ui.screens.settings

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.AnnotatedString
import com.nuvio.tv.R
import com.nuvio.tv.TestProfileStores
import com.nuvio.tv.core.poster.PosterScoresChoice
import com.nuvio.tv.data.local.MDBListSettingsDataStore
import com.nuvio.tv.data.mdblist.MdbListScoresRepository
import com.nuvio.tv.data.mdblist.MdbListServerSource
import com.nuvio.tv.data.mdblist.MdbListTestHarness
import com.nuvio.tv.data.mdblist.MdbListTestScoresServer
import com.nuvio.tv.ui.components.press
import com.nuvio.tv.ui.components.settle
import com.nuvio.tv.ui.components.tvRules
import com.nuvio.tv.ui.theme.NuvioTheme
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

/** The choice and the scores server, used with the remote only. */
@RunWith(RobolectricTestRunner::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class ScoresSettingsFocusTest {
    private val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val rules: RuleChain = tvRules(compose)

    private val profiles = TestProfileStores()
    private val store = MDBListSettingsDataStore(profiles.factory, profiles.profileManager)
    private val server = MdbListTestScoresServer()
    private val source = MdbListServerSource(server)
    private val scores = mockk<MdbListScoresRepository> { every { this@mockk.server } returns source }

    private fun text(id: Int) = compose.activity.getString(id)
    private fun stored() = runBlocking { store.serverForm.first().let { it.address to it.key } }

    private fun isFocusedOn(tag: String) =
        compose.onAllNodes(isFocused() and (hasTestTag(tag) or hasAnyAncestor(hasTestTag(tag))), useUnmergedTree = true)
            .fetchSemanticsNodes().isNotEmpty()

    private fun assertFocused(tag: String) = assertTrue("focus on $tag", isFocusedOn(tag))

    private fun isFocusedOnButton(id: Int) = compose.onAllNodes(isFocused() and hasText(text(id))).fetchSemanticsNodes().isNotEmpty()

    private fun showServerSettings() {
        runBlocking { store.setEnabled(true) }
        val start = FocusRequester()
        val main = MDBListSettingsViewModel(store, mockk(), MdbListTestHarness().store)
        val ownServer = MdbListServerSettingsViewModel(store, scores, compose.activity)
        compose.setContent { NuvioTheme { MDBListSettingsContent(main, start, ownServer) } }
        compose.waitForIdle()
        compose.runOnIdle { start.requestFocus() }
        compose.waitForIdle()
        repeat(6) { if (!isFocusedOn("scores_server_edit")) compose.press(Key.DirectionDown) }
        assertFocused("scores_server_edit")
    }

    /** OK on the focused card opens its field for the keyboard, which replaces the text. */
    private fun type(tag: String, value: String) {
        compose.press(Key.DirectionCenter)
        val field = compose.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag(tag)), useUnmergedTree = true)
        field.assertIsFocused()
        field.performSemanticsAction(SemanticsActions.SetText) { it(AnnotatedString(value)) }
        compose.settle()
    }

    /** From the field of the key. */
    private fun pressSave() {
        compose.press(Key.DirectionDown)
        repeat(3) { if (!isFocusedOnButton(R.string.action_save)) compose.press(Key.DirectionRight) }
        assertTrue("focus on Save", isFocusedOnButton(R.string.action_save))
        compose.press(Key.DirectionCenter)
    }

    @Test
    fun `the choice is reached and made with the remote and says what is chosen`() {
        var state by mutableStateOf(PosterScoresUiState(PosterScoresChoice.OFF, isMdbListActive = true))
        compose.setContent {
            NuvioTheme { Column { PosterScoresChoiceRows(state, address = "") { state = state.copy(choice = it) } } }
        }
        compose.waitForIdle()
        repeat(3) { if (!isFocusedOn("poster_scores_own_labels")) compose.press(Key.DirectionDown) }
        assertFocused("poster_scores_own_labels")
        compose.press(Key.DirectionCenter)
        compose.onNodeWithTag("poster_scores_own_labels").assertIsSelected()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
        assertEquals(PosterScoresChoice.OWN_LABELS, state.choice)
        compose.press(Key.DirectionDown)
        assertFocused("poster_scores_rating_service")
        compose.press(Key.DirectionDown)
        assertFocused("poster_scores_off")
        compose.press(Key.DirectionCenter)
        assertEquals(PosterScoresChoice.OFF, state.choice)
    }

    @Test
    fun `address and key are entered and saved with the remote, and Check follows`() {
        showServerSettings()
        compose.press(Key.DirectionCenter)
        assertFocused("scores_server_address")
        type("scores_server_address", "http://scores.example")
        compose.press(Key.DirectionDown)
        assertFocused("scores_server_key")
        type("scores_server_key", "made-up")
        pressSave()
        // The dialog stays with what is wrong.
        compose.onNodeWithText(text(R.string.scores_server_address_invalid)).assertExists()
        assertEquals("" to "", stored())

        repeat(3) { if (!isFocusedOn("scores_server_address")) compose.press(Key.DirectionUp) }
        type("scores_server_address", "https://scores.example")
        compose.press(Key.DirectionDown)
        pressSave()
        compose.onNodeWithTag("scores_server_address").assertDoesNotExist()
        assertEquals("https://scores.example" to "made-up", stored())
        compose.onNodeWithText(text(R.string.scores_server_connected)).assertExists()

        repeat(4) { if (!isFocusedOn("scores_server_check")) compose.press(Key.DirectionDown) }
        assertFocused("scores_server_check")
        server.status = 401
        compose.press(Key.DirectionCenter)
        compose.onNodeWithText(text(R.string.scores_server_wrong_key)).assertExists()
        assertFocused("scores_server_check")
    }

    @Test
    fun `Back leaves the dialog without saving`() {
        showServerSettings()
        compose.press(Key.DirectionCenter)
        type("scores_server_address", "https://scores.example")
        // The system hands Back to the dialog, not to its focused node.
        compose.runOnUiThread { ShadowDialog.getLatestDialog().onBackPressed() }
        compose.settle()
        compose.onNodeWithTag("scores_server_address").assertDoesNotExist()
        assertEquals("" to "", stored())
    }
}
