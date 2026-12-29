package com.nuvio.tv.ui.screens.home

import com.nuvio.tv.core.poster.CustomPosterScreen
import com.nuvio.tv.core.poster.CustomPosterUrlResolver
import com.nuvio.tv.core.poster.RpdbImdbIds
import com.nuvio.tv.core.poster.patternForScreen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal fun launchRpdbContinueWatchingObserver(
    scope: CoroutineScope,
    uiState: StateFlow<HomeUiState>,
    mutableUiState: MutableStateFlow<HomeUiState>,
    rpdbImdbIds: RpdbImdbIds
) {
    scope.launch {
        uiState
            .map { state ->
                val pattern = patternForScreen(
                    state.customPosterUrlPattern,
                    CustomPosterScreen.CONTINUE_WATCHING,
                    state.customPosterEnabledScreens
                )
                if (!state.continueWatchingEnabled || !CustomPosterUrlResolver.isRpdbPattern(pattern)) {
                    emptyList()
                } else {
                    (state.continueWatchingItems + state.upcomingItems).mapNotNull { item ->
                        when (item) {
                            is ContinueWatchingItem.InProgress -> CustomPosterUrlResolver.tmdbTitle(
                                metaId = item.progress.contentId,
                                type = if (item.progress.contentType.equals("movie", ignoreCase = true)) "movie" else "series"
                            )
                            is ContinueWatchingItem.NextUp -> CustomPosterUrlResolver.tmdbTitle(
                                metaId = item.info.contentId,
                                type = if (item.info.contentType.equals("movie", ignoreCase = true)) "movie" else "series"
                            )
                        }
                    }
                }
            }
            .distinctUntilChanged()
            .collectLatest { titles ->
                if (titles.isEmpty()) return@collectLatest
                rpdbImdbIds.resolveInBackground(titles) { resolved ->
                    mutableUiState.update { current ->
                        val merged = current.rpdbImdbIds + resolved
                        if (merged == current.rpdbImdbIds) current else current.copy(rpdbImdbIds = merged)
                    }
                }
            }
    }
}
