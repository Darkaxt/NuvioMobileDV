package com.nuvio.tv.ui.screens.catalog

import com.nuvio.tv.data.mdblist.ListScore
import com.nuvio.tv.domain.model.CATALOG_AUTO_LOAD_BUDGET
import com.nuvio.tv.domain.model.CatalogFilter
import com.nuvio.tv.domain.model.CatalogFilterResult
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.CatalogSort
import com.nuvio.tv.domain.model.CatalogTitleFacts
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.applyCatalogFilter
import com.nuvio.tv.domain.model.filterKey
import com.nuvio.tv.domain.model.mergeCatalogPage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class CatalogFilterFailure { PAGE, SCORES }

data class CatalogFilterLoad(
    val row: CatalogRow,
    val result: CatalogFilterResult,
    val isLoading: Boolean,
    /** Stopped after [CATALOG_AUTO_LOAD_BUDGET] titles without user action; more can be checked. */
    val isPaused: Boolean = false,
    val failure: CatalogFilterFailure? = null,
    /** The number each title was sorted or filtered with, for its poster. */
    val listScores: Map<String, ListScore> = emptyMap(),
) {
    val isComplete: Boolean
        get() = !row.hasMore && result.pending.isEmpty() && !isLoading && failure == null
}

/** What a filter is applied with; every change to it starts over. */
internal data class CatalogFilterRequest(
    /** The list as already loaded, or an empty one when the add-on filters by genre. */
    val seed: CatalogRow,
    /** Without the genre when the add-on filters by it. */
    val filter: CatalogFilter,
    val canLoadFacts: (MetaPreview) -> Boolean,
    val isVisible: (MetaPreview) -> Boolean = { true },
    /** The site behind the list's own numbers. */
    val listOrigin: String? = null,
)

/**
 * Loads pages of one list until enough titles match, separately from the rows on the home screen.
 * [scope] must run its coroutines one at a time.
 */
internal class CatalogFilterLoader(
    private val scope: CoroutineScope,
    /** The page after the given row, or null when it failed. */
    private val loadPage: suspend (CatalogRow) -> CatalogRow?,
    /** The facts of at least one of the titles; those without any are asked about again. Throws when there are none. */
    private val loadFacts: suspend (List<MetaPreview>) -> Map<String, CatalogTitleFacts>,
    /** The next [loadFacts] may ask again about titles that failed. */
    private val retryFacts: () -> Unit = {},
) {
    private val _state = MutableStateFlow<CatalogFilterLoad?>(null)
    val state: StateFlow<CatalogFilterLoad?> = _state.asStateFlow()

    private var request: CatalogFilterRequest? = null
    private var isWatched: (MetaPreview) -> Boolean = { false }
    private var row: CatalogRow? = null
    private var facts: Map<String, CatalogTitleFacts> = emptyMap()
    private var wanted = INITIAL_MATCHES
    private var checkedAtUserAction = 0
    private var job: Job? = null

    fun start(newRequest: CatalogFilterRequest) {
        scope.launch {
            job?.cancel()
            // Another filter or sort over the same list keeps the pages loaded so far.
            val loaded = row?.takeIf { request?.seed == newRequest.seed } ?: newRequest.seed
            request = newRequest
            row = loaded
            wanted = INITIAL_MATCHES
            checkedAtUserAction = loaded.items.size
            fill()
        }
    }

    fun setWatched(newIsWatched: (MetaPreview) -> Boolean) {
        scope.launch {
            isWatched = newIsWatched
            val current = _state.value ?: return@launch
            val result = evaluate() ?: return@launch
            _state.value = current.copy(result = result, listScores = listScores(result))
            // Hiding watched titles can empty a page that was full.
            if (current.failure == null && !current.isPaused) fill()
        }
    }

    /** The user got close to the end, or asked for more: at least [matches] are wanted now. */
    fun want(matches: Int) {
        scope.launch {
            wanted = maxOf(wanted, matches)
            checkedAtUserAction = row?.items?.size ?: return@launch
            if (_state.value?.failure == null) fill()
        }
    }

    fun checkMore() = want((_state.value?.result?.items?.size ?: 0) + INITIAL_MATCHES)

    fun retry() {
        scope.launch {
            val current = _state.value ?: return@launch
            if (current.failure == CatalogFilterFailure.SCORES) retryFacts()
            _state.value = current.copy(failure = null)
            checkedAtUserAction = row?.items?.size ?: 0
            fill()
        }
    }

    private fun evaluate(): CatalogFilterResult? {
        val request = request ?: return null
        return applyCatalogFilter(
            items = row?.items.orEmpty().filter(request.isVisible),
            filter = request.filter,
            facts = facts,
            canLoadFacts = request.canLoadFacts,
            isWatched = isWatched,
        )
    }

    private fun listScores(result: CatalogFilterResult): Map<String, ListScore> =
        request?.let { catalogListScores(result.items, it.filter, facts, it.listOrigin) }.orEmpty()

    private fun fill() {
        if (job?.isActive == true) return
        job = scope.launch {
            while (true) {
                val request = request ?: return@launch
                val current = row ?: return@launch
                val result = evaluate() ?: return@launch
                val state = CatalogFilterLoad(row = current, result = result, isLoading = true, listScores = listScores(result))
                if (result.pending.isNotEmpty()) {
                    _state.value = state
                    val loaded = try {
                        loadFacts(result.pending)
                    } catch (_: Exception) {
                        // Also a changed MDBList account, which arrives as a cancellation of the request only.
                        ensureActive()
                        _state.value = state.copy(isLoading = false, failure = CatalogFilterFailure.SCORES)
                        return@launch
                    }
                    if (loaded.isEmpty()) {
                        _state.value = state.copy(isLoading = false, failure = CatalogFilterFailure.SCORES)
                        return@launch
                    }
                    // What was shown with a number keeps it until the page is opened anew.
                    facts = loaded + facts
                    continue
                }
                val hasEnough = request.filter.sort == CatalogSort.DEFAULT && result.items.size >= wanted
                if (!current.hasMore || hasEnough) {
                    _state.value = state.copy(isLoading = false)
                    return@launch
                }
                if (current.items.size - checkedAtUserAction >= CATALOG_AUTO_LOAD_BUDGET) {
                    _state.value = state.copy(isLoading = false, isPaused = true)
                    return@launch
                }
                _state.value = state
                val page = loadPage(current)
                if (page == null) {
                    _state.value = state.copy(isLoading = false, failure = CatalogFilterFailure.PAGE)
                    return@launch
                }
                row = current.mergeCatalogPage(page)
            }
        }
    }

    private companion object {
        /** About six rows of posters. */
        const val INITIAL_MATCHES = 40
    }
}
