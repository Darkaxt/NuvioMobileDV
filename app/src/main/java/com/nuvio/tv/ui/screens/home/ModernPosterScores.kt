package com.nuvio.tv.ui.screens.home

import com.nuvio.tv.data.mdblist.PosterScoresList
import com.nuvio.tv.data.mdblist.mdbListRef

/** The titles of a modern row: catalogue titles, or continue watching entries; folders have no scores. */
internal fun List<ModernCarouselItem>.posterScores(): PosterScoresList = PosterScoresList.ofRefs(this) { item, numbers ->
    val payload = item.payload
    if (payload is ModernPayload.ContinueWatching) payload.item.mdbListRef(numbers) else item.metaPreview?.mdbListRef(numbers)
}
