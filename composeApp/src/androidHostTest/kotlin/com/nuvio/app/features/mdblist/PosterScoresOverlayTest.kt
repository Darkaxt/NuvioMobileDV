package com.nuvio.app.features.mdblist

import android.app.Application
import android.graphics.Color
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.dp
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import com.nuvio.app.core.ui.DefaultPosterCardWidthDp
import com.nuvio.app.core.ui.NuvioTheme
import com.nuvio.app.core.ui.PosterCardStyleRepository
import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.home.components.HomeContinueWatchingSection
import com.nuvio.app.features.home.components.HomePosterCard
import com.nuvio.app.features.home.components.PosterGridRow
import com.nuvio.app.features.servers.ServerItemRef
import com.nuvio.app.features.tracking.TrackingExternalIds
import com.nuvio.app.features.tracking.WatchProgressSource
import com.nuvio.app.features.watchprogress.ContinueWatchingItem
import com.nuvio.app.features.watchprogress.ContinueWatchingSectionStyle
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Our own score labels on the real poster card. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w1000dp-h1000dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PosterScoresOverlayTest {
    @get:Rule
    val compose = createComposeRule()

    @BeforeTest
    fun initialize() {
        initializeScoresStorages()
        PosterCardStyleRepository.clearLocalState()
    }

    @OptIn(DelicateCoilApi::class)
    @After
    fun forgetPictures() = SingletonImageLoader.reset()

    private class Source(
        override val sites: MutableStateFlow<List<String>?>,
        override val state: MutableStateFlow<MdbListScoresState>,
    ) : PosterScoresSource {
        val wants = AtomicInteger()
        override suspend fun show(visible: List<MdbListTitleRef>, loadedAround: List<MdbListTitleRef>): Nothing {
            wants.incrementAndGet()
            awaitCancellation()
        }
    }

    private fun source(sites: List<String>?, vararg scores: Pair<Int, Map<String, Int>>) = Source(
        MutableStateFlow(sites),
        MutableStateFlow(MdbListScoresState(scores = scores.associate { (id, values) -> ref(id) to MdbListTitleScores(values, givenAtEpochMs = 1) })),
    )

    private fun ref(id: Int) = MdbListTitleRef("imdb", "movie", "tt$id")
    private fun film(id: Int, poster: String? = null) = MetaPreview(id = "tt$id", type = "movie", name = "T$id", poster = poster)

    @Composable
    private fun Cards(source: PosterScoresSource, content: @Composable () -> Unit) {
        NuvioTheme {
            CompositionLocalProvider(
                LocalPosterScoresSource provides source,
                content = content,
            )
        }
    }

    private val isCard = SemanticsMatcher("poster card") {
        it.title() != null && SemanticsActions.OnClick in it.config
    }

    private fun SemanticsNode.title(): String? =
        config.getOrNull(SemanticsProperties.Text)?.map { it.text }?.firstOrNull { it.startsWith("T") }

    private fun SemanticsNode.scores(): String? = config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()

    private fun cards(): Map<String, String?> =
        compose.onAllNodes(isCard).fetchSemanticsNodes().associate { it.title()!! to it.scores() }

    @Test
    fun siteAndScoreArePartOfThePostersDescription() {
        val source = source(listOf("imdb", "tmdb"), 1 to mapOf("tmdb" to 72, "imdb" to 81, "trakt" to 5))
        compose.setContent {
            Cards(source) {
                Row {
                    HomePosterCard(film(1), onClick = {})
                    HomePosterCard(film(2), onClick = {})
                    HomePosterCard(film(3), onClick = {}, listScore = ListScore(null, 64))
                }
            }
        }
        val cards = cards()
        assertEquals("IMDb 81%, TMDB 72%", cards["T1"])
        assertEquals(null, cards["T2"])
        assertEquals("This list 64%", cards["T3"])
    }

    @Test
    fun continueWatchingShowsTheScoresOfAServerTitleAlsoWhenItsNumberIsFoundLater() {
        val source = source(listOf("imdb"), 1 to mapOf("imdb" to 81), 2 to mapOf("imdb" to 72))
        val served = ServerItemRef("c", "overlay-test").encode()
        fun entry(id: String) = ContinueWatchingItem(
            parentMetaId = id, parentMetaType = "movie", videoId = id, title = id, subtitle = "", imageUrl = null,
            resumePositionMs = 0, durationMs = 0, progressFraction = 0f,
        )
        compose.setContent {
            Cards(source) {
                Row {
                    listOf("tt1", served).forEach { id -> Box(Modifier.size(130.dp, 195.dp)) { PosterScoresOverlay(entry(id), null) } }
                }
            }
        }
        fun labels() = compose.onAllNodes(SemanticsMatcher("scores") { it.scores() != null }, useUnmergedTree = true)
            .fetchSemanticsNodes().map { it.scores() }
        assertEquals(listOf<String?>("IMDb 81%"), labels())
        try {
            compose.runOnIdle { ServerTitleNumbers.app.see(mapOf(served to TrackingExternalIds(imdb = "tt2"))) }
            compose.waitForIdle()
            assertEquals(listOf<String?>("IMDb 81%", "IMDb 72%"), labels())
        } finally {
            ServerTitleNumbers.app.wipe()
        }
    }

    @Test
    fun aCardReusedForAnotherTitleShowsThatTitlesScoresAtOnce() {
        val source = source(listOf("trakt"), 1 to mapOf("trakt" to 11), 2 to mapOf("trakt" to 22))
        var id by mutableIntStateOf(1)
        compose.setContent { Cards(source) { HomePosterCard(film(id), onClick = {}) } }
        for ((next, expected) in listOf(1 to "Trakt 11%", 2 to "Trakt 22%", 3 to null, 1 to "Trakt 11%")) {
            compose.runOnIdle { id = next }
            assertEquals(expected, cards()["T$next"])
        }
    }

    @Test
    fun withoutOurOwnLabelsNothingIsDrawnOrAsked() {
        val source = source(null, 1 to mapOf("trakt" to 11))
        var poster by mutableStateOf<String?>(null)
        compose.setContent { Cards(source) { HomePosterCard(film(1, poster), onClick = {}, listScore = ListScore("trakt", 9)) } }
        compose.waitForIdle()
        Thread.sleep(200)
        assertEquals(0, source.wants.get())
        assertEquals(null, cards()["T1"])

        source.sites.value = listOf("trakt")
        compose.waitUntil(5_000) { source.wants.get() == 1 }
        assertEquals("Trakt 9%", cards()["T1"])
        // Recomposing asks nothing again, and a new session does.
        source.state.value = source.state.value.copy(
            lists = mapOf(MdbListScoresStore.FilterBar() to MdbListListState(isLoading = true, failed = emptySet())),
        )
        compose.waitForIdle()
        Thread.sleep(200)
        assertEquals(1, source.wants.get())
        source.state.value = source.state.value.copy(session = 1)
        compose.waitUntil(5_000) { source.wants.get() == 2 }

        // An add-on's poster that already has scores printed on it.
        compose.runOnIdle { poster = "none://aioratings.com/none.jpg" }
        compose.waitForIdle()
        val drawn = compose.onAllNodes(isScores).fetchSemanticsNodes()
        assertTrue(drawn.isEmpty())
    }

    private val isScores = SemanticsMatcher("scores") { node -> node.scores()?.contains('%') == true }

    /** Review focus 1: a fast run through 1,000 titles, films and series mixed, on cards the grid uses again. */
    @Test
    fun aThousandTitlesScrolledFastTakeFewQuestionsAndNoCardShowsAnotherTitlesScore() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val now = 1_700_000_000_000L
            val server = MdbListTestServer { now }
            server.score = { id -> 1 + id.removePrefix("tt").toInt() % 99 }
            val store = MdbListTestDevice(scope, server, { now }).store
            val wants = AtomicInteger()
            val source = object : PosterScoresSource {
                override val sites = MutableStateFlow<List<String>?>(listOf("trakt"))
                override val state = store.state
                override suspend fun show(visible: List<MdbListTitleRef>, loadedAround: List<MdbListTitleRef>): Nothing {
                    wants.incrementAndGet()
                    store.show(visible, loadedAround)
                }
            }
            val titles = (1..1_000).map { film(it).copy(type = if (it % 3 == 0) "series" else "movie") }
            val around = PosterScoresList.of(titles)
            compose.setContent {
                Cards(source) {
                    LazyVerticalGrid(GridCells.FixedSize(150.dp), Modifier.size(1000.dp, 700.dp).testTag("grid")) {
                        items(titles, key = { it.id }, contentType = { "poster" }) {
                            HomePosterCard(it, onClick = {}, scoresAround = around)
                        }
                    }
                }
            }
            fun check(allShown: Boolean) {
                val cards = cards()
                assertTrue(cards.size >= 12, "only ${cards.size} cards")
                cards.forEach { (title, shown) ->
                    val expected = "Trakt ${server.score(title.drop(1))}%"
                    assertTrue(shown == expected || (shown == null && !allShown), "$title shows $shown")
                }
            }
            for (index in 0 until 1_000 step 18) {
                compose.onNodeWithTag("grid").performScrollToIndex(index)
                compose.waitForIdle()
                check(allShown = false)
                Thread.sleep(25)
            }
            compose.waitUntil(timeoutMillis = 20_000) { store.scores.value.size == 1_000 || cards().values.all { it != null } }
            check(allShown = true)
            compose.onNodeWithTag("grid").performScrollToIndex(0)
            compose.waitUntil(timeoutMillis = 20_000) { cards().values.all { it != null } }
            check(allShown = true)

            val asked = server.questions.flatMap { question -> question.ids.map { question.kind to it } }
            println("1,000 titles: ${wants.get()} posters came up, ${server.questions.size} questions for ${asked.size} titles")
            assertEquals(asked.size, asked.toSet().size, "a title was asked twice")
            assertTrue(server.questions.size <= 10, "${server.questions.size} questions")
        } finally {
            scope.cancel()
        }
    }

    /** What a screen reader says for a poster with a picture: its name, then the scores. */
    @Test
    fun everyKindOfPosterNamesTheTitleAndItsScores() {
        val poster = showPicture(testPoster(light = true))
        val source = source(listOf("imdb", "trakt"), 1 to mapOf("imdb" to 81, "trakt" to 77))
        val continued = ContinueWatchingItem(
            parentMetaId = "tt1", parentMetaType = "movie", videoId = "tt1", title = "T1", subtitle = "", imageUrl = poster,
            poster = poster, resumePositionMs = 60_000, durationMs = 6_000_000, progressFraction = 0.5f,
        )
        compose.setContent {
            Cards(source) {
                Column {
                    HomePosterCard(film(1, poster), onClick = {})
                    PosterGridRow(listOf(film(1, poster)), columns = 3, scoresAround = PosterScoresList.Empty, onPosterClick = {})
                    HomeContinueWatchingSection(listOf(continued), ContinueWatchingSectionStyle.Poster, WatchProgressSource.NUVIO_SYNC, onItemClick = {})
                    HomeContinueWatchingSection(listOf(continued), ContinueWatchingSectionStyle.Wide, WatchProgressSource.NUVIO_SYNC, onItemClick = {})
                }
            }
        }
        val spoken = compose.onAllNodes(isScores).fetchSemanticsNodes()
        assertEquals(List(3) { "T1, IMDb 81%, Trakt 77%" } + "IMDb 81%, Trakt 77%", spoken.map { it.scores() })
        // The wide card has its title as text.
        assertEquals("T1", spoken.last().title())
    }

    @Test
    fun labelsChangeNeitherTheCardNorThePictureAboveThem() {
        val poster = showPicture(testPoster(light = true))
        val source = source(null, 1 to mapOf("imdb" to 81, "tmdb" to 72, "trakt" to 77))
        lateinit var view: View
        compose.setContent {
            view = LocalView.current
            Cards(source) { HomePosterCard(film(1, poster), onClick = {}) }
        }
        fun drawn() = compose.runOnIdle { view.toBitmap() }
        compose.waitUntil(10_000) { Color.red(drawn().getPixel(60, 40)) > 200 }
        val without = drawn()
        source.sites.value = listOf("imdb", "tmdb", "trakt")
        compose.waitForIdle()
        val with = drawn()
        val changed = (0 until with.height).filter { y -> (0 until with.width).any { x -> with.getPixel(x, y) != without.getPixel(x, y) } }
        assertTrue(changed.isNotEmpty(), "no labels")
        val pictureHeight = DefaultPosterCardWidthDp / 0.675f
        assertTrue(changed.first() > pictureHeight - 32, "changed from ${changed.first()}")
        assertTrue(changed.last() < pictureHeight, "changed to ${changed.last()}")
    }
}
