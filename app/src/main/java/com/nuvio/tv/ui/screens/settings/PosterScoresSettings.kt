package com.nuvio.tv.ui.screens.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.nuvio.tv.R
import com.nuvio.tv.core.poster.CustomPosterUrlResolver
import com.nuvio.tv.core.poster.PosterScoresChoice
import com.nuvio.tv.data.local.PosterScoresSettingsDataStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PosterScoresUiState(
    /** Null until the stored one is read. */
    val choice: PosterScoresChoice? = null,
    val isMdbListActive: Boolean = false
)

@HiltViewModel
class PosterScoresSettingsViewModel @Inject constructor(
    private val store: PosterScoresSettingsDataStore
) : ViewModel() {
    val uiState: StateFlow<PosterScoresUiState> = combine(store.choice, store.isMdbListActive, ::PosterScoresUiState)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PosterScoresUiState())

    fun choose(choice: PosterScoresChoice) {
        viewModelScope.launch { store.setChoice(choice) }
    }
}

/** The choice for scores on posters above the custom poster address [address], which [addressSettings] show. */
@Composable
internal fun PosterScoresSection(
    address: String,
    viewModel: PosterScoresSettingsViewModel = hiltViewModel(),
    addressSettings: @Composable (unusedNote: String?) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    PosterScoresChoiceRows(state, address, viewModel::choose)
    SettingsSectionLabel(text = stringResource(R.string.layout_custom_poster_title))
    addressSettings(unusedAddressNote(address, state.choice))
}

/** Our own labels, a rating service, or off; the row's circle says which one is chosen. */
@Composable
internal fun PosterScoresChoiceRows(
    state: PosterScoresUiState,
    address: String,
    onChoose: (PosterScoresChoice) -> Unit
) {
    SettingsSectionLabel(text = stringResource(R.string.poster_scores_title))
    Column(Modifier.selectableGroup()) {
        PosterScoresChoice.entries.forEach { option ->
            val isChosen = option == state.choice
            SettingsActionRow(
                title = stringResource(option.title()),
                subtitle = stringResource(option.description(state.isMdbListActive, address)),
                onClick = { onChoose(option) },
                trailingIcon = if (isChosen) Icons.Default.RadioButtonChecked else Icons.Default.RadioButtonUnchecked,
                modifier = Modifier
                    .testTag("poster_scores_${option.key}")
                    .semantics {
                        role = Role.RadioButton
                        selected = isChosen
                    }
            )
        }
    }
}

/** Why the address set by the user is not used in the app now, or null when it is. */
@Composable
private fun unusedAddressNote(address: String, choice: PosterScoresChoice?): String? =
    if (choice == null || choice == PosterScoresChoice.RATING_SERVICE || !CustomPosterUrlResolver.isRatingPosterUrl(address)) {
        null
    } else {
        stringResource(R.string.poster_scores_address_unused, stringResource(choice.title()))
    }

private fun PosterScoresChoice.title(): Int = when (this) {
    PosterScoresChoice.OWN_LABELS -> R.string.poster_scores_own
    PosterScoresChoice.RATING_SERVICE -> R.string.poster_scores_service
    PosterScoresChoice.OFF -> R.string.poster_scores_off
}

private fun PosterScoresChoice.description(isMdbListActive: Boolean, address: String): Int = when (this) {
    PosterScoresChoice.OWN_LABELS ->
        if (isMdbListActive) R.string.poster_scores_own_description else R.string.poster_scores_own_connect
    PosterScoresChoice.RATING_SERVICE ->
        if (CustomPosterUrlResolver.isRatingPosterUrl(address)) {
            R.string.poster_scores_service_description
        } else {
            R.string.poster_scores_service_address
        }
    PosterScoresChoice.OFF -> R.string.poster_scores_off_description
}
