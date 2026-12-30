package com.nuvio.tv.ui.components

import android.app.Application
import android.graphics.Color
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import com.nuvio.tv.core.tracking.TrackingExternalIds
import com.nuvio.tv.data.mdblist.ListScore
import com.nuvio.tv.data.mdblist.MdbListListState
import com.nuvio.tv.data.mdblist.MdbListScoresStore
import com.nuvio.tv.data.mdblist.MdbListTestDevice
import com.nuvio.tv.data.mdblist.MdbListTestServer
import com.nuvio.tv.data.mdblist.MdbListTitleRef
import com.nuvio.tv.data.mdblist.PosterScoresList
import com.nuvio.tv.data.mdblist.PosterScoresSource
import com.nuvio.tv.data.mdblist.ServerTitleNumbers
import com.nuvio.tv.data.mdblist.testPreview
import com.nuvio.tv.data.mediaserver.ServerItemRef
import com.nuvio.tv.domain.model.ContinueWatchingCardStyle
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.WatchProgress
import com.nuvio.tv.ui.screens.home.ContinueWatchingItem
import com.nuvio.tv.ui.screens.home.NextUpInfo
import com.nuvio.tv.ui.theme.NuvioTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.GraphicsMode

/** Our own score labels on TV's real cards. */
@RunWith(RobolectricTestRunner::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class PosterScoresOverlayTest {
    private val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val rules: RuleChain = tvRules(compose)

    private lateinit var poster: String

    @Before
    fun pictures() {
        poster = showPicture(testPoster(light = true))
    }

    private fun film(id: Int, picture: String? = poster) = testPreview("tt$id", "movie", poster = picture).copy(name = "T$id")

    private fun watching(id: String, picture: String? = poster) = ContinueWatchingItem.InProgress(
        WatchProgress(
            contentId = id, contentType = "movie", name = id, poster = picture, backdrop = null, logo = null, videoId = id,
            season = null, episode = null, episodeTitle = null, position = 60_000, duration = 6_000_000, lastWatched = 1
        )
    )

    private fun show(source: PosterScoresSource, content: @Composable () -> Unit) {
        compose.setContent {
            NuvioTheme { CompositionLocalProvider(LocalPosterScoresSource provides source, content = content) }
        }
        compose.waitForIdle()
    }

    @Test
    fun `site and score are part of the poster's description on every kind of card`() {
        show(TestPosterScores(listOf("imdb", "trakt"), 1 to mapOf("trakt" to 77, "imdb" to 81, "tmdb" to 5))) {
            Row {
                GridContentCard(film(1), onClick = {})
                ContentCard(film(1))
                GridContentCard(film(1), onClick = {}, listScore = ListScore(null, 64))
                ContinueWatchingCard(watching("tt1"), {}, {}, cardWidth = 126.dp, imageHeight = 189.dp, cardStyle = ContinueWatchingCardStyle.POSTER)
                GridContentCard(film(2), onClick = {})
            }
        }
        assertEquals(
            listOf(
                "T1, IMDb 81%, Trakt 77%", "T1, IMDb 81%, Trakt 77%", "T1, This list 64%, IMDb 81%, Trakt 77%",
                "tt1, 1h 39m left, IMDb 81%, Trakt 77%", "T2"
            ),
            compose.spokenCards()
        )
    }

    @Test
    fun `the wide card has labels on its poster and the landscape card none`() {
        show(TestPosterScores(listOf("imdb"), 1 to mapOf("imdb" to 81))) {
            Column {
                ContinueWatchingCard(watching("tt1"), {}, {}, cardStyle = ContinueWatchingCardStyle.WIDE)
                ContinueWatchingCard(watching("tt1"), {}, {}, cardStyle = ContinueWatchingCardStyle.CARD)
            }
        }
        assertEquals(listOf("tt1, 1h 39m left, IMDb 81%", ""), compose.spokenCards())
        // The landscape card has nothing but its texts, which are read as they are.
        compose.onNode(isCard and hasText("tt1") and hasText("1h 39m left") and hasContentDescription("IMDb", substring = true).not()).assertExists()
    }

    @Test
    fun `continue watching says title, episode and state before the scores, or without any`() {
        val episode = ContinueWatchingItem.NextUp(
            NextUpInfo(
                contentId = "tt1", contentType = "series", name = "Series", poster = poster, backdrop = null, logo = null, videoId = "tt1:2:3",
                season = 2, episode = 3, episodeTitle = "Third", thumbnail = null, lastWatched = 1, sortTimestamp = 1
            )
        )
        val styles = listOf(ContinueWatchingCardStyle.POSTER, ContinueWatchingCardStyle.WIDE)
        val source = TestPosterScores(null, 1 to mapOf("imdb" to 81))
        var opened = 0
        show(source) {
            Column { styles.forEach { ContinueWatchingCard(episode, { opened++ }, {}, cardWidth = 126.dp, imageHeight = 189.dp, cardStyle = it) } }
        }
        val texts = "Series, S2 E3, Third, Next"
        assertEquals(listOf(texts, texts), compose.spokenCards())
        source.sites.value = listOf("imdb")
        compose.waitUntil(5_000) { compose.spokenCards().all { "IMDb" in it } }
        assertEquals(listOf("$texts, IMDb 81%", "$texts, IMDb 81%"), compose.spokenCards())
        compose.onAllNodes(isCard)[0].performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(1, opened)
    }

    @Test
    fun `a server title gets its scores also when its number is found later`() {
        val source = TestPosterScores(listOf("imdb"), 2 to mapOf("imdb" to 72))
        val served = ServerItemRef("c", "overlay-test").encode()
        show(source) {
            Row {
                ContinueWatchingCard(watching(served), {}, {}, cardWidth = 126.dp, imageHeight = 189.dp, cardStyle = ContinueWatchingCardStyle.POSTER)
                GridContentCard(film(1).copy(id = served), onClick = {})
            }
        }
        assertEquals(listOf("$served, 1h 39m left", "T1"), compose.spokenCards())
        source.numbers.value = ServerTitleNumbers.Known(seen = mapOf(served to TrackingExternalIds(imdb = "tt2")))
        compose.waitForIdle()
        assertEquals(listOf("$served, 1h 39m left, IMDb 72%", "T1, IMDb 72%"), compose.spokenCards())
    }

    @Test
    fun `a card reused for another title shows that title's scores at once`() {
        var id by mutableIntStateOf(1)
        show(TestPosterScores(listOf("trakt"), 1 to mapOf("trakt" to 11), 2 to mapOf("trakt" to 22))) {
            GridContentCard(film(id), onClick = {})
        }
        for ((next, expected) in listOf(1 to "T1, Trakt 11%", 2 to "T2, Trakt 22%", 3 to "T3", 1 to "T1, Trakt 11%")) {
            compose.runOnIdle { id = next }
            compose.waitForIdle()
            assertEquals(listOf(expected), compose.spokenCards())
        }
    }

    @Test
    fun `without our own labels nothing is drawn or asked, and never over printed scores`() {
        val source = TestPosterScores(null, 1 to mapOf("trakt" to 11))
        var picture by mutableStateOf<String?>(poster)
        show(source) { GridContentCard(film(1, picture), onClick = {}, listScore = ListScore("trakt", 9)) }
        Thread.sleep(200)
        assertEquals(0, source.wants.get())
        assertEquals(listOf("T1"), compose.spokenCards())

        source.sites.value = listOf("trakt")
        compose.waitUntil(5_000) { source.wants.get() == 1 }
        assertEquals(listOf("T1, Trakt 9%"), compose.spokenCards())
        // What a list waits for asks nothing again, a new session does.
        source.state.value = source.state.value.copy(
            lists = mapOf(MdbListScoresStore.FilterBar() to MdbListListState(isLoading = true, failed = emptySet()))
        )
        compose.waitForIdle()
        Thread.sleep(200)
        assertEquals(1, source.wants.get())
        source.state.value = source.state.value.copy(session = 1)
        compose.waitUntil(5_000) { source.wants.get() == 2 }

        compose.runOnIdle { picture = "https://api.ratingposterdb.com/made-up/imdb/poster-default/tt1.jpg" }
        compose.waitForIdle()
        assertEquals(listOf("T1"), compose.spokenCards())
    }

    @Test
    fun `the remote goes from card to card and an answer composes no row again`() {
        val source = TestPosterScores(listOf("imdb"), 1 to mapOf("imdb" to 81))
        val first = FocusRequester()
        var rows = 0
        show(source) {
            Row {
                SideEffect { rows++ }
                GridContentCard(film(1), onClick = {}, focusRequester = first)
                GridContentCard(film(2), onClick = {})
                GridContentCard(film(3), onClick = {})
            }
        }
        compose.runOnIdle { first.requestFocus() }
        compose.waitForIdle()
        fun focused() = compose.onNode(isFocused()).fetchSemanticsNode().spoken()
        assertEquals("T1, IMDb 81%", focused())
        val before = rows
        compose.press(Key.DirectionRight)
        assertEquals("T2", focused())
        source.answer(2, mapOf("imdb" to 72))
        compose.waitForIdle()
        assertEquals("T2, IMDb 72%", focused())
        compose.press(Key.DirectionRight)
        assertEquals("T3", focused())
        compose.press(Key.DirectionLeft)
        compose.press(Key.DirectionLeft)
        assertEquals("T1, IMDb 81%", focused())
        assertEquals(before, rows)
    }

    @Test
    fun `a card that opens to its wide picture has no labels`() {
        val focus = FocusRequester()
        val item = film(1).copy(background = "https://example.org/wide.png")
        show(TestPosterScores(listOf("imdb"), 1 to mapOf("imdb" to 81))) {
            ContentCard(item, focusRequester = focus, focusedPosterBackdropExpandEnabled = true, focusedPosterBackdropExpandDelaySeconds = 1)
        }
        assertEquals(listOf("T1, IMDb 81%"), compose.spokenCards())
        compose.runOnIdle { focus.requestFocus() }
        compose.waitUntil(15_000) { compose.spokenCards().none { '%' in it } }
    }

    @Test
    fun `labels change nothing but the lower edge of the picture`() {
        val source = TestPosterScores(null, 1 to mapOf("imdb" to 81, "tmdb" to 72, "trakt" to 77))
        lateinit var view: View
        show(source) {
            view = LocalView.current
            GridContentCard(film(1), onClick = {}, imageCrossfade = false)
        }
        fun drawn() = compose.runOnIdle { view.toBitmap() }
        compose.waitUntil(10_000) { Color.red(drawn().getPixel(60, 60)) > 200 }
        val without = drawn()
        source.sites.value = listOf("imdb", "tmdb", "trakt")
        compose.waitForIdle()
        val with = drawn()
        val changed = (0 until with.height).filter { y -> (0 until with.width).any { x -> with.getPixel(x, y) != without.getPixel(x, y) } }
        assertTrue("no labels", changed.isNotEmpty())
        val height = with(compose.density) { PosterCardDefaults.Style.height.roundToPx() }
        assertTrue("changed from ${changed.first()} of $height", changed.first() > height - 64)
        assertTrue("changed to ${changed.last()} of $height", changed.last() < height)
    }

    @Test
    fun `a thousand titles scrolled fast take few questions and no card shows another title's score`() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val now = 1_700_000_000_000L
            val server = MdbListTestServer { now }
            server.score = { id -> 1 + id.removePrefix("tt").toInt() % 99 }
            val store = MdbListTestDevice(scope, server, { now }).store
            val source = object : PosterScoresSource {
                override val sites = MutableStateFlow<List<String>?>(listOf("trakt"))
                override val state = store.state
                override val numbers = MutableStateFlow(ServerTitleNumbers.Known())
                override suspend fun show(visible: List<MdbListTitleRef>, loadedAround: List<MdbListTitleRef>): Nothing =
                    store.show(visible, loadedAround)
            }
            val titles: List<MetaPreview> = (1..1_000).map {
                testPreview("tt$it", if (it % 3 == 0) "series" else "movie", poster = poster).copy(name = "T$it")
            }
            val around = PosterScoresList.of(titles)
            show(source) {
                LazyVerticalGrid(GridCells.FixedSize(150.dp), Modifier.size(960.dp, 540.dp).testTag("grid")) {
                    items(titles, key = { it.id }, contentType = { "poster" }) { GridContentCard(it, onClick = {}, scoresAround = around) }
                }
            }
            fun check(allShown: Boolean) {
                val cards = compose.spokenCards()
                assertTrue("only ${cards.size} cards", cards.size >= 12)
                cards.forEach { spoken ->
                    val title = spoken.substringBefore(",")
                    val expected = "$title, Trakt ${server.score(title.drop(1))}%"
                    assertTrue(spoken, spoken == expected || spoken == title && !allShown)
                }
            }
            fun haveAll() = compose.spokenCards().all { '%' in it }
            for (index in 0 until 1_000 step 18) {
                compose.onNodeWithTag("grid").performScrollToIndex(index)
                compose.waitForIdle()
                check(allShown = false)
                Thread.sleep(25)
            }
            compose.waitUntil(20_000) { haveAll() }
            check(allShown = true)
            compose.onNodeWithTag("grid").performScrollToIndex(0)
            compose.waitUntil(20_000) { haveAll() }
            check(allShown = true)
            val asked = server.questions.flatMap { question -> question.ids.map { question.kind to it } }
            assertEquals("a title was asked twice", asked.size, asked.toSet().size)
            assertTrue("${server.questions.size} questions", server.questions.size <= 10)
        } finally {
            scope.cancel()
        }
    }
}
