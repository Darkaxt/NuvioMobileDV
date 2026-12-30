@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.catalog

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.CATALOG_SCORE_STEPS
import com.nuvio.tv.domain.model.CatalogAgeFilter
import com.nuvio.tv.domain.model.CatalogFilter
import com.nuvio.tv.domain.model.CatalogSort
import com.nuvio.tv.domain.model.catalogYearOptions
import com.nuvio.tv.ui.screens.search.DiscoverDropdownPicker
import com.nuvio.tv.ui.screens.search.DiscoverOption
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.localizedGenreLabel
import java.time.LocalDate

/** One row of pickers that scrolls sideways with the focus. [entryFocus] is the first picker. */
@Composable
internal fun CatalogFilterBar(
    state: CatalogBrowseUiState,
    entryFocus: FocusRequester,
    onFilterChange: (CatalogFilter) -> Unit,
    modifier: Modifier = Modifier
) {
    val filter = state.filter
    Column(modifier = modifier.padding(top = NuvioTheme.spacing.md)) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = NuvioTheme.spacing.xxxl),
            horizontalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // First, because it is always there: the genre picker can appear later.
            FilterPicker(
                tag = "sort",
                title = stringResource(R.string.catalog_filter_sort),
                selected = filter.sort.name,
                options = CatalogSort.entries.map { DiscoverOption(sortLabel(it), it.name) },
                onSelect = { onFilterChange(filter.copy(sort = CatalogSort.valueOf(it))) },
                highlighted = filter.sort != CatalogSort.DEFAULT,
                modifier = Modifier
                    .focusRequester(entryFocus)
                    .focusProperties { left = FocusRequester.Cancel }
            )
            if (state.genres.isNotEmpty()) {
                val offersAll = !state.genreRequired && (state.selectedGenre == null || filter.genre != null)
                FilterPicker(
                    tag = "genre",
                    title = stringResource(R.string.discover_filter_genre),
                    selected = state.selectedGenre.orEmpty(),
                    options = buildList {
                        if (offersAll) add(DiscoverOption(stringResource(R.string.catalog_filter_all_genres), ""))
                        // Some add-ons declare their own "All"; next to ours it would be there twice.
                        state.genres
                            .filterNot { offersAll && it.equals("All", ignoreCase = true) }
                            .forEach { add(DiscoverOption(localizedGenreLabel(it), it)) }
                    },
                    onSelect = { onFilterChange(filter.copy(genre = it.ifEmpty { null })) },
                    highlighted = filter.genre != null
                )
            }
            FilterPicker(
                tag = "min_score",
                title = stringResource(R.string.catalog_filter_min_score),
                selected = filter.minScore?.toString().orEmpty(),
                options = listOf(DiscoverOption(stringResource(R.string.catalog_filter_min_score_any), "")) +
                    CATALOG_SCORE_STEPS.map {
                        DiscoverOption(stringResource(R.string.catalog_filter_min_score_value, it), it.toString())
                    },
                onSelect = { onFilterChange(filter.copy(minScore = it.toIntOrNull())) },
                highlighted = filter.minScore != null
            )
            if (state.scoreSources.size > 1) {
                FilterPicker(
                    tag = "score_source",
                    title = stringResource(R.string.catalog_filter_score_source),
                    selected = filter.scoreSource,
                    options = state.scoreSources.map { DiscoverOption(scoreSourceLabel(it), it) },
                    onSelect = { onFilterChange(filter.copy(scoreSource = it)) },
                    highlighted = filter.needsScore
                )
            }
            val years = remember { catalogYearOptions(LocalDate.now().year).map { DiscoverOption(it.toString(), it.toString()) } }
            val yearOptions = listOf(DiscoverOption(stringResource(R.string.catalog_filter_any_year), "")) + years
            FilterPicker(
                tag = "from_year",
                title = stringResource(R.string.catalog_filter_from_year),
                selected = filter.yearFrom?.toString().orEmpty(),
                options = yearOptions,
                onSelect = { onFilterChange(filter.withYearFrom(it.toIntOrNull())) },
                highlighted = filter.yearFrom != null
            )
            FilterPicker(
                tag = "to_year",
                title = stringResource(R.string.catalog_filter_to_year),
                selected = filter.yearTo?.toString().orEmpty(),
                options = yearOptions,
                onSelect = { onFilterChange(filter.withYearTo(it.toIntOrNull())) },
                highlighted = filter.yearTo != null
            )
            FilterPicker(
                tag = "age",
                title = stringResource(R.string.catalog_filter_age),
                selected = filter.age.name,
                options = CatalogAgeFilter.entries.map { DiscoverOption(ageLabel(it), it.name) },
                onSelect = { onFilterChange(filter.copy(age = CatalogAgeFilter.valueOf(it))) },
                highlighted = filter.age != CatalogAgeFilter.ANY
            )
            FilterPicker(
                tag = "watched",
                title = stringResource(R.string.catalog_filter_watched),
                selected = filter.hideWatched.toString(),
                options = listOf(
                    DiscoverOption(stringResource(R.string.catalog_filter_watched_show), "false"),
                    DiscoverOption(stringResource(R.string.catalog_filter_watched_hide), "true")
                ),
                onSelect = { onFilterChange(filter.copy(hideWatched = it.toBoolean())) },
                highlighted = filter.hideWatched
            )
            // Always there: a button that vanished when pressed would drop the focus.
            CatalogActionCard(
                label = stringResource(R.string.catalog_filter_reset),
                onClick = { if (filter != CatalogFilter()) onFilterChange(CatalogFilter()) },
                modifier = Modifier
                    .testTag("filter_reset")
                    .focusProperties { right = FocusRequester.Cancel }
            )
        }
        if (state.filtersLocally && state.load != null) {
            Text(
                text = statusText(state.load),
                style = MaterialTheme.typography.bodySmall,
                color = NuvioTheme.colors.TextSecondary,
                modifier = Modifier.padding(horizontal = NuvioTheme.spacing.xxxl, vertical = NuvioTheme.spacing.sm)
            )
        }
    }
}

@Composable
private fun FilterPicker(
    tag: String,
    title: String,
    selected: String,
    options: List<DiscoverOption>,
    onSelect: (String) -> Unit,
    highlighted: Boolean,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    DiscoverDropdownPicker(
        modifier = modifier.testTag("filter_$tag").width(172.dp),
        title = title,
        value = options.firstOrNull { it.value == selected }?.label ?: selected,
        selectedValue = selected,
        expanded = expanded,
        options = options,
        onExpandedChange = { expanded = it },
        onSelect = {
            expanded = false
            onSelect(it.value)
        },
        highlighted = highlighted
    )
}

@Composable
internal fun CatalogActionCard(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(14.dp)
    Card(
        onClick = onClick,
        modifier = modifier,
        shape = CardDefaults.shape(shape),
        colors = CardDefaults.colors(
            containerColor = NuvioTheme.colors.BackgroundCard,
            focusedContainerColor = NuvioTheme.colors.FocusBackground
        ),
        border = CardDefaults.border(
            border = Border(BorderStroke(NuvioTheme.spacing.hairline, NuvioTheme.colors.Border), shape = shape),
            focusedBorder = Border(NuvioTheme.focusRing.border(NuvioTheme.spacing.xxs), shape = shape)
        ),
        scale = CardDefaults.scale(focusedScale = 1f, pressedScale = 1f)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            color = NuvioTheme.colors.TextPrimary,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp)
        )
    }
}

@Composable
private fun statusText(load: CatalogFilterLoad): String {
    val matches = stringResource(
        if (load.isComplete) R.string.catalog_filter_status_complete else R.string.catalog_filter_status,
        load.result.items.size,
        load.result.checkedCount
    )
    if (load.result.missingDataCount == 0) return matches
    return matches + " · " + stringResource(R.string.catalog_filter_status_missing, load.result.missingDataCount)
}

@Composable
private fun ageLabel(age: CatalogAgeFilter): String =
    when (age) {
        CatalogAgeFilter.ANY -> stringResource(R.string.catalog_filter_age_any)
        CatalogAgeFilter.ADULTS -> stringResource(R.string.catalog_filter_age_adults)
        else -> stringResource(R.string.catalog_filter_age_up_to, age.ages.last)
    }

@Composable
private fun sortLabel(sort: CatalogSort): String =
    stringResource(
        when (sort) {
            CatalogSort.DEFAULT -> R.string.catalog_filter_sort_default
            CatalogSort.SCORE -> R.string.catalog_filter_sort_score
            CatalogSort.NEWEST -> R.string.catalog_filter_sort_newest
            CatalogSort.OLDEST -> R.string.catalog_filter_sort_oldest
            CatalogSort.TITLE -> R.string.catalog_filter_sort_title
        }
    )

@Composable
internal fun scoreSourceLabel(source: String): String =
    when (source) {
        "imdb" -> "IMDb"
        "tmdb" -> "TMDB"
        "tomatoes" -> "Rotten Tomatoes"
        "metacritic" -> "Metacritic"
        "trakt" -> "Trakt"
        "letterboxd" -> "Letterboxd"
        "mal" -> "MyAnimeList"
        "audience" -> stringResource(R.string.catalog_filter_score_source_audience)
        else -> stringResource(R.string.catalog_filter_score_source_list)
    }
