package com.nuvio.tv.data.local

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.mdblist.MdbListServer
import com.nuvio.tv.domain.model.MDBListSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MDBListSettingsDataStore @Inject constructor(
    private val factory: ProfileDataStoreFactory,
    private val profileManager: ProfileManager
) {
    companion object {
        private const val FEATURE = "mdblist_settings"

        /** Not one of the synchronised features: the address and key of the scores server stay on this device. */
        internal const val SERVER_FEATURE = "mdblist_server"
    }

    private fun store(profileId: Int = profileManager.activeProfileId.value) =
        factory.get(profileId, FEATURE)

    private val enabledKey = booleanPreferencesKey("mdblist_enabled")
    private val apiKeyKey = stringPreferencesKey("mdblist_api_key")
    private val showTraktKey = booleanPreferencesKey("mdblist_show_trakt")
    private val showImdbKey = booleanPreferencesKey("mdblist_show_imdb")
    private val showTmdbKey = booleanPreferencesKey("mdblist_show_tmdb")
    private val showLetterboxdKey = booleanPreferencesKey("mdblist_show_letterboxd")
    private val showTomatoesKey = booleanPreferencesKey("mdblist_show_tomatoes")
    private val showAudienceKey = booleanPreferencesKey("mdblist_show_audience")
    private val showMetacriticKey = booleanPreferencesKey("mdblist_show_metacritic")
    private val showMalKey = booleanPreferencesKey("mdblist_show_mal")
    private val showOnHeroKey = booleanPreferencesKey("mdblist_show_on_hero")
    private val ratingOrderKey = stringPreferencesKey("mdblist_rating_order")

    private val serverAddressKey = stringPreferencesKey("address")
    private val serverKeyKey = stringPreferencesKey("key")

    val settings: Flow<MDBListSettings> = profileManager.activeProfileId.flatMapLatest { pid ->
        combine(factory.get(pid, FEATURE).data, factory.get(pid, SERVER_FEATURE).data) { prefs, serverPrefs ->
            MDBListSettings(
                enabled = prefs[enabledKey] ?: false,
                apiKey = prefs[apiKeyKey] ?: "",
                showTrakt = prefs[showTraktKey] ?: true,
                showImdb = prefs[showImdbKey] ?: true,
                showTmdb = prefs[showTmdbKey] ?: true,
                showLetterboxd = prefs[showLetterboxdKey] ?: true,
                showTomatoes = prefs[showTomatoesKey] ?: true,
                showAudience = prefs[showAudienceKey] ?: true,
                showMetacritic = prefs[showMetacriticKey] ?: true,
                showMal = prefs[showMalKey] ?: true,
                showOnHero = prefs[showOnHeroKey] ?: false,
                ratingOrder = prefs[ratingOrderKey]?.split(",")?.filter { it.isNotBlank() }
                    ?: MDBListSettings.DEFAULT_RATING_ORDER,
                server = MdbListServer.of(serverPrefs[serverAddressKey].orEmpty(), serverPrefs[serverKeyKey].orEmpty())
            )
        }
    }

    /** What is stored for the scores server; an address can be there without a key. */
    val serverForm: Flow<MdbListServerForm> = profileManager.activeProfileId.flatMapLatest { pid ->
        factory.get(pid, SERVER_FEATURE).data.map {
            MdbListServerForm(it[serverAddressKey].orEmpty(), it[serverKeyKey].orEmpty(), pid)
        }
    }

    /** Stores the pair in one step, for [profileId] only. There is no key without an address. */
    suspend fun setServer(address: String, key: String, profileId: Int) {
        val normalized = MdbListServer.normalizeAddress(address)
        factory.get(profileId, SERVER_FEATURE).edit { prefs ->
            if (normalized == null) prefs.remove(serverAddressKey) else prefs[serverAddressKey] = normalized
            if (normalized == null || key.isBlank()) prefs.remove(serverKeyKey) else prefs[serverKeyKey] = key.trim()
        }
    }

    suspend fun setEnabled(enabled: Boolean) {
        store().edit { it[enabledKey] = enabled }
    }

    suspend fun setApiKey(apiKey: String) {
        store().edit { it[apiKeyKey] = apiKey.trim() }
    }

    suspend fun setShowTrakt(enabled: Boolean) {
        store().edit { it[showTraktKey] = enabled }
    }

    suspend fun setShowImdb(enabled: Boolean) {
        store().edit { it[showImdbKey] = enabled }
    }

    suspend fun setShowTmdb(enabled: Boolean) {
        store().edit { it[showTmdbKey] = enabled }
    }

    suspend fun setShowLetterboxd(enabled: Boolean) {
        store().edit { it[showLetterboxdKey] = enabled }
    }

    suspend fun setShowTomatoes(enabled: Boolean) {
        store().edit { it[showTomatoesKey] = enabled }
    }

    suspend fun setShowAudience(enabled: Boolean) {
        store().edit { it[showAudienceKey] = enabled }
    }

    suspend fun setShowMetacritic(enabled: Boolean) {
        store().edit { it[showMetacriticKey] = enabled }
    }

    suspend fun setShowMal(enabled: Boolean) {
        store().edit { it[showMalKey] = enabled }
    }

    suspend fun setShowOnHero(enabled: Boolean) {
        store().edit { it[showOnHeroKey] = enabled }
    }

    suspend fun setRatingOrder(order: List<String>) {
        store().edit { it[ratingOrderKey] = order.joinToString(",") }
    }
}

/** The stored address and key of the scores server of one profile. */
data class MdbListServerForm(val address: String = "", val key: String = "", val profileId: Int = 0) {
    override fun toString(): String = "MdbListServerForm()"
}
