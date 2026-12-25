package com.nuvio.app.features.player

/**
 * Where the current playback is, or is seeking to. Null until it has shown something or was seeked: an
 * engine can call a requested start handled before it even opened the stream.
 */
internal val PlayerScreenRuntime.startedPositionMs: Long?
    get() = reachedPosition.headingMs
        ?.takeIf { initialSeekApplied && playbackSnapshotKey == activePlaybackKey }
        ?.coerceAtLeast(0L)

/**
 * Makes the next engine or source go on where this one is. One that never started leaves the requested
 * start, a position or a fraction, as it is. Call it before the active source or engine changes.
 */
internal fun PlayerScreenRuntime.keepPositionForReload() {
    val positionMs = startedPositionMs ?: return
    reachedPosition.carryOver()
    activeInitialPositionMs = positionMs
    activeInitialProgressFraction = null
}
