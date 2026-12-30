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
import androidx.compose.ui.test.assertIsNotEnabled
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
import androidx.lifecycle.Lifecycle
import com.nuvio.tv.R
import com.nuvio.tv.TestProfileStores
import com.nuvio.tv.core.poster.PosterScoresChoice
import com.nuvio.tv.core.server.DeviceIpAddress
import com.nuvio.tv.data.local.MDBListSettingsDataStore
import com.nuvio.tv.data.mdblist.MdbListQuota
import com.nuvio.tv.data.mdblist.MdbListScoresRepository
import com.nuvio.tv.data.mdblist.MdbListServerSource
import com.nuvio.tv.data.mdblist.MdbListTestHarness
import com.nuvio.tv.data.mdblist.MdbListTestScoresServer
import com.nuvio.tv.data.mdblist.MdbListTestScoresStorage
import com.nuvio.tv.ui.components.press
import com.nuvio.tv.ui.components.settle
import com.nuvio.tv.ui.components.tvRules
import com.nuvio.tv.ui.theme.NuvioTheme
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    private lateinit var ownServer: MdbListServerSettingsViewModel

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
        val main = MDBListSettingsViewModel(store, mockk(), MdbListTestHarness().store, MdbListQuota(MdbListTestScoresStorage()))
        ownServer = MdbListServerSettingsViewModel(store, scores, compose.activity)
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

    private fun toAddress(value: String) {
        repeat(3) { if (!isFocusedOn("scores_server_address")) compose.press(Key.DirectionUp) }
        type("scores_server_address", value)
    }

    private fun typeKey(value: String) {
        compose.press(Key.DirectionDown)
        assertFocused("scores_server_key")
        type("scores_server_key", value)
    }

    private fun shownKey() = compose.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag("scores_server_key")), useUnmergedTree = true)
        .fetchSemanticsNode().config[SemanticsProperties.EditableText].text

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
        // What is wrong is said at once, and there is no way on to the key or to saving.
        compose.onNodeWithText(text(R.string.scores_server_address_invalid)).assertExists()
        compose.press(Key.DirectionDown)
        assertFalse(isFocusedOn("scores_server_key"))
        repeat(3) { if (!isFocusedOnButton(R.string.action_save)) compose.press(Key.DirectionRight) }
        compose.onNodeWithText(text(R.string.action_save)).assertIsNotEnabled()
        if (isFocusedOnButton(R.string.action_save)) compose.press(Key.DirectionCenter)
        compose.onNodeWithTag("scores_server_address").assertExists()
        assertEquals("" to "", stored())

        // A key belongs to the address it was typed for, however that is spelled, and is never readable.
        toAddress("https://other.example")
        typeKey("old-key")
        assertEquals("\u2022".repeat(7), shownKey())
        toAddress("https://scores.example")
        assertEquals("", shownKey())
        typeKey("made-up")
        toAddress("scores.example/")
        assertEquals("\u2022".repeat(7), shownKey())
        compose.press(Key.DirectionDown)
        assertFocused("scores_server_key")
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

    @Test
    fun `Check without a key opens the entry of the key`() {
        runBlocking { store.setServer("https://scores.example", "", 1) }
        showServerSettings()
        repeat(4) { if (!isFocusedOn("scores_server_check")) compose.press(Key.DirectionDown) }
        compose.onNodeWithText(text(R.string.scores_server_key_missing)).assertExists()
        compose.press(Key.DirectionCenter)
        compose.settle()
        assertFocused("scores_server_key")
        type("scores_server_key", "made-up")
        pressSave()
        assertEquals("https://scores.example" to "made-up", stored())
        assertEquals(listOf("made-up"), server.questions.map { it.key })
    }

    @Test
    fun `leaving the app closes the page for the phone`() {
        mockkObject(DeviceIpAddress)
        try {
            every { DeviceIpAddress.get(any()) } returns "127.0.0.1"
            showServerSettings()
            compose.press(Key.DirectionDown)
            assertFocused("scores_server_phone")
            compose.press(Key.DirectionCenter)
            repeat(200) {
                if (!ownServer.phoneState.value.isActive) {
                    Thread.sleep(20)
                    compose.settle()
                }
            }
            assertTrue(ownServer.phoneState.value.isActive)
            compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
            assertFalse(ownServer.phoneState.value.isActive)
            compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
            compose.settle()
            assertFocused("scores_server_phone")
        } finally {
            unmockkObject(DeviceIpAddress)
        }
    }
}
