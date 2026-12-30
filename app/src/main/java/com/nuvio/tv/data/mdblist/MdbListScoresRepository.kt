package com.nuvio.tv.data.mdblist

import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.local.MDBListSettingsDataStore
import com.nuvio.tv.domain.model.MDBListSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** The one [MdbListScoresStore] of the app, for the profile and account in use. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class MdbListScoresRepository(
    private val client: MdbListRatingsClient,
    private val authStore: MdbListAuthStore,
    private val quota: MdbListQuota,
    private val settingsDataStore: MDBListSettingsDataStore,
    private val profileManager: ProfileManager,
    storage: MdbListScoresStorage,
    /** The profile's scores server, for the settings too. */
    val server: MdbListServerSource,
    /** The numbers of media server titles. */
    val serverTitles: ServerTitleNumbers,
    private val scope: CoroutineScope,
    private val nowEpochMs: () -> Long = System::currentTimeMillis
) {
    private class Loaded(val profileId: Int, val settings: MDBListSettings)

    private val loaded = MutableStateFlow<Loaded?>(null)
    private val disk = MdbListScoresDisk(storage)
    private val store = MdbListScoresStore(
        sources = listOf(server, MdbListDirectSource(client, quota, authStore::quotaAccounts, nowEpochMs)),
        disk = disk,
        scope = scope,
        access = ::access,
        accountName = { it.accountName(authStore::quotaAccounts) },
        nowEpochMs = nowEpochMs
    )

    init {
        scope.launch {
            profileManager.activeProfileId.flatMapLatest { profileId ->
                combine(settingsDataStore.settings, authStore.state) { settings, _ -> Loaded(profileId, settings) }
            }.collect {
                loaded.value = it
                store.sync()
            }
        }
    }

    val state: StateFlow<MdbListScoresState> get() = store.state

    /** The settings in use belong to one profile; those of the last one ask nobody any more. */
    private fun access(): MdbListScoresAccess? {
        val current = loaded.value?.takeIf { it.profileId == profileManager.activeProfileId.value } ?: return null
        return current.settings.scoresAccess(credential(current.settings))
    }

    private fun credential(settings: MDBListSettings): MdbListRatingsCredential? =
        client.credential(settings.apiKey)
            ?.takeIf { it !is MdbListRatingsCredential.Account || it.scope.profileId == profileManager.activeProfileId.value }

    fun isActive(settings: MDBListSettings): Boolean = settings.scoresAccess(credential(settings)) != null

    /** Whether scores can be asked for with the settings and account of the moment. */
    val isActive: Flow<Boolean> =
        combine(settingsDataStore.settings, authStore.state) { settings, _ -> isActive(settings) }.distinctUntilChanged()

    suspend fun show(visible: List<MdbListTitleRef>, loadedAround: List<MdbListTitleRef>): Nothing =
        store.show(visible, loadedAround)

    suspend fun answer(title: MdbListTitleRef, opened: Boolean): MdbListTitleScores? {
        awaitSettings()
        return store.answer(title, opened)
    }

    /** What the store has about [title], also what comes later. While it is collected the title counts as shown. */
    fun live(title: MdbListTitleRef): Flow<MdbListTitleScores?> = channelFlow {
        launch {
            state.map { it.session }.distinctUntilChanged().collectLatest { show(listOf(title), emptyList()) }
        }
        state.map { it.scores[title] }.distinctUntilChanged().collect { send(it) }
    }

    /**
     * Waits until at least one of [titles] has its answer, and gives all that are there. Those without one are asked
     * about, but one that failed for the list of [bar] only after [retry]; it throws when none can be answered now.
     */
    suspend fun load(titles: List<MdbListTitleRef>, bar: MdbListScoresStore.FilterBar): Map<MdbListTitleRef, MdbListTitleScores> {
        awaitSettings()
        val session = state.value.session
        try {
            store.request(titles, bar)
            return state.map { now ->
                val isOver = now.session != session || now.lists[bar]?.isLoading != true
                val found = titles.mapNotNull { title -> now.scores[title]?.let { title to it } }.toMap()
                when {
                    isOver -> found
                    else -> found.filterValues { it.isFresh(nowEpochMs()) }.takeIf { it.isNotEmpty() }
                }
            }.filterNotNull().first().ifEmpty { throw MdbListApiException(code = "no_scores") }
        } finally {
            store.request(emptyList(), bar)
        }
    }

    fun retry(bar: MdbListScoresStore.FilterBar) = store.retry(bar)

    /** The list of [bar] is open until this is cancelled; then its failures are forgotten. */
    suspend fun showFilterBar(bar: MdbListScoresStore.FilterBar): Nothing = store.showFilterBar(bar)

    /** After the start or a change of profile the settings come from the disk first. */
    private suspend fun awaitSettings() {
        loaded.first { it != null && it.profileId == profileManager.activeProfileId.value }
    }

    /** Each owner clears its own part, so that nothing it still has to write comes back. */
    fun wipe() {
        store.wipe()
        serverTitles.wipe()
        quota.wipe()
    }
}
