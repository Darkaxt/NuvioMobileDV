package com.nuvio.tv.data.mdblist

import android.util.Log
import com.nuvio.tv.data.mediaserver.ServerItemRef
import com.nuvio.tv.core.tracking.TrackingExternalIds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * The IMDb and TMDB numbers of media server titles, for places that know only the server's own id, such as continue
 * watching. Those of played and opened titles stay on the device; nothing of this is synchronised or asked for.
 */
internal class ServerTitleNumbers(
    private val storage: MdbListScoresStorage,
    private val scope: CoroutineScope,
    private val maxKept: Int = 2_000,
) {
    @Serializable
    private data class StoredTitle(val id: String, val imdb: String? = null, val tmdb: Long? = null)

    /** Each by the id of the title, the oldest first; [seen] is only in memory. */
    data class Known(
        val kept: Map<String, TrackingExternalIds> = emptyMap(),
        val seen: Map<String, TrackingExternalIds> = emptyMap(),
        /** Those of the library, which keeps them itself. */
        val saved: Map<String, TrackingExternalIds> = emptyMap(),
        /** How often all of it was wiped; what was read before the last time is not written any more. */
        val generation: Int = 0,
    ) {
        fun of(id: String): TrackingExternalIds? = seen[id] ?: kept[id] ?: saved[id]
    }

    private val lock = Any()
    private val json = Json { ignoreUnknownKeys = true }
    private var isLoaded = false
    private val _known = MutableStateFlow(Known())
    val known: StateFlow<Known> = _known.asStateFlow()

    init {
        scope.launch { synchronized(lock) { load() } }
    }

    /** The media server titles in the library, with the numbers that were saved with them. */
    fun setSaved(titles: Map<String, TrackingExternalIds>) {
        val saved = titles.mapNotNull { (id, ids) -> ids.numbers()?.let { id to it } }.toMap()
        _known.update { it.copy(saved = saved) }
    }

    /** Titles that the server listed. */
    fun see(titles: Map<String, TrackingExternalIds>) {
        val found = titles.filterKeys { ServerItemRef.isServerId(it) }.mapNotNull { (id, ids) -> ids.numbers()?.let { id to it } }.toMap()
        if (found.isEmpty()) return
        _known.update { now ->
            val seen = now.seen + found
            now.copy(seen = if (seen.size > MAX_SEEN) found else seen)
        }
    }

    /** The title [id] is played or its page was opened, so its numbers are kept, those of [ids] or the ones it was listed with. */
    fun keep(id: String, ids: TrackingExternalIds? = null) {
        if (!ServerItemRef.isServerId(id)) return
        ids?.let { see(mapOf(id to it)) }
        val now = _known.value
        val numbers = now.seen[id]?.takeIf { it != now.kept[id] } ?: return
        scope.launch {
            synchronized(lock) {
                if (_known.value.generation != now.generation) return@synchronized
                load()
                val kept = (_known.value.kept - id + (id to numbers)).entries.toList().takeLast(maxKept).associate { it.key to it.value }
                // Without room on the device it stays one of the seen titles, and is tried again the next time.
                runCatching {
                    storage.write(
                        MdbListScoresStorage.SERVER_TITLES,
                        json.encodeToString(kept.map { (title, own) -> StoredTitle(title, own.imdb, own.tmdb) }),
                    )
                }.onSuccess { _known.update { it.copy(kept = kept) } }
                    .onFailure { Log.w(SCORES_LOG_TAG, "The numbers of a server title could not be saved") }
            }
        }
    }

    /** Forgets all titles, on the device too, and those that were still to be written. */
    fun wipe() = synchronized(lock) {
        isLoaded = true
        _known.update { Known(saved = it.saved, generation = it.generation + 1) }
        storage.clear(MdbListScoresStorage.SERVER_TITLES)
    }

    private fun load() {
        if (isLoaded) return
        isLoaded = true
        // A damaged file counts as empty.
        val stored = runCatching {
            storage.read(MdbListScoresStorage.SERVER_TITLES)?.let { json.decodeFromString<List<StoredTitle>>(it) }
        }.getOrNull().orEmpty()
        _known.update { now -> now.copy(kept = stored.associate { it.id to TrackingExternalIds(it.imdb, it.tmdb) }) }
    }

    private fun TrackingExternalIds.numbers(): TrackingExternalIds? =
        TrackingExternalIds(imdb = imdb?.takeIf(String::isNotBlank), tmdb = tmdb?.takeIf { it > 0 }).takeIf { it.hasAny }

    companion object {
        private const val MAX_SEEN = 5_000
    }
}
