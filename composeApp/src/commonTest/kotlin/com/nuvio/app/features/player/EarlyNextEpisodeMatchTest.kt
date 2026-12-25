package com.nuvio.app.features.player

import com.nuvio.app.features.streams.AddonStreamGroup
import com.nuvio.app.features.streams.StreamItem
import kotlin.test.Test
import kotlin.test.assertEquals

class EarlyNextEpisodeMatchTest {
    private val watched = StreamItem(url = "https://example.com/watched.mp4", addonName = "Watched", addonId = "watched")
    private val other = StreamItem(url = "https://example.com/other.mp4", addonName = "Other", addonId = "other")

    private fun match(watchedStreams: List<StreamItem>, isLoading: Boolean = false, watchedAddonId: String? = "watched") =
        earlyNextEpisodeMatch(
            groups = listOf(
                AddonStreamGroup(addonName = "Other", addonId = "other", streams = listOf(other)),
                AddonStreamGroup(addonName = "Watched", addonId = "watched", streams = watchedStreams, isLoading = isLoading),
            ),
            watchedAddonId = watchedAddonId,
            select = { it.firstOrNull() },
            // Only the other addon has the binge group.
            selectBingeGroup = { streams -> streams.firstOrNull { it.addonId == "other" } },
        )

    @Test
    fun theWatchedAddonGoesBeforeAnotherAddonsBingeGroup() = assertEquals(watched, match(listOf(watched)))

    @Test
    fun theBingeGroupCountsWhenTheWatchedAddonHasNothing() = assertEquals(other, match(emptyList()))

    @Test
    fun withoutAWatchedAddonOnlyTheBingeGroupIsTakenEarly() =
        assertEquals(other, match(listOf(watched), watchedAddonId = null))
}
