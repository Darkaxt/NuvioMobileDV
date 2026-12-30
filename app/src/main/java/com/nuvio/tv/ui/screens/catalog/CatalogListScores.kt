package com.nuvio.tv.ui.screens.catalog

import com.nuvio.tv.data.mdblist.ListScore
import com.nuvio.tv.data.mdblist.MdbListMetadataService
import com.nuvio.tv.domain.model.CATALOG_SCORE_SOURCE_LIST
import com.nuvio.tv.domain.model.CatalogFilter
import com.nuvio.tv.domain.model.CatalogTitleFacts
import com.nuvio.tv.domain.model.CollectionSource
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.TmdbCollectionSource
import com.nuvio.tv.domain.model.catalogListScore
import com.nuvio.tv.domain.model.filterKey

/** The number each of [items] was sorted or filtered with, by its [filterKey]; empty without a score in [filter]. */
internal fun catalogListScores(
    items: List<MetaPreview>,
    filter: CatalogFilter,
    facts: Map<String, CatalogTitleFacts>,
    /** The site behind the list's own numbers, or null when only the list itself is known. */
    listOrigin: String?
): Map<String, ListScore> {
    if (!filter.needsScore) return emptyMap()
    val fromList = filter.scoreSource == CATALOG_SCORE_SOURCE_LIST
    val scores = HashMap<String, ListScore>(items.size)
    for (item in items) {
        val key = item.filterKey
        val percent = (if (fromList) item.catalogListScore() else facts[key]?.scores?.get(filter.scoreSource)) ?: continue
        scores[key] = ListScore(if (fromList) listOrigin else filter.scoreSource, percent)
    }
    return scores
}

/** Lists from TMDB carry TMDB's own score; what an add-on or a media server gives can come from anywhere. */
internal fun CollectionSource?.listScoreOrigin(): String? =
    MdbListMetadataService.PROVIDER_TMDB.takeIf { this is TmdbCollectionSource }
