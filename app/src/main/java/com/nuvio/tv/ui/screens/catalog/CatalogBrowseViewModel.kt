package com.nuvio.tv.ui.screens.catalog

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.core.network.NetworkResult
import com.nuvio.tv.core.poster.CustomPosterScreen
import com.nuvio.tv.core.poster.patternForScreen
import com.nuvio.tv.core.poster.withCustomPosterUrls
import com.nuvio.tv.core.tmdb.TmdbCollectionSourceResolver
import com.nuvio.tv.core.trakt.TraktPublicListSourceResolver
import com.nuvio.tv.core.util.isUnreleased
import com.nuvio.tv.data.local.CatalogFilterDataStore
import com.nuvio.tv.data.local.LayoutPreferenceDataStore
import com.nuvio.tv.data.local.WatchedSeriesStateHolder
import com.nuvio.tv.data.mdblist.MdbListScoresStore
import com.nuvio.tv.data.repository.MdbListTitleFactsRepository
import com.nuvio.tv.domain.model.CATALOG_SCORE_SOURCE_LIST
import com.nuvio.tv.domain.model.CatalogExtra
import com.nuvio.tv.domain.model.CatalogFilter
import com.nuvio.tv.domain.model.CatalogRow
import com.nuvio.tv.domain.model.CollectionSource
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.TmdbCollectionSource
import com.nuvio.tv.domain.model.TraktCollectionSource
import com.nuvio.tv.domain.model.catalogItemGenres
import com.nuvio.tv.domain.model.findCollectionCatalog
import com.nuvio.tv.domain.model.legacyKey
import com.nuvio.tv.domain.model.nextCatalogSkip
import com.nuvio.tv.domain.repository.AddonRepository
import com.nuvio.tv.domain.repository.CatalogRepository
import com.nuvio.tv.domain.repository.WatchProgressRepository
import com.nuvio.tv.ui.components.posteroptions.PosterOptionsController
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus

/** A list opened as a full page: what is loaded of it, and where more of it comes from. */
data class CatalogBrowseLaunch(
    val title: String,
    val row: CatalogRow,
    /** The collection source behind the row, if it is not an add-on catalog. */
    val source: CollectionSource? = null
)

/** Hands a list to its page. A row can hold hundreds of titles, too many for a navigation argument. */
object CatalogBrowseStore {
    private const val MAX_LAUNCHES = 4
    private var nextId = 1L
    private val launches = linkedMapOf<Long, CatalogBrowseLaunch>()

    @Synchronized
    fun put(launch: CatalogBrowseLaunch): Long {
        val id = nextId++
        launches[id] = launch
        while (launches.size > MAX_LAUNCHES) launches.remove(launches.keys.first())
        return id
    }

    @Synchronized
    fun get(id: Long): CatalogBrowseLaunch? = launches[id]
}

data class CatalogBrowseUiState(
    val title: String = "",
    val addonBaseUrl: String = "",
    /** The choices in effect; ones the list or the settings no longer offer are left out. */
    val filter: CatalogFilter = CatalogFilter(),
    val genres: List<String> = emptyList(),
    val genreRequired: Boolean = false,
    val selectedGenre: String? = null,
    val scoreSources: List<String> = listOf(CATALOG_SCORE_SOURCE_LIST),
    val load: CatalogFilterLoad? = null,
    /** Whether the app itself filters or sorts, not only the add-on. */
    val filtersLocally: Boolean = false,
    val watchedMovieIds: Set<String> = emptySet(),
    val watchedSeriesIds: Set<String> = emptySet()
) {
    fun isWatched(item: MetaPreview): Boolean =
        item.id in if (item.apiType.equals("movie", ignoreCase = true)) watchedMovieIds else watchedSeriesIds
}

data class CatalogBrowseStyle(
    val posterWidthDp: Int,
    val posterCornerRadiusDp: Int,
    val showLabels: Boolean
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class CatalogBrowseViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val catalogRepository: CatalogRepository,
    private val tmdbCollectionSourceResolver: TmdbCollectionSourceResolver,
    private val traktPublicListSourceResolver: TraktPublicListSourceResolver,
    private val layoutPreferenceDataStore: LayoutPreferenceDataStore,
    private val filterDataStore: CatalogFilterDataStore,
    private val titleFacts: MdbListTitleFactsRepository,
    private val rpdbImdbIds: com.nuvio.tv.core.poster.RpdbImdbIds = com.nuvio.tv.core.poster.RpdbImdbIds.disabled(),
    addonRepository: AddonRepository,
    watchProgressRepository: WatchProgressRepository,
    watchedSeriesStateHolder: WatchedSeriesStateHolder,
    val posterOptions: PosterOptionsController
) : ViewModel() {
    /** Null after the process was restarted in the background; the page then closes. */
    val launch: CatalogBrowseLaunch? =
        savedStateHandle.get<String>("launchId")?.toLongOrNull()?.let(CatalogBrowseStore::get)

    // The legacy key names the add-on by id, never by its address.
    private val listKey = launch?.row?.let { "${it.legacyKey()}:${it.extraArgs["genre"].orEmpty()}" }.orEmpty()

    /** One for as long as the list is open, whatever its filter is. */
    private val scoresOfList = MdbListScoresStore.FilterBar()

    private val loader = CatalogFilterLoader(
        scope = viewModelScope + Dispatchers.Default.limitedParallelism(1),
        loadPage = ::loadPage,
        loadFacts = { titleFacts.load(it, scoresOfList) },
        retryFacts = { titleFacts.retry(scoresOfList) }
    )

    private data class Setup(
        val filter: CatalogFilter,
        val genreParameter: CatalogExtra?,
        val scoreSources: List<String>,
        val hasMdbList: Boolean,
        val hideUnreleased: Boolean
    ) {
        /** The part of the filter the add-on cannot apply. */
        val localFilter: CatalogFilter
            get() = if (genreParameter != null) filter.copy(genre = null) else filter
    }

    private val genreParameter: Flow<CatalogExtra?> = addonRepository.getInstalledAddons()
        .map { addons ->
            val row = launch?.row ?: return@map null
            if (launch.source is TmdbCollectionSource || launch.source is TraktCollectionSource) return@map null
            if ("search" in row.extraArgs) return@map null
            addons.firstOrNull { it.id == row.addonId && it.baseUrl == row.addonBaseUrl }
                ?.catalogs?.findCollectionCatalog(row.apiType, row.catalogId)
                ?.extra?.firstOrNull { it.name.equals("genre", ignoreCase = true) && !it.options.isNullOrEmpty() }
        }
        .distinctUntilChanged()

    private val setup: Flow<Setup> = combine(
        filterDataStore.filter(listKey),
        genreParameter,
        titleFacts.scoreSources,
        layoutPreferenceDataStore.hideUnreleasedContent
    ) { stored, genre, sites, hideUnreleased ->
        val sources = listOf(CATALOG_SCORE_SOURCE_LIST) + sites.orEmpty()
        Setup(
            filter = stored.copy(
                genre = stored.genre?.takeIf { genre == null || it in genre.options.orEmpty() },
                scoreSource = stored.scoreSource.takeIf { it in sources } ?: CATALOG_SCORE_SOURCE_LIST
            ),
            genreParameter = genre,
            scoreSources = sources,
            hasMdbList = sites != null,
            hideUnreleased = hideUnreleased
        )
    }.distinctUntilChanged()

    val uiState: StateFlow<CatalogBrowseUiState> = combine(
        setup,
        loader.state,
        watchProgressRepository.observeWatchedMovieIds(),
        watchedSeriesStateHolder.fullyWatchedSeriesIds
    ) { setup, load, movies, series ->
        CatalogBrowseUiState(
            title = launch?.title.orEmpty(),
            addonBaseUrl = launch?.row?.addonBaseUrl.orEmpty(),
            filter = setup.filter,
            genres = setup.genreParameter?.options
                ?: (catalogItemGenres(load?.row?.items.orEmpty()) + listOfNotNull(setup.filter.genre)).distinctBy(String::lowercase),
            genreRequired = setup.genreParameter?.isRequired == true,
            selectedGenre = setup.filter.genre ?: launch?.row?.extraArgs?.get("genre"),
            scoreSources = setup.scoreSources,
            load = load,
            filtersLocally = setup.localFilter.isActive,
            watchedMovieIds = movies,
            watchedSeriesIds = series
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CatalogBrowseUiState(title = launch?.title.orEmpty()))

    val style: StateFlow<CatalogBrowseStyle?> = combine(
        layoutPreferenceDataStore.posterCardWidthDp,
        layoutPreferenceDataStore.posterCardCornerRadiusDp,
        layoutPreferenceDataStore.posterLabelsEnabled,
        ::CatalogBrowseStyle
    ).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        posterOptions.bind(viewModelScope)
        viewModelScope.launch { titleFacts.show(scoresOfList) }
        if (launch != null) {
            viewModelScope.launch { setup.collect { start(launch.row, it) } }
            viewModelScope.launch {
                combine(
                    watchProgressRepository.observeWatchedMovieIds(),
                    watchedSeriesStateHolder.fullyWatchedSeriesIds
                ) { movies, series -> CatalogBrowseUiState(watchedMovieIds = movies, watchedSeriesIds = series) }
                    .collect { loader.setWatched(it::isWatched) }
            }
        }
    }

    fun setFilter(filter: CatalogFilter) {
        viewModelScope.launch { filterDataStore.setFilter(listKey, filter) }
    }

    internal fun onNearEnd() = loader.checkMore()

    internal fun retry() = loader.retry()

    private fun start(row: CatalogRow, setup: Setup) {
        val genre = setup.filter.genre?.takeIf { setup.genreParameter != null && it != row.extraArgs["genre"] }
        val today = LocalDate.now()
        loader.start(
            CatalogFilterRequest(
                seed = if (genre == null) {
                    row.copy(isLoading = false)
                } else {
                    row.copy(
                        items = emptyList(),
                        isLoading = false,
                        hasMore = true,
                        currentPage = -1,
                        nextSkip = 0,
                        consecutiveDuplicatePages = 0,
                        extraArgs = row.extraArgs + ("genre" to genre)
                    )
                },
                filter = setup.localFilter,
                canLoadFacts = { setup.hasMdbList && titleFacts.canLoad(it) },
                isVisible = { !setup.hideUnreleased || !it.isUnreleased(today) },
                listOrigin = launch?.source.listScoreOrigin()
            )
        )
    }

    private suspend fun loadPage(row: CatalogRow): CatalogRow? {
        val pages = when (val source = launch?.source) {
            is TmdbCollectionSource -> tmdbCollectionSourceResolver.resolve(source, row.currentPage + 1)
            is TraktCollectionSource -> traktPublicListSourceResolver.resolve(source, row.currentPage + 1)
            else -> catalogRepository.getCatalog(
                addonBaseUrl = row.addonBaseUrl,
                addonId = row.addonId,
                addonName = row.addonName,
                catalogId = row.catalogId,
                catalogName = row.catalogName,
                type = row.apiType,
                skip = row.nextCatalogSkip(),
                skipStep = row.skipStep,
                extraArgs = row.extraArgs,
                supportsSkip = row.supportsSkip,
                posterScreen = if (launch?.source == null) CustomPosterScreen.HOME else CustomPosterScreen.COLLECTIONS
            )
        }
        val page = (pages.first { it !is NetworkResult.Loading } as? NetworkResult.Success)?.data ?: return null
        if (launch?.source !is TmdbCollectionSource && launch?.source !is TraktCollectionSource) return page
        val pattern = patternForScreen(
            layoutPreferenceDataStore.customPosterUrlPattern.first(),
            CustomPosterScreen.COLLECTIONS,
            layoutPreferenceDataStore.customPosterEnabledScreens.first()
        )
        return page.copy(items = page.items.withCustomPosterUrls(pattern, rpdbImdbIds))
    }
}
