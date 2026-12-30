package com.nuvio.tv.data.local

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.nuvio.tv.core.poster.CustomPosterScreen
import com.nuvio.tv.core.poster.PosterScoresChoice
import com.nuvio.tv.core.poster.PosterScoresDecision
import com.nuvio.tv.core.poster.PosterScoresInputs
import com.nuvio.tv.core.poster.decide
import com.nuvio.tv.core.poster.hasRatingAddressInApp
import com.nuvio.tv.core.profile.ProfileManager
import com.nuvio.tv.data.mdblist.MdbListScoresRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The choice for scores on posters, for each profile. The one the user made is synchronised with the layout settings;
 * a copy stays on the device, so that settings from an older app, which has no choice, do not undo it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class PosterScoresSettingsDataStore @Inject internal constructor(
    private val factory: ProfileDataStoreFactory,
    private val profileManager: ProfileManager,
    private val scores: MdbListScoresRepository
) {
    private class State(val profileId: Int, val copy: PosterScoresChoice?, val decision: PosterScoresDecision)

    /** Whether MDBList can be asked, which our own labels need. */
    internal val isMdbListActive: Flow<Boolean> get() = scores.isActive

    private val state: Flow<State> = profileManager.activeProfileId.flatMapLatest { profileId ->
        combine(
            factory.get(profileId, LAYOUT_FEATURE).data,
            factory.get(profileId, FEATURE).data,
            scores.isActive
        ) { layout, copy, isMdbListActive ->
            val inputs = PosterScoresInputs(
                stored = storedPosterScoresChoice(layout, copy),
                hasRatingAddress = hasRatingAddressInApp(
                    layout[addressKey].orEmpty(),
                    CustomPosterScreen.fromStorageValue(layout[screensKey])
                ),
                mdbListActive = isMdbListActive
            )
            State(profileId, PosterScoresChoice.fromKey(copy[choiceKey]), inputs.decide())
        }
    }

    val choice: Flow<PosterScoresChoice> = state.map { it.decision.choice }.distinctUntilChanged()

    suspend fun setChoice(choice: PosterScoresChoice) {
        val profileId = profileManager.activeProfileId.value
        factory.get(profileId, LAYOUT_FEATURE).edit { it[choiceKey] = choice.key }
        factory.get(profileId, FEATURE).edit { it[choiceKey] = choice.key }
    }

    /** Stores what the first start after the update settled, and copies a choice that came from another device. */
    internal suspend fun keepSettled() {
        state.collect { now ->
            if (now.decision.isSettled && now.copy != now.decision.choice) {
                factory.get(now.profileId, FEATURE).edit { it[choiceKey] = now.decision.choice.key }
            }
        }
    }

    internal companion object {
        /** Not one of the synchronised features. */
        const val FEATURE = "poster_scores"
        private const val LAYOUT_FEATURE = "layout_settings"
        private val choiceKey = stringPreferencesKey("poster_scores")
        private val addressKey = stringPreferencesKey("custom_poster_url_pattern")
        private val screensKey = stringPreferencesKey("custom_poster_enabled_screens")

        fun storedPosterScoresChoice(layout: Preferences, copy: Preferences): PosterScoresChoice? =
            PosterScoresChoice.fromKey(layout[choiceKey]) ?: PosterScoresChoice.fromKey(copy[choiceKey])
    }
}
