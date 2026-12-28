package com.nuvio.app.features.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.app.features.streams.CompiledStreamBadgeFilter
import com.nuvio.app.features.streams.StreamBadge
import com.nuvio.app.features.streams.StreamBadgeImage
import com.nuvio.app.features.streams.isDrawable
import com.nuvio.app.features.streams.StreamBadgeMatcher
import com.nuvio.app.features.streams.StreamBadgeSettingsRepository
import com.nuvio.app.features.streams.dedupePerSlot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun PlayerScreenRuntime.rememberPlayerBadges(): List<StreamBadge> {
    val settings by remember {
        StreamBadgeSettingsRepository.ensureLoaded()
        StreamBadgeSettingsRepository.uiState
    }.collectAsStateWithLifecycle()
    if (!settings.showInPlayer) return emptyList()
    val controller = playerController
    LaunchedEffect(controller, activeSourceUrl, selectedAudioIndex, controlsVisible, playbackSnapshot.isLoading) {
        if (controller != null && controlsVisible && !playbackSnapshot.isLoading) {
            streamMediaInfo = controller.getMediaInfo()
        }
    }
    val track = audioTracks.firstOrNull { it.index == selectedAudioIndex }
    val languageName = track?.language?.let(::languageLabelResForCode)?.let { stringResource(it) }
    val text = playbackMatchText(streamMediaInfo, listOfNotNull(track?.language, languageName))
    // Keep candidates separate so regex lookaheads in one don't bleed into another.
    // Collapse whitespace so \n in stream names doesn't break single-line regex patterns.
    val metaCandidates = listOfNotNull(
        activeSourceFilename?.trim()?.takeIf { it.isNotBlank() },
        activeStreamTitle.trim().takeIf { it.isNotBlank() }
    )
    // Refine decoder text with details the decoder can't report (Atmos in MKV, DTS-HD MA vs HRA,
    // HDR10+) before group exclusion runs, so those badges aren't lost.
    val playbackCandidate = refinePlaybackText(text, metaCandidates).takeIf { it.isNotBlank() }
    val rules = remember(settings.rules, settings.playerBadgeSource) {
        settings.rules.forPlayer(settings.playerBadgeSource)
    }
    // A large badge pack takes long to compile and match, so neither runs on the main thread.
    val filters by produceState<List<CompiledStreamBadgeFilter>?>(initialValue = null, rules) {
        value = withContext(Dispatchers.Default) { StreamBadgeMatcher.compile(rules) }
    }
    // Another stream starts without the last one's badges; new decoder details keep them until matched.
    return key(metaCandidates) {
        produceState(initialValue = emptyList<StreamBadge>(), filters, playbackCandidate) {
            val compiled = filters ?: return@produceState
            value = withContext(Dispatchers.Default) {
                dedupePerSlot(
                    StreamBadgeMatcher.matchedPlayerBadges(playbackCandidate, metaCandidates, compiled)
                        .filter { it.isDrawable() },
                )
            }
        }.value
    }
}

/**
 * The media labels, as large as the stream cards' (Settings > Streams > Badge size); wraps where the row is full, and
 * leaves out the rows that do not fit in full.
 */
@Composable
internal fun PlayerBadges(
    badges: List<StreamBadge>,
    modifier: Modifier = Modifier,
) {
    Layout(content = { badges.forEach { StreamBadgeImage(badge = it) } }, modifier = modifier) { measurables, constraints ->
        val gap = 4.dp.roundToPx()
        val rows = mutableListOf<MutableList<Placeable>>()
        var width = 0
        measurables.forEach { measurable ->
            val label = measurable.measure(Constraints(maxWidth = constraints.maxWidth))
            if (rows.isEmpty() || width + gap + label.width > constraints.maxWidth) {
                rows += mutableListOf(label)
                width = label.width
            } else {
                rows.last() += label
                width += gap + label.width
            }
        }
        var height = 0
        val shown = rows.map { row -> row to row.maxOf { it.height } }.takeWhile { (_, rowHeight) ->
            val bottom = height + (if (height > 0) gap else 0) + rowHeight
            (bottom <= constraints.maxHeight).also { fits -> if (fits) height = bottom }
        }
        val rowWidth = shown.maxOfOrNull { (row, _) -> row.sumOf { it.width } + gap * (row.size - 1) } ?: 0
        layout(constraints.constrainWidth(rowWidth), constraints.constrainHeight(height)) {
            var y = 0
            shown.forEach { (row, rowHeight) ->
                var x = 0
                row.forEach { label ->
                    label.place(x, y + (rowHeight - label.height) / 2)
                    x += label.width + gap
                }
                y += rowHeight + gap
            }
        }
    }
}
