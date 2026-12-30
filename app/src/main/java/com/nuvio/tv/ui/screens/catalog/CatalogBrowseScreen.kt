@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.catalog

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.data.mdblist.ListScore
import com.nuvio.tv.data.mdblist.PosterScoresList
import com.nuvio.tv.domain.model.CatalogFilter
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.filterKey
import com.nuvio.tv.ui.components.GridContentCard
import com.nuvio.tv.ui.components.LoadingIndicator
import com.nuvio.tv.ui.components.LocalLandscapePosterMode
import com.nuvio.tv.ui.components.PosterCardStyle
import com.nuvio.tv.ui.components.rememberPosterScoresList
import com.nuvio.tv.ui.components.posteroptions.PosterOptionsHost
import com.nuvio.tv.ui.screens.detail.requestFocusAfterFrames
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.dpadRepeatThrottle
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

@Composable
fun CatalogBrowseScreen(
    onNavigateToDetail: (String, String, String) -> Unit,
    onBack: () -> Unit,
    viewModel: CatalogBrowseViewModel = hiltViewModel()
) {
    if (viewModel.launch == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val style = viewModel.style.collectAsStateWithLifecycle().value ?: return
    CatalogBrowseContent(
        state = state,
        posterCardStyle = PosterCardStyle(
            width = style.posterWidthDp.dp,
            height = (style.posterWidthDp * 1.5f).dp,
            cornerRadius = style.posterCornerRadiusDp.dp
        ),
        showLabels = style.showLabels,
        onFilterChange = viewModel::setFilter,
        onNearEnd = viewModel::onNearEnd,
        onRetry = viewModel::retry,
        onItemClick = { onNavigateToDetail(it.id, it.apiType, state.addonBaseUrl) },
        onItemLongPress = { viewModel.posterOptions.show(it, state.addonBaseUrl) }
    )
    val posterOptionsState by viewModel.posterOptions.state.collectAsStateWithLifecycle()
    PosterOptionsHost(
        state = posterOptionsState,
        controller = viewModel.posterOptions,
        onNavigateToDetail = onNavigateToDetail
    )
}

private enum class FocusArea { NONE, BAR, GRID, FOOTER }

private data class FocusPlace(val area: FocusArea, val key: String?, val index: Int)

/**
 * Focus rules: the first poster has focus when the page opens. Up from the first row, or Back
 * anywhere in the grid, goes to the filter bar; Back from the bar leaves the page. Focus is never
 * dropped when a focused poster or the footer disappears.
 */
@Composable
internal fun CatalogBrowseContent(
    state: CatalogBrowseUiState,
    posterCardStyle: PosterCardStyle,
    showLabels: Boolean,
    onFilterChange: (CatalogFilter) -> Unit,
    onNearEnd: () -> Unit,
    onRetry: () -> Unit,
    onItemClick: (MetaPreview) -> Unit,
    onItemLongPress: (MetaPreview) -> Unit
) {
    val load = state.load
    val items = remember(load?.result?.items) { load?.result?.items.orEmpty().distinctBy { it.filterKey } }
    val scoresAround = rememberPosterScoresList(PosterScoresList.of(items))
    val showsFooter = load == null || load.isLoading || load.isPaused || load.failure != null || items.isEmpty()

    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val barFocus = remember { FocusRequester() }
    val gridFocus = remember { FocusRequester() }
    var area by remember { mutableStateOf(FocusArea.NONE) }
    var focusedKey by rememberSaveable { mutableStateOf<String?>(null) }
    var focusedIndex by rememberSaveable { mutableIntStateOf(0) }
    // When a focused node is removed the system focuses another one by itself. So the last place the
    // user had is read while the change is composed, before anything is removed, and an early focus
    // on the bar only counts once a key was pressed.
    val before = remember(items, showsFooter) { FocusPlace(area, focusedKey, focusedIndex) }
    var hasPressedKey by remember { mutableStateOf(false) }
    // The poster that carries gridFocus.
    var entryIndex by remember { mutableIntStateOf(focusedIndex) }

    suspend fun focusPoster(index: Int) {
        entryIndex = index
        if (gridState.layoutInfo.visibleItemsInfo.none { it.index == index }) gridState.scrollToItem(index)
        gridFocus.requestFocusAfterFrames()
    }

    // Opening the page, or returning to it from a title.
    val saved = remember { FocusPlace(area, focusedKey, focusedIndex) }
    var hasOpened by remember { mutableStateOf(false) }
    LaunchedEffect(items.isNotEmpty(), load?.isLoading) {
        if (hasOpened || load == null) return@LaunchedEffect
        when {
            area == FocusArea.BAR && hasPressedKey -> hasOpened = true
            items.isNotEmpty() -> {
                hasOpened = true
                val index = items.indexOfFirst { it.filterKey == saved.key }
                focusPoster(if (index >= 0) index else saved.index.coerceIn(items.indices))
            }
            !load.isLoading -> {
                hasOpened = true
                barFocus.requestFocusAfterFrames()
            }
        }
    }

    // The focused poster or the footer went away, or the list was sorted anew.
    LaunchedEffect(items, showsFooter) {
        if (!hasOpened) return@LaunchedEffect
        when (before.area) {
            FocusArea.BAR -> gridState.requestScrollToItem(0)
            FocusArea.GRID -> if (items.none { it.filterKey == before.key }) {
                if (items.isEmpty()) barFocus.requestFocusAfterFrames() else focusPoster(before.index.coerceIn(items.indices))
            }
            FocusArea.FOOTER -> when {
                // Titles added in front of the focused footer push it below the screen.
                showsFooter -> gridState.scrollToItem(items.size)
                items.isEmpty() -> barFocus.requestFocusAfterFrames()
                else -> focusPoster(before.index.coerceIn(items.indices))
            }
            FocusArea.NONE -> Unit
        }
    }

    val isInList = area == FocusArea.GRID || area == FocusArea.FOOTER
    NearEndEffect(gridState, isInList, onNearEnd)
    BackHandler(enabled = isInList) {
        scope.launch { barFocus.requestFocusAfterFrames(frames = 0) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = NuvioTheme.spacing.xl)
            .onPreviewKeyEvent {
                hasPressedKey = true
                false
            }
    ) {
        BrowseTitle(state.title)
        CatalogFilterBar(
            state = state,
            entryFocus = barFocus,
            onFilterChange = onFilterChange,
            modifier = Modifier.onFocusChanged { if (it.hasFocus) area = FocusArea.BAR }
        )
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Adaptive(
                minSize = if (LocalLandscapePosterMode.current) posterCardStyle.height else posterCardStyle.width
            ),
            modifier = Modifier.fillMaxSize().testTag("catalog_grid").dpadRepeatThrottle(),
            contentPadding = PaddingValues(
                start = NuvioTheme.spacing.xxxl,
                end = NuvioTheme.spacing.xxxl,
                top = NuvioTheme.spacing.md,
                bottom = NuvioTheme.spacing.xxl
            ),
            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md),
            verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.lg)
        ) {
            itemsIndexed(items, key = { _, item -> item.filterKey }) { index, item ->
                BrowsePoster(
                    item = item,
                    index = index,
                    style = posterCardStyle,
                    showLabel = showLabels,
                    isWatched = state.isWatched(item),
                    scoresAround = scoresAround,
                    listScore = load?.listScores?.get(item.filterKey),
                    focusRequester = gridFocus.takeIf { index == entryIndex },
                    onFocused = {
                        area = FocusArea.GRID
                        focusedKey = item.filterKey
                        focusedIndex = index
                    },
                    onClick = { onItemClick(item) },
                    onLongPress = { onItemLongPress(item) }
                )
            }
            if (showsFooter) {
                item(key = "footer", span = { GridItemSpan(maxLineSpan) }) {
                    CatalogBrowseFooter(
                        load = load,
                        hasItems = items.isNotEmpty(),
                        onCheckMore = onNearEnd,
                        onRetry = onRetry,
                        modifier = Modifier.testTag("catalog_footer").onFocusChanged {
                            if (it.hasFocus) {
                                area = FocusArea.FOOTER
                                focusedIndex = items.size
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun BrowseTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.headlineMedium,
        color = NuvioTheme.colors.TextPrimary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(horizontal = NuvioTheme.spacing.xxxl)
    )
}

@Composable
private fun BrowsePoster(
    item: MetaPreview,
    index: Int,
    style: PosterCardStyle,
    showLabel: Boolean,
    isWatched: Boolean,
    scoresAround: PosterScoresList,
    listScore: ListScore?,
    focusRequester: FocusRequester?,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    onLongPress: () -> Unit
) {
    Box(Modifier.testTag("poster_$index")) {
        GridContentCard(
            item = item,
            posterCardStyle = style,
            showLabel = showLabel,
            isWatched = isWatched,
            scoresAround = scoresAround,
            listScore = listScore,
            focusRequester = focusRequester,
            onFocused = onFocused,
            onClick = onClick,
            onLongPress = onLongPress
        )
    }
}

/** The last item of the grid in every state: progress, a failure, or the offer to check more. */
@Composable
private fun CatalogBrowseFooter(
    load: CatalogFilterLoad?,
    hasItems: Boolean,
    onCheckMore: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val failure = load?.failure
    val isLoading = load == null || load.isLoading
    Column(
        modifier = modifier.fillMaxWidth().padding(vertical = NuvioTheme.spacing.md),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
    ) {
        val message = when {
            failure == CatalogFilterFailure.PAGE -> stringResource(R.string.catalog_filter_page_failed)
            failure == CatalogFilterFailure.SCORES -> stringResource(R.string.catalog_filter_scores_failed)
            !hasItems && !isLoading -> stringResource(R.string.catalog_filter_empty_message)
            else -> null
        }
        if (message != null) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyLarge,
                color = NuvioTheme.colors.TextSecondary,
                textAlign = TextAlign.Center
            )
        }
        if (isLoading) LoadingIndicator()
        // One button that changes its text: a button swapped for another one would drop the focus.
        val label = when {
            failure != null -> R.string.action_retry
            load?.isPaused == true -> R.string.catalog_filter_check_more
            isLoading -> R.string.catalog_filter_loading
            else -> null
        }
        if (label != null) {
            CatalogActionCard(
                label = stringResource(label),
                onClick = {
                    when {
                        failure != null -> onRetry()
                        load?.isPaused == true -> onCheckMore()
                    }
                }
            )
        }
    }
}

/** Asks for more once whenever the user gets close to the end of the list. */
@Composable
private fun NearEndEffect(gridState: LazyGridState, isInList: Boolean, onNearEnd: () -> Unit) {
    val latestIsInList by rememberUpdatedState(isInList)
    val latestOnNearEnd by rememberUpdatedState(onNearEnd)
    LaunchedEffect(gridState) {
        snapshotFlow { latestIsInList && gridState.isNearEnd() }
            .distinctUntilChanged()
            .collect { if (it) latestOnNearEnd() }
    }
}

private fun LazyGridState.isNearEnd(): Boolean {
    val layout = layoutInfo
    val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: return false
    return lastVisible >= layout.totalItemsCount - NEAR_END_ITEMS
}

private const val NEAR_END_ITEMS = 12
