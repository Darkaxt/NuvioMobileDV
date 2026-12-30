package com.nuvio.tv.ui.screens.settings

import android.app.Application
import android.text.InputType
import android.view.inputmethod.EditorInfo
import androidx.activity.ComponentActivity
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import com.nuvio.tv.R
import com.nuvio.tv.TestProfileStores
import com.nuvio.tv.data.local.MDBListSettingsDataStore
import com.nuvio.tv.data.mdblist.MdbListQuota
import com.nuvio.tv.data.mdblist.MdbListScoresRepository
import com.nuvio.tv.data.mdblist.MdbListServerSource
import com.nuvio.tv.data.mdblist.MdbListTestHarness
import com.nuvio.tv.data.mdblist.MdbListTestScoresServer
import com.nuvio.tv.data.mdblist.MdbListTestScoresStorage
import com.nuvio.tv.data.remote.api.MDBListApi
import com.nuvio.tv.ui.components.settle
import com.nuvio.tv.ui.components.tvRules
import com.nuvio.tv.ui.theme.NuvioTheme
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
import retrofit2.Response

/** The editor of the MDBList API key: whoever sees or hears the screen does not learn the key. */
@RunWith(RobolectricTestRunner::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class MDBListKeyEditorTest {
    private val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val rules: RuleChain = tvRules(compose)

    private val profiles = TestProfileStores()
    private val store = MDBListSettingsDataStore(profiles.factory, profiles.profileManager)
    private val api = mockk<MDBListApi> { coEvery { getUser(any()) } returns Response.success(Unit) }
    private val stored = "made-up-stored"
    private val typed = "made-up-typed-key"

    private fun text(id: Int) = compose.activity.getString(id)
    private fun storedKey() = runBlocking { store.settings.first().apiKey }
    private fun field() = compose.onNode(hasSetTextAction(), useUnmergedTree = true)
    private fun isOpen() = compose.onAllNodes(hasSetTextAction(), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun click(id: Int) {
        compose.onNode(hasClickAction() and hasText(text(id))).performSemanticsAction(SemanticsActions.OnClick)
        compose.settle()
    }

    private fun openEditor() {
        runBlocking {
            store.setEnabled(true)
            store.setApiKey(stored)
        }
        val source = MdbListServerSource(MdbListTestScoresServer())
        val scores = mockk<MdbListScoresRepository> { every { server } returns source }
        val main = MDBListSettingsViewModel(store, api, MdbListTestHarness().store, MdbListQuota(MdbListTestScoresStorage()))
        val ownServer = MdbListServerSettingsViewModel(store, scores, compose.activity)
        compose.setContent { NuvioTheme { MDBListSettingsContent(main, FocusRequester(), ownServer) } }
        compose.waitForIdle()
        click(R.string.mdblist_api_key_title)
        assertTrue(isOpen())
    }

    /** The key is checked on a thread of its own. */
    private fun waitUntilClosed() {
        repeat(200) {
            if (!isOpen()) return
            Thread.sleep(20)
            compose.settle()
        }
        assertFalse("the editor is still open", isOpen())
    }

    private fun assertOnlyDots(key: String) {
        val dots = "\u2022".repeat(key.length)
        val config = field().fetchSemanticsNode().config
        assertEquals(dots, config[SemanticsProperties.EditableText].text)
        assertTrue(SemanticsProperties.Password in config)
        val drawn = mutableListOf<TextLayoutResult>()
        compose.runOnUiThread { config[SemanticsActions.GetTextLayoutResult].action?.invoke(drawn) }
        assertEquals(dots, drawn.single().layoutInput.text.text)
        val everything = compose.onAllNodes(SemanticsMatcher("any") { true }, useUnmergedTree = true).fetchSemanticsNodes()
        for (node in everything) for ((property, value) in node.config) {
            // The plain input, which Compose keeps for autofill; it is neither drawn nor read out.
            if (property.name == "InputText") continue
            assertFalse("${property.name} gives the key", key in value.toString())
        }
    }

    @Test
    fun `the stored key and a typed one are only dots, and the keyboard is one for passwords`() {
        openEditor()
        assertOnlyDots(stored)
        field().performSemanticsAction(SemanticsActions.RequestFocus)
        compose.settle()
        field().performSemanticsAction(SemanticsActions.SetText) { it(AnnotatedString(typed)) }
        compose.settle()
        assertOnlyDots(typed)

        val editor = EditorInfo()
        compose.runOnUiThread {
            val view = ShadowDialog.getLatestDialog().window!!.decorView.findFocus()
            assertNotNull(view.onCreateInputConnection(editor))
        }
        assertEquals(InputType.TYPE_TEXT_VARIATION_PASSWORD, editor.inputType and InputType.TYPE_MASK_VARIATION)
    }

    @Test
    fun `the stored key is saved unchanged, a typed one replaces it`() {
        openEditor()
        click(R.string.action_save)
        waitUntilClosed()
        assertEquals(stored, storedKey())
        coVerify(exactly = 1) { api.getUser(stored) }

        click(R.string.mdblist_api_key_title)
        field().performSemanticsAction(SemanticsActions.SetText) { it(AnnotatedString(typed)) }
        compose.settle()
        click(R.string.action_save)
        waitUntilClosed()
        assertEquals(typed, storedKey())
    }

    @Test
    fun `Clear removes the stored key`() {
        openEditor()
        click(R.string.action_clear)
        waitUntilClosed()
        assertEquals("", storedKey())
    }
}
