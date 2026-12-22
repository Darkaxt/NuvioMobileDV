package com.nuvio.tv.ui.screens.catalog

import android.app.Application
import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.nuvio.tv.domain.model.CatalogFilter
import com.nuvio.tv.domain.model.CatalogFilterResult
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.ui.components.PosterCardStyle
import com.nuvio.tv.ui.theme.NuvioTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

/** Drives the page with the remote's direction, OK and Back keys on a 960x540 dp screen. */
@RunWith(RobolectricTestRunner::class)
// The app ships the Android build of Conscrypt, which has no native library for the host.
@ConscryptMode(ConscryptMode.Mode.OFF)
@Config(sdk = [34], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class CatalogBrowseFocusTest {
    private val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val rules: RuleChain = RuleChain
        .outerRule(object : ExternalResource() {
            override fun before() {
                val app = ApplicationProvider.getApplicationContext<Application>()
                shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
            }
        })
        .around(compose)

    private var state by mutableStateOf(browseState(40))
    private var nearEndCalls = 0
    private var retries = 0
    private var opened: String? = null

    @Test
    fun `the first poster has focus and Down and Right move in the grid`() {
        show()
        assertFocused("poster_0")
        press(Key.DirectionRight)
        assertFocused("poster_1")
        press(Key.DirectionDown)
        assertTrue(focusedPoster() > 1)
    }

    @Test
    fun `Up from the first row reaches the bar and Down returns to the grid`() {
        show()
        press(Key.DirectionUp)
        assertTrue("focus on the bar", isBarFocused())
        press(Key.DirectionDown)
        assertTrue(focusedPoster() >= 0)
    }

    @Test
    fun `every filter is reachable and the row does not leak focus at its ends`() {
        show()
        press(Key.Back)
        assertFocused("filter_sort")
        press(Key.DirectionLeft)
        assertFocused("filter_sort")
        val order = listOf("genre", "min_score", "score_source", "from_year", "to_year", "age", "watched", "reset")
        order.forEach { tag ->
            press(Key.DirectionRight)
            assertFocused("filter_$tag")
        }
        press(Key.DirectionRight)
        assertFocused("filter_reset")
    }

    @Test
    fun `Back goes from deep in the grid to the bar and then leaves`() {
        show()
        repeat(4) { press(Key.DirectionDown) }
        assertTrue(focusedPoster() > 6)
        press(Key.Back)
        assertFocused("filter_sort")
        assertTrue(!compose.activity.isFinishing)
        press(Key.Back)
        assertTrue(compose.activity.isFinishing)
    }

    @Test
    fun `choosing a filter keeps the focus on its picker while the list reloads`() {
        show()
        press(Key.Back)
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertTrue("open picker, but there is only ${texts()}", texts().any { it.startsWith("85%") })
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertTrue(state.filter.minScore != null)
        assertFocused("filter_min_score")

        state = browseState(0, isLoading = true).copy(filter = state.filter)
        compose.waitForIdle()
        assertFocused("filter_min_score")
        state = browseState(3).copy(filter = state.filter)
        compose.waitForIdle()
        assertFocused("filter_min_score")
        press(Key.DirectionDown)
        assertTrue(focusedPoster() in 0..2)
    }

    @Test
    fun `resetting keeps the focus on the bar`() {
        state = state.copy(filter = CatalogFilter(minScore = 80))
        show()
        press(Key.Back)
        repeat(8) { press(Key.DirectionRight) }
        press(Key.DirectionCenter)
        assertEquals(CatalogFilter(), state.filter)
        assertFocused("filter_reset")
    }

    @Test
    fun `an opened page without matches starts on the bar and offers more`() {
        state = browseState(0, isPaused = true)
        show()
        assertFocused("filter_sort")
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals(1, nearEndCalls - nearEndFromFocus)
        state = browseState(0, isLoading = true)
        compose.waitForIdle()
        state = browseState(12)
        compose.waitForIdle()
        assertTrue("focus survives", focusedPoster() >= 0 || isBarFocused())
    }

    @Test
    fun `the first poster gets the focus when the titles arrive after the page`() {
        state = browseState(0, isLoading = true)
        show()
        state = browseState(40)
        compose.waitForIdle()
        assertFocused("poster_0")
    }

    @Test
    fun `returning from a title focuses the poster that opened it`() {
        val restoration = StateRestorationTester(compose)
        restoration.setContent { Page() }
        compose.waitForIdle()
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        val index = focusedPoster()
        assertTrue(index > 6)
        restoration.emulateSavedInstanceStateRestore()
        compose.waitForIdle()
        assertFocused("poster_$index")
    }

    @Test
    fun `the footer button keeps the focus while it loads, pauses and fails`() {
        state = browseState(8, isPaused = true)
        show()
        repeat(3) { press(Key.DirectionDown) }
        assertFocused("catalog_footer")
        press(Key.DirectionCenter)
        listOf(
            browseState(8, isLoading = true),
            browseState(8, isPaused = true),
            browseState(16, isLoading = true),
            browseState(16).run { copy(load = load?.copy(failure = CatalogFilterFailure.PAGE)) },
            browseState(16, isLoading = true)
        ).forEach {
            state = it
            compose.waitForIdle()
            assertFocused("catalog_footer")
            compose.onNodeWithTag("catalog_footer", useUnmergedTree = true).assertIsDisplayed()
        }
        state = browseState(24)
        compose.waitForIdle()
        assertFocused("poster_8")
    }

    @Test
    fun `the footer can disappear without losing the focus`() {
        state = browseState(8, isPaused = true)
        show()
        repeat(3) { press(Key.DirectionDown) }
        assertTrue("focus on the footer, but it is on ${focusName()}", focusedPoster() < 0 && !isBarFocused())
        state = browseState(16)
        compose.waitForIdle()
        assertFocused("poster_8")
    }

    @Test
    fun `the focused poster can disappear without losing the focus`() {
        show()
        repeat(3) { press(Key.DirectionRight) }
        assertFocused("poster_3")
        val row = requireNotNull(state.load).result.items
        state = state.copy(load = loadOf(row.filterIndexed { index, _ -> index != 3 }))
        compose.waitForIdle()
        assertFocused("poster_3")
        state = state.copy(load = loadOf(emptyList()))
        compose.waitForIdle()
        assertTrue(isBarFocused())
    }

    @Test
    fun `Retry is reachable below the last row`() {
        state = state.copy(load = loadOf(titles(8)).copy(failure = CatalogFilterFailure.PAGE))
        show()
        repeat(4) { press(Key.DirectionDown) }
        press(Key.DirectionCenter)
        assertEquals(1, retries)
    }

    @Test
    fun `OK opens the poster and reaching the end asks for more`() {
        show()
        press(Key.DirectionCenter)
        assertEquals("tt0", opened)
        repeat(8) { press(Key.DirectionDown) }
        assertTrue(nearEndCalls > 0)
    }

    private var nearEndFromFocus = 0

    private fun show() {
        compose.setContent { Page() }
        compose.waitForIdle()
        nearEndFromFocus = nearEndCalls
    }

    @Composable
    private fun Page() {
        NuvioTheme {
            CatalogBrowseContent(
                state = state,
                posterCardStyle = PosterCardStyle(width = 126.dp, height = 189.dp, cornerRadius = 12.dp),
                showLabels = true,
                onFilterChange = { state = state.copy(filter = it) },
                onNearEnd = { nearEndCalls++ },
                onRetry = { retries++ },
                onItemClick = { opened = it.id },
                onItemLongPress = {}
            )
        }
    }

    private fun press(key: Key) {
        if (key == Key.DirectionDown) nearEndFromFocus = nearEndCalls
        if (key == Key.Back) {
            // The system hands Back to the activity, not to the focused node.
            compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        } else {
            // An open picker is a window of its own and receives the keys.
            compose.onAllNodes(isRoot()).onLast().performKeyInput { pressKey(key) }
        }
        compose.waitForIdle()
        if (key == Key.DirectionDown) nearEndFromFocus = nearEndCalls
    }

    private fun texts(): List<String> =
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .flatMap { node -> node.config[SemanticsProperties.Text].map { it.text } }

    private fun focusedIn(tag: String): SemanticsMatcher =
        isFocused() and (hasTestTag(tag) or hasAnyAncestor(hasTestTag(tag)))

    private fun isFocusedIn(tag: String): Boolean =
        compose.onAllNodes(focusedIn(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun assertFocused(tag: String) {
        assertTrue("focus on $tag, but it is on ${focusName()}", isFocusedIn(tag))
    }

    private fun isBarFocused(): Boolean = BAR.any { isFocusedIn("filter_$it") }

    private fun focusedPoster(): Int = (0 until 60).firstOrNull { isFocusedIn("poster_$it") } ?: -1

    private fun focusName(): String =
        BAR.firstOrNull { isFocusedIn("filter_$it") } ?: "footer".takeIf { isFocusedIn("catalog_footer") } ?: focusedPoster().takeIf { it >= 0 }?.let { "poster_$it" } ?: "nothing known"

    private companion object {
        val BAR = listOf("sort", "genre", "min_score", "score_source", "from_year", "to_year", "age", "watched", "reset")

        fun browseState(count: Int, isLoading: Boolean = false, isPaused: Boolean = false) = CatalogBrowseUiState(
            title = "Korean - Series",
            genres = listOf("Drama", "Comedy"),
            scoreSources = listOf("list", "trakt"),
            load = loadOf(titles(count)).copy(isLoading = isLoading, isPaused = isPaused)
        )

        fun loadOf(items: List<MetaPreview>) = CatalogFilterLoad(
            row = CatalogRow(
                addonId = "org.example",
                addonName = "Example",
                addonBaseUrl = "https://example.org",
                catalogId = "list",
                catalogName = "List",
                type = ContentType.SERIES,
                items = items,
                hasMore = true
            ),
            result = CatalogFilterResult(items = items, checkedCount = items.size),
            isLoading = false
        )

        fun titles(count: Int) = List(count) {
            MetaPreview(
                id = "tt$it",
                type = ContentType.SERIES,
                name = "Title $it",
                poster = null,
                posterShape = PosterShape.POSTER,
                background = null,
                logo = null,
                description = null,
                releaseInfo = "2024",
                imdbRating = 8f,
                genres = emptyList()
            )
        }
    }
}
