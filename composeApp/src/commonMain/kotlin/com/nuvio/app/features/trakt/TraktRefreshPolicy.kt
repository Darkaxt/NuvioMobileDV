package com.nuvio.app.features.trakt

import com.nuvio.app.features.tracking.TrackingRefreshIntent
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

internal const val TRAKT_AUTOMATIC_REFRESH_INTERVAL_MS = 5 * 60_000L
internal const val TRAKT_ERROR_RETRY_INTERVAL_MS = 60_000L

// Accessed under the sync repository's refresh gate. Profile reloads must keep server deadlines.
internal class TraktActivityLimits(private val timeSource: TimeSource = TimeSource.Monotonic) {
    private class Limit(val loginId: String, var account: String?, val until: TimeMark)
    private val limits = mutableListOf<Limit>()

    fun record(login: TraktLogin, retryAfterMs: Long) {
        limits += Limit(login.id, login.account, timeSource.markNow() + retryAfterMs.milliseconds)
    }

    /** A limit follows the sign-in that got it, and its account to other profiles once Trakt named it. */
    fun isLimited(login: TraktLogin): Boolean {
        limits.removeAll { it.until.hasPassedNow() }
        limits.forEach { if (it.loginId == login.id && it.account == null) it.account = login.account }
        return limits.any { it.loginId == login.id || (login.account != null && it.account == login.account) }
    }
}

internal fun shouldRunTraktRefresh(
    intent: TrackingRefreshIntent,
    lastCheckedAtEpochMs: Long?,
    nowEpochMs: Long,
    failedAtEpochMs: Long?,
    automaticIntervalMs: Long = TRAKT_AUTOMATIC_REFRESH_INTERVAL_MS,
    errorRetryIntervalMs: Long = TRAKT_ERROR_RETRY_INTERVAL_MS,
): Boolean {
    if (intent != TrackingRefreshIntent.AUTOMATIC) return true
    if (failedAtEpochMs != null) {
        val sinceFailureMs = nowEpochMs - failedAtEpochMs
        return sinceFailureMs < 0L || sinceFailureMs >= errorRetryIntervalMs
    }
    if (lastCheckedAtEpochMs == null) return true
    val elapsedMs = nowEpochMs - lastCheckedAtEpochMs
    return elapsedMs < 0L || elapsedMs >= automaticIntervalMs
}
