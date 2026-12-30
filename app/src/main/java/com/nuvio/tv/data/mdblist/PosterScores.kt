package com.nuvio.tv.data.mdblist

import androidx.compose.runtime.Immutable
import com.nuvio.tv.core.poster.PosterScoresChoice
import com.nuvio.tv.data.local.MDBListSettingsDataStore
import com.nuvio.tv.data.local.PosterScoresSettingsDataStore
import com.nuvio.tv.domain.model.MDBListSettings
import com.nuvio.tv.domain.model.MetaPreview
import com.nuvio.tv.ui.screens.home.ContinueWatchingItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** The number a list was sorted or filtered with; [origin] is an MDBList site, or null when the list itself gave it. */
data class ListScore(val origin: String?, val percent: Int)

/** The scores to show on a poster, the most important one first. */
internal fun posterScores(
    scores: Map<String, Int>,
    sites: List<String>,
    listScore: ListScore? = null
): List<ListScore> =
    (listOfNotNull(listScore) + sites.filter { it != listScore?.origin }.mapNotNull { site ->
        scores[site]?.let { ListScore(site, it) }
    }).take(MAX_POSTER_SCORES)

/** The sites to show on posters; null when the app draws no labels of its own, and then nothing is asked either. */
internal fun posterScoreSites(choice: PosterScoresChoice, settings: MDBListSettings, isActive: Boolean): List<String>? =
    if (choice == PosterScoresChoice.OWN_LABELS && isActive) settings.enabledRatingOrder() else null

/** The number of a continue watching entry; one of a media server brings its numbers in [numbers]. */
internal fun ContinueWatchingItem.mdbListRef(numbers: ServerTitleNumbers.Known): MdbListTitleRef? = when (this) {
    is ContinueWatchingItem.InProgress ->
        mdbListRef(progress.contentId, progress.contentType, numbers.of(progress.contentId))
    is ContinueWatchingItem.NextUp -> mdbListRef(info.contentId, info.contentType, numbers.of(info.contentId))
}

/**
 * The loaded titles of a row, list or grid, for its posters to take along in a question. Equal for the same
 * list, so a recomposition asks nothing. The numbers are only read when a poster needs them, off the interface thread.
 */
@Immutable
class PosterScoresList private constructor(
    private val items: List<*>,
    private val read: (ServerTitleNumbers.Known) -> List<MdbListTitleRef>
) {
    @Volatile
    private var last: Pair<ServerTitleNumbers.Known, List<MdbListTitleRef>>? = null

    internal fun refs(numbers: ServerTitleNumbers.Known): List<MdbListTitleRef> =
        last?.takeIf { it.first === numbers }?.second ?: read(numbers).also { last = numbers to it }

    override fun equals(other: Any?): Boolean = other is PosterScoresList && other.items === items

    // Lists compare by identity here, and their own hash would read every title.
    override fun hashCode(): Int = items.size

    companion object {
        val Empty = PosterScoresList(emptyList<MetaPreview>()) { emptyList() }

        /** For lists with other entries between the titles, which [read] gives nothing for. */
        internal fun <T> ofRefs(items: List<T>, read: (T, ServerTitleNumbers.Known) -> MdbListTitleRef?) =
            PosterScoresList(items) { numbers -> items.mapNotNull { read(it, numbers) } }

        fun of(items: List<MetaPreview>) = ofRefs(items) { item, numbers -> item.mdbListRef(numbers) }

        fun <T> of(items: List<T>, preview: (T) -> MetaPreview?) =
            ofRefs(items) { item, numbers -> preview(item)?.mdbListRef(numbers) }

        fun ofContinueWatching(items: List<ContinueWatchingItem>) =
            ofRefs(items) { item, numbers -> item.mdbListRef(numbers) }
    }
}

/** Where posters get their scores; the app has one, tests bring their own. */
internal interface PosterScoresSource {
    val sites: StateFlow<List<String>?>
    val state: StateFlow<MdbListScoresState>
    val numbers: StateFlow<ServerTitleNumbers.Known>

    /** Asks for missing scores of [visible] titles, and keeps them on the screen until it is cancelled. */
    suspend fun show(visible: List<MdbListTitleRef>, loadedAround: List<MdbListTitleRef>): Nothing
}

/** For previews and tests of other things: no labels, no questions. */
internal object NoPosterScores : PosterScoresSource {
    override val sites = MutableStateFlow<List<String>?>(null)
    override val state = MutableStateFlow(MdbListScoresState())
    override val numbers = MutableStateFlow(ServerTitleNumbers.Known())
    override suspend fun show(visible: List<MdbListTitleRef>, loadedAround: List<MdbListTitleRef>): Nothing =
        awaitCancellation()
}

/** The app's [PosterScoresSource]. */
@Singleton
class AppPosterScores @Inject internal constructor(
    scores: MdbListScoresRepository,
    settings: MDBListSettingsDataStore,
    choices: PosterScoresSettingsDataStore
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    internal val source: PosterScoresSource = object : PosterScoresSource {
        override val sites = combine(choices.choice, settings.settings, scores.isActive, ::posterScoreSites)
            .stateIn(scope, SharingStarted.Eagerly, null)
        override val state = scores.state
        override val numbers = scores.serverTitles.known
        override suspend fun show(visible: List<MdbListTitleRef>, loadedAround: List<MdbListTitleRef>): Nothing =
            scores.show(visible, loadedAround)
    }

    init {
        scope.launch { choices.keepSettled() }
    }
}

private const val MAX_POSTER_SCORES = 3
