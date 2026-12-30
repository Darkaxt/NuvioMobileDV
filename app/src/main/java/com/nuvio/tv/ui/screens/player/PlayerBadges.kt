package com.nuvio.tv.ui.screens.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nuvio.tv.core.streams.StreamBadgeMatcher
import com.nuvio.tv.domain.model.StreamBadge
import com.nuvio.tv.ui.components.StreamImportedBadgeChip
import com.nuvio.tv.ui.theme.NuvioTheme
import com.nuvio.tv.ui.util.languageCodeToName

@Composable
internal fun rememberPlayerBadges(viewModel: PlayerViewModel, uiState: PlayerUiState): List<StreamBadge> {
    val filters = uiState.playerBadgeFilters
    var mediaInfo by remember { mutableStateOf(PlayerMediaInfo()) }
    var streamFilename by remember { mutableStateOf<String?>(null) }
    val selectedAudio = uiState.audioTracks.firstOrNull { it.isSelected }
    LaunchedEffect(
        filters,
        uiState.showControls,
        uiState.isBuffering,
        uiState.currentStreamUrl,
        uiState.internalPlayerEngine,
        selectedAudio?.index
    ) {
        if (filters.isNotEmpty() && uiState.showControls && !uiState.isBuffering) {
            mediaInfo = viewModel.playerMediaInfo()
            streamFilename = viewModel.playerStreamFilename()
        }
    }
    if (filters.isEmpty()) return emptyList()
    val language = selectedAudio?.language
    val text = playbackMatchText(mediaInfo, listOfNotNull(language, language?.let(::languageCodeToName)))
    // Keep candidates separate so regex lookaheads in one don't bleed into another.
    // Collapse whitespace so \n in stream names doesn't break single-line regex patterns.
    val metaCandidates = listOfNotNull(
        streamFilename?.trim()?.takeIf { it.isNotBlank() },
        uiState.currentStreamName?.trim()?.takeIf { it.isNotBlank() }
    )
    // Refine decoder text with details the decoder can't report (Atmos in MKV, DTS-HD MA vs HRA,
    // HDR10+) before group exclusion runs, so those badges aren't lost.
    val playbackCandidate = refinePlaybackText(text, metaCandidates).takeIf { it.isNotBlank() }
    return remember(playbackCandidate, metaCandidates, filters) {
        StreamBadgeMatcher.matchedPlayerBadges(playbackCandidate, metaCandidates, filters)
            .filter { it.imageURL.isNotBlank() }
    }
}

/**
 * The media labels in the top left corner, the clock being at the other end. The parental guide and the statistics
 * show in the same corner and go first; in a party its pill is in the middle of the top edge, so the labels go below.
 */
@Composable
internal fun BoxScope.PlayerBadgesCorner(badges: List<StreamBadge>, uiState: PlayerUiState, partyActive: Boolean) {
    val cornerTaken = (uiState.showParentalGuide && uiState.parentalWarnings.isNotEmpty()) ||
        (uiState.playerStatsHudEnabled && uiState.playerStatsHudButtonAvailable)
    if (badges.isEmpty() || cornerTaken) return
    PlayerBadges(
        badges = badges,
        modifier = Modifier
            .align(Alignment.TopStart)
            .padding(
                start = NuvioTheme.spacing.xxl,
                top = if (partyActive) 76.dp else NuvioTheme.spacing.xl,
                end = 160.dp
            )
    )
}

/** The media labels, half as large again as on the stream cards; wraps where the row is full. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlayerBadges(
    badges: List<StreamBadge>,
    modifier: Modifier = Modifier
) {
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        badges.forEach { StreamImportedBadgeChip(badge = it, imageHeight = 24.dp) }
    }
}
