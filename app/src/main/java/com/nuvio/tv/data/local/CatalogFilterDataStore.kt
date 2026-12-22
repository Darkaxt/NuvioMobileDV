package com.nuvio.tv.data.local

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.domain.model.CatalogFilter
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Remembers the filter bar per list and profile. Keys must not contain add-on addresses. */
@Singleton
class CatalogFilterDataStore @Inject constructor(
    private val factory: ProfileDataStoreFactory,
    private val profileManager: ProfileManager
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    fun filter(listKey: String): Flow<CatalogFilter> =
        profileManager.activeProfileId
            .flatMapLatest { profileId -> factory.get(profileId, FEATURE).data }
            .map { preferences -> decodeCatalogFilters(preferences[filtersKey])[listKey] ?: CatalogFilter() }
            .distinctUntilChanged()

    suspend fun setFilter(listKey: String, filter: CatalogFilter) {
        factory.get(profileManager.activeProfileId.value, FEATURE).edit { preferences ->
            val filters = decodeCatalogFilters(preferences[filtersKey])
            preferences[filtersKey] = encodeCatalogFilters(
                if (filter == CatalogFilter()) filters - listKey else filters + (listKey to filter)
            )
        }
    }

    private companion object {
        const val FEATURE = "catalog_filters"
        val filtersKey = stringPreferencesKey("filters")
    }
}

private val catalogFilterJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
}

internal fun encodeCatalogFilters(filters: Map<String, CatalogFilter>): String =
    catalogFilterJson.encodeToString(filters)

internal fun decodeCatalogFilters(payload: String?): Map<String, CatalogFilter> =
    payload?.takeIf { it.isNotBlank() }
        ?.let { runCatching { catalogFilterJson.decodeFromString<Map<String, CatalogFilter>>(it) }.getOrNull() }
        .orEmpty()
