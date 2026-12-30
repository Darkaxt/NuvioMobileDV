package com.nuvio.tv.ui.screens.catalog

import com.nuvio.tv.data.mdblist.ListScore
import com.nuvio.tv.domain.model.CATALOG_AUTO_LOAD_BUDGET
import com.nuvio.tv.domain.model.CatalogFilter
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.CatalogSort
import com.nuvio.tv.domain.model.CatalogTitleFacts
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.domain.model.filterKey
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CatalogFilterLoaderTest {
    private var pages = 0
    private var failsPages = false
    private val factRequests = mutableListOf<Int>()
    private var failsFacts = false
    private var factRetries = 0
    private var cancelsFacts = false
    private var unanswered = emptySet<String>()

    @Test
    fun `pages load until the screen is full and again near the end`() = runTest {
        val loader = loader()
        loader.start(request(CatalogFilter(genre = "Rare")))
        runCurrent()
        assertEquals(40, loader.load.result.items.size)
        assertFalse(loader.load.isLoading || loader.load.isPaused)

        val before = loader.load.row.items.size
        loader.checkMore()
        runCurrent()
        assertTrue(loader.load.row.items.size > before)
        assertEquals(80, loader.load.result.items.size)
    }

    @Test
    fun `a filter without matches pauses and goes on when asked`() = runTest {
        val loader = loader()
        loader.start(request(CatalogFilter(genre = "None")))
        runCurrent()
        assertTrue(loader.load.isPaused)
        assertEquals(20 + CATALOG_AUTO_LOAD_BUDGET, loader.load.row.items.size)
        loader.checkMore()
        runCurrent()
        assertEquals(20 + 2 * CATALOG_AUTO_LOAD_BUDGET, loader.load.row.items.size)
    }

    @Test
    fun `a sort looks at the whole list`() = runTest {
        val loader = loader(lastPage = 10)
        loader.start(request(CatalogFilter(sort = CatalogSort.NEWEST)))
        runCurrent()
        assertTrue(loader.load.isComplete)
        assertEquals("tt200", loader.load.result.items.first().id)
    }

    @Test
    fun `a failed page is kept apart from the end of the list and can be retried`() = runTest {
        failsPages = true
        val loader = loader()
        loader.start(request(CatalogFilter(genre = "Rare")))
        runCurrent()
        assertEquals(CatalogFilterFailure.PAGE, loader.load.failure)
        assertFalse(loader.load.isComplete)
        val requests = pages
        loader.checkMore()
        runCurrent()
        assertEquals(requests, pages)

        failsPages = false
        loader.retry()
        runCurrent()
        assertNull(loader.load.failure)
        assertEquals(0, factRetries)
        // The request made meanwhile still counts: 40 more than the two titles shown then.
        assertEquals(42, loader.load.result.items.size)
    }

    @Test
    fun `scores are asked once per title and a failure stops`() = runTest {
        failsFacts = true
        val loader = loader(lastPage = 2)
        val filter = CatalogFilter(scoreSource = "trakt", minScore = 80)
        loader.start(request(filter))
        runCurrent()
        assertEquals(CatalogFilterFailure.SCORES, loader.load.failure)
        assertEquals(0, factRetries)

        failsFacts = false
        factRequests.clear()
        loader.retry()
        runCurrent()
        assertEquals(1, factRetries)
        assertEquals(listOf(20, 20, 20), factRequests)
        assertEquals(30, loader.load.result.items.size)
        assertEquals(0, loader.load.result.missingDataCount)

        loader.start(request(filter))
        runCurrent()
        assertEquals(3, factRequests.size)
    }

    @Test
    fun `titles left out of an answer are asked about again, and no answer at all is a failure`() = runTest {
        unanswered = setOf("tt1", "tt2")
        val loader = loader(lastPage = 0)
        loader.start(request(CatalogFilter(scoreSource = "trakt", minScore = 80)).let { it.copy(seed = it.seed.copy(hasMore = false)) })
        runCurrent()
        assertEquals(listOf(20, 2), factRequests)
        assertEquals(10, loader.load.result.items.size)

        unanswered = (0 until 20).map { "tt$it" }.toSet()
        val other = loader(lastPage = 0)
        other.start(request(CatalogFilter(scoreSource = "trakt", minScore = 80)))
        runCurrent()
        assertEquals(CatalogFilterFailure.SCORES, other.load.failure)
    }

    @Test
    fun `each title keeps the number the list was filtered with`() = runTest {
        val loader = loader(lastPage = 2)
        loader.start(request(CatalogFilter(scoreSource = "trakt", minScore = 80)))
        runCurrent()
        val shown = loader.load.result.items
        assertEquals(shown.map { it.filterKey }.toSet(), loader.load.listScores.keys)
        assertEquals(setOf(ListScore("trakt", 90)), loader.load.listScores.values.toSet())

        // The list's own numbers are only a site's when the list says so.
        loader.start(request(CatalogFilter(minScore = 50)))
        runCurrent()
        assertEquals(setOf(ListScore(null, 80)), loader.load.listScores.values.toSet())
        loader.start(request(CatalogFilter(minScore = 50)).copy(listOrigin = "tmdb"))
        runCurrent()
        assertEquals(setOf(ListScore("tmdb", 80)), loader.load.listScores.values.toSet())
        loader.start(request(CatalogFilter()))
        runCurrent()
        assertTrue(loader.load.listScores.isEmpty())
    }

    @Test
    fun `another filter over the same list keeps the pages, another list does not`() = runTest {
        val loader = loader()
        loader.start(request(CatalogFilter(genre = "None")))
        runCurrent()
        val requests = pages
        loader.start(request(CatalogFilter()))
        runCurrent()
        assertEquals(20 + CATALOG_AUTO_LOAD_BUDGET, loader.load.row.items.size)
        assertEquals(requests, pages)
        assertFalse(loader.load.isPaused)

        loader.start(request(CatalogFilter()).copy(seed = page(0, 1_000).copy(items = emptyList(), currentPage = -1, nextSkip = 0)))
        runCurrent()
        assertEquals(40, loader.load.row.items.size)
    }

    @Test
    fun `watched titles that arrive late are replaced by more pages`() = runTest {
        val loader = loader()
        loader.start(request(CatalogFilter(hideWatched = true)))
        runCurrent()
        assertEquals(40, loader.load.row.items.size)
        loader.setWatched { it.id.removePrefix("tt").toInt() < 40 }
        runCurrent()
        assertEquals("tt40", loader.load.result.items.first().id)
        assertEquals(40, loader.load.result.items.size)
    }

    @Test
    fun `an account change during a score request ends in Retry, not in a spinner`() = runTest {
        cancelsFacts = true
        val loader = loader()
        loader.start(request(CatalogFilter(scoreSource = "trakt", minScore = 80)))
        runCurrent()
        assertEquals(CatalogFilterFailure.SCORES, loader.load.failure)
        assertFalse(loader.load.isLoading)
    }

    private val CatalogFilterLoader.load get() = requireNotNull(state.value)

    private fun TestScope.loader(lastPage: Int = 1_000) = CatalogFilterLoader(
        scope = backgroundScope,
        loadPage = { row ->
            pages++
            if (failsPages) null else page(row.currentPage + 1, lastPage)
        },
        loadFacts = { items ->
            factRequests += items.size
            if (failsFacts) throw IOException("quota")
            if (cancelsFacts) throw CancellationException("MDBList account changed")
            val answered = items.filter { it.id !in unanswered }
            unanswered = emptySet()
            answered.associate { it.filterKey to CatalogTitleFacts(mapOf("trakt" to if (it.id.last() in '0'..'4') 90 else 70)) }
        },
        retryFacts = { factRetries++ }
    )

    private fun request(filter: CatalogFilter) =
        CatalogFilterRequest(seed = page(0, 1_000), filter = filter, canLoadFacts = { true })

    private fun page(index: Int, lastPage: Int) = CatalogRow(
        addonId = "org.example",
        addonName = "Example",
        addonBaseUrl = "https://example.org",
        catalogId = "list",
        catalogName = "List",
        type = ContentType.SERIES,
        items = (index * 20 until index * 20 + 20).map { title(it) },
        hasMore = index < lastPage,
        currentPage = index,
        supportsSkip = true,
        skipStep = 20,
        nextSkip = (index + 1) * 20
    )

    private fun title(number: Int) = MetaPreview(
        id = "tt$number",
        type = ContentType.SERIES,
        name = "Title $number",
        poster = null,
        posterShape = PosterShape.POSTER,
        background = null,
        logo = null,
        description = null,
        releaseInfo = "${1900 + number / 20}",
        imdbRating = 8f,
        genres = if (number % 10 == 0) listOf("Rare") else emptyList()
    )
}
