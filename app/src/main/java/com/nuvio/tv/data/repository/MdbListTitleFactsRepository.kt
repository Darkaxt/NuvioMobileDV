package com.nuvio.tv.data.repository

import com.nuvio.tv.data.local.MDBListSettingsDataStore
import com.nuvio.tv.data.mdblist.MdbListRatingsClient
import com.nuvio.tv.data.remote.dto.mdblist.MDBListMediaResponseDto
import com.nuvio.tv.domain.model.CatalogTitleFacts
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.filterKey
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/** Scores and age ratings for the catalog filter bar, asked once per title and app session. */
@Singleton
class MdbListTitleFactsRepository @Inject constructor(
    private val client: MdbListRatingsClient,
    private val settingsDataStore: MDBListSettingsDataStore
) {
    private val cache = ConcurrentHashMap<String, CatalogTitleFacts>()

    /** Rating sites enabled in the MDBList settings; none while MDBList is off. */
    val scoreSources: Flow<List<String>> = settingsDataStore.settings
        .map { settings ->
            if (settings.enabled && client.credential(settings.apiKey) != null) settings.enabledRatingOrder() else emptyList()
        }
        .distinctUntilChanged()

    fun canLoad(item: MetaPreview): Boolean = item.mdbListRef() != null

    /** Throws when MDBList cannot be reached; what was loaded before that is kept. */
    suspend fun load(items: List<MetaPreview>): Map<String, CatalogTitleFacts> {
        val settings = settingsDataStore.settings.first()
        val credential = client.credential(settings.apiKey)?.takeIf { settings.enabled }
        items.filterNot { cache.containsKey(it.filterKey) }
            .mapNotNull { item -> item.mdbListRef()?.let { it to item } }
            .groupBy { (ref, _) -> ref.provider to ref.mediaType }
            .forEach { (group, titles) ->
                requireNotNull(credential) { "MDBList is not connected" }
                val (provider, mediaType) = group
                titles.chunked(MAX_BATCH_SIZE).forEach { batch ->
                    client.checkCredential(credential)
                    val response = requireNotNull(
                        client.getMediaBatch(provider, mediaType, batch.map { it.first.id }.distinct(), credential)
                    )
                    client.checkCredential(credential)
                    val found = response.mapNotNull { media -> media.idFor(provider)?.let { it to media.toTitleFacts() } }.toMap()
                    batch.forEach { (ref, item) -> cache[item.filterKey] = found[ref.id] ?: CatalogTitleFacts() }
                }
            }
        return items.mapNotNull { item -> cache[item.filterKey]?.let { item.filterKey to it } }.toMap()
    }

    private companion object {
        const val MAX_BATCH_SIZE = 200
    }
}

internal data class MdbListTitleRef(val provider: String, val mediaType: String, val id: String)

private val imdbIdPattern = Regex("tt[0-9]+")
private val tmdbIdPattern = Regex("tmdb:([0-9]+)")

internal fun MetaPreview.mdbListRef(): MdbListTitleRef? {
    val mediaType = if (apiType.equals("movie", ignoreCase = true)) "movie" else "show"
    (imdbIdPattern.find(id) ?: imdbId?.let(imdbIdPattern::find))?.let { return MdbListTitleRef("imdb", mediaType, it.value) }
    return tmdbIdPattern.matchEntire(id.trim())?.let { MdbListTitleRef("tmdb", mediaType, it.groupValues[1]) }
}

private fun MDBListMediaResponseDto.idFor(provider: String): String? =
    if (provider == "imdb") {
        resolvedImdbId()
    } else {
        ids?.get(provider)?.let { (it as? Number)?.toLong()?.toString() ?: it.toString() }
    }

/** Every site in percent. */
internal fun MDBListMediaResponseDto.toTitleFacts(): CatalogTitleFacts {
    val ratings = toRatings()
    return CatalogTitleFacts(
        scores = listOf(
            "imdb" to ratings.imdb?.times(10),
            "trakt" to ratings.trakt,
            "tmdb" to ratings.tmdb,
            "tomatoes" to ratings.tomatoes,
            "audience" to ratings.audience,
            "letterboxd" to ratings.letterboxd?.times(20),
            "metacritic" to ratings.metacritic,
            "mal" to ratings.mal?.times(10)
        ).mapNotNull { (source, value) -> value?.let { source to it.roundToInt() } }.toMap(),
        certification = certification?.takeIf(String::isNotBlank)
    )
}
