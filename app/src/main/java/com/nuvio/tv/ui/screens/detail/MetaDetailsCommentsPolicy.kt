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

/** The title's own videos need no [isRealEpisodeVideo]: that is for a card, which may be made up. */
internal fun eligibleCommentEpisodes(meta: Meta?): List<Video> =
    meta?.videos?.filter { it.season != null && it.episode != null }.orEmpty()

/** The seasons of [episodes], from [eligibleCommentEpisodes]; specials last. */
internal fun eligibleCommentSeasons(episodes: List<Video>): List<Int> {
    val distinct = episodes.mapNotNull { it.season }.distinct()
    return distinct.filter { it > 0 }.sorted() + distinct.filter { it == 0 }
}

internal fun defaultCommentPickerSeason(
    eligibleSeasons: List<Int>,
    selectedEpisode: Video?,
    preferredSeason: Int?
): Int? = selectedEpisode?.season?.takeIf { it in eligibleSeasons }
    ?: preferredSeason?.takeIf { it in eligibleSeasons }
    ?: eligibleSeasons.firstOrNull()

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

/** Where the comments row is in the title page's list, after the rows that are really shown. */
internal fun commentsRowIndex(
    showSeasonTabs: Boolean,
    showEpisodesRow: Boolean,
    hasPeopleSection: Boolean,
    hasPeopleTabs: Boolean,
    hasCollectionRow: Boolean
): Int = 1 + listOf(
    showSeasonTabs,
    showEpisodesRow,
    hasPeopleSection && hasPeopleTabs,
    hasPeopleSection,
    hasCollectionRow
).count { it }

internal enum class DetailFocusTarget {
    HERO_PLAY,
    HERO_PLAY_BUTTON,
    SELECTED_SEASON,
    SEASON_DOWN,
    ACTIVE_PEOPLE_TAB,
    CAST_SECTION,
    MORE_LIKE_SECTION,
    TRAILER_SECTION,
    COLLECTION_SECTION,
    RATINGS_CONTENT,
    RATINGS_GRID,
    COMMENTS_ROW_ENTRY,
    COMMENTS_MODE_CONTROLS,
    NETWORK_SECTION,
    PRODUCTION_SECTION
}

internal data class DetailFocusTargetsState(
    val isSeries: Boolean,
    val hasSeasonDown: Boolean,
    val shouldSplitCollection: Boolean,
    val hasCollection: Boolean,
    val hasVisiblePeopleSection: Boolean,
    val hasVisiblePeopleTabs: Boolean,
    val activePeopleTab: PeopleSectionTab,
    val hasRatingsTabs: Boolean,
    val hasRatingsGrid: Boolean,
    val shouldShowCommentsSection: Boolean,
    val isCommentsLoading: Boolean,
    val hasCommentsError: Boolean,
    val hasComments: Boolean,
    val canToggleEpisodeComments: Boolean
)

internal fun hasMountedRatingsTabs(isLoading: Boolean, error: String?, videos: List<Video>): Boolean =
    !isLoading && error == null && videos.any { (it.season ?: 0) > 0 }

internal fun hasMountedRatingsGrid(isLoading: Boolean, error: String?, videos: List<Video>): Boolean {
    if (isLoading || error != null) return false
    val positiveSeasons = videos.mapNotNull { it.season }.filter { it > 0 }.distinct()
    if (positiveSeasons.isEmpty()) return false
    return positiveSeasons.all { season -> videos.any { it.season == season && it.episode != null } }
}

internal fun resolveCommentsUpTarget(state: DetailFocusTargetsState): DetailFocusTarget = when {
    state.shouldSplitCollection && state.hasCollection -> DetailFocusTarget.COLLECTION_SECTION
    state.hasVisiblePeopleSection -> when (state.activePeopleTab) {
        PeopleSectionTab.CAST -> DetailFocusTarget.CAST_SECTION
        PeopleSectionTab.MORE_LIKE_THIS -> DetailFocusTarget.MORE_LIKE_SECTION
        PeopleSectionTab.TRAILER -> DetailFocusTarget.TRAILER_SECTION
        PeopleSectionTab.COLLECTION -> DetailFocusTarget.COLLECTION_SECTION
        PeopleSectionTab.RATINGS -> when {
            state.hasRatingsGrid -> DetailFocusTarget.RATINGS_GRID
            state.hasRatingsTabs -> DetailFocusTarget.RATINGS_CONTENT
            state.hasVisiblePeopleTabs -> DetailFocusTarget.ACTIVE_PEOPLE_TAB
            state.isSeries && state.hasSeasonDown -> DetailFocusTarget.SEASON_DOWN
            else -> DetailFocusTarget.HERO_PLAY
        }
    }
    state.isSeries && state.hasSeasonDown -> DetailFocusTarget.SEASON_DOWN
    else -> DetailFocusTarget.HERO_PLAY
}

internal fun resolveFastLandingTarget(itemKey: String, state: DetailFocusTargetsState): DetailFocusTarget? = when {
    itemKey == "hero" -> DetailFocusTarget.HERO_PLAY_BUTTON
    itemKey == "season_tabs" -> DetailFocusTarget.SELECTED_SEASON
    itemKey.startsWith("episodes_") ->
        if (state.hasSeasonDown) DetailFocusTarget.SEASON_DOWN else DetailFocusTarget.SELECTED_SEASON
    itemKey == "cast_more_like_tabs" ->
        if (state.hasVisiblePeopleTabs) DetailFocusTarget.ACTIVE_PEOPLE_TAB else null
    itemKey == "cast_or_more_like" -> when (state.activePeopleTab) {
        PeopleSectionTab.CAST -> DetailFocusTarget.CAST_SECTION
        PeopleSectionTab.MORE_LIKE_THIS -> DetailFocusTarget.MORE_LIKE_SECTION
        PeopleSectionTab.TRAILER -> DetailFocusTarget.TRAILER_SECTION
        PeopleSectionTab.COLLECTION -> DetailFocusTarget.COLLECTION_SECTION
        PeopleSectionTab.RATINGS -> if (state.hasRatingsTabs) DetailFocusTarget.RATINGS_CONTENT else null
    }
    itemKey == "collection_section" -> DetailFocusTarget.COLLECTION_SECTION
    itemKey == "trakt_comments" -> when (
        resolveCommentsRowFocusTarget(
            shouldShowCommentsSection = state.shouldShowCommentsSection,
            isLoading = state.isCommentsLoading,
            hasError = state.hasCommentsError,
            hasComments = state.hasComments,
            canToggleEpisodeComments = state.canToggleEpisodeComments
        )
    ) {
        CommentsRowFocusTarget.REVIEW_CARD,
        CommentsRowFocusTarget.RETRY -> DetailFocusTarget.COMMENTS_ROW_ENTRY
        CommentsRowFocusTarget.MODE_CONTROLS -> DetailFocusTarget.COMMENTS_MODE_CONTROLS
        CommentsRowFocusTarget.SKIP_TO_ABOVE -> null
    }
    itemKey == "networks" -> DetailFocusTarget.NETWORK_SECTION
    itemKey == "production" -> DetailFocusTarget.PRODUCTION_SECTION
    else -> null
}
