package com.nuvio.tv.core.auth

import android.content.Context
import android.util.Log
import com.nuvio.tv.core.cloud.CloudLibraryPlaybackProgressStore
import com.nuvio.tv.core.cloud.CloudLibraryPlaybackSessionStore
import com.nuvio.tv.core.network.AccountHttpCaches
import com.nuvio.tv.core.player.ExternalPlaybackTracker
import com.nuvio.tv.data.local.AccountStores
import com.nuvio.tv.data.repository.AddonRepositoryImpl
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton
import okhttp3.OkHttpClient

/**
 * What a sign-out clears outside the settings of the profiles. Not on the main thread.
 * [Lazy]: the tracker and the addons need AuthManager, which needs this.
 */
@Singleton
class AccountSessionCleaner @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val externalPlayback: Lazy<ExternalPlaybackTracker>,
    private val addons: Lazy<AddonRepositoryImpl>,
    private val cloudPositions: CloudLibraryPlaybackProgressStore,
    private val cloudSessions: CloudLibraryPlaybackSessionStore,
    private val httpClient: OkHttpClient,
    @param:Named("addonPermissive") private val addonHttpClient: OkHttpClient
) {
    /** Before the settings are cleared: a playback that still runs must not save into the empty ones. */
    suspend fun forgetPlayback() {
        attempt("the external player") { externalPlayback.get().forgetAccount() }
        // The sessions first: without one, no position is saved.
        attempt("cloud library sessions") { cloudSessions.clear() }
        attempt("cloud library positions") { cloudPositions.clear() }
    }

    /** After the settings are cleared: as long as the addresses of the addons are there, they are asked again. */
    suspend fun forgetAddons() {
        attempt("addon manifests") { addons.get().forgetAccount() }
        AccountStores.clearedByName.forEach { name ->
            attempt(name) { context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit() }
        }
        attempt("HTTP caches") { AccountHttpCaches.clear(httpClient, addonHttpClient) }
    }

    private suspend fun attempt(what: String, clear: suspend () -> Unit) {
        runCatching { clear() }.onFailure { Log.w("AccountDataReset", "Failed to clear $what", it) }
    }
}
