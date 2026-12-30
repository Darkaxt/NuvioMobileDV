package com.nuvio.tv.core.auth

import android.content.Context
import android.util.Log
import com.nuvio.tv.data.simkl.SimklSyncRepository
import com.nuvio.tv.data.repository.WatchProgressRepositoryImpl
import com.nuvio.tv.data.repository.TraktProgressService
import com.nuvio.tv.data.local.WatchedSeriesStateHolder
import com.nuvio.tv.core.cloud.CloudLibraryPlaybackProgressStore
import com.nuvio.tv.core.cloud.CloudLibraryPlaybackSessionStore
import com.nuvio.tv.core.network.AccountHttpCaches
import com.nuvio.tv.core.player.ExternalPlaybackTracker
import com.nuvio.tv.core.recommendations.TvRecommendationManager
import com.nuvio.tv.core.runtime.PluginRuntimeHooks
import com.nuvio.tv.data.local.AccountStores
import com.nuvio.tv.data.repository.AddonRepositoryImpl
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * What a sign-out clears outside the settings of the profiles. Not on the main thread.
 * [Lazy]: the tracker, the addons and what holds watched titles need AuthManager, which needs this.
 */
@Singleton
class AccountSessionCleaner @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val externalPlayback: Lazy<ExternalPlaybackTracker>,
    private val addons: Lazy<AddonRepositoryImpl>,
    private val watchProgress: Lazy<WatchProgressRepositoryImpl>,
    private val watchedBadges: Lazy<WatchedSeriesStateHolder>,
    private val trakt: Lazy<TraktProgressService>,
    private val simkl: Lazy<SimklSyncRepository>,
    private val cloudPositions: CloudLibraryPlaybackProgressStore,
    private val cloudSessions: CloudLibraryPlaybackSessionStore,
    private val recommendations: Lazy<TvRecommendationManager>
) {
    /** Before the settings are cleared: a playback that still runs must not save into the empty ones. */
    suspend fun forgetPlayback() {
        attempt("the external player") { externalPlayback.get().forgetAccount() }
        // The sessions first: without one, no position is saved.
        attempt("cloud library sessions") { cloudSessions.clear() }
        attempt("cloud library positions") { cloudPositions.clear() }
        attempt("the Watch Next row of the system") { recommendations.get().forgetAccount() }
    }

    /** What is kept in memory of what was watched. After the keys of the trackers are cleared, or they fill it again. */
    suspend fun forgetWatched() {
        attempt("the marks not confirmed yet") { watchProgress.get().forgetAccount() }
        attempt("the badges of watched series") { watchedBadges.get().forgetAccount() }
        attempt("what Trakt answered") { trakt.get().forgetAccount() }
        attempt("what Simkl answered") { simkl.get().forgetAccount() }
    }

    /** After the settings are cleared: as long as the addresses of the addons are there, they are asked again. */
    suspend fun forgetAddons() {
        attempt("addon manifests") { addons.get().forgetAccount() }
        AccountStores.clearedByName.forEach { name ->
            attempt(name) { context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit() }
        }
        attempt("extensions") { PluginRuntimeHooks.forgetAccount(context) }
        attempt("HTTP caches") { AccountHttpCaches.clear(context.cacheDir) }
    }

    private suspend fun attempt(what: String, clear: suspend () -> Unit) {
        runCatching { clear() }.onFailure { Log.w("AccountDataReset", "Failed to clear $what", it) }
    }
}
