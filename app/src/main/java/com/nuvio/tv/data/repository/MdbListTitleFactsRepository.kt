package com.nuvio.tv.data.repository

import com.nuvio.tv.data.local.MDBListSettingsDataStore
import com.nuvio.tv.data.mdblist.MdbListScoresRepository
import com.nuvio.tv.data.mdblist.MdbListScoresStore
import com.nuvio.tv.data.mdblist.mdbListRef
import com.nuvio.tv.domain.model.CatalogTitleFacts
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.filterKey
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

/** Scores and age ratings for the catalog filter bar, from the store that the posters use too. */
@Singleton
class MdbListTitleFactsRepository @Inject internal constructor(
    private val scores: MdbListScoresRepository,
    settingsDataStore: MDBListSettingsDataStore
) {
    /** Rating sites enabled in the MDBList settings; null while MDBList is off. */
    val scoreSources: Flow<List<String>?> = combine(settingsDataStore.settings, scores.isActive) { settings, isActive ->
        settings.enabledRatingOrder().takeIf { isActive }
    }.distinctUntilChanged()

    fun canLoad(item: MetaPreview): Boolean = item.ref() != null

    /**
     * The titles of [items] that have an answer, as soon as there is one, so a long list fills up answer by answer.
     * Throws when none of them can be answered now. One that failed is asked about again only after [retry] of its list.
     */
    internal suspend fun load(items: List<MetaPreview>, list: MdbListScoresStore.FilterBar): Map<String, CatalogTitleFacts> {
        val refs = items.mapNotNull { item -> item.ref()?.let { item.filterKey to it } }
        val found = scores.load(refs.map { it.second }.distinct(), list)
        return refs.mapNotNull { (key, ref) ->
            found[ref]?.let { key to CatalogTitleFacts(it.scores, it.ageRating) }
        }.toMap()
    }

    internal fun retry(list: MdbListScoresStore.FilterBar) = scores.retry(list)

    /** [list] is open until this is cancelled. */
    internal suspend fun show(list: MdbListScoresStore.FilterBar): Nothing = scores.showFilterBar(list)

    private fun MetaPreview.ref() = mdbListRef(scores.serverTitles.known.value)
}
