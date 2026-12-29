package com.nuvio.app.features.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi

/** The audio tracks a source last reported, which the player still lists while that source reloads. */
@OptIn(UnstableApi::class)
internal class ListedAudioTracks {
    private var source: String? = null
    private var formats = emptyList<Format>()

    fun update(source: String, tracks: Tracks) {
        val listed = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }.map { it.mediaTrackGroup.getFormat(0) }
        if (listed.isEmpty()) return
        this.source = source
        formats = listed
    }

    /** What is known about the track at [index] of [source]; its id only if no other track has the same one. */
    fun formatAt(source: String, index: Int): Format {
        val format = formats.getOrNull(index)?.takeIf { source == this.source } ?: return Format.Builder().build()
        return if (formats.count { it.id == format.id } == 1) format else format.buildUpon().setId(null).build()
    }
}
