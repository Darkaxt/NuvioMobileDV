package com.nuvio.tv.data.repository

import com.nuvio.tv.data.local.MDBListSettingsDataStore
import com.nuvio.tv.data.mdblist.MdbListMetadataService
import com.nuvio.tv.data.mdblist.MdbListScoresRepository
import com.nuvio.tv.data.mdblist.MdbListTitleScores
import com.nuvio.tv.data.mdblist.mdbListRef
import com.nuvio.tv.data.mdblist.toRatings
import com.nuvio.tv.domain.model.MDBListRatingsResult
import com.nuvio.tv.domain.model.MDBListSettings
import com.nuvio.tv.domain.model.Meta
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn

/** The ratings of single titles, for hero, title page and the like, from the store that the posters use too. */
@Singleton
class MDBListRepository @Inject internal constructor(
    private val scores: MdbListScoresRepository,
    private val settingsDataStore: MDBListSettingsDataStore
) {
    fun isAvailable(settings: MDBListSettings): Boolean = scores.isActive(settings)

    suspend fun getImdbRatingForItem(itemId: String, itemType: String): Double? {
        if (!isAvailable(settingsDataStore.settings.first())) return null
        val title = mdbListRef(itemId, itemType, scores.serverTitles.known.value.of(itemId)) ?: return null
        return scores.answer(title, opened = false)?.toRatings(listOf(MdbListMetadataService.PROVIDER_IMDB))?.imdb
    }

    /** [opened] only for the title's own page: its scores should be new. */
    suspend fun getRatingsForMeta(
        meta: Meta,
        fallbackItemId: String,
        fallbackItemType: String,
        opened: Boolean = false
    ): MDBListRatingsResult? {
        val settings = settingsDataStore.settings.first()
        val title = titleRef(settings, meta, fallbackItemId, fallbackItemType) ?: return null
        return scores.answer(title, opened)?.toResult(settings)
    }

    /** The ratings of an open page, also those that come later. */
    suspend fun liveRatingsForMeta(meta: Meta, fallbackItemId: String, fallbackItemType: String): Flow<MDBListRatingsResult?> {
        val title = titleRef(settingsDataStore.settings.first(), meta, fallbackItemId, fallbackItemType) ?: return flowOf(null)
        return combine(scores.live(title), settingsDataStore.settings) { found, settings -> found?.toResult(settings) }
            .distinctUntilChanged()
            .flowOn(Dispatchers.Default)
    }

    private fun titleRef(settings: MDBListSettings, meta: Meta, fallbackItemId: String, fallbackItemType: String) =
        if (isAvailable(settings) && settings.hasEnabledProviders()) {
            MdbListMetadataService.titleRef(meta, fallbackItemId, fallbackItemType, scores.serverTitles.known.value)
        } else {
            null
        }

    private fun MdbListTitleScores.toResult(settings: MDBListSettings): MDBListRatingsResult? =
        toRatings(settings.enabledRatingOrder()).takeUnless { it.isEmpty() }
            ?.let { MDBListRatingsResult(it, hasImdbRating = it.imdb != null) }
}
