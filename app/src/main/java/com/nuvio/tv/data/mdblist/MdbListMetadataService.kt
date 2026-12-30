package com.nuvio.tv.data.mdblist

import com.nuvio.tv.core.tracking.TrackingExternalIds
import com.nuvio.tv.domain.model.MDBListRatings
import com.nuvio.tv.domain.model.Meta
import java.security.MessageDigest

/** The names of the sites, and the number a title's page is asked about under. */
internal object MdbListMetadataService {
    const val PROVIDER_IMDB = "imdb"
    const val PROVIDER_TMDB = "tmdb"
    const val PROVIDER_TOMATOES = "tomatoes"
    const val PROVIDER_METACRITIC = "metacritic"
    const val PROVIDER_TRAKT = "trakt"
    const val PROVIDER_LETTERBOXD = "letterboxd"
    const val PROVIDER_AUDIENCE = "audience"
    const val PROVIDER_MAL = "mal"

    /** The title as its posters are asked about too, so that a poster and the title's page show the same scores. */
    fun titleRef(
        meta: Meta,
        fallbackItemId: String,
        fallbackItemType: String,
        numbers: ServerTitleNumbers.Known = ServerTitleNumbers.Known()
    ): MdbListTitleRef? {
        val type = fallbackItemType.ifBlank { meta.apiType }
        return mdbListRef(fallbackItemId, type)
            ?: mdbListRef(meta.id, meta.apiType)
            ?: (meta.externalIds ?: numbers.of(meta.id))?.let { mdbListRef("", meta.apiType, it) }
            ?: mdbListRef("", meta.apiType, TrackingExternalIds(imdb = meta.imdbId))
    }
}

/** The scores of [providers] on the scale of each site, as TV's rating rows take them. */
internal fun MdbListTitleScores.toRatings(providers: List<String>): MDBListRatings {
    val values = ratings(providers).associateBy { it.source }
    fun value(source: String) = values[source]?.value
    return MDBListRatings(
        trakt = value(MdbListMetadataService.PROVIDER_TRAKT),
        imdb = value(MdbListMetadataService.PROVIDER_IMDB),
        tmdb = value(MdbListMetadataService.PROVIDER_TMDB),
        letterboxd = value(MdbListMetadataService.PROVIDER_LETTERBOXD),
        tomatoes = value(MdbListMetadataService.PROVIDER_TOMATOES),
        audience = value(MdbListMetadataService.PROVIDER_AUDIENCE),
        metacritic = value(MdbListMetadataService.PROVIDER_METACRITIC),
        mal = value(MdbListMetadataService.PROVIDER_MAL),
        tomatoesCertified = values[MdbListMetadataService.PROVIDER_TOMATOES]?.isCertified == true,
        audienceCertified = values[MdbListMetadataService.PROVIDER_AUDIENCE]?.isCertified == true
    )
}

internal fun sha256Hex(value: String): String =
    MessageDigest.getInstance("SHA-256").digest(value.encodeToByteArray()).joinToString("") { "%02x".format(it) }
