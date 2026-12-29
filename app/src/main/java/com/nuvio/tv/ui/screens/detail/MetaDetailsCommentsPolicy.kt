package com.nuvio.tv.ui.screens.detail

import com.nuvio.tv.data.mediaserver.ServerItemRef
import com.nuvio.tv.data.repository.animereviews.AnimeIdResolver
import com.nuvio.tv.data.repository.animereviews.toIdNumber
import com.nuvio.tv.domain.model.ContentType
import com.nuvio.tv.domain.model.Meta
import com.nuvio.tv.domain.model.NextToWatch
import com.nuvio.tv.domain.model.Video

internal const val TMDB_ANIMATION_GENRE_ID = 16

internal data class CommentsAudienceContext(
    val commentsEnabled: Boolean,
    val traktAuthenticated: Boolean,
    val isServerItem: Boolean,
    val rawAnimeCandidate: Boolean,
    val tmdbAnimationGenre: Boolean
)

internal data class ResolvedCommentsRequestMeta(
    val meta: Meta,
    val fallbackItemId: String?,
    val isAnime: Boolean
)

internal enum class CommentsRowFocusTarget {
    REVIEW_CARD,
    RETRY,
    MODE_CONTROLS,
    SKIP_TO_ABOVE
}

internal fun extractTrustedPublicId(meta: Meta): String? {
    val ext = meta.externalIds
    ext?.anilist.toIdNumber()?.let { return "anilist:$it" }
    ext?.mal.toIdNumber()?.let { return "mal:$it" }
    ext?.kitsu.toIdNumber()?.let { return "kitsu:$it" }
    val extImdb = ext?.imdb?.trim()
    if (!extImdb.isNullOrBlank() && extImdb.startsWith("tt", ignoreCase = true) && extImdb.length >= 7) {
        return extImdb
    }
    val imdb = meta.imdbId?.trim()
    if (!imdb.isNullOrBlank() && imdb.startsWith("tt", ignoreCase = true) && imdb.length >= 7) {
        return imdb
    }
    ext?.tmdb.toIdNumber()?.let { return "tmdb:$it" }
    ext?.trakt.toIdNumber()?.let { return "trakt:$it" }
    val rawId = meta.id.trim()
    if (rawId.isEmpty() || ServerItemRef.isServerId(rawId)) return null
    val lower = rawId.lowercase()
    return when {
        lower.startsWith("tt") && rawId.length >= 7 -> rawId.substringBefore(":")
        lower.startsWith("tmdb:") ||
            lower.startsWith("kitsu:") ||
            lower.startsWith("mal:") ||
            lower.startsWith("myanimelist:") ||
            lower.startsWith("anilist:") ||
            lower.startsWith("trakt:") -> rawId
        else -> null
    }
}

internal fun resolveCommentsRequestMeta(
    meta: Meta?,
    fallbackItemId: String?,
    fallbackItemType: String?,
    ctx: CommentsAudienceContext
): ResolvedCommentsRequestMeta? {
    if (!ctx.commentsEnabled || meta == null) return null
    val effectiveMeta: Meta
    val effectiveFallbackId: String?
    if (ctx.isServerItem) {
        val publicId = extractTrustedPublicId(meta) ?: return null
        effectiveMeta = meta.copy(id = publicId)
        effectiveFallbackId = null
    } else {
        effectiveMeta = meta
        effectiveFallbackId = fallbackItemId
    }
    val isAnime = ctx.rawAnimeCandidate ||
        ctx.tmdbAnimationGenre ||
        AnimeIdResolver.isAnimeCandidate(effectiveMeta, effectiveFallbackId, fallbackItemType)
    val supported = isAnime || when (effectiveMeta.type) {
        ContentType.MOVIE, ContentType.SERIES, ContentType.TV -> true
        else -> effectiveMeta.apiType in listOf("movie", "series", "tv", "show")
    }
    if (!supported) return null
    if (!ctx.traktAuthenticated && !isAnime) return null
    return ResolvedCommentsRequestMeta(
        meta = effectiveMeta,
        fallbackItemId = effectiveFallbackId,
        isAnime = isAnime
    )
}

internal fun hasRealEpisodesForComments(meta: Meta?): Boolean =
    meta?.videos?.any { it.season != null && it.episode != null } == true

internal fun canShowEpisodeComments(meta: Meta?, traktAuthenticated: Boolean): Boolean =
    traktAuthenticated && hasRealEpisodesForComments(meta)

internal fun isRealEpisodeVideo(meta: Meta?, video: Video?): Boolean {
    if (meta == null || video == null) return false
    val season = video.season ?: return false
    val episode = video.episode ?: return false
    return meta.videos.any { raw ->
        raw.season == season && raw.episode == episode && raw.id == video.id
    }
}

internal fun resolveRawEpisodeTarget(
    meta: Meta,
    preferredSeason: Int,
    existingTarget: Video?,
    nextToWatch: NextToWatch?
): Video? {
    val allEpisodes = meta.videos.filter { it.season != null && it.episode != null }
    if (allEpisodes.isEmpty()) return null

    existingTarget?.let { target ->
        allEpisodes.firstOrNull { ep ->
            ep.id == target.id && ep.season == target.season && ep.episode == target.episode
        }?.let { return it }
    }

    nextToWatch?.nextVideoId?.let { nextVideoId ->
        allEpisodes.firstOrNull { it.id == nextVideoId }?.let { return it }
    }
    if (nextToWatch?.nextSeason != null && nextToWatch.nextEpisode != null) {
        allEpisodes.firstOrNull {
            it.season == nextToWatch.nextSeason && it.episode == nextToWatch.nextEpisode
        }?.let { return it }
    }

    allEpisodes
        .filter { it.season == preferredSeason }
        .minByOrNull { it.episode ?: Int.MAX_VALUE }
        ?.let { return it }

    val preferredRegular = allEpisodes.filter { (it.season ?: 0) > 0 }
    val candidates = preferredRegular.ifEmpty { allEpisodes }
    return candidates.minWithOrNull(
        compareBy<Video>({ it.season ?: Int.MAX_VALUE }, { it.episode ?: Int.MAX_VALUE })
    )
}

internal fun isCommentsResultStale(
    state: MetaDetailsUiState,
    metaId: String,
    profileId: Int,
    activeProfileId: Int,
    mode: CommentsMode,
    episodeTarget: Video?,
    traktAuthenticatedAtRequest: Boolean,
    currentTraktAuthenticated: Boolean
): Boolean {
    if (state.meta?.id != metaId) return true
    if (activeProfileId != profileId) return true
    if (currentTraktAuthenticated != traktAuthenticatedAtRequest) return true
    if (state.commentsMode != mode) return true
    if (mode == CommentsMode.EPISODE) {
        val currentTarget = state.commentsEpisodeTarget
        if (currentTarget == null || episodeTarget == null) return true
        if (
            currentTarget.id != episodeTarget.id ||
            currentTarget.season != episodeTarget.season ||
            currentTarget.episode != episodeTarget.episode
        ) {
            return true
        }
    }
    return false
}

internal fun resolveCommentsRowFocusTarget(
    shouldShowCommentsSection: Boolean,
    isLoading: Boolean,
    hasError: Boolean,
    hasComments: Boolean,
    canToggleEpisodeComments: Boolean
): CommentsRowFocusTarget = when {
    !shouldShowCommentsSection -> CommentsRowFocusTarget.SKIP_TO_ABOVE
    hasComments -> CommentsRowFocusTarget.REVIEW_CARD
    !isLoading && hasError -> CommentsRowFocusTarget.RETRY
    canToggleEpisodeComments -> CommentsRowFocusTarget.MODE_CONTROLS
    else -> CommentsRowFocusTarget.SKIP_TO_ABOVE
}
