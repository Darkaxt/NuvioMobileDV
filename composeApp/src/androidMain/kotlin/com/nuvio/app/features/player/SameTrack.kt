package com.nuvio.app.features.player

import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi

/**
 * Finds the track that was [selected] at [index] among the [formats] of a reloaded source, which can number
 * its tracks differently. Several tracks can share a label, so then the mix and at last the place decide.
 */
@OptIn(UnstableApi::class)
internal fun indexOfSameTrack(formats: List<Format>, selected: Format, index: Int): Int {
    if (!selected.id.isNullOrBlank()) {
        // Ids can repeat too, so the same place goes first.
        if (formats.getOrNull(index)?.id == selected.id) return index
        formats.indexOfFirst { it.id == selected.id }.takeIf { it >= 0 }?.let { return it }
    }
    val hasLanguage = !selected.language.isNullOrBlank()
    val sameLanguage = formats.indices.filter { !hasLanguage || formats[it].language.equals(selected.language, ignoreCase = true) }
    val sameLabel = sameLanguage.filter {
        !selected.label.isNullOrBlank() && formats[it].label.equals(selected.label, ignoreCase = true)
    }
    val candidates = sameLabel.ifEmpty { if (hasLanguage) sameLanguage else emptyList() }
    val sameMix = candidates.filter {
        val format = formats[it]
        format.sampleMimeType == selected.sampleMimeType && format.codecs == selected.codecs &&
            format.channelCount == selected.channelCount && format.roleFlags == selected.roleFlags
    }
    return when {
        sameLabel.size == 1 -> sameLabel.first()
        index in sameMix -> index
        sameMix.isNotEmpty() -> sameMix.first()
        index in sameLabel -> index
        else -> sameLabel.firstOrNull() ?: index
    }
}
