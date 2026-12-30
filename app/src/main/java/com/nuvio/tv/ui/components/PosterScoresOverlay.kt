package com.nuvio.tv.ui.components

import android.content.Context
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.SingletonImageLoader
import coil3.compose.asPainter
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import com.nuvio.tv.R
import com.nuvio.tv.core.poster.CustomPosterUrlResolver
import com.nuvio.tv.core.tracking.TrackingExternalIds
import com.nuvio.tv.data.mdblist.ListScore
import com.nuvio.tv.data.mdblist.MdbListMetadataService
import com.nuvio.tv.data.mdblist.MdbListScoresState
import com.nuvio.tv.data.mdblist.MdbListTitleRef
import com.nuvio.tv.data.mdblist.NoPosterScores
import com.nuvio.tv.data.mdblist.PosterScoresList
import com.nuvio.tv.data.mdblist.PosterScoresSource
import com.nuvio.tv.data.mdblist.mdbListRef
import com.nuvio.tv.data.mdblist.posterScores
import com.nuvio.tv.data.mediaserver.ServerItemRef
import com.nuvio.tv.domain.model.CATALOG_SCORE_SOURCE_LIST
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.domain.model.PLACEHOLDER_IMAGE_URL
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.ui.screens.catalog.scoreSourceLabel
import com.nuvio.tv.ui.screens.home.ContinueWatchingItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

internal val LocalPosterScoresSource = staticCompositionLocalOf<PosterScoresSource> { NoPosterScores }

/** The titles around a card; set by its row, so that the cards need not hand it on. */
internal val LocalPosterScoresList = compositionLocalOf { PosterScoresList.Empty }

/** The same object as long as [list] is of the same titles, so that its numbers are read once for all cards. */
@Composable
internal fun rememberPosterScoresList(list: PosterScoresList): PosterScoresList = remember(list) { list }

/** Our own score labels over the portrait poster [posterUrl] of [item]; asks for its scores when they are missing. */
@Composable
internal fun BoxScope.PosterScoresOverlay(
    item: MetaPreview,
    posterUrl: String?,
    posterWidth: Dp,
    loadedAround: PosterScoresList = LocalPosterScoresList.current,
    listScore: ListScore? = null
) {
    if (item.posterShape != PosterShape.POSTER || posterUrl == PLACEHOLDER_IMAGE_URL) return
    val source = LocalPosterScoresSource.current
    val sites = source.sites.collectAsState().value ?: return
    val numbers = serverTitleNumbers(source, item.id)
    val title = remember(item.id, item.apiType, item.imdbId, numbers) {
        mdbListRef(item.id, item.apiType, item.imdbId?.let { TrackingExternalIds(imdb = it) } ?: numbers)
    }
    PosterScoresOverlay(source, sites, title, posterUrl, posterWidth, loadedAround, listScore, bottomInset = 0.dp)
}

/** Only over the title's poster, not over the picture of an episode or a scene. */
@Composable
internal fun BoxScope.PosterScoresOverlay(
    item: ContinueWatchingItem,
    shownUrl: String?,
    posterWidth: Dp,
    loadedAround: PosterScoresList = LocalPosterScoresList.current,
    bottomInset: Dp = 0.dp
) {
    val (id, type, poster) = when (item) {
        is ContinueWatchingItem.InProgress -> item.progress.let { Triple(it.contentId, it.contentType, it.poster) }
        is ContinueWatchingItem.NextUp -> item.info.let { Triple(it.contentId, it.contentType, it.poster) }
    }
    if (shownUrl != null && shownUrl != poster?.trim()) return
    val source = LocalPosterScoresSource.current
    val sites = source.sites.collectAsState().value ?: return
    val numbers = serverTitleNumbers(source, id)
    val title = remember(id, type, numbers) { mdbListRef(id, type, numbers) }
    PosterScoresOverlay(source, sites, title, shownUrl, posterWidth, loadedAround, listScore = null, bottomInset)
}

/** Only titles of media servers wait for these, and only for their own. */
@Composable
private fun serverTitleNumbers(source: PosterScoresSource, id: String): TrackingExternalIds? {
    if (!ServerItemRef.isServerId(id)) return null
    return key(source, id) {
        val own = remember { source.numbers.map { it.of(id) }.distinctUntilChanged() }
        own.collectAsState(remember { source.numbers.value.of(id) }).value
    }
}

private data class CardScores(val session: Int, val scores: Map<String, Int>)

private fun MdbListScoresState.of(title: MdbListTitleRef) = CardScores(session, scores[title]?.scores.orEmpty())

@Composable
private fun BoxScope.PosterScoresOverlay(
    source: PosterScoresSource,
    sites: List<String>,
    title: MdbListTitleRef?,
    posterUrl: String?,
    posterWidth: Dp,
    loadedAround: PosterScoresList,
    listScore: ListScore?,
    bottomInset: Dp
) {
    // Never double: an add-on or a library entry can bring a poster that already has scores printed on it.
    val isPrinted = remember(posterUrl) { posterUrl != null && CustomPosterUrlResolver.isRatingPosterUrl(posterUrl) }
    if (isPrinted) return
    // Each card follows its own title only, so an answer touches no other card; a new title starts anew, so a card
    // that is used again never shows the scores of the last one.
    val scores = if (title == null || sites.isEmpty()) emptyMap() else key(source, title) {
        val own = remember { source.state.map { it.of(title) }.distinctUntilChanged() }
        val now by own.collectAsState(remember { source.state.value.of(title) })
        LaunchedEffect(loadedAround, now.session) {
            withContext(Dispatchers.Default) { source.show(listOf(title), loadedAround.refs(source.numbers.value)) }
        }
        now.scores
    }
    val shown = remember(scores, sites, listScore) { posterScores(scores, sites, listScore) }
    if (shown.isNotEmpty()) PosterScoreLabels(shown.map { it.label() }, posterWidth, bottomInset)
}

@Composable
private fun ListScore.label(): PosterScoreLabel = PosterScoreLabel(
    site = scoreSourceLabel(origin ?: CATALOG_SCORE_SOURCE_LIST),
    percent = percent,
    logo = if (origin == null) rememberVectorPainter(Icons.Rounded.Star) else ratingSiteLogo(origin, percent)?.let { PosterScoreLogos.painter(it) },
    isMonochrome = origin == null
)

/** The logos of [MDBListRatingsRow]; tomatoes and audience by their score. */
private fun ratingSiteLogo(site: String, percent: Int): Int? = when (site) {
    MdbListMetadataService.PROVIDER_IMDB -> R.raw.imdb_logo_2016
    MdbListMetadataService.PROVIDER_TMDB -> R.raw.mdblist_tmdb
    MdbListMetadataService.PROVIDER_TRAKT -> R.raw.mdblist_trakt
    MdbListMetadataService.PROVIDER_LETTERBOXD -> R.raw.mdblist_letterboxd
    MdbListMetadataService.PROVIDER_MAL -> R.raw.mdblist_mal
    MdbListMetadataService.PROVIDER_METACRITIC -> R.drawable.mdblist_metacritic
    MdbListMetadataService.PROVIDER_TOMATOES ->
        if (percent >= FRESH_PERCENT) R.raw.mdblist_tomatoes else R.raw.mdblist_tomatoes_rotten
    MdbListMetadataService.PROVIDER_AUDIENCE ->
        if (percent >= FRESH_PERCENT) R.drawable.mdblist_audience else R.drawable.mdblist_audience_stale
    else -> null
}

/** Each logo is decoded once for all posters, off the interface thread; until then the site's name stands in. */
internal object PosterScoreLogos {
    private val loaded = mutableStateMapOf<Int, Painter>()

    @Composable
    fun painter(resource: Int): Painter? {
        val known = loaded[resource]
        val context = LocalContext.current.applicationContext
        if (known == null) LaunchedEffect(resource) { load(context, resource) }
        return known
    }

    suspend fun load(context: Context, resource: Int) {
        // Twice the largest label: sharp on a focused card, and still a smooth reduction.
        val height = (2 * LARGEST_LOGO_DP * context.resources.displayMetrics.density).toInt()
        val request = ImageRequest.Builder(context)
            .data(resource)
            .size(2 * height, height)
            .allowHardware(false)
            .build()
        val result = try {
            SingletonImageLoader.get(context).execute(request)
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            return
        }
        if (result is SuccessResult) loaded[resource] = result.image.asPainter(context)
    }
}

private const val FRESH_PERCENT = 60
private const val LARGEST_LOGO_DP = 14
